package app.tokkie

import app.tokkie.data.AudioFormat
import app.tokkie.download.AudioDownloader
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Runs the app's exact yt-dlp argument list with a desktop yt-dlp + ffmpeg against a
 * TikTok-shaped info JSON whose media is served locally. Skipped unless TOKKIE_YTDLP (path to a
 * yt-dlp binary) and TOKKIE_FIXTURE_INFO (path to the info JSON) are set; see README "Testing".
 */
class YtDlpCommandIntegrationTest {
    private val ytDlp = System.getenv("TOKKIE_YTDLP")
    private val info = System.getenv("TOKKIE_FIXTURE_INFO")

    private fun run(format: AudioFormat): Pair<String, File> {
        val root = Files.createTempDirectory("tokkie-it").toFile()
        val music = File(root, "music").apply { mkdirs() }
        val thumbs = File(root, "thumbs").apply { mkdirs() }
        val tmp = File(root, "tmp").apply { mkdirs() }
        val cmd = listOf(ytDlp!!) + AudioDownloader.buildArgs(format, "tit", music, thumbs, tmp) + listOf("--load-info-json", info!!)
        val p = ProcessBuilder(cmd).redirectErrorStream(false).start()
        val out = p.inputStream.bufferedReader().readText()
        val err = p.errorStream.bufferedReader().readText()
        assertEquals("yt-dlp failed:\n$err", 0, p.waitFor())
        return out to thumbs
    }

    @Test
    fun `m4a and mp3 downloads embed metadata and report the file`() {
        assumeTrue(ytDlp != null && info != null)
        for (format in AudioFormat.entries) {
            val (out, thumbs) = run(format)
            assertTrue("progress lines expected", out.lines().any { it.startsWith("[download]") })
            val json = out.lines().last { it.startsWith(AudioDownloader.RESULT_MARKER) }.removePrefix(AudioDownloader.RESULT_MARKER)
            val result = AudioDownloader.parseResult(json, "https://vm.tiktok.com/x/", thumbs, "tit")
            assertEquals(format.ext, result.file.extension)
            assertTrue(result.file.length() > 1000)
            assertNotNull("thumbnail kept for the cover", result.thumbnail)
            assertTrue(result.durationMs > 0)
            println("$format -> ${result.title} / ${result.artist} (${result.file.length()} bytes)")
        }
    }
}
