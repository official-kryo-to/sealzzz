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
    val finished get() = judgedCount == notes.size

    val multiplier: Int get() = 1 + minOf(combo, 60) / 20

    /** A tap on [lane] at song time [t]; returns the judgement, or null if no note was near. */
    fun press(lane: Int, t: Long): Pair<Int, Judgement>? {
        var best = -1
        var bestDelta = Long.MAX_VALUE
        var i = nextUnjudged
        while (i < notes.size && notes[i].timeMs <= t + Judgement.GOOD.windowMs) {
            val n = notes[i]
            if (judged[i] == null && n.lane == lane) {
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

    /** Marks notes that passed the window as missed; returns how many were missed now. */
    fun update(t: Long): Int {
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
