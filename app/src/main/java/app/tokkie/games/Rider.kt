package app.tokkie.games

enum class ObstacleKind { BLOCK, ORB }

/** Something on the Wave Rider track, timed to land under the player exactly on a beat. */
data class Obstacle(val timeMs: Long, val kind: ObstacleKind, val height: Float)

object RiderCourse {
    const val BLOCK_GAP_MS = 650L
    const val ORB_GAP_MS = 240L

    /** Strong beats become blocks to jump; the rest of the rhythm becomes orbs to catch mid-air. */
    fun build(onsets: List<Onset>): List<Obstacle> {
        val usable = onsets.filter { it.timeMs >= Charts.LEAD_IN_MS + 600 }
        if (usable.isEmpty()) return emptyList()
        val cutoff = usable.map { it.strength }.sorted().let { it[(it.size * 0.55f).toInt().coerceIn(0, it.size - 1)] }
        val blocks = Charts.spaced(usable.filter { it.strength >= cutoff }, BLOCK_GAP_MS)
        val blockTimes = java.util.TreeSet(blocks.map { it.timeMs })
        val orbCandidates =
            usable.filter { o ->
                val before = blockTimes.floor(o.timeMs)
                val after = blockTimes.ceiling(o.timeMs)
                (before == null || o.timeMs - before >= ORB_GAP_MS) && (after == null || after - o.timeMs >= ORB_GAP_MS)
            }
        val orbs = Charts.spaced(orbCandidates, ORB_GAP_MS * 2)
        return (blocks.map { Obstacle(it.timeMs, ObstacleKind.BLOCK, 0.32f + 0.38f * it.strength) } +
                orbs.map { Obstacle(it.timeMs, ObstacleKind.ORB, 0.82f) })
            .sortedBy { it.timeMs }
    }
}

sealed interface RiderEvent {
    data class Cleared(val index: Int) : RiderEvent
    data class Crashed(val index: Int) : RiderEvent
    data class Caught(val index: Int) : RiderEvent
}

/** Wave Rider rules: one jump at a time, a parabola in time, collisions judged on the beat. */
class RiderSession(val course: List<Obstacle>, val jumpMs: Long = 520, startLives: Int = 3) {
    private var jumpStart: Long? = null
    private var slamAt: Long? = null
    private var slamFrom = 0f
    private var next = 0
    private val resolved = BooleanArray(course.size)
    var lives = startLives; private set
    var score = 0; private set
    var streak = 0; private set
    var bestStreak = 0; private set
    var cleared = 0; private set
    var blocksSeen = 0; private set
    var orbs = 0; private set
    var orbsSeen = 0; private set
    var lastCrashAt = Long.MIN_VALUE / 2; private set

    val alive get() = lives > 0
    val resolvedCount get() = next

    fun isResolved(i: Int) = resolved[i]

    /** Starts a jump if the player is on the ground. */
    fun jump(t: Long): Boolean {
        if (heightAt(t) > 0f) return false
        jumpStart = t
        slamAt = null
        return true
    }

    /** Drops straight down from mid-air (a swipe down), landing in [SLAM_MS] so the next jump can come sooner. */
    fun slam(t: Long): Boolean {
        val h = heightAt(t)
        if (h <= 0f || slamAt != null) return false
        slamFrom = h
        slamAt = t
        return true
    }

    /** Height above ground at time [t], 0..1 of the jump's peak. */
    fun heightAt(t: Long): Float {
        val s = jumpStart ?: return 0f
        val tau = (t - s).toFloat() / jumpMs
        if (tau <= 0f || tau >= 1f) return 0f
        val arc = 4f * tau * (1f - tau)
        val slam = slamAt ?: return arc
        if (t < slam) return arc
        val p = (t - slam).toFloat() / SLAM_MS
        return if (p >= 1f) 0f else minOf(arc, slamFrom * (1f - p * p))
    }

    /** How far through the current jump the player is, 0..1 (0 on the ground). */
    fun jumpProgress(t: Long): Float {
        if (heightAt(t) <= 0f) return 0f
        val s = jumpStart ?: return 0f
        val tau = (t - s).toFloat() / jumpMs
        return if (tau <= 0f || tau >= 1f) 0f else tau
    }

    /** Resolves every obstacle whose beat has passed. */
    fun update(t: Long): List<RiderEvent> {
        if (!alive) return emptyList()
        val events = ArrayList<RiderEvent>(2)
        while (next < course.size && course[next].timeMs <= t) {
            val i = next++
            val o = course[i]
            val h = heightAt(o.timeMs)
            resolved[i] = true
            when (o.kind) {
                ObstacleKind.BLOCK -> {
                    blocksSeen++
                    if (h >= o.height) {
                        cleared++
                        streak++
                        bestStreak = maxOf(bestStreak, streak)
                        score += 100 * (1 + streak / 10)
                        events += RiderEvent.Cleared(i)
                    } else {
                        lives--
                        streak = 0
                        lastCrashAt = o.timeMs
                        events += RiderEvent.Crashed(i)
                        if (!alive) return events
                    }
                }
                ObstacleKind.ORB -> {
                    orbsSeen++
                    if (h >= o.height - 0.25f) {
                        orbs++
                        score += 50
                        events += RiderEvent.Caught(i)
                    }
                }
            }
        }
        return events
    }

    val accuracy: Float get() = if (blocksSeen == 0) 0f else cleared.toFloat() / blocksSeen

    companion object {
        const val SLAM_MS = 110L
    }
}
