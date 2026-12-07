package app.tokkie

import app.tokkie.data.db.GameScore
import app.tokkie.data.db.ListenEvent
import app.tokkie.data.db.Track
import app.tokkie.games.BeatAnalysis
import app.tokkie.games.Charts
import app.tokkie.games.Difficulty
import app.tokkie.games.Judgement
import app.tokkie.games.Note
import app.tokkie.games.ObstacleKind
import app.tokkie.games.Obstacle
import app.tokkie.games.Onset
import app.tokkie.games.Quiz
import app.tokkie.games.RhythmSession
import app.tokkie.games.RiderCourse
import app.tokkie.games.RiderEvent
import app.tokkie.games.RiderSession
import app.tokkie.stats.Game
import app.tokkie.stats.ListenTracker
import app.tokkie.stats.ListenerClock
import app.tokkie.stats.Wrapped
import app.tokkie.stats.WrappedPeriod
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamesAndStatsTest {
    private fun track(id: Long, title: String = "T$id", artist: String = "A$id", dur: Long = 60_000, added: Long = 0) =
        Track(id = id, title = title, artist = artist, uploader = artist, sourceUrl = "u$id", filePath = "f$id", durationMs = dur, addedAt = added)

    // --- ListenTracker ---------------------------------------------------------------------

    @Test
    fun listenTrackerCountsPlaysOncePerItem() {
        var now = 0L
        val events = mutableListOf<ListenEvent>()
        val t = ListenTracker({ now }) { events += it }
        t.onItem(1, 40_000)
        t.onPlaying(true)
        now = 10_000
        t.onPlaying(false) // 10 s, not yet half of 40 s
        now = 50_000
        t.onPlaying(true)
        now = 62_000
        t.onItem(2, 0) // 12 s more on track 1: crosses 20 s
        now = 64_000
        t.onPlaying(false) // 2 s of track 2
        now = 64_500
        t.onPlaying(true)
        now = 65_000
        t.onPlaying(false) // 0.5 s: dropped
        assertEquals(listOf(10_000L, 12_000L, 2_000L), events.map { it.listenedMs })
        assertEquals(listOf(false, true, false), events.map { it.countsAsPlay })
        assertEquals(listOf(1L, 1L, 2L), events.map { it.trackId })
        assertEquals(50_000L, events[1].startedAt)
    }

    @Test
    fun listenTrackerSplitsLongStretchesOnTick() {
        var now = 0L
        val events = mutableListOf<ListenEvent>()
        val t = ListenTracker({ now }) { events += it }
        t.onItem(7, 300_000)
        t.onPlaying(true)
        now = 30_000
        t.tick()
        assertTrue(events.isEmpty())
        now = 61_000
        t.tick()
        now = 90_000
        t.onPlaying(false)
        assertEquals(listOf(61_000L, 29_000L), events.map { it.listenedMs })
        assertEquals(listOf(true, false), events.map { it.countsAsPlay })
        assertEquals(3_000L, ListenTracker.playThreshold(4_000))
        assertEquals(30_000L, ListenTracker.playThreshold(0))
    }

    // --- Wrapped ---------------------------------------------------------------------------

    @Test
    fun wrappedRanksTracksArtistsAndHabits() {
        val zone = ZoneOffset.UTC
        val day = 86_400_000L
        val base = LocalDate.of(2026, 12, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val now = base + 6 * day + 12 * 3_600_000L
        val tracks = listOf(track(1, artist = "Nova"), track(2, artist = "Nova"), track(3, artist = "Kai", added = base + day))
        fun play(id: Long, dayN: Int, hour: Int, ms: Long = 60_000) =
            ListenEvent(trackId = id, startedAt = base + dayN * day + hour * 3_600_000L, listenedMs = ms, countsAsPlay = true)
        val listens = listOf(
            play(1, 0, 23), play(1, 1, 23), play(1, 2, 23), play(2, 2, 22), play(3, 4, 23),
            play(99, 4, 23, ms = 30_000), // deleted track: counts minutes, not rankings
            ListenEvent(trackId = 1, startedAt = base - 40 * day, listenedMs = 600_000, countsAsPlay = true), // last month
        )
        val scores = listOf(
            GameScore(game = Game.BEAT_DROP.id, trackId = 1, score = 9000, accuracy = 0.9f, maxCombo = 40, playedAt = base + day),
            GameScore(game = Game.BEAT_DROP.id, trackId = 2, score = 12000, accuracy = 0.8f, maxCombo = 50, playedAt = base + day),
            GameScore(game = Game.GUESS.id, trackId = null, score = 5000, accuracy = 0.7f, maxCombo = 3, playedAt = base + day),
        )
        val w = Wrapped.compute(WrappedPeriod.MONTH, listens, tracks, scores, now, zone)
        assertEquals(5, w.minutes)
        assertEquals(6, w.plays)
        assertEquals(listOf(1L, 2L, 3L), w.topTracks.map { it.track.id })
        assertEquals(3, w.topTracks.first().plays)
        assertEquals(listOf("Nova", "Kai"), w.topArtists.map { it.name })
        assertEquals(23, w.peakHour)
        assertEquals(ListenerClock.NIGHT_OWL, w.clock)
        assertEquals(4, w.activeDays)
        assertEquals(3, w.longestStreak)
        assertEquals(LocalDate.of(2026, 12, 3), w.busiestDay)
        assertEquals(1, w.tracksAdded)
        assertEquals(12000, w.games.best[Game.BEAT_DROP])
        assertEquals(Game.BEAT_DROP, w.games.favourite)
        assertEquals(0.9f, w.games.bestAccuracy!!, 1e-6f)

        val all = Wrapped.compute(WrappedPeriod.ALL, listens, tracks, scores, now, zone)
        assertEquals(15, all.minutes)
        val empty = Wrapped.compute(WrappedPeriod.MONTH, emptyList(), tracks, emptyList(), now, zone)
        assertTrue(empty.isEmpty)
        assertNull(empty.peakHour)
    }

    @Test
    fun streaksAndClocks() {
        val d = LocalDate.of(2026, 1, 1)
        assertEquals(0, Wrapped.longestStreak(emptySet()))
        assertEquals(3, Wrapped.longestStreak(setOf(d, d.plusDays(1), d.plusDays(2), d.plusDays(5), d.plusDays(6))))
        assertEquals(ListenerClock.EARLY_BIRD, Wrapped.clockFor(6))
        assertEquals(ListenerClock.GOLDEN_HOUR, Wrapped.clockFor(19))
        assertEquals("12 AM", Wrapped.formatHour(0))
        assertEquals("3 PM", Wrapped.formatHour(15))
    }

    // --- Beat detection --------------------------------------------------------------------

    @Test
    fun detectsClicksInASyntheticBeat() {
        val rate = 11_025
        val pcm = FloatArray(rate * 10)
        val rnd = java.util.Random(1)
        for (i in pcm.indices) pcm[i] = (rnd.nextGaussian() * 0.01).toFloat() // noise floor
        val beats = (1..19).map { it * 500L }
        for ((k, b) in beats.withIndex()) {
            val start = (b * rate / 1000).toInt()
            val freq = if (k % 2 == 0) 80.0 else 1500.0 // alternate kick-like and snare-like hits
            for (i in 0 until rate / 25) {
                val env = 1.0 - i.toDouble() / (rate / 25)
                pcm[start + i] += (0.8 * env * sin(2 * Math.PI * freq * i / rate)).toFloat()
            }
        }
        val onsets = BeatAnalysis.detect(pcm, rate)
        val matched = beats.count { b -> onsets.any { abs(it.timeMs - b) <= 30 } }
        assertTrue("found ${onsets.map { it.timeMs }}", matched >= 18)
        assertTrue("too many: ${onsets.size}", onsets.size <= beats.size + 2)
        val kick = onsets.minBy { abs(it.timeMs - 1000) } // k = 1 → 1500 Hz; 500 ms is k = 0 → kick
        val bassHit = onsets.minBy { abs(it.timeMs - 500) }
        assertTrue(bassHit.bass)
        assertFalse(kick.bass)
        assertTrue(BeatAnalysis.detect(FloatArray(rate), rate).isEmpty())
    }

    @Test
    fun chartsRespectSpacingAndLeadIn() {
        val onsets = (0 until 200).map { Onset(it * 100L, if (it % 4 == 0) 1f else 0.4f, it % 8 == 0) }
        for (d in Difficulty.entries) {
            val notes = Charts.beatDrop(onsets, d, seed = 42)
            val times = notes.map { it.timeMs }.distinct()
            assertTrue(times.first() >= Charts.LEAD_IN_MS)
            assertTrue(times.zipWithNext().all { (a, b) -> b - a >= d.minGapMs })
            assertTrue(notes.all { it.lane in 0 until Charts.LANES })
            assertEquals(notes, Charts.beatDrop(onsets, d, seed = 42)) // deterministic
        }
        assertTrue(Charts.beatDrop(onsets, Difficulty.FRENZY, 1).size > Charts.beatDrop(onsets, Difficulty.CHILL, 1).size)
    }

    // --- Beat Drop scoring -----------------------------------------------------------------

    @Test
    fun rhythmJudgesHitsMissesAndCombo() {
        val s = RhythmSession(listOf(Note(1000, 0), Note(1500, 1), Note(2000, 2), Note(2500, 3)))
        assertEquals(Judgement.PERFECT, s.press(0, 1010)?.second)
        assertNull(s.press(0, 1100)) // already judged, nothing else in lane 0
        assertEquals(Judgement.GREAT, s.press(1, 1430)?.second)
        assertEquals(0, s.update(2100))
        assertEquals(1, s.update(2141)) // note at 2000 is now missed
        assertEquals(0, s.combo)
        assertEquals(Judgement.GOOD, s.press(3, 2620)?.second)
        assertTrue(s.finished)
        assertEquals(2, s.maxCombo)
        assertEquals(300 + 200 + 100, s.score)
        assertEquals((1f + 0.7f + 0.4f) / 4, s.accuracy, 1e-6f)
        assertEquals("C", s.grade)
    }

    @Test
    fun comboMultiplierGrows() {
        val notes = (0 until 45).map { Note(1000L + it * 300, 0) }
        val s = RhythmSession(notes)
        notes.forEach { s.press(0, it.timeMs) }
        assertEquals(3, s.multiplier) // 45 combo → 1 + 45/20
        assertEquals("S", s.grade)
        assertTrue(s.score > 45 * 300)
    }

    // --- Wave Rider ------------------------------------------------------------------------

    @Test
    fun riderJumpsClearBlocksAndCatchOrbs() {
        val course = listOf(
            Obstacle(2000, ObstacleKind.BLOCK, 0.6f),
            Obstacle(3000, ObstacleKind.BLOCK, 0.6f),
            Obstacle(3600, ObstacleKind.ORB, 0.82f),
        )
        val s = RiderSession(course, jumpMs = 500, startLives = 2)
        assertTrue(s.jump(1750)) // peak at 2000
        assertFalse(s.jump(1800)) // still in the air
        assertEquals(1f, s.heightAt(1750 + 250), 1e-6f)
        assertEquals(0f, s.heightAt(5000), 1e-6f)
        assertEquals(listOf<RiderEvent>(RiderEvent.Cleared(0)), s.update(2100))
        assertEquals(listOf<RiderEvent>(RiderEvent.Crashed(1)), s.update(3100)) // no jump
        assertEquals(1, s.lives)
        assertTrue(s.jump(3360))
        assertEquals(listOf<RiderEvent>(RiderEvent.Caught(2)), s.update(3700))
        assertEquals(100 + 50, s.score)
        assertEquals(0.5f, s.accuracy, 1e-6f)
    }

    @Test
    fun riderCourseSpacesBlocks() {
        val onsets = (0 until 120).map { Onset(it * 120L, ((it * 37) % 100) / 100f, false) }
        val course = RiderCourse.build(onsets)
        val blocks = course.filter { it.kind == ObstacleKind.BLOCK }.map { it.timeMs }
        assertTrue(blocks.isNotEmpty())
        assertTrue(blocks.zipWithNext().all { (a, b) -> b - a >= RiderCourse.BLOCK_GAP_MS })
        assertTrue(course.all { it.timeMs >= Charts.LEAD_IN_MS })
        assertTrue(course.zipWithNext().all { (a, b) -> a.timeMs <= b.timeMs })
    }

    // --- Guess the Tok ---------------------------------------------------------------------

    @Test
    fun quizRoundsHaveFourDistinctOptions() {
        val lib = (1L..12L).map { track(it, dur = if (it % 2 == 0L) 10_000 else 90_000) }
        val rounds = Quiz.rounds(lib, Random(3))
        assertEquals(Quiz.ROUNDS, rounds.size)
        assertEquals(rounds.size, rounds.map { it.answer.id }.distinct().size)
        for (r in rounds) {
            assertEquals(4, r.options.size)
            assertEquals(4, r.options.map { it.id }.distinct().size)
            assertTrue(r.answer in r.options)
            if (r.answer.durationMs < 20_000) assertEquals(0L, r.startMs) else assertTrue(r.startMs in 13_500L..49_500L)
        }
        assertTrue(Quiz.rounds(lib.take(3), Random(1)).isEmpty())
        assertEquals(1000, Quiz.points(true, 0, 0))
        assertEquals(200 + 400 + 300, Quiz.points(true, 4_000, 3))
        assertEquals(0, Quiz.points(false, 100, 9))
    }
}
