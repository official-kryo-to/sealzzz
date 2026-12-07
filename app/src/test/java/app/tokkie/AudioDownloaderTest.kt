package app.tokkie

import app.tokkie.data.AudioFormat
import app.tokkie.download.AudioDownloader
import app.tokkie.download.MediaTitles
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

    @Test
    fun `YouTube style titles become song and artist`() {
        val music = File(tmp, "music").apply { mkdirs() }
        val audio = File(music, "tyt.m4a").apply { writeText("x") }
        val json =
            """{"id": "dQw4w9WgXcQ", "extractor_key": "Youtube", "title": "Rick Astley - Never Gonna Give You Up (Official Music Video)",
               "uploader": "RickAstleyVEVO", "duration": 213, "filepath": "${audio.absolutePath}",
               "webpage_url": "https://www.youtube.com/watch?v=dQw4w9WgXcQ"}"""
        val r = AudioDownloader.parseResult(json, "https://youtu.be/dQw4w9WgXcQ", File(tmp, "none"), "tyt")
        assertEquals("Never Gonna Give You Up", r.title)
        assertEquals("Rick Astley", r.artist)
        assertEquals("Youtube:dQw4w9WgXcQ", r.videoId) // ids are per site
    }

    @Test
    fun `real track metadata wins and topic channels lose their suffix`() {
        val music = File(tmp, "music").apply { mkdirs() }
        val audio = File(music, "tym.m4a").apply { writeText("x") }
        val json =
            """{"id": "a1", "extractor_key": "Youtube", "title": "Espresso", "uploader": "Sabrina Carpenter - Topic",
               "filepath": "${audio.absolutePath}", "meta_title": "Espresso"}"""
        val r = AudioDownloader.parseResult(json, "https://music.youtube.com/watch?v=a1", File(tmp, "none"), "tym")
        assertEquals("Espresso", r.title)
        assertEquals("Sabrina Carpenter", r.artist)
    }

    @Test
    fun `title cleanup`() {
        assertEquals("Song (Remix)", MediaTitles.cleanTitle("Song (Remix) [Official Video]"))
        assertEquals("Song (feat. B)", MediaTitles.cleanTitle("Song (feat. B) (Lyrics)"))
        assertEquals("Song", MediaTitles.cleanTitle("Song | Official Music Video"))
        assertEquals("Song" to "Artist", MediaTitles.split("Artist – Song (Audio)", "someone"))
        assertEquals("Just a vlog" to "Creator", MediaTitles.split("Just a vlog", "Creator - Topic"))
        assertEquals("Artist", MediaTitles.cleanUploader("ArtistVEVO"))
    }

    @Test
    fun `playlist listing keeps entry links and the title`() {
        val json =
            """{"title": "Summer 2026", "entries": [
                 {"url": "https://www.youtube.com/watch?v=a", "ie_key": "Youtube"},
                 {"url": "b", "ie_key": "Youtube"},
                 {"url": "https://www.youtube.com/watch?v=a", "ie_key": "Youtube"},
                 {"url": "weird-id", "ie_key": "Other"},
                 null]}"""
        val l = AudioDownloader.parseListing(json)
        assertEquals("Summer 2026", l.title)
        assertEquals(listOf("https://www.youtube.com/watch?v=a", "https://www.youtube.com/watch?v=b"), l.urls)
        assertTrue(AudioDownloader.parseListing("").urls.isEmpty())
    }
}
