package app.tokkie

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tokkie.data.db.Track
import app.tokkie.ui.TokkieRoot
import app.tokkie.ui.theme.TokkieTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the main screens to PNGs for a visual check. Only runs when TOKKIE_SCREENSHOTS names an
 * output folder, so CI skips it.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val out = System.getenv("TOKKIE_SCREENSHOTS")?.let(::File)

    private fun cover(dir: File, i: Int): String {
        val hues = intArrayOf(0xFFE6496B.toInt(), 0xFF3B82F6.toInt(), 0xFF10B981.toInt(), 0xFFF59E0B.toInt(), 0xFF8B5CF6.toInt(), 0xFF111111.toInt(), 0xFFF5F5F5.toInt())
        val b = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint().apply { shader = LinearGradient(0f, 0f, 200f, 200f, hues[i % hues.size], hues[(i + 2) % hues.size], Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, 200f, 200f, p)
        val f = File(dir, "cover$i.png")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f.absolutePath
    }

    private fun seed(container: AppContainer) = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        container.library.ensureFavourites()
        val names = listOf("Espresso" to "Sabrina Carpenter", "Midnight City" to "M83", "Blinding Lights" to "The Weeknd", "Pink + White" to "Frank Ocean", "Nights" to "Frank Ocean", "Levitating" to "Dua Lipa", "Get Lucky" to "Daft Punk", "Redbone" to "Childish Gambino")
        val ids = names.mapIndexed { i, (t, a) ->
            container.library.addTrack(Track(title = t, artist = a, uploader = a, sourceUrl = "https://x/$i", durationMs = 180_000L + i * 7_000, filePath = File(ctx.filesDir, "$i.m4a").absolutePath, thumbnailPath = cover(ctx.filesDir, i), isFavorite = i % 3 == 0))
        }
        val pl = container.library.createPlaylist("Late night")
        ids.take(5).forEach { container.library.addToPlaylist(pl, it) }
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        Thread.sleep(300)
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tour(mode: String) {
        assumeTrue(out != null)
        out!!.mkdirs()
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val container = AppContainer(ctx)
        seed(container)
        compose.setContent { TokkieTheme(container.prefs) { TokkieRoot(container, null) {} } }
        shoot("$mode-library")
        compose.onNodeWithText("Playlists").performClick()
        shoot("$mode-playlists")
        compose.onNodeWithText("Late night").performClick()
        shoot("$mode-playlist")
        compose.onNodeWithText("Add songs").performClick()
        shoot("$mode-addsongs")
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onAllNodesWithText("Espresso")[0].performTouchInput { longClick() }
        compose.onNodeWithText("Midnight City").performClick()
        shoot("$mode-select")
        compose.onNodeWithContentDescription("Stop selecting").performClick()
        compose.onNodeWithText("Arcade").performClick()
        shoot("$mode-arcade")
        compose.onNodeWithText("Add").performClick()
        shoot("$mode-add")
        // A song playing: mini player, then Now Playing.
        runBlocking {
            val t = container.library.allTracks.first().first { it.title == "Get Lucky" }
            val f = container.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val flow = f.get(container.player) as kotlinx.coroutines.flow.MutableStateFlow<app.tokkie.playback.PlayerUiState>
            flow.value = app.tokkie.playback.PlayerUiState(connected = true, currentTrackId = t.id, title = t.title, artist = t.artist, artwork = t.coverPath, isPlaying = true, positionMs = 61_000, durationMs = t.durationMs, hasNext = true)
        }
        compose.onNodeWithText("Library").performClick()
        shoot("$mode-mini")
        compose.onNodeWithText("Daft Punk").performClick()
        shoot("$mode-nowplaying")
    }

    private fun results(mode: String) {
        assumeTrue(out != null)
        out!!.mkdirs()
        compose.setContent {
            app.tokkie.ui.theme.ScopedTheme(app.tokkie.ui.arcade.gameColors(androidx.compose.material3.MaterialTheme.colorScheme, androidx.compose.ui.graphics.Color(0xFFFF7AB6))) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
                    app.tokkie.ui.arcade.ResultsPanel("Track complete", "A", listOf("Score" to "123,450", "Accuracy" to "92%"), newBest = true, onRetry = {}, onDone = {}, extra = { app.tokkie.ui.arcade.SyncSuggestion(40, 0) {} })
                }
            }
        }
        shoot("$mode-results")
    }

    @Test fun lightResults() = results("light")

    @Test fun light() = tour("light")

    @Test @Config(qualifiers = "+night") fun dark() = tour("dark")
}
