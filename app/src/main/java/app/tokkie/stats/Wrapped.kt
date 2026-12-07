package app.tokkie.stats

import app.tokkie.data.db.GameScore
import app.tokkie.data.db.ListenEvent
import app.tokkie.data.db.Track
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class WrappedPeriod(val label: String) { MONTH("This month"), YEAR("This year"), ALL("All time") }

enum class Game(val id: String, val title: String, val needsTrack: Boolean) {
    BEAT_DROP("beat_drop", "Beat Drop", true),
    WAVE_RIDER("wave_rider", "Wave Rider", true),
    BEAT_STACK("beat_stack", "Beat Stack", true),
    PULSE_DODGE("pulse_dodge", "Pulse Dodge", true),
    BEAT_SNAKE("beat_snake", "Beat Snake", true),
    GUESS("guess_the_tok", "Guess the Tok", false),
    COVER_MATCH("cover_match", "Cover Match", false),
    SCRAMBLE("title_scramble", "Title Scramble", false);

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id }
    }
}

data class TopTrack(val track: Track, val plays: Int, val listenedMs: Long)

data class TopArtist(val name: String, val plays: Int, val listenedMs: Long, val cover: String?)

/** When in the day someone listens most. */
enum class ListenerClock(val title: String, val blurb: String) {
    EARLY_BIRD("Early Bird", "Your music starts before the day does."),
    DAYTIME("Daytime Drifter", "Soundtracking the hours between coffee and dusk."),
    GOLDEN_HOUR("Golden Hour", "Evenings are when your library comes alive."),
    NIGHT_OWL("Night Owl", "The quiet hours belong to you and your headphones."),
}

/** How someone listens: loops or range. */
enum class ListenerStyle(val title: String, val blurb: String) {
    REPEATER("The Repeater", "When you find a sound, you live in it."),
    EXPLORER("The Explorer", "Always onto the next sound."),
    BALANCED("The Curator", "A little of everything, a lot of the best."),
}

data class GameRecap(val gamesPlayed: Int, val best: Map<Game, Int>, val bestAccuracy: Float?, val favourite: Game?)

data class WrappedStats(
    val period: WrappedPeriod,
    val totalMs: Long,
    val plays: Int,
    val distinctTracks: Int,
    val distinctArtists: Int,
    val topTracks: List<TopTrack>,
    val topArtists: List<TopArtist>,
    /** Milliseconds listened per local hour of day, 24 entries. */
    val hours: List<Long>,
    val peakHour: Int?,
    val clock: ListenerClock?,
    val style: ListenerStyle?,
    val activeDays: Int,
    val longestStreak: Int,
    val busiestDay: LocalDate?,
    val busiestDayMs: Long,
    val tracksAdded: Int,
    val games: GameRecap,
) {
    val minutes: Long get() = totalMs / 60_000
    val isEmpty: Boolean get() = totalMs < 60_000 && plays == 0
}

object Wrapped {
    fun periodStart(period: WrappedPeriod, now: Long, zone: ZoneId): Long {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start =
            when (period) {
                WrappedPeriod.MONTH -> today.withDayOfMonth(1)
                WrappedPeriod.YEAR -> today.withDayOfYear(1)
                WrappedPeriod.ALL -> return 0L
            }
        return start.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    fun compute(
        period: WrappedPeriod,
        listens: List<ListenEvent>,
        tracks: List<Track>,
        scores: List<GameScore>,
        now: Long,
        zone: ZoneId,
    ): WrappedStats {
        val from = periodStart(period, now, zone)
        val inPeriod = listens.filter { it.startedAt >= from }
        val byId = tracks.associateBy { it.id }

        val perTrack =
            inPeriod.groupBy { it.trackId }
                .mapNotNull { (id, events) ->
                    val track = byId[id] ?: return@mapNotNull null
                    TopTrack(track, events.count { it.countsAsPlay }, events.sumOf { it.listenedMs })
                }
                .filter { it.plays > 0 || it.listenedMs >= 30_000 }
                .sortedWith(compareByDescending<TopTrack> { it.plays }.thenByDescending { it.listenedMs })

        val perArtist =
            perTrack.groupBy { it.track.artist.ifBlank { it.track.uploader } }
                .filterKeys { it.isNotBlank() }
                .map { (name, list) ->
                    TopArtist(name, list.sumOf { it.plays }, list.sumOf { it.listenedMs }, list.first().track.coverPath)
                }
                .sortedWith(compareByDescending<TopArtist> { it.plays }.thenByDescending { it.listenedMs })

        val hours = LongArray(24)
        val perDay = HashMap<LocalDate, Long>()
        for (e in inPeriod) {
            val t = Instant.ofEpochMilli(e.startedAt).atZone(zone)
            hours[t.hour] += e.listenedMs
            perDay.merge(t.toLocalDate(), e.listenedMs, Long::plus)
        }
        val totalMs = inPeriod.sumOf { it.listenedMs }
        val plays = inPeriod.count { it.countsAsPlay }
        val peakHour = if (totalMs > 0) hours.indices.maxBy { hours[it] } else null
        val activeDays = perDay.filterValues { it >= 60_000 }.keys
        val busiest = perDay.maxByOrNull { it.value }

        val distinct = perTrack.size
        val style =
            when {
                plays < 5 || distinct == 0 -> null
                plays.toFloat() / distinct >= 4f -> ListenerStyle.REPEATER
                plays.toFloat() / distinct <= 1.6f -> ListenerStyle.EXPLORER
                else -> ListenerStyle.BALANCED
            }

        return WrappedStats(
            period = period,
            totalMs = totalMs,
            plays = plays,
            distinctTracks = distinct,
            distinctArtists = perArtist.size,
            topTracks = perTrack.take(5),
            topArtists = perArtist.take(5),
            hours = hours.toList(),
            peakHour = peakHour,
            clock = peakHour?.let(::clockFor),
            style = style,
            activeDays = activeDays.size,
            longestStreak = longestStreak(activeDays),
            busiestDay = busiest?.key,
            busiestDayMs = busiest?.value ?: 0L,
            tracksAdded = tracks.count { it.addedAt >= from },
            games = gameRecap(scores.filter { it.playedAt >= from }),
        )
    }

    fun clockFor(hour: Int): ListenerClock =
        when (hour) {
            in 5..10 -> ListenerClock.EARLY_BIRD
            in 11..16 -> ListenerClock.DAYTIME
            in 17..21 -> ListenerClock.GOLDEN_HOUR
            else -> ListenerClock.NIGHT_OWL
        }

    fun longestStreak(days: Set<LocalDate>): Int {
        var best = 0
        for (d in days) {
            if (d.minusDays(1) in days) continue // only count from the start of a run
            var len = 1
            while (d.plusDays(len.toLong()) in days) len++
            best = maxOf(best, len)
        }
        return best
    }

    private fun gameRecap(scores: List<GameScore>): GameRecap {
        val best = scores.groupBy { Game.of(it.game) }.filterKeys { it != null }.mapKeys { it.key!! }.mapValues { (_, s) -> s.maxOf { it.score } }
        val favourite = scores.groupingBy { Game.of(it.game) }.eachCount().filterKeys { it != null }.maxByOrNull { it.value }?.key
        val accuracy = scores.filter { Game.of(it.game) == Game.BEAT_DROP }.maxOfOrNull { it.accuracy }
        return GameRecap(scores.size, best, accuracy, favourite)
    }

    fun formatHour(hour: Int): String =
        when {
            hour == 0 -> "12 AM"
            hour < 12 -> "$hour AM"
            hour == 12 -> "12 PM"
            else -> "${hour - 12} PM"
        }
}
