package app.tokkie

import app.tokkie.ytdlp.ExtractorErrors
import app.tokkie.ytdlp.withExtractorRetry
import com.yausername.youtubedl_android.YoutubeDLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ExtractorRetryTest {
    private val extractorError =
        "WARNING: something\nERROR: [TikTok] 7312345678: Unable to extract webpage video data; please report this issue"
    private val networkError =
        "ERROR: [TikTok] 7312345678: Unable to download webpage: <urlopen error [Errno 7] No address associated with hostname>"

    @Test
    fun `classifies extractor errors`() {
        assertTrue(ExtractorErrors.isExtractorError(extractorError))
        assertTrue(ExtractorErrors.isExtractorError("ERROR: [TikTok] simulated: Unable to extract webpage video data"))
        assertTrue(ExtractorErrors.isExtractorError("Traceback (most recent call last):\n KeyError: 'itemInfo'"))
        assertFalse(ExtractorErrors.isExtractorError(networkError))
        assertFalse(ExtractorErrors.isExtractorError("ERROR: Unsupported URL: https://example.com"))
        assertFalse(ExtractorErrors.isExtractorError(null))
    }

    @Test
    fun `short message keeps the last ERROR line`() {
        assertEquals(
            "[TikTok] 7312345678: Unable to extract webpage video data; please report this issue",
            ExtractorErrors.shortMessage(extractorError),
        )
    }

    @Test
    fun `extractor error triggers exactly one update and one retry`() = runTest {
        var attempts = 0
        var updates = 0
        var retried = 0
        val result =
            withExtractorRetry(
                attempt = { n ->
                    attempts++
                    if (n == 1) throw YoutubeDLException(extractorError) else "ok"
                },
                update = { updates++ },
                onRetry = { retried++ },
            )
        assertEquals("ok", result)
        assertEquals(2, attempts)
        assertEquals(1, updates)
        assertEquals(1, retried)
    }

    @Test
    fun `second failure is reported, no third attempt`() = runTest {
        var attempts = 0
        var updates = 0
        try {
            withExtractorRetry<String>(attempt = { attempts++; throw YoutubeDLException(extractorError) }, update = { updates++ })
            fail("expected failure")
        } catch (e: YoutubeDLException) {
            assertTrue(e.message!!.contains("Unable to extract"))
        }
        assertEquals(2, attempts)
        assertEquals(1, updates)
    }

    @Test
    fun `network errors are not retried and do not update`() = runTest {
        var attempts = 0
        var updates = 0
        try {
            withExtractorRetry<String>(attempt = { attempts++; throw YoutubeDLException(networkError) }, update = { updates++ })
            fail("expected failure")
        } catch (_: YoutubeDLException) {}
        assertEquals(1, attempts)
        assertEquals(0, updates)
    }

    @Test
    fun `a failing update still retries once`() = runTest {
        var attempts = 0
        val result =
            withExtractorRetry(
                attempt = { n -> attempts++; if (n == 1) throw YoutubeDLException(extractorError) else "ok" },
                update = { throw YoutubeDLException("failed to update youtube-dl") },
            )
        assertEquals("ok", result)
        assertEquals(2, attempts)
    }

    @Test
    fun `cancellation is never retried`() = runTest {
        var attempts = 0
        try {
            withExtractorRetry<String>(attempt = { attempts++; throw CancellationException("stop") }, update = { fail("no update") })
        } catch (_: CancellationException) {}
        assertEquals(1, attempts)
    }
}
