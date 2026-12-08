package app.tokkie

import app.tokkie.games.Charts
import app.tokkie.games.Difficulty
import app.tokkie.games.Dir
import app.tokkie.games.Judgement
import app.tokkie.games.Note
import app.tokkie.games.NoteKind
import app.tokkie.games.Obstacle
import app.tokkie.games.ObstacleKind
import app.tokkie.games.Onset
import app.tokkie.games.RhythmSession
import app.tokkie.games.RiderSession
import app.tokkie.games.SnakeGame
import app.tokkie.importer.LocalImporter
import app.tokkie.playback.CrossfadeRules
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackImportAndControlsTest {
    // --- Local import ---

    @Test
    fun recognisesAudioByMimeOrExtension() {
        assertTrue(LocalImporter.isAudio("song.MP3", null))
        assertTrue(LocalImporter.isAudio("track.flac", "application/octet-stream"))
        assertTrue(LocalImporter.isAudio("no-extension", "audio/ogg"))
        assertFalse(LocalImporter.isAudio("cover.jpg", "image/jpeg"))
        assertFalse(LocalImporter.isAudio("notes.txt", null))
    }

    @Test
    fun titlesComeFromTagsThenFileName() {
        assertEquals("Song" to "Artist", LocalImporter.titleAndArtist("Song", "Artist", "whatever.mp3"))
        assertEquals("Song" to "Unknown artist", LocalImporter.titleAndArtist("Song", null, "x.mp3"))
        assertEquals("Midnight City" to "M83", LocalImporter.titleAndArtist(null, null, "M83 - Midnight City.mp3"))
        assertEquals("my recording" to "Unknown artist", LocalImporter.titleAndArtist(null, null, "my_recording.m4a"))
    }

    @Test
    fun sameFileGetsTheSameKey() {
        assertEquals(LocalImporter.sourceKey("a.mp3", 1234), LocalImporter.sourceKey("a.mp3", 1234))
        assertTrue(LocalImporter.sourceKey("a.mp3", 1234) != LocalImporter.sourceKey("a.mp3", 1235))
    }

    // --- Crossfade ---

    @Test
    fun crossfadeCurvesAreEqualPower() {
        for (i in 0..10) {
            val p = i / 10f
            val power = CrossfadeRules.fadeIn(p).let { it * it } + CrossfadeRules.fadeOut(p).let { it * it }
            assertEquals(1f, power, 0.001f)
        }
        assertEquals(0f, CrossfadeRules.fadeIn(0f), 0.001f)
        assertEquals(1f, CrossfadeRules.fadeIn(1f), 0.001f)
        assertEquals(1f, CrossfadeRules.fadeOut(-1f), 0.001f)
    }

    @Test
    fun crossfadeOnlyWhenItFits() {
        assertTrue(CrossfadeRules.eligible(180_000, 6_000, hasNext = true, repeatOne = false))
        assertFalse(CrossfadeRules.eligible(180_000, 6_000, hasNext = false, repeatOne = false))
        assertFalse(CrossfadeRules.eligible(180_000, 6_000, hasNext = true, repeatOne = true))
        assertFalse(CrossfadeRules.eligible(10_000, 6_000, hasNext = true, repeatOne = false)) // too short
        assertFalse(CrossfadeRules.eligible(180_000, 0, hasNext = true, repeatOne = false)) // off
        assertTrue(CrossfadeRules.shouldPrepare(172_000, 180_000, 6_000))
        assertFalse(CrossfadeRules.shouldPrepare(170_000, 180_000, 6_000))
        assertFalse(CrossfadeRules.shouldStart(170_000, 180_000, 6_000))
        assertTrue(CrossfadeRules.shouldStart(174_000, 180_000, 6_000))
    }

    // --- Beat Drop holds and swipes ---

    @Test
    fun holdNotesScoreWhenHeldToTheEnd() {
        val s = RhythmSession(listOf(Note(1_000, 0, NoteKind.HOLD, endMs = 2_000), Note(3_000, 0, NoteKind.HOLD, endMs = 4_000)))
        assertEquals(Judgement.PERFECT, s.press(0, 1_010)!!.second)
        assertEquals(0, s.heldNote(0))
        assertEquals(true, s.release(0, 1_900)) // within the grace window
        assertEquals(1, s.holdsDone)
        assertEquals(2, s.combo)

        assertNotNull(s.press(0, 3_000))
        assertEquals(false, s.release(0, 3_300)) // let go far too early
        assertEquals(1, s.holdsBroken)
        assertEquals(0, s.combo)
        assertNull(s.release(0, 3_400))
    }

    @Test
    fun holdsCompleteOnTheirOwnAtTheEnd() {
        val s = RhythmSession(listOf(Note(1_000, 2, NoteKind.HOLD, endMs = 1_800)))
        s.press(2, 1_000)
        assertFalse(s.finished)
        s.update(1_800)
        assertTrue(s.finished)
        assertEquals(1, s.holdsDone)
    }

    @Test
    fun flickNotesNeedASwipe() {
        val s = RhythmSession(listOf(Note(1_000, 1, NoteKind.FLICK), Note(2_000, 1)))
        assertTrue(s.flickNear(1, 1_020))
        assertNull(s.press(1, 1_020)) // a plain tap doesn't hit it
        assertEquals(Judgement.PERFECT, s.press(1, 1_020, flick = true)!!.second)
        assertFalse(s.flickNear(1, 2_000))
        assertNull(s.press(1, 2_000, flick = true)) // and a swipe doesn't hit a tap note
        assertNotNull(s.press(1, 2_000))
    }

    @Test
    fun chartsMixInHoldsAndFlicksSafely() {
        val rnd = Random(7)
        val onsets = (0 until 400).map { Onset(1_500L + it * 300L + rnd.nextLong(0, 60), rnd.nextFloat(), rnd.nextBoolean()) }
        for (d in Difficulty.entries) {
            val notes = Charts.beatDrop(onsets, d, seed = 42)
            val holds = notes.filter { it.kind == NoteKind.HOLD }
            assertTrue("$d has holds", holds.isNotEmpty())
            assertTrue("$d has flicks", notes.any { it.kind == NoteKind.FLICK })
            for (h in holds) {
                assertTrue(h.endMs - h.timeMs >= Charts.HOLD_MIN_MS)
                // No other note in the same lane while it's held.
                assertTrue(notes.none { it !== h && it.lane == h.lane && it.timeMs in h.timeMs..h.endMs })
            }
            assertTrue(notes.all { it.kind == NoteKind.HOLD || it.endMs == it.timeMs })
        }
    }

    // --- Wave Rider slam, Beat Snake relative turns ---

    @Test
    fun slamLandsFastAndAllowsAnEarlyJump() {
        val r = RiderSession(listOf(Obstacle(5_000, ObstacleKind.BLOCK, 0.5f)), jumpMs = 520)
        assertFalse(r.slam(0)) // on the ground
        assertTrue(r.jump(1_000))
        assertFalse(r.jump(1_100)) // no double jump
        assertTrue(r.slam(1_200))
        assertFalse(r.slam(1_210))
        assertTrue(r.heightAt(1_200 + RiderSession.SLAM_MS / 2) < r.heightAt(1_200))
        assertEquals(0f, r.heightAt(1_200 + RiderSession.SLAM_MS), 0f)
        assertTrue(r.jump(1_200 + RiderSession.SLAM_MS)) // well before the normal landing at 1520
    }

    @Test
    fun relativeTurnsFollowTheHeading() {
        assertEquals(Dir.DOWN, Dir.RIGHT.turned(clockwise = true))
        assertEquals(Dir.UP, Dir.RIGHT.turned(clockwise = false))
        for (d in Dir.entries) {
            assertEquals(d, d.turned(true).turned(false))
            assertTrue(abs(d.dx) + abs(d.turned(true).dx) == 1)
        }
        val g = SnakeGame(12, 18, Random(1))
        assertTrue(g.turn(g.heading.turned(true)))
        assertEquals(Dir.DOWN, g.heading)
        assertTrue(g.turn(g.heading.turned(true))) // queued: right then down then left
        assertEquals(Dir.LEFT, g.heading)
    }
}
