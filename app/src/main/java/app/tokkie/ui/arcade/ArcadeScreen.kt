package app.tokkie.ui.arcade

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.data.db.Track
import app.tokkie.games.Difficulty
import app.tokkie.games.Quiz
import app.tokkie.stats.Game
import app.tokkie.stats.WrappedPeriod
import app.tokkie.stats.WrappedStats
import app.tokkie.ui.components.CoverImage
import app.tokkie.ui.components.EmptyState
import app.tokkie.ui.components.formatDuration
import app.tokkie.ui.theme.Geist
import app.tokkie.ui.theme.MonoSmall
import app.tokkie.ui.theme.hairline
import app.tokkie.ui.theme.tokkieFieldColors
import app.tokkie.ui.theme.tokkieTopBarColors

@Composable
fun ArcadeScreen(
    container: AppContainer,
    contentPadding: PaddingValues,
    onOpenWrapped: () -> Unit,
    onPlayBeatDrop: (Long, Difficulty) -> Unit,
    onPlayRider: (Long) -> Unit,
    onPlayGuess: () -> Unit,
    onPasteLink: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val tracks by container.library.allTracks.collectAsStateWithLifecycle(null)
    val best by container.stats.bestPerGame.collectAsStateWithLifecycle(emptyMap())
    val listenCount by container.stats.listenCount.collectAsStateWithLifecycle(0)
    val month by produceState<WrappedStats?>(null, listenCount) { value = container.stats.wrapped(WrappedPeriod.MONTH) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                colors = tokkieTopBarColors(),
                title = { Text("Arcade") },
                actions = { IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "Settings") } },
                scrollBehavior = scrollBehavior,
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        val lib = tracks
        if (lib != null && lib.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(inner).padding(contentPadding), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Outlined.SportsEsports,
                    title = "Games are made from your music",
                    message = "Every level is built from the beats of a track in your library. Add one to start playing.",
                    actionLabel = "Paste a TikTok link",
                    actionIcon = Icons.Outlined.ContentPaste,
                    onAction = onPasteLink,
                )
            }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "wrapped") { WrappedHero(month, onOpenWrapped) }
            item(key = "label") {
                Text("GAMES", style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, start = 4.dp))
            }
            item(key = Game.BEAT_DROP.id) {
                GameCard(
                    game = Game.BEAT_DROP,
                    description = "Four lanes, notes on every beat Tokkie hears in your track. Hit them on the line.",
                    best = best[Game.BEAT_DROP],
                    glyph = { BeatDropGlyph(it) },
                    enabled = !lib.isNullOrEmpty(),
                    onPlay = { picking = Game.BEAT_DROP.id },
                )
            }
            item(key = Game.WAVE_RIDER.id) {
                GameCard(
                    game = Game.WAVE_RIDER,
                    description = "Ride the waveform. Blocks land on the kick, orbs on the groove. One tap to jump.",
                    best = best[Game.WAVE_RIDER],
                    glyph = { RiderGlyph(it) },
                    enabled = !lib.isNullOrEmpty(),
                    onPlay = { picking = Game.WAVE_RIDER.id },
                )
            }
            item(key = Game.GUESS.id) {
                val enough = (lib?.size ?: 0) >= Quiz.MIN_TRACKS
                GameCard(
                    game = Game.GUESS,
                    description =
                        if (enough) "Ten snippets from your library. Name the sound before the bar runs out."
                        else "Needs ${Quiz.MIN_TRACKS} tracks in your library. Ten snippets, four choices, beat the clock.",
                    best = best[Game.GUESS],
                    glyph = { GuessGlyph(it) },
                    enabled = enough,
                    onPlay = onPlayGuess,
                )
            }
        }
    }

    val pickingGame = picking?.let(Game::of)
    if (pickingGame != null && tracks != null) {
        TrackPickerSheet(
            game = pickingGame,
            tracks = tracks.orEmpty(),
            onDismiss = { picking = null },
            onPick = { track, difficulty ->
                picking = null
                if (pickingGame == Game.BEAT_DROP) onPlayBeatDrop(track.id, difficulty) else onPlayRider(track.id)
            },
        )
    }
}

@Composable
private fun WrappedHero(stats: WrappedStats?, onOpen: () -> Unit) {
    // Always inverted: white on black in light mode, black on white in dark mode.
    val bg = MaterialTheme.colorScheme.inverseSurface
    val fg = MaterialTheme.colorScheme.inverseOnSurface
    Column(
        Modifier.fillMaxWidth()
            .background(bg, MaterialTheme.shapes.large)
            .clickable(onClick = onOpen)
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("TOKKIE WRAPPED", style = MonoSmall, color = fg.copy(alpha = 0.6f), modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = fg, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "${stats?.minutes ?: 0}",
                fontFamily = Geist,
                fontWeight = FontWeight.SemiBold,
                fontSize = 56.sp,
                letterSpacing = (-2.5).sp,
                lineHeight = 56.sp,
                color = fg,
            )
            Spacer(Modifier.width(8.dp))
            Text("minutes\nthis month", style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.7f), modifier = Modifier.padding(bottom = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
        val top = stats?.topTracks?.firstOrNull()
        Text(
            when {
                top != null -> "On repeat: ${top.track.title}"
                else -> "Your listening story builds as you play. Open it any time."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (stats != null && stats.clock != null) {
            Text(stats.clock.title, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun GameCard(
    game: Game,
    description: String,
    best: Int?,
    glyph: @Composable (Color) -> Unit,
    enabled: Boolean,
    onPlay: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .border(hairline(), MaterialTheme.shapes.large)
            .clickable(enabled = enabled, onClick = onPlay)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp).border(hairline(), MaterialTheme.shapes.medium).padding(10.dp),
                contentAlignment = Alignment.Center,
            ) { glyph(MaterialTheme.colorScheme.onSurface) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(game.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (best != null) "BEST ${formatScore(best)}" else "NOT PLAYED YET",
                    style = MonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = onPlay, enabled = enabled, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 40.dp)) { Text("Play") }
        }
        Spacer(Modifier.height(10.dp))
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BeatDropGlyph(c: Color) =
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width / 4
        for (i in 1..3) drawLine(c.copy(alpha = 0.3f), Offset(i * w, 0f), Offset(i * w, size.height), 1.dp.toPx())
        drawLine(c, Offset(0f, size.height * 0.85f), Offset(size.width, size.height * 0.85f), 1.5f.dp.toPx())
        listOf(0 to 0.2f, 2 to 0.45f, 1 to 0.65f, 3 to 0.05f).forEach { (lane, y) ->
            drawRect(c, Offset(lane * w + 2.dp.toPx(), size.height * y), Size(w - 4.dp.toPx(), 4.dp.toPx()))
        }
    }

@Composable
private fun RiderGlyph(c: Color) =
    Canvas(Modifier.fillMaxSize()) {
        val g = size.height * 0.8f
        drawLine(c, Offset(0f, g), Offset(size.width, g), 1.5f.dp.toPx())
        val s = size.width * 0.22f
        drawRect(c, Offset(size.width * 0.12f, g - s - size.height * 0.3f), Size(s, s))
        drawRect(c, Offset(size.width * 0.62f, g - size.height * 0.28f), Size(size.width * 0.12f, size.height * 0.28f))
        drawCircle(c, radius = 2.5f.dp.toPx(), center = Offset(size.width * 0.9f, g - size.height * 0.55f), style = Stroke(1.dp.toPx()))
    }

@Composable
private fun GuessGlyph(c: Color) =
    Canvas(Modifier.fillMaxSize()) {
        val bars = listOf(0.4f, 0.8f, 0.55f, 1f, 0.35f)
        val w = size.width / (bars.size * 2 - 1)
        bars.forEachIndexed { i, h ->
            drawRect(c, Offset(i * 2 * w, size.height * (1 - h)), Size(w, size.height * h))
        }
    }

@Composable
private fun TrackPickerSheet(game: Game, tracks: List<Track>, onDismiss: () -> Unit, onPick: (Track, Difficulty) -> Unit) {
    var query by remember { mutableStateOf("") }
    var difficulty by rememberSaveable { mutableStateOf(Difficulty.GROOVE) }
    val shown = remember(tracks, query) {
        if (query.isBlank()) tracks
        else tracks.filter { it.title.contains(query, true) || it.artist.contains(query, true) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(game.title, style = MaterialTheme.typography.titleLarge)
            Text("Pick the track to play to", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            if (game == Game.BEAT_DROP) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Difficulty.entries.forEachIndexed { i, d ->
                        SegmentedButton(
                            selected = d == difficulty,
                            onClick = { difficulty = d },
                            shape = SegmentedButtonDefaults.itemShape(i, Difficulty.entries.size),
                        ) { Text(d.label) }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = tokkieFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { tracks.randomOrNull()?.let { onPick(it, difficulty) } }, modifier = Modifier.heightIn(min = 56.dp)) {
                    Icon(Icons.Outlined.Casino, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Surprise me")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(shown, key = { it.id }) { t ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(t, difficulty) }.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverImage(t.coverPath, Modifier.size(44.dp), shape = MaterialTheme.shapes.small)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    Text(formatDuration(t.durationMs), style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(Modifier.padding(start = 76.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
