package app.tokkie.ui.settings

import androidx.compose.foundation.Image
import app.tokkie.ui.theme.tokkieTopBarColors
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.OutlinedCard
import androidx.compose.foundation.border
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoMedium
import app.tokkie.ui.theme.MonoSmall
import app.tokkie.ui.theme.hairline
import app.tokkie.ui.theme.tokkieCardColors
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.tokkie.BuildConfig
import app.tokkie.R

const val TOKKIE_SOURCE_URL = "https://github.com/official-kryo-to/sealzzz"
const val SEAL_URL = "https://github.com/JunkFood02/Seal"

data class Credit(val name: String, val license: String, val url: String)

val credits =
    listOf(
        Credit("Seal — by JunkFood02 and contributors (Tokkie is a fork)", "GPL-3.0", SEAL_URL),
        Credit("yt-dlp", "Unlicense", "https://github.com/yt-dlp/yt-dlp"),
        Credit("youtubedl-android", "GPL-3.0", "https://github.com/JunkFood02/youtubedl-android"),
        Credit("FFmpeg", "LGPL-2.1+ / GPL-2.0+", "https://ffmpeg.org"),
        Credit("Python (bundled by youtubedl-android)", "PSF", "https://www.python.org"),
        Credit("AndroidX Media3 (ExoPlayer)", "Apache-2.0", "https://github.com/androidx/media"),
        Credit("Jetpack Compose & Material 3", "Apache-2.0", "https://developer.android.com/jetpack/compose"),
        Credit("Room, WorkManager, Navigation", "Apache-2.0", "https://developer.android.com/jetpack"),
        Credit("Material Symbols / Icons", "Apache-2.0", "https://fonts.google.com/icons"),
        Credit("Kotlin & kotlinx.coroutines", "Apache-2.0", "https://kotlinlang.org"),
        Credit("Coil", "Apache-2.0", "https://github.com/coil-kt/coil"),
        Credit("Reorderable", "Apache-2.0", "https://github.com/Calvin-LL/Reorderable"),
        Credit("Geist & Geist Mono typefaces — Vercel, with basement.studio", "SIL OFL 1.1 (bundled in assets/GEIST_OFL.txt)", "https://github.com/vercel/geist-font"),
    )

@Composable
fun AboutScreen(contentPadding: PaddingValues, onBack: () -> Unit, onOpenLicense: () -> Unit) {
    val uri = LocalUriHandler.current
    val context = LocalContext.current
    val icon =
        remember {
            ResourcesCompat.getDrawable(context.resources, R.mipmap.ic_launcher, context.theme)?.toBitmap(192, 192)?.asImageBitmap()
        }
    Scaffold(
        topBar = {
            TopAppBar(
                colors = tokkieTopBarColors(),
                title = { Text("About") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (icon != null) Image(icon, null, Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)))
                    Spacer(Modifier.size(12.dp))
                    Text("Tokkie", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "v${BuildConfig.VERSION_NAME}",
                        style = MonoMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                OutlinedCard(shape = MaterialTheme.shapes.medium, colors = tokkieCardColors(), border = hairline()) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Built on Seal", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.size(6.dp))
                        Text(
                            "Tokkie is a fork of Seal, the yt-dlp downloader for Android by JunkFood02 and its " +
                                "contributors. Tokkie keeps Seal's yt-dlp/youtubedl-android download and update core and " +
                                "adds an offline music player, playlists and favourites. Tokkie is not affiliated with " +
                                "or endorsed by the Seal project, and is renamed as Seal's README asks of derivatives.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.size(12.dp))
                        Text(
                            "Licensed under the GNU General Public License v3.0, like Seal. You can get the full " +
                                "source code, modify it and share it under the same license.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { uri.openUri(TOKKIE_SOURCE_URL) }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Tokkie source code")
                    }
                    OutlinedButton(onClick = { uri.openUri(SEAL_URL) }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Seal on GitHub")
                    }
                    OutlinedButton(onClick = onOpenLicense, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("GNU GPL v3.0 license text")
                    }
                }
            }
            item {
                Text(
                    "CREDITS",
                    style = MonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            items(credits) { c ->
                Column(
                    Modifier.fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { uri.openUri(c.url) }
                        .padding(vertical = 10.dp, horizontal = 4.dp)
                ) {
                    Text(c.name, style = MaterialTheme.typography.bodyLarge)
                    Text(c.license, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                Text(
                    "Tokkie has no ads, analytics or accounts. The only network traffic is yt-dlp fetching " +
                        "the links you add, and checking GitHub Releases for yt-dlp and Tokkie updates (the Tokkie check can be turned off in Settings). Download only content you " +
                        "have the right to save.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
fun LicenseScreen(contentPadding: PaddingValues, onBack: () -> Unit) {
    val context = LocalContext.current
    val text = remember { runCatching { context.assets.open("LICENSE.txt").bufferedReader().readText() }.getOrDefault("") }
    Scaffold(
        topBar = {
            TopAppBar(
                colors = tokkieTopBarColors(),
                title = { Text("GPL v3.0") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        val paragraphs = remember(text) { text.split(Regex("\n\\s*\n")) }
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        ) {
            items(paragraphs) { p ->
                Text(
                    p.trim(),
                    fontFamily = GeistMono,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
        }
    }
}
