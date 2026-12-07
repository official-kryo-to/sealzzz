package app.tokkie.games

import kotlin.random.Random

sealed interface FlipResult {
    data object Ignored : FlipResult
    data class First(val index: Int) : FlipResult
    data class Match(val a: Int, val b: Int) : FlipResult
    data class Miss(val a: Int, val b: Int) : FlipResult
}

/** Cover Match: pairs of the same track's cover, classic two-at-a-time flipping. */
class MatchBoard(val cards: List<Long>) {
    private val up = BooleanArray(cards.size)
    private val matched = BooleanArray(cards.size)
    private var open: Int? = null
    private var pendingMiss: Pair<Int, Int>? = null
    var moves = 0; private set
    var pairsFound = 0; private set
    var streak = 0; private set
    var bestStreak = 0; private set

    val pairs get() = cards.size / 2
    val finished get() = pairsFound == pairs

    fun isUp(i: Int) = up[i] || matched[i]

    fun isMatched(i: Int) = matched[i]

    /** True while two mismatched cards are showing and must be hidden before the next flip. */
    val waiting get() = pendingMiss != null

    fun flip(i: Int): FlipResult {
        if (pendingMiss != null || matched[i] || up[i]) return FlipResult.Ignored
        up[i] = true
        val first = open
        if (first == null) {
            open = i
            return FlipResult.First(i)
        }
        open = null
        moves++
        return if (cards[first] == cards[i]) {
            matched[first] = true
            matched[i] = true
            pairsFound++
            streak++
            bestStreak = maxOf(bestStreak, streak)
            FlipResult.Match(first, i)
        } else {
            streak = 0
            pendingMiss = first to i
            FlipResult.Miss(first, i)
        }
    }

    fun hideMiss() {
        pendingMiss?.let { (a, b) ->
            up[a] = false
            up[b] = false
        }
        pendingMiss = null
    }

    companion object {
        fun deal(trackIds: List<Long>, pairs: Int, random: Random): MatchBoard {
            val chosen = trackIds.distinct().shuffled(random).take(pairs)
            return MatchBoard((chosen + chosen).shuffled(random))
        }

        /** 200 per pair, a time bonus, and a penalty for flips beyond the minimum. */
        fun score(pairs: Int, moves: Int, seconds: Int): Int =
            (pairs * 200 + maxOf(0, 120 - seconds) * 10 - maxOf(0, moves - pairs) * 15).coerceAtLeast(0)
    }
}
