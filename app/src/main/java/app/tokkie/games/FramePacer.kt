package app.tokkie.games

/**
 * Decides which vsyncs a game draws on, and keeps frame statistics for the on-screen readout.
 * Pure (times in nanoseconds), so it's unit-tested.
 */
class FramePacer(var capFps: Int = 0) {
    private var lastDrawn = Long.MIN_VALUE
    private var windowStart = Long.MIN_VALUE
    private var windowFrames = 0
    private var windowWorst = 0L

    /** Frames per second over the last full second. */
    var fps = 0; private set

    /** The longest gap between two drawn frames in the last full second, in ms. */
    var worstMs = 0; private set

    /** Should the frame at [frameNanos] be drawn? With a cap, vsyncs that come too soon are skipped. */
    fun shouldDraw(frameNanos: Long): Boolean {
        if (lastDrawn == Long.MIN_VALUE || capFps <= 0) return true
        // A little slack so a 60 Hz cap on a 120 Hz screen takes every other vsync, not every third.
        val minGap = 1_000_000_000L / capFps - 2_500_000L
        return frameNanos - lastDrawn >= minGap
    }

    /** Records a drawn frame. */
    fun drew(frameNanos: Long) {
        if (lastDrawn != Long.MIN_VALUE) windowWorst = maxOf(windowWorst, frameNanos - lastDrawn)
        lastDrawn = frameNanos
        if (windowStart == Long.MIN_VALUE) windowStart = frameNanos
        windowFrames++
        if (frameNanos - windowStart >= 1_000_000_000L) {
            fps = ((windowFrames - 1) * 1_000_000_000L / (frameNanos - windowStart)).toInt().coerceAtLeast(0)
            worstMs = (windowWorst / 1_000_000L).toInt()
            windowStart = frameNanos
            windowFrames = 1
            windowWorst = 0
        }
    }

    /** After a pause, don't count the gap as a slow frame. */
    fun resetStats() {
        lastDrawn = Long.MIN_VALUE
        windowStart = Long.MIN_VALUE
        windowFrames = 0
        windowWorst = 0
    }
}
