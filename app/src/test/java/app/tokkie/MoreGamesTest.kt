package app.tokkie

import app.tokkie.data.db.Track
import app.tokkie.games.BeatGrid
import app.tokkie.games.Cell
import app.tokkie.games.Dir
import app.tokkie.games.DodgeCourse
import app.tokkie.games.DodgeEvent
import app.tokkie.games.DodgeGame
import app.tokkie.games.FlipResult
import app.tokkie.games.MatchBoard
import app.tokkie.games.Note
import app.tokkie.games.Onset
import app.tokkie.games.RhythmSession
import app.tokkie.games.Scramble
import app.tokkie.games.SnakeGame
import app.tokkie.games.SongClock
import app.tokkie.games.StackGame
import app.tokkie.games.Tempo
import app.tokkie.games.Wave
import kotlin.math.PI
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoreGamesTest {
    // --- Smooth clock ----------------------------------------------------------------------

    @Test
    fun songClockIsSmoothDespiteSteppyPosition() {
        var nanos = 0L
        val frame = 16_666_667L
        var playing = false
        // The player only updates its position every 40 ms.
        val clock = SongClock({ (nanos / 1_000_000L) / 40 * 40 }, { playing })
        clock.onFrame(nanos)
        playing = true
        var last = clock.onFrame(nanos)
        val deltas = mutableListOf<Long>()
        repeat(240) {
            nanos += frame
            val t = clock.onFrame(nanos)
            deltas += t - last
            last = t
        }
        // Every frame advances 15-19 ms: no 0 ms then 40 ms stutter.
        assertTrue("deltas $deltas", deltas.drop(10).all { it in 15..19 })
        assertTrue(abs(last - nanos / 1_000_000L) < 40)
        // A touch 5 ms after the last frame maps 5 ms later.
        assertEquals(last + 5, clock.at(nanos / 1_000_000L + 5), 1.0.toLong().toDouble())
    }

    @Test
    fun songClockResyncsAndAppliesOffset() {
        var pos = 1_000L
        val clock = SongClock({ pos }, { true })
        clock.offsetMs = 100
        assertEquals(900L, clock.onFrame(0))
        pos = 30_000 // seek
        assertEquals(29_900L, clock.onFrame(16_000_000))
    }

    private fun assertEquals(expected: Long, actual: Long, tolerance: Double) =
        assertTrue("expected $expected±$tolerance but was $actual", abs(expected - actual) <= tolerance)

    // --- Tempo -----------------------------------------------------------------------------

    @Test
    fun tempoFindsPeriodAndPhase() {
        val rnd = java.util.Random(5)
        for ((period, phase) in listOf(500L to 120L, 400L to 0L, 652L to 300L)) {
            val onsets = buildList {
                var k = 0
                while (phase + k * period < 30_000) {
                    val t = phase + k * period
                    add(Onset(t + rnd.nextInt(17) - 8, if (k % 4 == 0) 1f else 0.8f, k % 2 == 0))
                    if (k % 3 == 1) add(Onset(t + period / 2, 0.35f, false)) // off-beats
                    k++
                }
            }.sortedBy { it.timeMs }
            val grid = Tempo.estimate(onsets)
            assertNotNull(grid)
            grid!!
            assertTrue("period ${grid.periodMs} vs $period", abs(grid.periodMs - period) <= 4)
            val phaseErr = abs(((grid.phaseMs - phase) % period + period + period / 2) % period - period / 2)
            assertTrue("phase ${grid.phaseMs} vs $phase", phaseErr <= 15)
        }
        assertNull(Tempo.estimate(emptyList()))
    }

    @Test
    fun beatGridMath() {
        val g = BeatGrid(500, 100)
        assertEquals(120, g.bpm)
        assertEquals(600L, g.nearestBeat(720))
        assertEquals(1100L, g.nearestBeat(900))
        assertEquals(1L, g.indexAt(650))
        assertEquals(0.5, g.fraction(350), 1e-9)
        assertEquals(20L, g.distanceToBeat(1080))
    }

    // --- Beat Drop timing feedback -----------------------------------------------------------

    @Test
    fun rhythmSuggestsSyncOffset() {
        val notes = (0 until 20).map { Note(1000L + it * 400, it % 4) }
        val s = RhythmSession(notes)
        notes.forEach { s.press(it.lane, it.timeMs + 40) } // consistently 40 ms late
        assertEquals(40L, s.meanErrorMs)
        assertEquals(40L, s.suggestedOffsetChange)
        val fine = RhythmSession(notes)
        notes.forEach { fine.press(it.lane, it.timeMs + 5) }
        assertNull(fine.suggestedOffsetChange)
    }

    // --- Beat Stack ------------------------------------------------------------------------

    @Test
    fun stackSlidesOnTheBeatAndTrims() {
        val g = StackGame(BeatGrid(500, 0), startWidth = 0.6f)
        assertEquals(0f, g.sliderLeft(0), 1e-6f) // left edge on a beat
        assertEquals(0.4f, g.sliderLeft(1000), 1e-4f) // right edge two beats later
        assertEquals(0f, g.sliderLeft(2000), 1e-6f)
        // The base is centred at 0.2; the slider passes 0.2 halfway between beats 0 and 2.
        val perfect = g.drop(500)
        assertTrue(perfect.perfect)
        assertTrue(perfect.onBeat) // 500 ms is a beat
        val trimmed = g.drop(2250) // slider at 0.1: overhang 0.1 cut
        assertFalse(trimmed.perfect)
        assertEquals(0.5f, trimmed.layer!!.width, 1e-4f)
        assertEquals(0.2f, trimmed.layer!!.left, 1e-4f)
        val miss = StackGame(BeatGrid(500, 0), startWidth = 0.1f)
        miss.drop(0) // slider at the far left, base at 0.45: no overlap
        assertTrue(miss.over)
    }

    @Test
    fun stackGrowsAfterThreePerfects() {
        val g = StackGame(BeatGrid(1000, 0), startWidth = 0.4f)
        // Base left 0.3; slider left = tri * 0.6, so 0.3 is a quarter into the 4 s cycle: t = 1000.
        repeat(3) { g.drop(1000 + it * 4000L) }
        assertEquals(3, g.perfectRun)
        assertTrue(g.width > 0.4f)
        assertEquals(3, g.height)
    }

    // --- Pulse Dodge -----------------------------------------------------------------------

    @Test
    fun dodgeJudgesRingsWhenTheyReachThePlayer() {
        val speed = 1f / 1000
        val waves = listOf(Wave(0, 0f, 1f, speed), Wave(1000, PI.toFloat(), 1f, speed), Wave(2000, 0f, 1f, speed))
        val g = DodgeGame(waves, startLives = 2)
        assertTrue(g.update(400, 0.5f, 0.1f).isEmpty()) // ring at 0.4 hasn't reached 0.5
        val e1 = g.update(520, 0.5f, 0.1f)
        assertEquals(listOf<DodgeEvent>(DodgeEvent.Passed(0, close = false)), e1)
        val e2 = g.update(1520, 0.5f, 0.1f) // gap is on the other side
        assertEquals(listOf<DodgeEvent>(DodgeEvent.Hit(1)), e2)
        assertEquals(1, g.lives)
        val e3 = g.update(2600, 0.5f, 0.45f) // just inside the edge of the opening
        assertEquals(listOf<DodgeEvent>(DodgeEvent.Passed(2, close = true)), e3)
        assertEquals(2f / 3, g.accuracy, 1e-6f)
    }

    @Test
    fun dodgeCourseIsSpacedAndDeterministic() {
        val onsets = (0 until 150).map { Onset(it * 150L, ((it * 53) % 100) / 100f, false) }
        val a = DodgeCourse.build(onsets, 9)
        assertEquals(a, DodgeCourse.build(onsets, 9))
        assertTrue(a.zipWithNext().all { (x, y) -> y.spawnMs - x.spawnMs >= 420 })
        assertTrue(a.all { it.gapWidth in 0.7f..1.26f && it.gapCenter in 0f..(2 * PI.toFloat()) })
        assertEquals(-0.2f, DodgeCourse.angleDiff(0.1f, 0.3f), 1e-5f)
        assertEquals(0.2f, DodgeCourse.angleDiff(0.1f, (2 * PI).toFloat() - 0.1f), 1e-5f)
    }

    // --- Beat Snake ------------------------------------------------------------------------

    @Test
    fun snakeMovesEatsAndDies() {
        val s = SnakeGame(10, 10, Random(1))
        assertEquals(Cell(3, 5), s.head)
        assertFalse(s.turn(Dir.LEFT)) // no reversing
        s.putFood(Cell(4, 5))
        assertTrue(s.step().ate)
        assertEquals(4, s.body.size)
        assertTrue(s.food !in s.body)
        assertTrue(s.turn(Dir.UP))
        assertTrue(s.turn(Dir.LEFT))
        assertFalse(s.turn(Dir.DOWN)) // queue full
        s.putFood(Cell(3, 4))
        s.step() // up
        assertTrue(s.step().ate) // left, and grows: the tail stays put
        assertEquals(Cell(3, 4), s.head)
        s.turn(Dir.DOWN)
        val death = s.step() // into its own body
        assertTrue(death.died)
        assertFalse(s.alive)
    }

    @Test
    fun snakeDiesAtWalls() {
        val s = SnakeGame(6, 6, Random(2))
        s.putFood(Cell(0, 0))
        repeat(2) { assertFalse(s.step().died) }
        assertTrue(s.step().died)
    }

    // --- Cover Match -----------------------------------------------------------------------

    @Test
    fun matchBoardFlipsPairs() {
        val b = MatchBoard(listOf(1L, 2L, 1L, 2L))
        assertEquals(FlipResult.First(0), b.flip(0))
        assertEquals(FlipResult.Miss(0, 1), b.flip(1))
        assertEquals(FlipResult.Ignored, b.flip(2)) // must hide first
        b.hideMiss()
        assertFalse(b.isUp(0))
        b.flip(0)
        assertEquals(FlipResult.Match(0, 2), b.flip(2))
        b.flip(1)
        assertEquals(FlipResult.Match(1, 3), b.flip(3))
        assertTrue(b.finished)
        assertEquals(3, b.moves)
        assertEquals(2, b.bestStreak)
        val dealt = MatchBoard.deal((1L..20L).toList(), 8, Random(4))
        assertEquals(16, dealt.cards.size)
        assertTrue(dealt.cards.groupingBy { it }.eachCount().values.all { it == 2 })
        assertEquals(400 + 1100, MatchBoard.score(2, 2, 10))
        assertEquals(0, MatchBoard.score(1, 200, 500))
    }

    // --- Title Scramble --------------------------------------------------------------------

    @Test
    fun scramblePicksPlayableWords() {
        fun t(id: Long, title: String, artist: String = "dj") =
            Track(id = id, title = title, artist = artist, uploader = artist, sourceUrl = "", filePath = "")
        assertEquals("ESPRESSO", Scramble.wordFor(t(1, "Espresso (sped up) #fyp")))
        assertEquals("NOVA", Scramble.wordFor(t(2, "♫♫ 12", "Nova")))
        assertNull(Scramble.wordFor(t(3, "ok", "x")))
        assertEquals("ÉTOILE", Scramble.wordFor(t(4, "Étoile")))
        val rounds = Scramble.rounds(listOf(t(1, "Midnight city"), t(2, "Sunrise"), t(3, "ok", "x")), Random(1))
        assertEquals(2, rounds.size)
        for (r in rounds) {
            assertEquals(r.word.toList().sorted(), r.tiles.sorted())
            assertTrue(r.tiles != r.word.toList())
        }
        assertTrue(Scramble.points(1_000, 6) > Scramble.points(20_000, 6))
    }
}
