package app.tokkie.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import app.tokkie.data.db.Track
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class QueueEntry(val uid: String, val trackId: Long, val title: String, val artist: String, val artwork: String?)

data class PlayerUiState(
    val connected: Boolean = false,
    val currentTrackId: Long? = null,
    val title: String = "",
    val artist: String = "",
    val artwork: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val queue: List<QueueEntry> = emptyList(),
    val currentIndex: Int = -1,
) {
    val hasMedia: Boolean
        get() = currentTrackId != null
}

/**
 * The UI's handle on [PlaybackService] through a [MediaController]. Restores the saved queue the
 * first time it connects to an empty player, so playback resumes after process death.
 */
class PlayerConnection(
    private val context: Context,
    private val scope: CoroutineScope,
    private val queueStore: QueueStore,
) {
    private var controller: MediaController? = null
    private var connecting = false
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private var ticker: Job? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val listener =
        object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                refresh()
            }
        }

    fun connect() {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                connecting = false
                val c = runCatching { future.get() }.getOrNull() ?: return@addListener
                controller = c
                c.addListener(listener)
                scope.launch {
                    if (c.mediaItemCount == 0) restore(c)
                    refresh()
                    startTicker()
                    pending.toList().forEach { it(c) }
                    pending.clear()
                }
            },
            MoreExecutors.directExecutor(),
        )
    }

    private suspend fun restore(c: MediaController) {
        val saved = queueStore.load() ?: return
        if (c.mediaItemCount != 0) return
        c.setMediaItems(saved.tracks.map { it.toMediaItem() }, saved.index, saved.positionMs)
        c.prepare()
    }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c)
        else {
            pending += block
            connect()
        }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker =
            scope.launch {
                while (isActive) {
                    val c = controller
                    if (c != null && c.isPlaying) {
                        _state.value = _state.value.copy(positionMs = c.currentPosition, durationMs = c.duration.coerceAtLeast(0))
                    }
                    delay(500)
                }
            }
    }

    private fun refresh() {
        val c = controller ?: return
        val item = c.currentMediaItem
        val counts = HashMap<String, Int>()
        val queue =
            (0 until c.mediaItemCount).map { i ->
                val mi = c.getMediaItemAt(i)
                val n = counts.merge(mi.mediaId, 1, Int::plus)!!
                QueueEntry(
                    uid = "${mi.mediaId}#$n",
                    trackId = mi.mediaId.toLongOrNull() ?: -1,
                    title = mi.mediaMetadata.title?.toString().orEmpty(),
                    artist = mi.mediaMetadata.artist?.toString().orEmpty(),
                    artwork = mi.mediaMetadata.artworkUri?.path,
                )
            }
        _state.value =
            PlayerUiState(
                connected = true,
                currentTrackId = item?.mediaId?.toLongOrNull(),
                title = item?.mediaMetadata?.title?.toString().orEmpty(),
                artist = item?.mediaMetadata?.artist?.toString().orEmpty(),
                artwork = item?.mediaMetadata?.artworkUri?.path,
                isPlaying = c.isPlaying,
                isBuffering = c.playbackState == Player.STATE_BUFFERING,
                positionMs = c.currentPosition,
                durationMs = c.duration.coerceAtLeast(0),
                shuffle = c.shuffleModeEnabled,
                repeatMode = c.repeatMode,
                hasNext = c.hasNextMediaItem(),
                hasPrevious = c.hasPreviousMediaItem() || c.currentPosition > 3_000,
                queue = queue,
                currentIndex = c.currentMediaItemIndex,
            )
    }

    // --- commands ---

    fun play(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false) = withController { c ->
        if (tracks.isEmpty()) return@withController
        c.shuffleModeEnabled = shuffle
        val start = if (shuffle) tracks.indices.random() else startIndex.coerceIn(0, tracks.lastIndex)
        c.setMediaItems(tracks.map { it.toMediaItem() }, start, 0L)
        c.prepare()
        c.play()
    }

    fun playNext(track: Track) = withController { c ->
        if (c.mediaItemCount == 0) return@withController play(listOf(track))
        c.addMediaItem((c.currentMediaItemIndex + 1).coerceAtMost(c.mediaItemCount), track.toMediaItem())
    }

    fun addToQueue(track: Track) = withController { c ->
        if (c.mediaItemCount == 0) return@withController play(listOf(track))
        c.addMediaItem(track.toMediaItem())
    }

    fun playNext(tracks: List<Track>) = withController { c ->
        if (tracks.isEmpty()) return@withController
        if (c.mediaItemCount == 0) return@withController play(tracks)
        c.addMediaItems((c.currentMediaItemIndex + 1).coerceAtMost(c.mediaItemCount), tracks.map { it.toMediaItem() })
    }

    fun addToQueue(tracks: List<Track>) = withController { c ->
        if (tracks.isEmpty()) return@withController
        if (c.mediaItemCount == 0) return@withController play(tracks)
        c.addMediaItems(tracks.map { it.toMediaItem() })
    }

    fun togglePlayPause() = withController { c ->
        if (c.isPlaying) c.pause()
        else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
            c.play()
        }
    }

    fun pause() = withController { it.pause() }

    fun next() = withController { it.seekToNext() }

    fun previous() = withController { it.seekToPrevious() }

    fun seekTo(positionMs: Long) = withController {
        it.seekTo(positionMs)
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    fun cycleRepeat() = withController {
        it.repeatMode =
            when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
    }

    fun skipToQueueIndex(index: Int) = withController {
        it.seekToDefaultPosition(index)
        it.play()
    }

    fun moveQueueItem(from: Int, to: Int) = withController { it.moveMediaItem(from, to) }

    fun removeQueueItem(index: Int) = withController { it.removeMediaItem(index) }

    /** Removes every queue entry for a deleted track. */
    fun removeTrack(trackId: Long) = withController { c ->
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (c.getMediaItemAt(i).mediaId == trackId.toString()) c.removeMediaItem(i)
        }
    }

    /** Updates title/artist/cover/heart of queue entries after a track was edited. */
    fun refreshTrack(track: Track) = withController { c ->
        for (i in 0 until c.mediaItemCount) {
            val existing: MediaItem = c.getMediaItemAt(i)
            if (existing.mediaId == track.id.toString()) c.replaceMediaItem(i, track.toMediaItem())
        }
    }

    fun toggleFavoriteFromNotificationCommand() = withController {
        it.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_TOGGLE_FAVORITE, Bundle.EMPTY), Bundle.EMPTY)
    }
}
