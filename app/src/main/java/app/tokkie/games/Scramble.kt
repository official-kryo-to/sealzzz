package app.tokkie.games

import app.tokkie.data.db.Track
import kotlin.random.Random

data class ScrambleRound(val track: Track, val word: String, val tiles: List<Char>)

/** Title Scramble: unscramble one word from a track's title (or artist) while the track plays. */
object Scramble {
    const val ROUNDS = 6
    const val ROUND_MS = 30_000L

    /** The longest letters-only word of 4..9 letters in the title, else the artist. */
    fun wordFor(track: Track): String? {
        fun pick(text: String) =
            text.split(Regex("[^\\p{L}]+"))
                .filter { it.length in 4..9 && it.codePoints().allMatch(Character::isLetter) && it.length == it.codePointCount(0, it.length) }
                .maxByOrNull { it.length }
                ?.uppercase()
        return pick(track.title) ?: pick(track.artist)
    }

    fun rounds(tracks: List<Track>, random: Random, count: Int = ROUNDS): List<ScrambleRound> =
        tracks.shuffled(random)
            .mapNotNull { t -> wordFor(t)?.let { t to it } }
            .distinctBy { it.second }
            .take(count)
            .map { (t, w) -> ScrambleRound(t, w, shuffle(w, random)) }

    /** Shuffles until the order differs from the word (unless every letter is the same). */
    fun shuffle(word: String, random: Random): List<Char> {
        val letters = word.toList()
        if (letters.distinct().size == 1) return letters
        var s: List<Char>
        do s = letters.shuffled(random) while (s == letters)
        return s
    }

    fun points(elapsedMs: Long, length: Int): Int =
        100 + length * 20 + (((ROUND_MS - elapsedMs).coerceAtLeast(0)) / 100).toInt()
}
