package app.tokkie.ui.arcade

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.tokkie.AppContainer
import app.tokkie.data.db.GameScore
import app.tokkie.data.db.Track
import app.tokkie.games.FlipResult
import app.tokkie.games.GameAudio
import app.tokkie.games.MatchBoard
import app.tokkie.games.Scramble
import app.tokkie.games.ScrambleRound
import app.tokkie.games.rememberGameAudio
import app.tokkie.stats.Game
import app.tokkie.ui.components.CoverImage
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The library's tracks whose audio file is still on disk. */
@Composable
private fun rememberPlayableLibrary(container: AppContainer): List<Track>? {
    val library by produceState<List<Track>?>(null) {
        value = container.library.allTracks.first().filter { File(it.filePath).exists() }
    }
    return library
}

/** Plays a few seconds from the middle of a track. */
private suspend fun GameAudio.snippet(track: Track, lengthMs: Long, at: Float = 0.35f) {
    val start = if (track.durationMs > 20_000) (track.durationMs * at).toLong() else 0L
    load(track.filePath, start)
    play()
    delay(lengthMs)
    pause()
}

private suspend fun AppContainer.save(game: Game, score: Int, accuracy: Float, maxCombo: Int): Int =
    stats.saveScore(GameScore(game = game.id, trackId = null, score = score, accuracy = accuracy, maxCombo = maxCombo)) ?: -1

// ---------------------------------------------------------------------------------------------
// Cover Match
// ---------------------------------------------------------------------------------------------

const val COVER_MATCH_MIN_TRACKS = 4

@Composable
fun CoverMatchScreen(container: AppContainer, onExit: () -> Unit) {
    val library = rememberPlayableLibrary(container)
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { container.player.pause() }
    GameScaffold(title = Game.COVER_MATCH.title, onClose = onExit) {
        val lib = library
        when {
            lib == null -> CenterMessage("Dealing the cards…", busy = true)
            lib.size < COVER_MATCH_MIN_TRACKS ->
                CenterMessage("Need at least $COVER_MATCH_MIN_TRACKS tracks", "You have ${lib.size}. Add a few more, then come back.", action = "Back" to onExit)
            else -> {
                val pairs = if (lib.size >= 8) 8 else if (lib.size >= 6) 6 else 4
                val board = remember(attempt) { MatchBoard.deal(lib.map { it.id }, pairs, Random(System.nanoTime())) }
                val byId = remember(lib) { lib.associateBy { it.id } }
                key(attempt) { CoverMatchRun(container, board, byId, onRetry = { attempt++ }, onExit = onExit) }
            }
        }
    }
}

@Composable
private fun CoverMatchRun(container: AppContainer, board: MatchBoard, tracks: Map<Long, Track>, onRetry: () -> Unit, onExit: () -> Unit) {
    val audio = rememberGameAudio()
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) } // bumps when the board changes
    var seconds by remember { mutableIntStateOf(0) }
    var started by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Int, Int?>?>(null) } // score to previous best
    var lastMatch by remember { mutableStateOf<Track?>(null) }
    val snippet = remember { mutableStateOf<Job?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { audio.pause() }
    LaunchedEffect(started) {
        if (!started) return@LaunchedEffect
        while (!board.finished) {
            delay(1000)
            seconds++
        }
    }

    fun flip(i: Int) {
        started = true
        when (val r = board.flip(i)) {
            is FlipResult.Match -> {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                val track = tracks[board.cards[r.a]]
                lastMatch = track
                if (track != null) {
                    snippet.value?.cancel()
                    snippet.value = scope.launch { audio.snippet(track, 3_000) }
                }
                if (board.finished) {
                    scope.launch {
                        delay(900)
                        audio.pause()
                        val score = MatchBoard.score(board.pairs, board.moves, seconds) + board.bestStreak * 50
                        val best = container.save(Game.COVER_MATCH, score, board.pairs.toFloat() / board.moves.coerceAtLeast(1), board.bestStreak)
                        result = score to best
                    }
                }
            }
            is FlipResult.Miss -> {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                scope.launch {
                    delay(850)
                    board.hideMiss()
                    version++
                }
            }
            else -> {}
        }
        version++
    }

    val r = result
    if (r != null) {
        val (score, best) = r
        ResultsPanel(
            headline = "All pairs found",
            big = formatScore(score),
            stats =
                listOf(
                    "Moves" to "${board.moves} (best possible ${board.pairs})",
                    "Time" to "${seconds}s",
                    "Best streak" to "${board.bestStreak}",
                ),
            newBest = best != null && score > best,
            onRetry = onRetry,
            onDone = onExit,
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("PAIRS", style = MonoSmall, color = colors.onSurfaceVariant)
                Text("${board.pairsFound.also { version }}/${board.pairs}", fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("MOVES · TIME", style = MonoSmall, color = colors.onSurfaceVariant)
                Text("${board.moves} · ${seconds}s", fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(16.dp))
        val rows = board.cards.size / 4
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
            for (row in 0 until rows) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (col in 0 until 4) {
                        val i = row * 4 + col
                        Box(Modifier.weight(1f)) {
                            MatchCard(
                                track = tracks[board.cards[i]],
                                up = version.let { board.isUp(i) },
                                matched = board.isMatched(i),
                                onClick = { flip(i) },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            lastMatch?.let { "Matched: ${it.title}" } ?: if (!started) "Flip two cards. Find each track's pair; a match plays a few seconds of it." else " ",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MatchCard(track: Track?, up: Boolean, matched: Boolean, onClick: () -> Unit) {
    val rotation by animateFloatAsState(if (up) 180f else 0f, tween(320), label = "flip")
    val pop = remember { Animatable(1f) }
    LaunchedEffect(matched) {
        if (matched) {
            pop.animateTo(1.08f, tween(120))
            pop.animateTo(1f, tween(200))
        }
    }
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Box(
        Modifier.fillMaxWidth()
            .aspectRatio(0.8f)
            .graphicsLayer {
                rotationY = rotation
                cameraDistance = 12f * density
                scaleX = pop.value
                scaleY = pop.value
            }
            .clickable(enabled = !up, onClick = onClick)
    ) {
        if (rotation <= 90f) {
            // Back.
            Box(
                Modifier.fillMaxSize().background(colors.onSurface, shape).padding(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("T", fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = colors.surface)
            }
        } else {
            // Front, un-mirrored.
            Column(
                Modifier.fillMaxSize()
                    .graphicsLayer { rotationY = 180f; alpha = if (matched) 0.55f else 1f }
                    .border(BorderStroke(1.dp, if (matched) colors.outlineVariant else colors.onSurface), shape)
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CoverImage(track?.coverPath, Modifier.weight(1f, fill = false).fillMaxWidth(), shape = MaterialTheme.shapes.small, iconSize = 18.dp)
                Spacer(Modifier.height(4.dp))
                Text(track?.title ?: "?", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Title Scramble
// ---------------------------------------------------------------------------------------------

const val SCRAMBLE_MIN_ROUNDS = 3

@Composable
fun TitleScrambleScreen(container: AppContainer, onExit: () -> Unit) {
    val library = rememberPlayableLibrary(container)
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { container.player.pause() }
    GameScaffold(title = Game.SCRAMBLE.title, onClose = onExit) {
        val lib = library
        val rounds = remember(lib, attempt) { lib?.let { Scramble.rounds(it, Random(System.nanoTime())) } }
        when {
            rounds == null -> CenterMessage("Mixing up letters…", busy = true)
            rounds.size < SCRAMBLE_MIN_ROUNDS ->
                CenterMessage(
                    "Not enough words",
                    "Title Scramble needs $SCRAMBLE_MIN_ROUNDS tracks with a 4–9 letter word in the title or artist.",
                    action = "Back" to onExit,
                )
            else -> key(attempt) { ScrambleRun(container, rounds, onRetry = { attempt++ }, onExit = onExit) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScrambleRun(container: AppContainer, rounds: List<ScrambleRound>, onRetry: () -> Unit, onExit: () -> Unit) {
    val audio = rememberGameAudio()
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var index by remember { mutableIntStateOf(0) }
    val placed = remember { mutableStateListOf<Int>() }
    var elapsed by remember { mutableLongStateOf(0L) }
    var outcome by remember { mutableStateOf<Int?>(null) } // points, or -1 for time up/skip
    var score by remember { mutableIntStateOf(0) }
    var solved by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }
    var bestStreak by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Int?>(null) }
    var done by remember { mutableStateOf(false) }
    val wobble = remember { Animatable(0f) }
    val showHint by remember { derivedStateOf { elapsed > HINT_AFTER_MS } }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { audio.pause() }

    val round = rounds[index]

    LaunchedEffect(index) {
        placed.clear()
        outcome = null
        elapsed = 0
        val start0 = if (round.track.durationMs > 20_000) (round.track.durationMs * 0.3).toLong() else 0L
        audio.load(round.track.filePath, start0)
        audio.play()
        val start = SystemClock.uptimeMillis()
        while (outcome == null) {
            withFrameMillis { }
            elapsed = SystemClock.uptimeMillis() - start
            if (elapsed >= Scramble.ROUND_MS) outcome = -1
        }
        if (outcome == -1) streak = 0
        delay(1600)
        if (index + 1 < rounds.size) {
            index++
        } else {
            audio.pause()
            done = true
            scope.launch {
                result = container.save(Game.SCRAMBLE, score, solved.toFloat() / rounds.size, bestStreak)
            }
        }
    }

    fun check() {
        val guess = placed.joinToString("") { round.tiles[it].toString() }
        if (guess == round.word) {
            val pts = Scramble.points(elapsed, round.word.length) + 50 * streak
            score += pts
            solved++
            streak++
            bestStreak = maxOf(bestStreak, streak)
            outcome = pts
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            scope.launch {
                wobble.snapTo(0f)
                for (x in listOf(14f, -12f, 9f, -6f, 3f, 0f)) wobble.animateTo(x, tween(45))
                placed.clear()
            }
        }
    }

    if (done) {
        val best = result
        ResultsPanel(
            headline = Game.SCRAMBLE.title,
            big = "$solved/${rounds.size}",
            stats = listOf("Score" to formatScore(score), "Best streak" to "$bestStreak", "Rounds" to "${rounds.size}"),
            newBest = best != null && score > best && score > 0,
            onRetry = onRetry,
            onDone = onExit,
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().height(2.dp).drawBehind {
                drawRect(colors.outlineVariant)
                val left = if (outcome == null) 1f - elapsed.toFloat() / Scramble.ROUND_MS else 0f
                drawRect(colors.onSurface, size = Size(size.width * left.coerceIn(0f, 1f), size.height))
            }
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ROUND ${index + 1}/${rounds.size}", style = MonoSmall, color = colors.onSurfaceVariant)
                Text(formatScore(score), fontFamily = GeistMono, fontSize = 30.sp, fontWeight = FontWeight.Medium)
            }
            if (streak >= 2) Text("STREAK $streak", style = MonoSmall)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val o = outcome
            Text(
                when {
                    o == null -> "Unscramble a word from what's playing"
                    o < 0 -> "It was ${round.word}"
                    else -> "+$o"
                },
                style = if (o != null && o >= 0) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.bodyMedium,
                fontFamily = if (o != null && o >= 0) GeistMono else null,
                color = if (o == null) colors.onSurfaceVariant else colors.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            // Answer slots.
            Row(
                Modifier.graphicsLayer { translationX = wobble.value * density },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (slot in round.word.indices) {
                    val tile = placed.getOrNull(slot)
                    val revealed = o != null
                    LetterBox(
                        letter = if (revealed) round.word[slot] else tile?.let { round.tiles[it] },
                        filled = tile != null || revealed,
                        onClick = {
                            if (o == null && tile != null) while (placed.size > slot) placed.removeAt(placed.lastIndex)
                        },
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
            // Tiles.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                round.tiles.forEachIndexed { i, ch ->
                    val used = i in placed
                    LetterBox(
                        letter = ch,
                        filled = !used,
                        tile = true,
                        onClick = {
                            if (o == null && !used) {
                                placed += i
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                if (placed.size == round.word.length) check()
                            }
                        },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                if (o != null) "${round.track.title} — ${round.track.artist}"
                else if (showHint) "Hint: ${if (round.track.title.uppercase().contains(round.word)) "by ${round.track.artist}" else round.track.title}"
                else " ",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { if (outcome == null) placed.clear() }) { Text("Clear") }
            OutlinedButton(
                onClick = { if (outcome == null) outcome = -1 },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 120.dp),
            ) { Text("Skip") }
        }
    }
}

@Composable
private fun LetterBox(letter: Char?, filled: Boolean, onClick: () -> Unit, tile: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val solid = tile && filled
    Box(
        Modifier.size(if (tile) 44.dp else 30.dp, if (tile) 48.dp else 40.dp)
            .then(if (solid) Modifier.background(colors.onSurface, shape) else Modifier.border(BorderStroke(1.dp, if (filled) colors.onSurface else colors.outlineVariant), shape))
            .clickable(enabled = letter != null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (letter != null && (filled || !tile)) {
            Text(
                letter.toString(),
                fontFamily = GeistMono,
                fontSize = if (tile) 20.sp else 18.sp,
                fontWeight = FontWeight.Medium,
                color = if (solid) colors.surface else colors.onSurface,
            )
        }
    }
}

private const val HINT_AFTER_MS = 12_000L
