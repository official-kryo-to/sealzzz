package app.tokkie.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The pure rules of a crossfade, kept apart so they're unit-tested. */
object CrossfadeRules {
    /** Equal-power curves: the sum of the two signals' power stays constant through the fade. */
    fun fadeIn(p: Float): Float = sin(p.coerceIn(0f, 1f) * PI.toFloat() / 2)

    fun fadeOut(p: Float): Float = cos(p.coerceIn(0f, 1f) * PI.toFloat() / 2)

    /** A track gets a crossfade only if it's long enough to fade out of and something follows it. */
    fun eligible(durationMs: Long, fadeMs: Int, hasNext: Boolean, repeatOne: Boolean): Boolean =
        fadeMs > 0 && hasNext && !repeatOne && durationMs != C.TIME_UNSET && durationMs >= fadeMs * 2L + 4_000

    /** Time to load the outgoing track's tail into the second player. */
    fun shouldPrepare(positionMs: Long, durationMs: Long, fadeMs: Int): Boolean = durationMs - positionMs <= fadeMs + PREPARE_LEAD_MS

    /** Time to hand over: the main player moves on, the second plays the last [fadeMs] of the old track. */
    fun shouldStart(positionMs: Long, durationMs: Long, fadeMs: Int): Boolean = durationMs - positionMs <= fadeMs

    const val PREPARE_LEAD_MS = 3_000L
}

/**
 * Crossfade for a single-player media session. Near the end of a track a second, focus-less
 * ExoPlayer loads that track's last seconds; at the hand-over it plays them, fading out, while the
 * session's player skips to the next track and fades in. The notification, queue and stats only
 * ever see the main player, which simply changes track a few seconds early.
 */
@OptIn(UnstableApi::class)
class Crossfader(private val context: Context, private val main: ExoPlayer) {
    var fadeMs = 0
        set(value) {
            field = value
            if (value == 0) cancel()
        }

    /** Called with the tail player when it's created, so effects/speed can follow the main player. */
    var onTailCreated: (ExoPlayer) -> Unit = {}

    private val handler = Handler(Looper.getMainLooper())
    private var tail: ExoPlayer? = null
    private var preparedId: String? = null
    private var fadeStart = 0L
    private var fadeLength = 0L
    private var fading = false
    private var running = false

    private val ticker =
        object : Runnable {
            override fun run() {
                tick()
                if (running) handler.postDelayed(this, if (fading || preparedId != null) 20 else 250)
            }
        }

    fun start() {
        if (running) return
        running = true
        handler.post(ticker)
    }

    fun tailPlayer(): ExoPlayer? = tail

    private fun ensureTail(): ExoPlayer =
        tail
            ?: ExoPlayer.Builder(context)
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                    /* handleAudioFocus= */ false,
                )
                .build()
                .also {
                    tail = it
                    onTailCreated(it)
                }

    private fun tick() {
        if (fadeMs <= 0) return
        if (fading) {
            val t = tail
            if (t == null || !main.isPlaying && main.playbackState != Player.STATE_BUFFERING) {
                cancel() // paused or stopped mid-fade: drop the tail, full volume for the next play
                return
            }
            val p = (SystemClock.elapsedRealtime() - fadeStart).toFloat() / fadeLength
            if (p >= 1f) {
                finishFade()
            } else {
                main.volume = CrossfadeRules.fadeIn(p)
                t.volume = CrossfadeRules.fadeOut(p)
            }
            return
        }
        if (!main.isPlaying) return
        val item = main.currentMediaItem ?: return
        val dur = main.duration
        val pos = main.currentPosition
        if (!CrossfadeRules.eligible(dur, fadeMs, main.hasNextMediaItem(), main.repeatMode == Player.REPEAT_MODE_ONE)) {
            if (preparedId != null) cancel()
            return
        }
        if (preparedId != null && preparedId != item.mediaId) cancel()
        if (preparedId == null && CrossfadeRules.shouldPrepare(pos, dur, fadeMs)) prepareTail(item, dur - fadeMs)
        val t = tail
        if (preparedId == item.mediaId && t != null && CrossfadeRules.shouldStart(pos, dur, fadeMs)) {
            if (t.playbackState != Player.STATE_READY) return // not loaded yet: wait, the track still plays normally
            t.volume = 1f
            t.playbackParameters = main.playbackParameters
            t.play()
            main.volume = 0f
            main.seekToNextMediaItem()
            fadeStart = SystemClock.elapsedRealtime()
            fadeLength = (dur - pos).coerceIn(500, fadeMs.toLong())
            fading = true
        }
    }

    private fun prepareTail(item: MediaItem, startMs: Long) {
        val t = ensureTail()
        t.setMediaItem(item, startMs)
        t.playWhenReady = false
        t.volume = 1f
        t.prepare()
        preparedId = item.mediaId
    }

    private fun finishFade() {
        fading = false
        preparedId = null
        main.volume = 1f
        tail?.let {
            it.pause()
            it.clearMediaItems()
        }
    }

    /** Stops any fade in progress and restores full volume. */
    fun cancel() {
        fading = false
        preparedId = null
        main.volume = 1f
        tail?.let {
            it.pause()
            it.clearMediaItems()
        }
    }

    fun setSpeed(params: PlaybackParameters) {
        tail?.playbackParameters = params
    }

    fun release() {
        running = false
        handler.removeCallbacks(ticker)
        tail?.release()
        tail = null
    }
}
