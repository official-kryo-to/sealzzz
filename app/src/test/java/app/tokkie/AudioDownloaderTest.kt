package app.tokkie

import app.tokkie.data.AudioFormat
import app.tokkie.download.AudioDownloader
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDownloaderTest {
    private val tmp = Files.createTempDirectory("tokkie").toFile()

    private fun args(format: AudioFormat) =
        AudioDownloader.buildArgs(format, "tabc", File(tmp, "music"), File(tmp, "thumbs"), File(tmp, "tmp"))

    @Test
    fun `audio only, best quality, metadata and thumbnail embedded`() {
        val a = args(AudioFormat.M4A)
        assertTrue("-x" in a)
        assertEquals("m4a", a[a.indexOf("--audio-format") + 1])
        assertEquals("0", a[a.indexOf("--audio-quality") + 1])
        assertTrue("--embed-metadata" in a)
        assertTrue("--embed-thumbnail" in a)
        assertTrue("--write-thumbnail" in a)
        assertTrue("--no-playlist" in a)
        assertEquals("mp3", args(AudioFormat.MP3).let { it[it.indexOf("--audio-format") + 1] })
    }

    @Test
    fun `replace-in-metadata gets its three arguments in order`() {
        val a = args(AudioFormat.M4A)
        val i = a.indexOf("--replace-in-metadata")
        assertEquals("track", a[i + 1])
        assertEquals(AudioDownloader.ORIGINAL_SOUND_PATTERN, a[i + 2])
        assertEquals("", a[i + 3])
    }

    @Test
    fun `original sound pattern matches TikTok placeholders only`() {
        val r = Regex(AudioDownloader.ORIGINAL_SOUND_PATTERN)
        assertTrue(r.matches("original sound - bob"))
        assertTrue(r.matches("Original Sound"))
        assertTrue(r.matches("son original - Marie"))
        assertTrue(r.matches("оригинальный звук - Маша"))
        assertTrue(r.matches("原声 - 小明"))
        assertTrue(AudioDownloader.ORIGINAL_SOUND_PATTERN.all { it.code < 128 })
        assertTrue(!r.matches("Espresso"))
    }

    @Test
    fun `parses the printed result, preferring the sound name`() {
        val music = File(tmp, "music").apply { mkdirs() }
        val thumbs = File(tmp, "thumbs").apply { mkdirs() }
        val audio = File(music, "tabc.m4a").apply { writeText("x") }
        File(thumbs, "tabc.jpg").writeText("x")
        val json =
            """{"id": "7312345", "title": "my caption #fyp", "track": "Espresso", "artist": "Sabrina",
               "uploader": "bob", "duration": 12.5, "filepath": "${audio.absolutePath}",
               "webpage_url": "https://www.tiktok.com/@bob/video/7312345", "meta_title": "Espresso", "meta_artist": "Sabrina"}"""
        val r = AudioDownloader.parseResult(json, "https://vm.tiktok.com/x/", thumbs, "tabc")
        assertEquals("Espresso", r.title)
        assertEquals("Sabrina", r.artist)
        assertEquals("bob", r.uploader)
        assertEquals(12_500L, r.durationMs)
        assertEquals("7312345", r.videoId)
        assertEquals("https://www.tiktok.com/@bob/video/7312345", r.sourceUrl)
        assertEquals("tabc.jpg", r.thumbnail?.name)
    }

    @Test
    fun `original sound falls back to caption and uploader`() {
        val music = File(tmp, "music").apply { mkdirs() }
        val audio = File(music, "tdef.mp3").apply { writeText("x") }
        val json =
            """{"id": "1", "title": "dancing in the rain #fyp #rain", "track": "", "artist": null,
               "uploader": "bob", "duration": null, "filepath": "${audio.absolutePath}"}"""
        val r = AudioDownloader.parseResult(json, "https://vm.tiktok.com/x/", File(tmp, "none"), "tdef")
        assertEquals("dancing in the rain", r.title)
        assertEquals("bob", r.artist)
        assertEquals(0L, r.durationMs)
        assertEquals("https://vm.tiktok.com/x/", r.sourceUrl)
        assertNull(r.thumbnail)
    }

    @Test
    fun `caption cleanup`() {
        assertEquals("hello world", AudioDownloader.cleanCaption("hello #fyp world #music"))
        assertEquals("#fyp #music", AudioDownloader.cleanCaption("#fyp #music"))
    }
}
