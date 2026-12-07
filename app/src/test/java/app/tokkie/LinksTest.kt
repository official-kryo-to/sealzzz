package app.tokkie

import app.tokkie.download.Links
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        val text = "https://www.tiktok.com/@a/video/1, https://youtu.be/dQw4w9WgXcQ.\nhttps://www.tiktok.com/@a/video/1"
        assertEquals(listOf("https://www.tiktok.com/@a/video/1", "https://youtu.be/dQw4w9WgXcQ"), Links.extractUrls(text))
    }

    @Test
    fun `names known sites and only real subdomains`() {
        assertEquals("TikTok", Links.sourceOf("https://vm.tiktok.com/ZMh7/")?.name)
        assertEquals("YouTube", Links.sourceOf("https://www.youtube.com/watch?v=1")?.name)
        assertEquals("YouTube", Links.sourceOf("https://youtu.be/abc")?.name)
        assertEquals("YouTube Music", Links.sourceOf("https://music.youtube.com/watch?v=1")?.name)
        assertEquals("SoundCloud", Links.sourceOf("https://soundcloud.com/a/b")?.name)
        assertEquals("X", Links.sourceOf("https://twitter.com/a/status/1")?.name)
        assertEquals("Bandcamp", Links.sourceOf("https://artist.bandcamp.com/track/x")?.name)
        assertNull(Links.sourceOf("https://nottiktok.com/x"))
        assertNull(Links.sourceOf("https://tiktok.com.evil.example/x"))
        assertTrue(Links.isTikTok("https://m.tiktok.com/v/1.html"))
        assertFalse(Links.isTikTok("https://www.youtube.com/watch?v=1"))
        assertEquals("example.org", Links.label("https://www.example.org/song.mp3"))
    }

    @Test
    fun `clipboard offers only links from media sites`() {
        assertTrue(Links.extractMediaUrls("just some text").isEmpty())
        assertTrue(Links.extractMediaUrls(null).isEmpty())
        assertTrue(Links.extractMediaUrls("see https://news.example.com/article").isEmpty())
        assertEquals(listOf("https://youtu.be/abc"), Links.extractMediaUrls("lol https://youtu.be/abc"))
    }

    @Test
    fun `playlists and albums are collections, single videos are not`() {
        assertTrue(Links.isCollection("https://www.youtube.com/playlist?list=PL123"))
        assertTrue(Links.isCollection("https://music.youtube.com/playlist?list=OLAK5uy_x"))
        assertTrue(Links.isCollection("https://soundcloud.com/artist/sets/summer"))
        assertTrue(Links.isCollection("https://artist.bandcamp.com/album/first"))
        assertFalse(Links.isCollection("https://www.youtube.com/watch?v=abc&list=PL123"))
        assertFalse(Links.isCollection("https://youtu.be/abc?list=PL123"))
        assertFalse(Links.isCollection("https://soundcloud.com/artist/song"))
        assertFalse(Links.isCollection("https://artist.bandcamp.com/track/one"))
        assertFalse(Links.isCollection("https://www.tiktok.com/@a/video/1"))
    }
}
