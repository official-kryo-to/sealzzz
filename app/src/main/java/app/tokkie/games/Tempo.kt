package app.tokkie.games

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/** A steady beat: one beat every [periodMs], with a beat falling on [phaseMs]. */
data class BeatGrid(val periodMs: Long, val phaseMs: Long) {
    val bpm: Int get() = (60_000.0 / periodMs).toInt()

    fun beatTime(k: Long): Long = phaseMs + k * periodMs

    fun indexAt(t: Long): Long = floor((t - phaseMs).toDouble() / periodMs).toLong()

    fun nearestBeat(t: Long): Long = beatTime(((t - phaseMs).toDouble() / periodMs).let { Math.round(it) })

    /** Position inside the current beat, 0 (on the beat) until 1. */
    fun fraction(t: Long): Double {
        val x = (t - phaseMs).toDouble() / periodMs
        return x - floor(x)
    }

    fun distanceToBeat(t: Long): Long = abs(t - nearestBeat(t))
}

/** Tempo and beat phase from detected onsets: autocorrelation for the period, circular mean for phase. */
object Tempo {
    private const val RES = 10 // ms per envelope bin

    fun estimate(onsets: List<Onset>): BeatGrid? {
        if (onsets.size < 8) return null
        val n = (onsets.last().timeMs / RES + 3).toInt()
        val env = DoubleArray(n)
        for (o in onsets) {
            val i = (o.timeMs / RES).toInt()
            env[i] += o.strength.toDouble()
            if (i > 0) env[i - 1] += o.strength * 0.5
            if (i + 1 < n) env[i + 1] += o.strength * 0.5
        }
        var bestLag = -1
        var bestScore = 0.0
        for (lag in 30..100) { // 300..1000 ms, 60..200 BPM
            var s = 0.0
            for (i in 0 until n - lag) s += env[i] * env[i + lag]
            val octave = ln(lag * RES / 500.0) / ln(2.0)
            s *= exp(-0.5 * (octave / 0.9) * (octave / 0.9)) // lean toward ~120 BPM
            if (s > bestScore) {
                bestScore = s
                bestLag = lag
            }
        }
        if (bestLag < 0 || bestScore <= 0) return null

        // Refine the period to the millisecond by how tightly onsets line up on it.
        var bestPeriod = bestLag * RES.toDouble()
        var bestR = -1.0
        var p = bestLag * RES - 12.0
        while (p <= bestLag * RES + 12.0) {
            val r = resultant(onsets, p).first
            if (r > bestR) {
                bestR = r
                bestPeriod = p
            }
            p += 0.5
        }
        val phaseAngle = resultant(onsets, bestPeriod).second
        var phase = (phaseAngle / (2 * PI) * bestPeriod)
        if (phase < 0) phase += bestPeriod
        return BeatGrid(bestPeriod.roundToLong(), phase.roundToLong())
    }

    /** Length and angle of the strength-weighted mean of onset angles around a cycle of [period] ms. */
    private fun resultant(onsets: List<Onset>, period: Double): Pair<Double, Double> {
        var c = 0.0
        var s = 0.0
        var w = 0.0
        for (o in onsets) {
            val a = 2 * PI * (o.timeMs % period) / period
            c += o.strength * cos(a)
            s += o.strength * sin(a)
            w += o.strength
        }
        return sqrt(c * c + s * s) / w to atan2(s, c)
    }
}
