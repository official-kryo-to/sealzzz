package app.tokkie

import app.tokkie.download.Links
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksTest {
    @Test
    fun `extracts the link from TikTok share text`() {
        val shared = "Check out @bob's video! #TikTok https://vm.tiktok.com/ZMh7AbCdE/ #fyp"
        assertEquals(listOf("https://vm.tiktok.com/ZMh7AbCdE/"), Links.extractUrls(shared))
    }

    @Test
    fun `extracts several links, drops duplicates and trailing punctuation`() {
        val text = "https://www.tiktok.com/@a/video/1, https://vt.tiktok.com/ZS2/.\nhttps://www.tiktok.com/@a/video/1"
        assertEquals(
            listOf("https://www.tiktok.com/@a/video/1", "https://vt.tiktok.com/ZS2/"),
            Links.extractUrls(text),
        )
    }

    @Test
    fun `recognises TikTok hosts only`() {
        assertTrue(Links.isTikTok("https://www.tiktok.com/@a/video/1"))
        assertTrue(Links.isTikTok("https://vm.tiktok.com/ZMh7/"))
        assertTrue(Links.isTikTok("https://m.tiktok.com/v/1.html"))
        assertTrue(Links.isTikTok("https://tiktok.com/@a"))
        assertFalse(Links.isTikTok("https://nottiktok.com/x"))
        assertFalse(Links.isTikTok("https://tiktok.com.evil.example/x"))
        assertFalse(Links.isTikTok("https://www.youtube.com/watch?v=1"))
    }

    @Test
    fun `clipboard text without links gives nothing`() {
        assertTrue(Links.extractTikTokUrls("just some text").isEmpty())
        assertTrue(Links.extractTikTokUrls(null).isEmpty())
    }
}
