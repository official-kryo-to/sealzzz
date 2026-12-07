package app.tokkie.games

import app.tokkie.data.db.Track
import kotlin.random.Random

data class QuizRound(val answer: Track, val options: List<Track>, val startMs: Long)

/** Guess the Tok: round building and scoring. Pure, so it's unit-tested. */
object Quiz {
    const val ROUNDS = 10
    const val SNIPPET_MS = 8_000L
    const val MIN_TRACKS = 4

    fun rounds(library: List<Track>, random: Random, count: Int = ROUNDS): List<QuizRound> {
        val pool = library.distinctBy { it.id }
        if (pool.size < MIN_TRACKS) return emptyList()
        val answers = pool.shuffled(random).take(minOf(count, pool.size))
        return answers.map { answer ->
            val others = pool.filter { it.id != answer.id && it.title != answer.title }.shuffled(random).take(3)
            val dur = answer.durationMs
            val start = if (dur > 20_000) (dur * (0.15 + random.nextDouble() * 0.4)).toLong() else 0L
            QuizRound(answer, (others + answer).shuffled(random), start)
        }
    }

    /** 200 for a right answer plus up to 800 for speed, plus 100 per answer already in the streak. */
    fun points(correct: Boolean, elapsedMs: Long, streakBefore: Int): Int {
        if (!correct) return 0
        val speed = (1f - elapsedMs.coerceIn(0, SNIPPET_MS).toFloat() / SNIPPET_MS)
        return 200 + (800 * speed).toInt() + 100 * minOf(streakBefore, 5)
    }
}
