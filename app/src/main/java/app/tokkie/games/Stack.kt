package app.tokkie.games

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class StackLayer(val left: Float, val width: Float)

data class StackDrop(val layer: StackLayer?, val perfect: Boolean, val onBeat: Boolean, val points: Int, val grew: Boolean)

/**
 * Beat Stack: a slab sweeps across, touching each edge exactly on a beat; tap to drop it on the
 * tower. Overhang is cut off, perfect drops keep the width (three in a row grow it back), and
 * drops on the beat score double. Widths and positions are fractions of the play area.
 */
class StackGame(val grid: BeatGrid, startWidth: Float = 0.6f) {
    val layers = ArrayList<StackLayer>().apply { add(StackLayer((1f - startWidth) / 2, startWidth)) }
    var score = 0; private set
    var perfectRun = 0; private set
    var bestPerfectRun = 0; private set
    var onBeatDrops = 0; private set
    var over = false; private set

    val height get() = layers.size - 1
    val width get() = layers.last().width

    /** Beats per sweep: 2 to start, then 1 (twice as fast) from layer 12. */
    val beatsPerSweep: Int get() = if (height < 12) 2 else 1

    /** Left edge of the moving slab at song time [t]: a triangle wave hitting the edges on beats. */
    fun sliderLeft(t: Long): Float {
        val cycle = grid.periodMs * beatsPerSweep * 2.0
        var x = ((t - grid.phaseMs) / cycle) % 1.0
        if (x < 0) x += 1.0
        val tri = if (x < 0.5) x * 2 else 2 - x * 2
        return (tri * (1f - width)).toFloat()
    }

    fun drop(t: Long): StackDrop {
        if (over) return StackDrop(null, false, false, 0, false)
        val top = layers.last()
        var left = sliderLeft(t)
        var w = min(left + top.width, top.left + top.width) - max(left, top.left)
        val perfect = abs(left - top.left) <= PERFECT
        val onBeat = grid.distanceToBeat(t) <= ON_BEAT_MS
        if (perfect) {
            left = top.left
            w = top.width
        } else {
            left = max(left, top.left)
        }
        if (w <= 0.004f) {
            over = true
            perfectRun = 0
            return StackDrop(null, false, onBeat, 0, false)
        }
        var grew = false
        if (perfect) {
            perfectRun++
            bestPerfectRun = max(bestPerfectRun, perfectRun)
            if (perfectRun % 3 == 0 && w < MAX_WIDTH) {
                val g = min(GROW, MAX_WIDTH - w)
                left = max(0f, left - g / 2)
                w = min(1f - left, w + g)
                grew = true
            }
        } else {
            perfectRun = 0
        }
        val layer = StackLayer(left, w)
        layers += layer
        if (onBeat) onBeatDrops++
        var points = 10 + (w * 100).toInt() + if (perfect) 50 else 0
        if (onBeat) points *= 2
        score += points
        return StackDrop(layer, perfect, onBeat, points, grew)
    }

    companion object {
        const val PERFECT = 0.012f
        const val ON_BEAT_MS = 90L
        const val GROW = 0.05f
        const val MAX_WIDTH = 0.6f
    }
}
