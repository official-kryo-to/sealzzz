package app.tokkie.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import app.tokkie.AppContainer
import app.tokkie.MainActivity
import app.tokkie.R
import app.tokkie.stats.ListenTracker
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Background playback. Media3 provides the notification, lock-screen controls and headset /
 * Bluetooth media buttons through the [MediaSession]. The queue and position are saved so a
 * relaunch (or system playback resumption) picks up where the user left off.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var crossfader: Crossfader
    private var effects: AudioEffects? = null
    private var tailEffects: AudioEffects? = null
    private val container by lazy { AppContainer.get(this) }
    private val currentId = MutableStateFlow<Long?>(null)
    private val listens by lazy {
        ListenTracker(System::currentTimeMillis) { event ->
            container.scope.launch(Dispatchers.IO) { container.database.statsDao().insertListen(event) }
        }
    }

    private val saveTicker =
        object : Runnable {
            override fun run() {
                if (::player.isInitialized && player.isPlaying) container.queueStore.savePosition(player)
                listens.tick()
                handler.postDelayed(this, 5_000)
            }
        }

    override fun onCreate() {
        super.onCreate()
        player =
            ExoPlayer.Builder(this)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    /* handleAudioFocus= */ true,
                )
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()
        player.shuffleModeEnabled = container.prefs.savedShuffle
        player.repeatMode = container.prefs.savedRepeatMode

        container.sleepTimer.attach(player)
        setUpSound()

        val openApp =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_PLAYER),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        session =
            MediaSession.Builder(this, player)
                .setId("tokkie")
                .setSessionActivity(openApp)
                .setCallback(SessionCallback())
                .build()

        player.addListener(
            object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (
                        events.containsAny(
                            Player.EVENT_TIMELINE_CHANGED,
                            Player.EVENT_MEDIA_ITEM_TRANSITION,
                            Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                            Player.EVENT_REPEAT_MODE_CHANGED,
                            Player.EVENT_IS_PLAYING_CHANGED,
                            Player.EVENT_POSITION_DISCONTINUITY,
                        )
                    ) {
                        container.queueStore.save(player)
                    }
                    if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                        val item = player.currentMediaItem
                        listens.onItem(item?.mediaId?.toLongOrNull(), item?.mediaMetadata?.durationMs ?: 0L)
                    }
                    if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) listens.onPlaying(player.isPlaying)
                    if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) || events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                        currentId.value = player.currentMediaItem?.mediaId?.toLongOrNull()
                    }
                }
            }
        )
        handler.post(saveTicker)

        // Keep the heart button in the notification in sync with the database.
        scope.launch {
            currentId
                .flatMapLatest { id -> if (id == null) flowOf(false) else container.library.track(id).map { it?.isFavorite == true } }
                .distinctUntilChanged()
                .collect { fav -> updateFavoriteButton(fav) }
        }
    }

    /** Crossfade, speed, skip silence and effects follow the settings live. */
    private fun setUpSound() {
        val prefs = container.prefs
        crossfader = Crossfader(this, player)
        effects = AudioEffects(player.audioSessionId)
        crossfader.onTailCreated = { tail ->
            tail.playbackParameters = player.playbackParameters
            tailEffects = AudioEffects(tail.audioSessionId).also { it.apply(prefs.eqPreset.value, prefs.bassBoost.value) }
        }
        crossfader.start()
        scope.launch { prefs.crossfadeMs.collect { crossfader.fadeMs = it } }
        scope.launch {
            prefs.playbackSpeed.collect { speed ->
                val params = PlaybackParameters(speed)
                player.playbackParameters = params
                crossfader.setSpeed(params)
            }
        }
        scope.launch { prefs.skipSilence.collect { player.skipSilenceEnabled = it } }
        scope.launch {
            combine(prefs.eqPreset, prefs.bassBoost) { eq, bass -> eq to bass }
                .collect { (eq, bass) ->
                    effects?.apply(eq, bass)
                    tailEffects?.apply(eq, bass)
                }
        }
    }

    private fun updateFavoriteButton(isFavorite: Boolean) {
        val button =
            CommandButton.Builder(if (isFavorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(if (isFavorite) "Remove from Favourites" else "Add to Favourites")
                .setSessionCommand(SessionCommand(COMMAND_TOGGLE_FAVORITE, Bundle.EMPTY))
                .setCustomIconResId(if (isFavorite) R.drawable.ic_heart_filled else R.drawable.ic_heart)
                .build()
        session?.setMediaButtonPreferences(listOf(button))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        container.queueStore.save(player)
        // Keep playing in the background if music is on; otherwise let the service go.
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(saveTicker)
        listens.onPlaying(false)
        if (::player.isInitialized) container.queueStore.save(player)
        container.sleepTimer.detach()
        if (::crossfader.isInitialized) crossfader.release()
        effects?.release()
        tailEffects?.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        scope.cancel()
        super.onDestroy()
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val commands =
                MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                    .add(SessionCommand(COMMAND_TOGGLE_FAVORITE, Bundle.EMPTY))
                    .build()
            return MediaSession.ConnectionResult.accept(
                commands,
                MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS,
            )
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == COMMAND_TOGGLE_FAVORITE) {
                val id = session.player.currentMediaItem?.mediaId?.toLongOrNull()
                if (id != null) scope.launch { container.library.toggleFavorite(id) }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { it.withPlayableUri() }.toMutableList())

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch {
                val saved = container.queueStore.load()
                if (saved == null) {
                    future.setException(UnsupportedOperationException("Nothing to resume"))
                } else {
                    future.set(
                        MediaSession.MediaItemsWithStartPosition(
                            saved.tracks.map { it.toMediaItem() },
                            saved.index,
                            saved.positionMs,
                        )
                    )
                }
            }
            return future
        }
    }

    companion object {
        const val COMMAND_TOGGLE_FAVORITE = "app.tokkie.TOGGLE_FAVORITE"
    }
}
