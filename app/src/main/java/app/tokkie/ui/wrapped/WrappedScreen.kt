package app.tokkie.ui.wrapped

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.tokkie.AppContainer
import app.tokkie.stats.Game
import app.tokkie.stats.Wrapped
import app.tokkie.stats.WrappedPeriod
import app.tokkie.stats.WrappedStats
import app.tokkie.ui.arcade.formatScore
import app.tokkie.ui.components.CoverImage
import app.tokkie.ui.theme.Geist
import app.tokkie.ui.theme.GeistMono
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Page { INTRO, MINUTES, TOP_TRACK, TOP_FIVE, TOP_ARTIST, CLOCK, STYLE, GAMES, SUMMARY }

private const val PAGE_MS = 6_500

private data class Ink(val bg: Color, val fg: Color) {
    val dim get() = fg.copy(alpha = 0.6f)
    val faint get() = fg.copy(alpha = 0.18f)
}

private val Night = Ink(Color(0xFF000000), Color(0xFFFFFFFF))
private val Day = Ink(Color(0xFFFFFFFF), Color(0xFF000000))
private val LocalInk = compositionLocalOf { Night }

private fun pagesFor(s: WrappedStats): List<Page> =
    if (s.isEmpty) listOf(Page.INTRO)
    else buildList {
        add(Page.INTRO)
        add(Page.MINUTES)
        if (s.topTracks.isNotEmpty()) add(Page.TOP_TRACK)
        if (s.topTracks.size >= 2) add(Page.TOP_FIVE)
        if (s.topArtists.isNotEmpty()) add(Page.TOP_ARTIST)
        if (s.peakHour != null) add(Page.CLOCK)
        if (s.style != null || s.longestStreak > 1) add(Page.STYLE)
        if (s.games.gamesPlayed > 0) add(Page.GAMES)
        add(Page.SUMMARY)
    }

private fun periodTitle(p: WrappedPeriod): String {
    val today = LocalDate.now()
    return when (p) {
        WrappedPeriod.MONTH -> today.month.getDisplayName(JTextStyle.FULL, Locale.getDefault()) + " " + today.year
        WrappedPeriod.YEAR -> "${today.year}"
        WrappedPeriod.ALL -> "All time"
    }
}

@Composable
fun WrappedScreen(container: AppContainer, onClose: () -> Unit) {
    var period by rememberSaveable { mutableStateOf(WrappedPeriod.MONTH) }
    var stats by remember { mutableStateOf<WrappedStats?>(null) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(period) {
        stats = container.stats.wrapped(period)
        index = 0
    }
    BackHandler(onBack = onClose)

    val s = stats
    val pages = remember(s) { s?.let(::pagesFor) ?: emptyList() }
    val page = pages.getOrNull(index)

    fun go(delta: Int) {
        val target = (index + delta).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        if (target != index) index = target
    }

    val timedPage = remember { intArrayOf(-1) }
    LaunchedEffect(index, paused, pages) {
        if (timedPage[0] != index) {
            timedPage[0] = index
            progress.snapTo(0f)
        }
        if (paused || page == null || page == Page.SUMMARY || pages.size <= 1) return@LaunchedEffect
        val remaining = ((1f - progress.value) * PAGE_MS).toInt()
        progress.animateTo(1f, tween(remaining, easing = LinearEasing))
        go(1)
    }

    val ink = if (index % 2 == 0) Night else Day
    val view = LocalView.current
    DisposableEffect(ink) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val before = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = ink == Day
        onDispose { if (before != null) controller.isAppearanceLightStatusBars = before }
    }
    CompositionLocalProvider(LocalInk provides ink, androidx.compose.material3.LocalContentColor provides ink.fg) {
        Box(
            Modifier.fillMaxSize()
                .background(ink.bg)
                .pointerInput(pages) {
                    detectTapGestures(
                        onPress = {
                            paused = true
                            tryAwaitRelease()
                            paused = false
                        },
                        onTap = { if (it.x < size.width * 0.3f) go(-1) else go(1) },
                    )
                }
        ) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                // Story progress segments.
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    pages.forEachIndexed { i, _ ->
                        val fill = when {
                            i < index -> 1f
                            i == index -> if (page == Page.SUMMARY) 1f else progress.value
                            else -> 0f
                        }
                        Box(Modifier.weight(1f).height(2.dp).background(ink.faint)) {
                            Box(Modifier.fillMaxWidth(fill).height(2.dp).background(ink.fg))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("TOKKIE WRAPPED", fontFamily = GeistMono, fontSize = 12.sp, color = ink.dim, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Close", tint = ink.fg) }
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp)) {
                    if (s == null || page == null) return@Box
                    AnimatedContent(
                        targetState = page,
                        transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(200)) },
                        label = "page",
                    ) { p ->
                        Box(Modifier.fillMaxSize()) {
                            when (p) {
                                Page.INTRO -> Intro(s, period) { period = it }
                                Page.MINUTES -> Minutes(s)
                                Page.TOP_TRACK -> TopTrack(s)
                                Page.TOP_FIVE -> TopFive(s)
                                Page.TOP_ARTIST -> TopArtist(s)
                                Page.CLOCK -> Clock(s)
                                Page.STYLE -> Style(s)
                                Page.GAMES -> Games(s)
                                Page.SUMMARY -> Summary(s, period, onReplay = { index = 0 })
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- Building blocks ----------------------------------------------------------------------

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), fontFamily = GeistMono, fontSize = 13.sp, color = LocalInk.current.dim)
}

@Composable
private fun Big(text: String, size: TextUnit = 56.sp, maxLines: Int = 4, color: Color = LocalInk.current.fg) {
    Text(
        text,
        fontFamily = Geist,
        fontWeight = FontWeight.SemiBold,
        fontSize = size,
        lineHeight = size * 1.02f,
        letterSpacing = size * -0.045f,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Body(text: String, dim: Boolean = true) {
    Text(text, fontFamily = Geist, fontSize = 17.sp, lineHeight = 24.sp, color = if (dim) LocalInk.current.dim else LocalInk.current.fg)
}

/** Fades and lifts its content in, [delay] ms after the page appears. */
@Composable
private fun Reveal(delay: Int = 0, content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(650, delayMillis = delay, easing = FastOutSlowInEasing)) }
    Box(Modifier.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 48f }) { content() }
}

@Composable
private fun CountUp(target: Long, size: TextUnit) {
    val a = remember(target) { Animatable(0f) }
    LaunchedEffect(target) { a.animateTo(target.toFloat(), tween(1600, delayMillis = 200, easing = FastOutSlowInEasing)) }
    Big(formatScore(a.value.toInt()), size = size, maxLines = 1)
}

@Composable
private fun PageColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(bottom = 32.dp), verticalArrangement = Arrangement.Center, content = content)
}

// ---- Pages --------------------------------------------------------------------------------

@Composable
private fun Intro(s: WrappedStats, period: WrappedPeriod, onPeriod: (WrappedPeriod) -> Unit) {
    val ink = LocalInk.current
    PageColumn {
        Reveal { Label(periodTitle(period)) }
        Spacer(Modifier.height(12.dp))
        Reveal(150) {
            val headline =
                when {
                    s.isEmpty -> "Nothing to\nwrap yet."
                    period == WrappedPeriod.MONTH -> "Your month\nin sound."
                    period == WrappedPeriod.YEAR -> "Your year\nin sound."
                    else -> "Everything\nyou've played."
                }
            Big(headline, size = 60.sp)
        }
        Spacer(Modifier.height(16.dp))
        Reveal(350) {
            Body(if (s.isEmpty) "Play a few tracks, then come back. Or try a longer period below." else "Tap to continue. Hold to pause.")
        }
        Spacer(Modifier.height(32.dp))
        Reveal(500) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WrappedPeriod.entries.forEach { p ->
                    val selected = p == period
                    Text(
                        p.label,
                        fontFamily = Geist,
                        fontSize = 14.sp,
                        color = if (selected) ink.bg else ink.fg,
                        modifier =
                            Modifier.background(if (selected) ink.fg else Color.Transparent, MaterialTheme.shapes.small)
                                .border(1.dp, if (selected) ink.fg else ink.faint, MaterialTheme.shapes.small)
                                .clickable { onPeriod(p) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Minutes(s: WrappedStats) {
    PageColumn {
        Reveal { Label("You listened for") }
        Spacer(Modifier.height(8.dp))
        CountUp(s.minutes, 104.sp)
        Reveal(300) { Big("minutes", size = 40.sp) }
        Spacer(Modifier.height(24.dp))
        Reveal(900) {
            Body("${s.plays} plays · ${s.distinctTracks} tracks · ${s.distinctArtists} artists", dim = false)
        }
        Spacer(Modifier.height(8.dp))
        Reveal(1200) {
            val clips = s.totalMs / 30_000
            Body("That's about $clips thirty-second clips, back to back." + if (s.tracksAdded > 0) " You saved ${s.tracksAdded} new sounds." else "")
        }
    }
}

@Composable
private fun TopTrack(s: WrappedStats) {
    val top = s.topTracks.first()
    val ink = LocalInk.current
    PageColumn {
        Reveal { Label("Your #1") }
        Spacer(Modifier.height(20.dp))
        Reveal(150) {
            CoverImage(top.track.coverPath, Modifier.fillMaxWidth(0.75f).widthIn(max = 320.dp).border(1.dp, ink.faint, MaterialTheme.shapes.large), shape = MaterialTheme.shapes.large, iconSize = 64.dp)
        }
        Spacer(Modifier.height(24.dp))
        Reveal(400) { Big(top.track.title, size = 38.sp, maxLines = 3) }
        Spacer(Modifier.height(6.dp))
        Reveal(550) { Body(top.track.artist) }
        Spacer(Modifier.height(16.dp))
        Reveal(800) { Body("${top.plays} plays · ${top.listenedMs / 60_000} min", dim = false) }
    }
}

@Composable
private fun TopFive(s: WrappedStats) {
    val ink = LocalInk.current
    PageColumn {
        Reveal { Label("On repeat") }
        Spacer(Modifier.height(8.dp))
        Reveal(100) { Big("Your top ${s.topTracks.size}", size = 44.sp) }
        Spacer(Modifier.height(24.dp))
        s.topTracks.forEachIndexed { i, t ->
            Reveal(250 + i * 180) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", fontFamily = GeistMono, fontSize = 20.sp, color = ink.fg, modifier = Modifier.width(32.dp))
                    CoverImage(t.track.coverPath, Modifier.size(52.dp), shape = MaterialTheme.shapes.small)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.track.title, fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = ink.fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.track.artist, fontFamily = Geist, fontSize = 14.sp, color = ink.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("${t.plays}×", fontFamily = GeistMono, fontSize = 14.sp, color = ink.dim)
                }
            }
        }
    }
}

@Composable
private fun TopArtist(s: WrappedStats) {
    val top = s.topArtists.first()
    val ink = LocalInk.current
    PageColumn {
        Reveal { Label("Top artist") }
        Spacer(Modifier.height(12.dp))
        Reveal(150) { Big(top.name, size = 64.sp, maxLines = 3) }
        Spacer(Modifier.height(16.dp))
        Reveal(450) { Body("${top.plays} plays · ${top.listenedMs / 60_000} minutes together", dim = false) }
        if (s.topArtists.size > 1) {
            Spacer(Modifier.height(32.dp))
            Reveal(700) { Label("Then") }
            s.topArtists.drop(1).forEachIndexed { i, a ->
                Reveal(850 + i * 150) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text("${i + 2}", fontFamily = GeistMono, fontSize = 16.sp, color = ink.dim, modifier = Modifier.width(28.dp))
                        Text(a.name, fontFamily = Geist, fontSize = 18.sp, color = ink.fg, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${a.plays}×", fontFamily = GeistMono, fontSize = 14.sp, color = ink.dim)
                    }
                }
            }
        }
    }
}

@Composable
private fun Clock(s: WrappedStats) {
    val clock = s.clock ?: return
    val ink = LocalInk.current
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(1200, delayMillis = 400, easing = FastOutSlowInEasing)) }
    PageColumn {
        Reveal { Label("Your clock") }
        Spacer(Modifier.height(12.dp))
        Reveal(150) { Big(clock.title, size = 58.sp) }
        Spacer(Modifier.height(10.dp))
        Reveal(300) { Body(clock.blurb) }
        Spacer(Modifier.height(32.dp))
        val max = s.hours.max().coerceAtLeast(1)
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val w = size.width / 24f
            s.hours.forEachIndexed { h, ms ->
                val barH = size.height * (ms.toFloat() / max) * grow.value
                val color = if (h == s.peakHour) ink.fg else ink.fg.copy(alpha = 0.28f)
                drawRect(color, Offset(h * w + w * 0.15f, size.height - barH), Size(w * 0.7f, barH.coerceAtLeast(1.dp.toPx())))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            listOf("12a", "6a", "12p", "6p").forEach {
                Text(it, fontFamily = GeistMono, fontSize = 11.sp, color = ink.dim, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(16.dp))
        Reveal(900) { Body("Most active around ${Wrapped.formatHour(s.peakHour ?: 0)}.", dim = false) }
    }
}

@Composable
private fun Style(s: WrappedStats) {
    val ink = LocalInk.current
    PageColumn {
        Reveal { Label("Your style") }
        Spacer(Modifier.height(12.dp))
        if (s.style != null) {
            Reveal(150) { Big(s.style.title, size = 56.sp) }
            Spacer(Modifier.height(10.dp))
            Reveal(300) { Body(s.style.blurb) }
        } else {
            Reveal(150) { Big("Showing up.", size = 56.sp) }
        }
        Spacer(Modifier.height(32.dp))
        val rows = buildList {
            add("Active days" to "${s.activeDays}")
            add("Longest streak" to if (s.longestStreak == 1) "1 day" else "${s.longestStreak} days")
            s.busiestDay?.let { add("Biggest day" to it.format(DateTimeFormatter.ofPattern("MMM d")) + " · ${s.busiestDayMs / 60_000} min") }
        }
        rows.forEachIndexed { i, (k, v) ->
            Reveal(500 + i * 150) {
                Column {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(ink.faint))
                    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                        Text(k, fontFamily = Geist, fontSize = 16.sp, color = ink.dim, modifier = Modifier.weight(1f))
                        Text(v, fontFamily = GeistMono, fontSize = 16.sp, color = ink.fg)
                    }
                }
            }
        }
    }
}

@Composable
private fun Games(s: WrappedStats) {
    val ink = LocalInk.current
    PageColumn {
        Reveal { Label("Arcade") }
        Spacer(Modifier.height(8.dp))
        CountUp(s.games.gamesPlayed.toLong(), 96.sp)
        Reveal(300) { Big(if (s.games.gamesPlayed == 1) "game played" else "games played", size = 36.sp) }
        Spacer(Modifier.height(28.dp))
        Game.entries.forEachIndexed { i, g ->
            val best = s.games.best[g] ?: return@forEachIndexed
            Reveal(600 + i * 150) {
                Column {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(ink.faint))
                    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                        Text(g.title + if (g == s.games.favourite) "  ★" else "", fontFamily = Geist, fontSize = 16.sp, color = ink.fg, modifier = Modifier.weight(1f))
                        Text(formatScore(best), fontFamily = GeistMono, fontSize = 16.sp, color = ink.fg)
                    }
                }
            }
        }
        s.games.bestAccuracy?.let { acc ->
            Spacer(Modifier.height(16.dp))
            Reveal(1100) { Body("Sharpest Beat Drop run: ${(acc * 100).toInt()}% accuracy.") }
        }
    }
}

@Composable
private fun Summary(s: WrappedStats, period: WrappedPeriod, onReplay: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val ink = LocalInk.current
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(
            Modifier.fillMaxWidth().widthIn(max = 380.dp).aspectRatio(0.8f).drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }
        ) { SummaryCard(s, period) }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onReplay,
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ink.fg),
                border = androidx.compose.foundation.BorderStroke(1.dp, ink.faint),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Outlined.Replay, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Replay")
            }
            Button(
                onClick = {
                    scope.launch {
                        val bitmap = layer.toImageBitmap().asAndroidBitmap()
                        shareImage(context, bitmap)
                    }
                },
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.buttonColors(containerColor = ink.fg, contentColor = ink.bg),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Outlined.IosShare, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Share")
            }
        }
    }
}

/** The square-ish card that gets shared: always black, white type. */
@Composable
private fun BoxScope.SummaryCard(s: WrappedStats, period: WrappedPeriod) {
    val fg = Color.White
    val dim = Color.White.copy(alpha = 0.55f)
    Column(
        Modifier.matchParentSize()
            .background(Color.Black, MaterialTheme.shapes.large)
            .border(1.dp, Color.White.copy(alpha = 0.2f), MaterialTheme.shapes.large)
            .padding(22.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("TOKKIE WRAPPED", fontFamily = GeistMono, fontSize = 11.sp, color = dim, modifier = Modifier.weight(1f))
            Text(periodTitle(period).uppercase(), fontFamily = GeistMono, fontSize = 11.sp, color = dim)
        }
        Spacer(Modifier.weight(1f))
        Text(formatScore(s.minutes.toInt()), fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 64.sp, letterSpacing = (-3).sp, lineHeight = 64.sp, color = fg)
        Text("minutes listened", fontFamily = Geist, fontSize = 15.sp, color = dim)
        Spacer(Modifier.height(18.dp))
        Text("TOP TRACKS", fontFamily = GeistMono, fontSize = 11.sp, color = dim)
        Spacer(Modifier.height(4.dp))
        s.topTracks.take(5).forEachIndexed { i, t ->
            Row(Modifier.padding(vertical = 2.dp)) {
                Text("${i + 1}", fontFamily = GeistMono, fontSize = 14.sp, color = dim, modifier = Modifier.width(20.dp))
                Text(t.track.title, fontFamily = Geist, fontSize = 14.sp, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row {
            Column(Modifier.weight(1f)) {
                Text("TOP ARTIST", fontFamily = GeistMono, fontSize = 11.sp, color = dim)
                Text(s.topArtists.firstOrNull()?.name ?: "—", fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.weight(1f)) {
                Text("LISTENER", fontFamily = GeistMono, fontSize = 11.sp, color = dim)
                Text(s.clock?.title ?: "—", fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = fg, maxLines = 1)
            }
        }
    }
}

private suspend fun shareImage(context: Context, bitmap: Bitmap) {
    val file =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val out = File(dir, "tokkie-wrapped.png")
            val soft = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
            out.outputStream().use { soft.compress(Bitmap.CompressFormat.PNG, 100, it) }
            out
        }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Share your Wrapped").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
