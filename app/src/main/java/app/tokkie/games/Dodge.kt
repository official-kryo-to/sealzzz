package app.tokkie.games

import kotlin.math.PI
import kotlin.math.abs

/** A shock ring born at the centre on a beat, with one opening to slip through. */
data class Wave(val spawnMs: Long, val gapCenter: Float, val gapWidth: Float, val speed: Float) {
    fun radiusAt(t: Long): Float = (t - spawnMs) * speed
}

sealed interface DodgeEvent {
    data class Passed(val index: Int, val close: Boolean) : DodgeEvent
    data class Hit(val index: Int) : DodgeEvent
}

object DodgeCourse {
    const val TRAVEL_MS = 1500f // centre to the arena's edge (radius 1)

    /** Strong beats spawn rings; the opening walks around the circle and narrows as the song goes on. */
    fun build(onsets: List<Onset>, seed: Long): List<Wave> {
        val usable = onsets.filter { it.timeMs >= 1500 }
        if (usable.isEmpty()) return emptyList()
        val cutoff = usable.map { it.strength }.sorted().let { it[(it.size * 0.5f).toInt().coerceIn(0, it.size - 1)] }
        val picked = Charts.spaced(usable.filter { it.strength >= cutoff }, 420)
        val rng = java.util.Random(seed)
        val end = picked.last().timeMs.coerceAtLeast(1)
        var angle = rng.nextFloat() * 2 * PI.toFloat()
        return picked.map { o ->
            val step = (0.35f + rng.nextFloat() * 1.1f) * if (rng.nextBoolean()) 1 else -1
            angle = wrap(angle + step)
            val progress = o.timeMs.toFloat() / end
            Wave(o.timeMs, angle, 1.25f - 0.5f * progress, 1f / TRAVEL_MS)
        }
    }

    fun wrap(a: Float): Float {
        var x = a % (2 * PI.toFloat())
        if (x < 0) x += 2 * PI.toFloat()
        return x
    }

    /** Smallest signed angle from [b] to [a]. */
    fun angleDiff(a: Float, b: Float): Float {
        var d = (a - b) % (2 * PI.toFloat())
        if (d > PI) d -= 2 * PI.toFloat()
        if (d < -PI) d += 2 * PI.toFloat()
        return d
    }
}

/** Pulse Dodge rules: a ring is judged the moment it sweeps past the player's distance from the centre. */
class DodgeGame(val waves: List<Wave>, startLives: Int = 3) {
    private val resolved = BooleanArray(waves.size)
    private var first = 0
    var lives = startLives; private set
    var score = 0; private set
    var streak = 0; private set
    var bestStreak = 0; private set
    var passed = 0; private set
    var close = 0; private set
    var lastHitAt = Long.MIN_VALUE / 2; private set

    val alive get() = lives > 0
    val judged get() = resolved.count { it }

    fun isResolved(i: Int) = resolved[i]

    /** [radius] 0..1 from the centre, [angle] radians. */
    fun update(t: Long, radius: Float, angle: Float): List<DodgeEvent> {
        if (!alive) return emptyList()
        val events = ArrayList<DodgeEvent>(1)
        var i = first
        while (i < waves.size && waves[i].spawnMs <= t) {
            if (!resolved[i] && waves[i].radiusAt(t) >= radius) {
                resolved[i] = true
                val w = waves[i]
                val off = abs(DodgeCourse.angleDiff(angle, w.gapCenter))
                if (off <= w.gapWidth / 2) {
                    passed++
                    streak++
                    bestStreak = maxOf(bestStreak, streak)
                    val isClose = w.gapWidth / 2 - off < 0.12f
                    if (isClose) close++
                    score += 100 + (if (isClose) 50 else 0) + 10 * minOf(streak, 20)
                    events += DodgeEvent.Passed(i, isClose)
                } else if (t - lastHitAt > INVULNERABLE_MS) {
                    lives--
                    streak = 0
                    lastHitAt = t
                    events += DodgeEvent.Hit(i)
                    if (!alive) return events
                }
            }
            i++
        }
        while (first < waves.size && resolved[first]) first++
        return events
    }

    val accuracy: Float get() = if (judged == 0) 0f else passed.toFloat() / judged

    companion object {
        const val INVULNERABLE_MS = 700L
    }
}
