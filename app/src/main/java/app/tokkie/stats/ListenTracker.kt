package app.tokkie.stats

import app.tokkie.data.db.ListenEvent

/**
 * Turns player state changes into [ListenEvent]s. Pure (clock and sink are injected) so the rules
 * are unit-tested: wall-clock time while playing is what counts, a stretch ends on pause, skip or
 * [tick] after [MAX_SEGMENT_MS], and a track counts as "played" once it was heard for 30 s or half
 * its length (at least 3 s), once per time it comes up.
 */
class ListenTracker(private val clock: () -> Long, private val sink: (ListenEvent) -> Unit) {
    private var trackId: Long? = null
    private var durationMs = 0L
    private var heardThisItem = 0L
    private var counted = false
    private var playing = false
    private var segmentStart = 0L

    /** A new queue item became current (including a repeat of the same track). */
    fun onItem(trackId: Long?, durationMs: Long) {
        closeSegment()
        this.trackId = trackId
        this.durationMs = durationMs.coerceAtLeast(0)
        heardThisItem = 0
        counted = false
        if (playing) segmentStart = clock()
    }

    fun onPlaying(isPlaying: Boolean) {
        if (isPlaying == playing) return
        if (isPlaying) {
            playing = true
            segmentStart = clock()
        } else {
            closeSegment()
            playing = false
        }
    }

    /** Called every few seconds so a crash or a kill loses at most one short stretch. */
    fun tick() {
        if (playing && clock() - segmentStart >= MAX_SEGMENT_MS) {
            closeSegment()
            segmentStart = clock()
        }
    }

    fun flush() {
        closeSegment()
        if (playing) segmentStart = clock()
    }

    private fun closeSegment() {
        if (!playing) return
        val id = trackId ?: return
        val now = clock()
        val ms = (now - segmentStart).coerceIn(0, MAX_SEGMENT_MS * 4)
        segmentStart = now
        if (ms < MIN_SEGMENT_MS) return
        heardThisItem += ms
        val crossed = !counted && heardThisItem >= playThreshold(durationMs)
        if (crossed) counted = true
        sink(ListenEvent(trackId = id, startedAt = now - ms, listenedMs = ms, countsAsPlay = crossed))
    }

    companion object {
        const val MIN_SEGMENT_MS = 1_000L
        const val MAX_SEGMENT_MS = 60_000L

        fun playThreshold(durationMs: Long): Long =
            if (durationMs <= 0) 30_000L else (durationMs / 2).coerceIn(3_000L, 30_000L)
    }
}
