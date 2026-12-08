package app.tokkie.ui.arcade

import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import android.view.SurfaceHolder
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.tokkie.games.GameAudio
import app.tokkie.games.SongClock
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Samples the game player's position on the main thread, once per vsync, so the render thread
 * can read it without touching ExoPlayer (which must only be used from its own thread).
 */
class AudioSampler(private val audio: GameAudio) : Choreographer.FrameCallback {
    @Volatile var positionMs = 0L; private set
    @Volatile var sampledAtNanos = 0L; private set
    @Volatile var playing = false; private set
    @Volatile var ended = false; private set
    private var running = false

    fun start() {
        if (running) return
        running = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        sample()
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun sample() {
        positionMs = audio.positionMs
        playing = audio.player.isPlaying
        ended = audio.isEnded
        sampledAtNanos = System.nanoTime()
    }

    /** The position now, extrapolated from the last sample while playing. */
    fun estimate(): Long = if (playing) positionMs + (System.nanoTime() - sampledAtNanos) / 1_000_000 else positionMs
}

/**
 * Runs a [TrackGameRun] on a dedicated render thread: its own Choreographer drives step() and
 * draw() straight into a SurfaceView, so recomposition, layout or GC on the UI thread can't drop
 * game frames. Game state is shared with touch handling through [TrackGameRun.lock].
 */
class GameRenderLoop(
    private val run: TrackGameRun,
    private val clock: SongClock,
    private val sampler: AudioSampler,
    private val colors: ColorScheme,
    private val density: Density,
    /** Called on the render thread when the run ends: true if it reached the end of the track. */
    private val onEnd: (completed: Boolean) -> Unit,
) : SurfaceHolder.Callback, Choreographer.FrameCallback {
    private val thread = HandlerThread("tokkie-game", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = android.os.Handler(thread.looper)
    private var holder: SurfaceHolder? = null
    private var width = 0
    private var height = 0
    private var looping = false
    private val drawScope = CanvasDrawScope()

    /** True while the game clock should advance and the run should step. */
    @Volatile var active = false
    @Volatile private var ended = false
    @Volatile var lastT = 0L

    override fun surfaceCreated(h: SurfaceHolder) {}

    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hgt: Int) {
        handler.post {
            holder = h
            width = w
            height = hgt
            if (!looping) {
                looping = true
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    override fun surfaceDestroyed(h: SurfaceHolder) {
        // The surface must not be drawn to after this returns: stop on the render thread and wait.
        val done = CountDownLatch(1)
        handler.post {
            looping = false
            holder = null
            Choreographer.getInstance().removeFrameCallback(this)
            done.countDown()
        }
        done.await(500, TimeUnit.MILLISECONDS)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!looping) return
        Choreographer.getInstance().postFrameCallback(this)
        val t: Long
        if (active && !ended) {
            t = clock.onFrame(frameTimeNanos)
            lastT = t
            val finished =
                synchronized(run.lock) {
                    run.step(t)
                    when {
                        run.over -> false
                        sampler.ended || run.done(t) -> true
                        else -> null
                    }
                }
            if (finished != null) {
                ended = true
                onEnd(finished)
            }
        } else {
            t = lastT
        }
        val h = holder ?: return
        if (width == 0 || height == 0) return
        val canvas = runCatching { h.lockHardwareCanvas() }.getOrNull() ?: return
        try {
            drawScope.draw(density, LayoutDirection.Ltr, Canvas(canvas), Size(width.toFloat(), height.toFloat())) {
                drawRect(colors.background)
                synchronized(run.lock) { with(run) { draw(t, colors) } }
            }
        } finally {
            runCatching { h.unlockCanvasAndPost(canvas) }
        }
    }

    fun release() {
        handler.post {
            looping = false
            Choreographer.getInstance().removeFrameCallback(this)
            thread.quitSafely()
        }
    }

    companion object {
        fun now() = SystemClock.uptimeMillis()
    }
}
