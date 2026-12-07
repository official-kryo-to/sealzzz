package app.tokkie

import app.tokkie.ytdlp.YtDlpManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateScheduleTest {
    private val hour = 60 * 60 * 1000L
    private val now = 1_800_000_000_000L

    @Test fun `first launch always updates`() = assertTrue(YtDlpManager.isLaunchUpdateDue(0L, now))

    @Test fun `checked 2 hours ago - skip`() = assertFalse(YtDlpManager.isLaunchUpdateDue(now - 2 * hour, now))

    @Test fun `checked exactly 12 hours ago - skip`() = assertFalse(YtDlpManager.isLaunchUpdateDue(now - 12 * hour, now))

    @Test fun `checked 13 hours ago - update`() = assertTrue(YtDlpManager.isLaunchUpdateDue(now - 13 * hour, now))

    @Test fun `clock moved backwards - update`() = assertTrue(YtDlpManager.isLaunchUpdateDue(now + hour, now))
}
