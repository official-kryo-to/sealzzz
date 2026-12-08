package app.tokkie.games

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** A detected musical event: a kick, snare, clap, vocal attack… */
data class Onset(val timeMs: Long, val strength: Float, val bass: Boolean)

/**
 * Onset detection on mono PCM: per-10 ms energy in the full band and in a low band (< ~150 Hz),
 * log-compressed, half-wave-rectified difference (spectral-flux style novelty), then peak picking
 * against a moving average. No FFT needed, fast enough for a minute of audio in well under a second.
 */
object BeatAnalysis {
    private const val HOP_MS = 10
    private const val PEAK_RADIUS = 5 // frames (±50 ms)
    private const val AVG_RADIUS = 25 // frames (±250 ms)
    const val MIN_GAP_MS = 90L

    fun detect(samples: FloatArray, sampleRate: Int): List<Onset> {
        val hop = max(1, sampleRate * HOP_MS / 1000)
        val frames = samples.size / hop
        if (frames < 3) return emptyList()
        val full = FloatArray(frames)
        val low = FloatArray(frames)
        val a = (1 - exp(-2 * Math.PI * 150.0 / sampleRate)).toFloat()
        var lp = 0f
        for (f in 0 until frames) {
            var e = 0f
            var el = 0f
            val base = f * hop
            for (i in base until base + hop) {
                val x = samples[i]
                lp += a * (x - lp)
                e += x * x
                el += lp * lp
            }
            full[f] = ln(1f + 1000f * e / hop)
            low[f] = ln(1f + 1000f * el / hop)
        }
        val novelty = FloatArray(frames)
        val bassShare = FloatArray(frames)
        for (f in 1 until frames) {
            val df = max(0f, full[f] - max(full[f - 1], if (f > 1) full[f - 2] * 0.5f + full[f - 1] * 0.5f else 0f))
            val dl = max(0f, low[f] - low[f - 1])
            novelty[f] = df + dl
            bassShare[f] = if (df + dl > 0f) dl / (df + dl) else 0f
        }
        val scale = percentile(novelty, 0.98f).takeIf { it > 1e-6f } ?: return emptyList()
        for (f in novelty.indices) novelty[f] = min(1.5f, novelty[f] / scale)

        // Moving average via prefix sums.
        val prefix = DoubleArray(frames + 1)
        for (f in 0 until frames) prefix[f + 1] = prefix[f] + novelty[f]
        val out = ArrayList<Onset>()
        var lastMs = Long.MIN_VALUE / 2
        for (f in 1 until frames - 1) {
            val v = novelty[f]
            if (v < 0.12f) continue
            val lo = max(0, f - AVG_RADIUS)
            val hi = min(frames, f + AVG_RADIUS + 1)
            val mean = ((prefix[hi] - prefix[lo]) / (hi - lo)).toFloat()
            if (v < mean * 1.35f + 0.08f) continue
            var isPeak = true
            for (g in max(0, f - PEAK_RADIUS)..min(frames - 1, f + PEAK_RADIUS)) {
                if (novelty[g] > v || (novelty[g] == v && g < f)) {
                    isPeak = false
                    break
                }
            }
            if (!isPeak) continue
            val ms = f.toLong() * HOP_MS
            if (ms - lastMs < MIN_GAP_MS) continue
            lastMs = ms
            out += Onset(ms, min(1f, v), bassShare[f] > 0.45f)
        }
        return out
    }

    private fun percentile(values: FloatArray, p: Float): Float {
        val sorted = values.copyOf().also { it.sort() }
        return sorted[((sorted.size - 1) * p).toInt()]
    }
}

enum class Difficulty(val label: String, val minGapMs: Long, val minStrength: Float, val fallMs: Long) {
    CHILL("Chill", 430, 0.30f, 1700),
    GROOVE("Groove", 260, 0.18f, 1300),
    FRENZY("Frenzy", 150, 0.10f, 1000),
}

enum class NoteKind { TAP, HOLD, FLICK }

/** A Beat Drop note. HOLD notes last until [endMs]; FLICK notes are hit with a swipe. */
data class Note(val timeMs: Long, val lane: Int, val kind: NoteKind = NoteKind.TAP, val endMs: Long = timeMs)

object Charts {
    const val LANES = 4
    /** Notes before this are dropped so the first one has time to fall into view. */
    const val LEAD_IN_MS = 1200L

    /** Keeps the strongest onsets that respect the difficulty's spacing, then lays out lanes. */
    fun beatDrop(onsets: List<Onset>, difficulty: Difficulty, seed: Long): List<Note> {
        val picked = spaced(onsets.filter { it.timeMs >= LEAD_IN_MS && it.strength >= difficulty.minStrength }, difficulty.minGapMs)
        val rng = java.util.Random(seed)
        val notes = ArrayList<Note>(picked.size + 8)
        var prevLane = -1
        var prevTime = Long.MIN_VALUE / 2
        for (o in picked) {
            val gap = o.timeMs - prevTime
            // Bass hits lean to the left pair, everything else to the right pair; no fast jacks.
            val preferred = if (o.bass) listOf(0, 1, 2, 3) else listOf(3, 2, 1, 0)
            val weights = preferred.mapIndexed { i, lane -> lane to (if (i < 2) 3 else 1) }
            var lane: Int
            var guard = 0
            do {
                lane = weighted(weights, rng)
                guard++
            } while (lane == prevLane && gap < 320 && guard < 10)
            notes += Note(o.timeMs, lane)
            if (difficulty == Difficulty.FRENZY && o.strength > 0.85f && gap >= 300) {
                notes += Note(o.timeMs, (lane + 1 + rng.nextInt(LANES - 1)) % LANES) // a chord
            }
            prevLane = lane
            prevTime = o.timeMs
        }
        return withSpecialNotes(notes, picked, difficulty, rng)
    }

    /**
     * Turns some notes into holds (on a long gap, held until shortly before that lane's next note)
     * and flicks (on strong non-bass hits). Chords stay taps.
     */
    private fun withSpecialNotes(notes: List<Note>, onsets: List<Onset>, difficulty: Difficulty, rng: java.util.Random): List<Note> {
        val strength = onsets.associate { it.timeMs to it }
        val chord = notes.groupingBy { it.timeMs }.eachCount()
        return notes.mapIndexed { i, n ->
            if ((chord[n.timeMs] ?: 1) > 1) return@mapIndexed n
            val nextAny = notes.asSequence().drop(i + 1).firstOrNull { it.timeMs > n.timeMs }?.timeMs ?: (n.timeMs + 2_000)
            val nextSame = notes.asSequence().drop(i + 1).firstOrNull { it.lane == n.lane }?.timeMs ?: (n.timeMs + 4_000)
            val o = strength[n.timeMs]
            val roll = rng.nextFloat()
            val holdEnd =
                if (difficulty == Difficulty.CHILL) minOf(nextAny - 250, n.timeMs + 1_800) else minOf(nextSame - 300, n.timeMs + 1_800)
            when {
                holdEnd - n.timeMs >= HOLD_MIN_MS && roll < 0.22f -> n.copy(kind = NoteKind.HOLD, endMs = holdEnd)
                o != null && !o.bass && o.strength > 0.6f && roll > 0.86f && n.timeMs - (notes.getOrNull(i - 1)?.timeMs ?: 0) >= 250 ->
                    n.copy(kind = NoteKind.FLICK)
                else -> n
            }
        }
    }

    const val HOLD_MIN_MS = 450L

    /** Greedy: strongest first, rejecting anything closer than [gapMs] to an accepted onset. */
    fun spaced(onsets: List<Onset>, gapMs: Long): List<Onset> {
        val accepted = java.util.TreeMap<Long, Onset>()
        for (o in onsets.sortedByDescending { it.strength }) {
            val before = accepted.floorKey(o.timeMs)
            val after = accepted.ceilingKey(o.timeMs)
            if (before != null && o.timeMs - before < gapMs) continue
            if (after != null && after - o.timeMs < gapMs) continue
            accepted[o.timeMs] = o
        }
        return accepted.values.toList()
    }

    private fun weighted(options: List<Pair<Int, Int>>, rng: java.util.Random): Int {
        var r = rng.nextInt(options.sumOf { it.second })
        for ((value, w) in options) {
            if (r < w) return value
            r -= w
        }
        return options.last().first
    }
}
