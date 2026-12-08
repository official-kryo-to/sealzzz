package app.tokkie.games

import kotlin.math.abs

/**
 * Smooth song time for games. A media player reports its position in small steps, which makes
 * falling notes stutter; this extrapolates from vsync time and eases toward the reported position
 * (re-anchoring on a big jump, a pause or a seek). [offsetMs] shifts the game earlier to make up for
 * output latency such as Bluetooth.
 *
 * Frame and touch times are both CLOCK_MONOTONIC on Android (Choreographer nanos, event uptime),
 * so [at] can turn a touch's timestamp into the exact song time of the tap.
 */
class SongClock(private val position: () -> Long, private val playing: () -> Boolean) {
    var offsetMs = 0L
    private var baseNanos = UNSET
    private var baseMs = 0.0

    @Synchronized
    fun onFrame(frameNanos: Long): Long {
        val pos = position().toDouble()
        if (!playing() || baseNanos == UNSET) {
            baseNanos = frameNanos
            baseMs = pos
            return (pos - offsetMs).toLong()
        }
        val predicted = baseMs + (frameNanos - baseNanos) / 1e6
        val drift = pos - predicted
        baseMs = if (abs(drift) > RESYNC_MS) pos else predicted + drift * CORRECTION
        baseNanos = frameNanos
        return (baseMs - offsetMs).toLong()
    }

    /** Song time at [uptimeMs] (a touch event's timestamp). */
    @Synchronized
    fun at(uptimeMs: Long): Long =
        if (baseNanos == UNSET) position() - offsetMs
        else (baseMs + (uptimeMs * 1_000_000L - baseNanos) / 1e6 - offsetMs).toLong()

    @Synchronized
    fun reset() {
        baseNanos = UNSET
    }

    companion object {
        private const val UNSET = Long.MIN_VALUE
        const val RESYNC_MS = 120.0
        const val CORRECTION = 0.08
    }
}
