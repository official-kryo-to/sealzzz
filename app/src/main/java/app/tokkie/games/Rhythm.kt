package app.tokkie.games

import kotlin.math.abs

enum class Judgement(val label: String, val points: Int, val windowMs: Long, val weight: Float) {
    PERFECT("Perfect", 300, 45, 1f),
    GREAT("Great", 200, 90, 0.7f),
    GOOD("Good", 100, 140, 0.4f),
    MISS("Miss", 0, Long.MAX_VALUE, 0f),
}

/** Beat Drop scoring: hit windows, combo multiplier, accuracy and grade. Pure, so it's unit-tested. */
class RhythmSession(val notes: List<Note>) {
    private val judged = arrayOfNulls<Judgement>(notes.size)
    private var nextUnjudged = 0
    var score = 0; private set
    var combo = 0; private set
    var maxCombo = 0; private set
    val counts = IntArray(Judgement.entries.size)

    /** Judgement of note i, or null while it's still falling. */
    fun judgementOf(i: Int): Judgement? = judged[i]

    val judgedCount get() = counts.sum()
    val finished get() = judgedCount == notes.size && holding.all { it == null }

    val multiplier: Int get() = 1 + minOf(combo, 60) / 20

    private val holding = arrayOfNulls<Int>(Charts.LANES)
    var holdsDone = 0; private set
    var holdsBroken = 0; private set

    /** Index of the hold note being held in [lane], if any. */
    fun heldNote(lane: Int): Int? = holding.getOrNull(lane)

    /** A finger lifted from [lane] at [t]: finishes or breaks a hold in progress. True if it was completed. */
    fun release(lane: Int, t: Long): Boolean? {
        val i = holding.getOrNull(lane) ?: return null
        holding[lane] = null
        return if (t >= notes[i].endMs - HOLD_GRACE_MS) {
            completeHold()
            true
        } else {
            holdsBroken++
            combo = 0
            false
        }
    }

    private fun completeHold() {
        holdsDone++
        combo++
        maxCombo = maxOf(maxCombo, combo)
        score += HOLD_POINTS * multiplier
    }

    /**
     * A tap on [lane] at song time [t] (or, with [flick], a swipe that started at [t]); returns the
     * judgement, or null if no note was near. Taps hit tap and hold notes, swipes hit flick notes.
     */
    fun press(lane: Int, t: Long, flick: Boolean = false): Pair<Int, Judgement>? {
        var best = -1
        var bestDelta = Long.MAX_VALUE
        var i = nextUnjudged
        while (i < notes.size && notes[i].timeMs <= t + Judgement.GOOD.windowMs) {
            val n = notes[i]
            if (judged[i] == null && n.lane == lane && (n.kind == NoteKind.FLICK) == flick) {
                val d = abs(n.timeMs - t)
                if (d <= Judgement.GOOD.windowMs && d < bestDelta) {
                    best = i
                    bestDelta = d
                }
            }
            i++
        }
        if (best < 0) return null
        val j = Judgement.entries.first { bestDelta <= it.windowMs }
        errorSum += t - notes[best].timeMs
        errorCount++
        lastErrorMs = t - notes[best].timeMs
        record(best, j)
        if (notes[best].kind == NoteKind.HOLD) holding[lane] = best
        return best to j
    }

    private var errorSum = 0L
    private var errorCount = 0

    /** Signed timing of the latest hit: negative = early, positive = late. */
    var lastErrorMs = 0L; private set

    /** Average signed timing over all hits, or null with too few hits to say. */
    val meanErrorMs: Long? get() = if (errorCount < 10) null else errorSum / errorCount

    /** A sync offset change worth suggesting after a run, or null if timing was already centred. */
    val suggestedOffsetChange: Long? get() = meanErrorMs?.takeIf { kotlin.math.abs(it) >= 18 }

    /** Is a flick note in [lane] close enough to [t] that a touch there should wait for a swipe? */
    fun flickNear(lane: Int, t: Long): Boolean {
        var i = nextUnjudged
        while (i < notes.size && notes[i].timeMs <= t + Judgement.GOOD.windowMs) {
            val n = notes[i]
            if (judged[i] == null && n.lane == lane && n.kind == NoteKind.FLICK && abs(n.timeMs - t) <= Judgement.GOOD.windowMs) return true
            i++
        }
        return false
    }

    /** Marks notes that passed the window as missed; returns how many were missed now. */
    fun update(t: Long): Int {
        for (lane in holding.indices) {
            val i = holding[lane] ?: continue
            if (t >= notes[i].endMs) {
                holding[lane] = null
                completeHold()
            }
        }
        var missed = 0
        while (nextUnjudged < notes.size) {
            val i = nextUnjudged
            if (judged[i] != null) {
                nextUnjudged++
                continue
            }
            if (t - notes[i].timeMs > Judgement.GOOD.windowMs) {
                record(i, Judgement.MISS)
                missed++
                nextUnjudged++
            } else break
        }
        return missed
    }

    private fun record(i: Int, j: Judgement) {
        judged[i] = j
        counts[j.ordinal]++
        if (j == Judgement.MISS) {
            combo = 0
        } else {
            combo++
            maxCombo = maxOf(maxCombo, combo)
            score += j.points * multiplier
        }
    }

    val accuracy: Float
        get() {
            val n = judgedCount
            if (n == 0) return 0f
            return Judgement.entries.sumOf { (counts[it.ordinal] * it.weight).toDouble() }.toFloat() / n
        }

    val grade: String get() = gradeFor(accuracy)

    companion object {
        const val HOLD_GRACE_MS = 150L
        const val HOLD_POINTS = 150

        fun gradeFor(accuracy: Float) =
            when {
                accuracy >= 0.95f -> "S"
                accuracy >= 0.85f -> "A"
                accuracy >= 0.70f -> "B"
                accuracy >= 0.50f -> "C"
                else -> "D"
            }
    }
}
