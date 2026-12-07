package app.tokkie.ui.arcade

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.tokkie.AppContainer
import app.tokkie.data.db.GameScore
import app.tokkie.data.db.Track
import app.tokkie.games.Quiz
import app.tokkie.games.QuizRound
import app.tokkie.games.rememberGameAudio
import app.tokkie.stats.Game
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Guess the Tok: short snippets from your own library, four choices, faster answers score more. */
@Composable
fun GuessScreen(container: AppContainer, onExit: () -> Unit) {
    val library by produceState<List<Track>?>(null) {
        value = container.library.allTracks.first().filter { File(it.filePath).exists() }
    }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { container.player.pause() }

    GameScaffold(title = "Guess the Tok", onClose = onExit) {
        val lib = library
        when {
            lib == null -> CenterMessage("Shuffling your library…", busy = true)
            lib.size < Quiz.MIN_TRACKS ->
                CenterMessage("Need at least ${Quiz.MIN_TRACKS} tracks", "You have ${lib.size}. Add a few more, then come back.", action = "Back" to onExit)
            else -> {
                val rounds = remember(attempt) { Quiz.rounds(lib, Random(System.nanoTime())) }
                key(attempt) { GuessRun(container, rounds, onRetry = { attempt++ }, onExit = onExit) }
            }
        }
    }
}

@Composable
private fun GuessRun(container: AppContainer, rounds: List<QuizRound>, onRetry: () -> Unit, onExit: () -> Unit) {
    val audio = rememberGameAudio()
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var index by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<Long?>(null) } // -1 = time ran out
    var elapsed by remember { mutableLongStateOf(0L) }
    var score by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }
    var bestStreak by remember { mutableIntStateOf(0) }
    var correct by remember { mutableIntStateOf(0) }
    var lastPoints by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }
    var previousBest by remember { mutableStateOf<Int?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { audio.pause() }

    fun answer(id: Long) {
        if (picked != null) return
        picked = id
        val right = id == rounds[index].answer.id
        lastPoints = Quiz.points(right, elapsed, streak)
        score += lastPoints
        if (right) {
            correct++
            streak++
            bestStreak = maxOf(bestStreak, streak)
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        } else {
            streak = 0
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    LaunchedEffect(index) {
        val round = rounds[index]
        picked = null
        elapsed = 0
        audio.load(round.answer.filePath, round.startMs)
        audio.play()
        val waitStart = SystemClock.uptimeMillis()
        while (!audio.player.isPlaying && SystemClock.uptimeMillis() - waitStart < 3_000) withFrameMillis { }
        val start = SystemClock.uptimeMillis()
        while (picked == null) {
            withFrameMillis { }
            elapsed = SystemClock.uptimeMillis() - start
            if (elapsed >= Quiz.SNIPPET_MS) picked = -1L
        }
        if (picked == -1L) streak = 0
        delay(1500)
        if (index + 1 < rounds.size) {
            index++
        } else {
            audio.pause()
            done = true
            scope.launch {
                previousBest =
                    container.stats.saveScore(
                        GameScore(game = Game.GUESS.id, trackId = null, score = score, accuracy = correct.toFloat() / rounds.size, maxCombo = bestStreak)
                    ) ?: -1
            }
        }
    }

    if (done) {
        val best = previousBest
        ResultsPanel(
            headline = "Guess the Tok",
            big = "$correct/${rounds.size}",
            stats = listOf("Score" to formatScore(score), "Best streak" to "$bestStreak", "Rounds" to "${rounds.size}"),
            newBest = best != null && score > best && score > 0,
            onRetry = onRetry,
            onDone = onExit,
        )
        return
    }

    val round = rounds[index]
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        // Time left.
        // Read in the draw phase only, so the countdown doesn't recompose the screen every frame.
        Box(
            Modifier.fillMaxWidth().height(2.dp).drawBehind {
                drawRect(colors.outlineVariant)
                val left = if (picked == null) 1f - elapsed.toFloat() / Quiz.SNIPPET_MS else 0f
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
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            if (picked == null) {
                Equalizer()
            } else {
                val right = picked == round.answer.id
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when {
                            picked == -1L -> "Time's up"
                            right -> "+$lastPoints"
                            else -> "Not quite"
                        },
                        fontFamily = GeistMono,
                        fontSize = 40.sp,
                        color = if (right) colors.onSurface else colors.error,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(round.answer.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            round.options.forEach { option ->
                val isAnswer = option.id == round.answer.id
                val reveal = picked != null
                val chosenWrong = reveal && picked == option.id && !isAnswer
                OutlinedButton(
                    onClick = { answer(option.id) },
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, if (chosenWrong) colors.error else if (reveal && isAnswer) colors.onSurface else colors.outline),
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            containerColor = if (reveal && isAnswer) colors.onSurface else colors.background,
                            contentColor = if (reveal && isAnswer) colors.surface else colors.onSurface,
                        ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(option.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            option.artist,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (reveal && isAnswer) colors.surface.copy(alpha = 0.7f) else colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Spacer(Modifier.height(4.dp))
    }
}

/** Five bars bouncing while the snippet plays. */
@Composable
private fun Equalizer() {
    val transition = rememberInfiniteTransition(label = "eq")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(96.dp)) {
        listOf(420, 300, 520, 360, 460).forEachIndexed { i, period ->
            val h by transition.animateFloat(
                initialValue = 0.2f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(period, delayMillis = i * 40), RepeatMode.Reverse),
                label = "bar$i",
            )
            Box(Modifier.width(14.dp).fillMaxHeight(h).background(MaterialTheme.colorScheme.onSurface, MaterialTheme.shapes.extraSmall))
        }
    }
}
