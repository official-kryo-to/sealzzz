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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextAlign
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
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall
import app.tokkie.ui.theme.hairline
import app.tokkie.ui.theme.tokkieFieldColors
import app.tokkie.ui.theme.tokkieTopBarColors

@Composable
fun ArcadeScreen(
    container: AppContainer,
    contentPadding: PaddingValues,
    onOpenWrapped: () -> Unit,
    onPlayTrack: (Game, Long, Difficulty) -> Unit,
    onPlayLibrary: (Game) -> Unit,
    onPasteLink: () -> Unit,
    onOpenSettings: () -> Unit,
    onCalibrate: () -> Unit = {},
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
                    actionLabel = "Paste a link",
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
            item(key = "label-track") { SectionLabel("PLAY TO A TRACK") }
            items(TRACK_GAMES, key = { it.first.id }) { (game, description) ->
                GameCard(
                    game = game,
                    description = description,
                    best = best[game],
                    glyph = { glyphFor(game, it) },
                    enabled = !lib.isNullOrEmpty(),
                    onPlay = { picking = game.id },
                )
            }
            item(key = "label-lib") { SectionLabel("FROM YOUR LIBRARY") }
            items(LIBRARY_GAMES, key = { it.first.id }) { (game, description) ->
                val have = lib?.size ?: 0
                val need = minTracksFor(game)
                GameCard(
                    game = game,
                    description = if (have >= need) description else "Needs $need tracks in your library. $description",
                    best = best[game],
                    glyph = { glyphFor(game, it) },
                    enabled = have >= need,
                    onPlay = { onPlayLibrary(game) },
                )
            }
            item(key = "sync") { AudioSyncCard(container, onCalibrate) }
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
                onPlayTrack(pickingGame, track.id, difficulty)
            },
        )
    }
}

private val TRACK_GAMES =
    listOf(
        Game.BEAT_DROP to "Four lanes, notes on every beat Tokkie hears in your track. Hit them on the line.",
        Game.WAVE_RIDER to "Ride the waveform. Blocks land on the kick, orbs on the groove. One tap to jump.",
        Game.BEAT_STACK to "A slab sweeps edge to edge on the beat. Drop it to build a tower; line it up perfectly.",
        Game.PULSE_DODGE to "Rings burst from the centre and hit you on the beat. Slide around the circle into the gaps.",
        Game.BEAT_SNAKE to "Snake, but it moves on the beat and speeds up as you grow. Turn on the beat for bonus points.",
    )

private val LIBRARY_GAMES =
    listOf(
        Game.GUESS to "Ten snippets from your library. Name the sound before the bar runs out.",
        Game.COVER_MATCH to "Memory with your covers. Every match plays a few seconds of the track.",
        Game.SCRAMBLE to "Unscramble a word from the title of what's playing, against the clock.",
    )

private fun minTracksFor(game: Game) =
    when (game) {
        Game.GUESS -> Quiz.MIN_TRACKS
        Game.COVER_MATCH -> COVER_MATCH_MIN_TRACKS
        Game.SCRAMBLE -> SCRAMBLE_MIN_ROUNDS
        else -> 1
    }

@Composable
private fun SectionLabel(text: String) =
    Text(text, style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, start = 4.dp))

/** Headphones and speakers add delay; this shifts every rhythm game to match. */
@Composable
private fun AudioSyncCard(container: AppContainer, onCalibrate: () -> Unit) {
    val offset by container.prefs.gameOffsetMs.collectAsStateWithLifecycle()
    val steady by container.prefs.gameSteady60.collectAsStateWithLifecycle()
    val fps by container.prefs.gameShowFps.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp).border(hairline(), MaterialTheme.shapes.large).padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Audio sync", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Notes ahead of the music, or hits that feel late? Headphones add delay (Bluetooth often 150–250 ms). Calibrate by ear, or set it yourself.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { container.prefs.setGameOffsetMs(offset - 10) }, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 44.dp)) { Text("−10") }
            Text(
                "${if (offset > 0) "+" else ""}$offset ms",
                fontFamily = GeistMono,
                fontSize = 20.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = { container.prefs.setGameOffsetMs(offset + 10) }, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 44.dp)) { Text("+10") }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onCalibrate, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Calibrate by ear") }
            if (offset != 0) TextButton(onClick = { container.prefs.setGameOffsetMs(0) }) { Text("Reset") }
        }
        Spacer(Modifier.height(12.dp))
        SwitchRow("Steady 60 fps", "Smoother on most phones: draws every other frame on 90/120 Hz screens.", steady, container.prefs::setGameSteady60)
        SwitchRow("Show frame rate", "A small fps counter in the corner of track games.", fps, container.prefs::setGameShowFps)
    }
}

@Composable
private fun SwitchRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun glyphFor(game: Game, c: Color) =
    when (game) {
        Game.BEAT_DROP -> BeatDropGlyph(c)
        Game.WAVE_RIDER -> RiderGlyph(c)
        Game.BEAT_STACK -> StackGlyph(c)
        Game.PULSE_DODGE -> DodgeGlyph(c)
        Game.BEAT_SNAKE -> SnakeGlyph(c)
        Game.GUESS -> GuessGlyph(c)
        Game.COVER_MATCH -> MatchGlyph(c)
        Game.SCRAMBLE -> ScrambleGlyph(c)
    }

@Composable
private fun StackGlyph(c: Color) =
    Canvas(Modifier.fillMaxSize()) {
        val h = size.height / 6
        val widths = listOf(0.8f to 0.1f, 0.7f to 0.15f, 0.62f to 0.15f, 0.55f to 0.2f)
        widths.forEachIndexed { i, (w, l) ->
            drawRect(c, Offset(size.width * l, size.height - (i + 1) * h * 1.15f), Size(size.width * w, h), alpha = 0.55f + 0.15f * i)
        }
        drawRect(c, Offset(size.width * 0.4f, size.height - 5.6f * h), Size(size.width * 0.55f, h))
    }

@Composable
private fun DodgeGlyph(c: Color) =
    Canvas(Modifier.fillMaxSize()) {
        val r = size.minDimension / 2
        drawArc(c, 40f, 300f, false, topLeft = Offset(0f, 0f), size = Size(r * 2, r * 2), style = Stroke(2.dp.toPx()))
        drawArc(c, 200f, 290f, false, topLeft = Offset(r * 0.45f, r * 0.45f), size = Size(r * 1.1f, r * 1.1f), style = Stroke(2.dp.toPx()))
        drawCircle(c, r * 0.14f, center)
        drawCircle(c, r * 0.1f, Offset(center.x + r * 0.78f, center.y - r * 0.1f))
    }

@Composable
private fun SnakeGlyph(c: Color) =
    Canvas(Modifier.fillMaxSize()) {
        val s = size.width / 5
        val cells = listOf(0 to 3, 1 to 3, 2 to 3, 2 to 2, 2 to 1, 3 to 1)
        cells.forEachIndexed { i, (x, y) ->
            drawRect(c, Offset(x * s + s * 0.1f, y * s + s * 0.1f), Size(s * 0.8f, s * 0.8f), alpha = 0.5f + 0.5f * i / cells.size)
        }
        drawCircle(c, s * 0.3f, Offset(4.5f * s, 1.5f * s))
    }

@Composable
private fun MatchGlyph(c: Color) =
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width * 0.44f
        val h = size.height * 0.44f
        drawRect(c, Offset(0f, 0f), Size(w, h))
        drawRect(c, Offset(size.width - w, 0f), Size(w, h), style = Stroke(1.5f.dp.toPx()))
        drawRect(c, Offset(0f, size.height - h), Size(w, h), style = Stroke(1.5f.dp.toPx()))
        drawRect(c, Offset(size.width - w, size.height - h), Size(w, h))
    }

@Composable
private fun ScrambleGlyph(c: Color) =
    Canvas(Modifier.fillMaxSize()) {
        val s = size.width / 3.4f
        listOf(Offset(0f, 0.1f), Offset(1.2f, 0.4f), Offset(2.4f, 0f), Offset(0.6f, 1.6f), Offset(1.8f, 1.9f)).forEachIndexed { i, o ->
            drawRect(c, Offset(o.x * s, o.y * s + size.height * 0.1f), Size(s, s), style = if (i % 2 == 0) androidx.compose.ui.graphics.drawscope.Fill else Stroke(1.5f.dp.toPx()))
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
