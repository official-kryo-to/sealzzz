package app.tokkie.stats

import app.tokkie.data.db.BestScore
import app.tokkie.data.db.GameScore
import app.tokkie.data.db.StatsDao
import app.tokkie.data.db.TrackDao
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class StatsRepository(private val stats: StatsDao, private val tracks: TrackDao) {
    suspend fun wrapped(period: WrappedPeriod, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): WrappedStats {
        val from = Wrapped.periodStart(period, now, zone)
        return Wrapped.compute(period, stats.listensSince(from), tracks.getAll(), stats.scoresSince(from), now, zone)
    }

    /** Changes whenever something is listened to; cheap trigger for refreshing summaries. */
    val listenCount: Flow<Int> = stats.observeListenCount()

    val bestPerGame: Flow<Map<Game, Int>> =
        stats.observeBestPerGame().map { list: List<BestScore> ->
            list.mapNotNull { b -> Game.of(b.game)?.let { it to b.score } }.toMap()
        }

    suspend fun clearAll() {
        stats.clearListens()
        stats.clearScores()
    }

    /** Saves a finished game and returns the previous best (for "New best!"). */
    suspend fun saveScore(score: GameScore): Int? {
        val previous = if (score.trackId != null) stats.bestFor(score.game, score.trackId) else stats.bestFor(score.game)
        stats.insertScore(score)
        return previous
    }
}
