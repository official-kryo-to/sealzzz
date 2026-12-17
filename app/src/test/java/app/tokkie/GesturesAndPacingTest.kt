package app.tokkie

import app.tokkie.games.Calibration
import app.tokkie.games.FramePacer
import app.tokkie.ui.components.SelectionLogic
import app.tokkie.ui.components.addedMessage
import app.tokkie.ui.components.swipeTriggered
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturesAndPacingTest {
    @Test
    fun selectionTogglesAndSelectsAll() {
        assertEquals(setOf(1L), SelectionLogic.toggle(emptySet(), 1))
        assertEquals(emptySet<Long>(), SelectionLogic.toggle(setOf(1L), 1))
        assertEquals(setOf(1L, 2L, 3L), SelectionLogic.toggleAll(setOf(1L), listOf(1, 2, 3)))
        assertEquals(setOf(9L), SelectionLogic.toggleAll(setOf(1L, 2L, 3L, 9L), listOf(1, 2, 3))) // keeps hidden picks
        assertEquals("2 selected", SelectionLogic.label(2))
        assertEquals("Select songs", SelectionLogic.label(0))
    }

    @Test
    fun swipeNeedsTheThreshold() {
        assertFalse(swipeTriggered(80f, 88f))
        assertTrue(swipeTriggered(88f, 88f))
        assertTrue(swipeTriggered(-120f, 88f))
    }

    @Test
    fun addedMessageExplainsSkips() {
        assertEquals("Added 3 songs to Mix", addedMessage(3, 3, "Mix"))
        assertEquals("Added 2 songs to Mix (1 already there)", addedMessage(2, 3, "Mix"))
        assertEquals("Already in Mix", addedMessage(0, 1, "Mix"))
        assertEquals("All already in Mix", addedMessage(0, 4, "Mix"))
        assertEquals("Added 1 song to Mix", addedMessage(1, 1, "Mix"))
    }

    @Test
    fun steady60TakesEveryOtherVsyncAt120Hz() {
        val p = FramePacer(capFps = 60)
        val vsync = 8_333_333L
        var drawn = 0
        for (i in 0 until 240) {
            val t = i * vsync
            if (p.shouldDraw(t)) {
                p.drew(t)
                drawn++
            }
        }
        assertEquals(120, drawn)
        assertEquals(60, p.fps)
        assertEquals(16, p.worstMs)
    }

    @Test
    fun uncappedDrawsEveryVsyncAndReportsHitches() {
        val p = FramePacer(capFps = 0)
        var t = 0L
        repeat(70) { i ->
            t += if (i == 30) 50_000_000L else 16_666_667L
            assertTrue(p.shouldDraw(t))
            p.drew(t)
        }
        assertTrue(p.fps in 55..60)
        assertEquals(50, p.worstMs)
    }

    @Test
    fun calibrationTakesTheMedianOfSteadyTaps() {
        val click = { k: Int -> Calibration.FIRST_CLICK_MS + k * Calibration.PERIOD_MS }
        assertNull(Calibration.errorOf(click(1) + 10)) // warm-up
        assertEquals(30L, Calibration.errorOf(click(6) + 30))
        assertEquals(-40L, Calibration.errorOf(click(7) - 40))
        val errors = (0 until 14).map { 180L + listOf(-12, 4, 9, -3, 0, 15, -8)[it % 7] }
        val r = Calibration.result(errors)
        assertTrue(r is Calibration.Outcome.Offset)
        assertEquals(180, (r as Calibration.Outcome.Offset).ms)
        assertEquals(Calibration.Outcome.TooFewTaps, Calibration.result(errors.take(5)))
        val wild = (0 until 14).map { if (it % 2 == 0) -250L else 250L }
        assertEquals(Calibration.Outcome.TooUneven, Calibration.result(wild))
    }

    @Test
    fun clickTrackIsAValidWav() {
        val f = File.createTempFile("clicks", ".wav")
        try {
            Calibration.writeClickTrack(f)
            val bytes = f.readBytes()
            assertEquals("RIFF", String(bytes, 0, 4))
            assertEquals("WAVE", String(bytes, 8, 4))
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(44_100, b.getInt(24))
            val dataLen = b.getInt(40)
            assertEquals(bytes.size - 44, dataLen)
            // The first click is at FIRST_CLICK_MS: silence before it, sound right after.
            val first = (Calibration.FIRST_CLICK_MS * 44_100 / 1000).toInt()
            assertEquals(0.toShort(), b.getShort(44 + (first - 100) * 2))
            assertTrue((0 until 200).any { kotlin.math.abs(b.getShort(44 + (first + it) * 2).toInt()) > 5_000 })
        } finally {
            f.delete()
        }
    }
}
