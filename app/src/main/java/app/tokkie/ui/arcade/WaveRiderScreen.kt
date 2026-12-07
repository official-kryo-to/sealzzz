package app.tokkie.ui.arcade

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.data.db.GameScore
import app.tokkie.games.ObstacleKind
import app.tokkie.games.Onset
import app.tokkie.games.RiderCourse
import app.tokkie.games.RiderEvent
import app.tokkie.games.RiderSession
import app.tokkie.games.rememberGameAudio
import app.tokkie.stats.Game
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall
import kotlinx.coroutines.launch

private enum class RiderPhase { Countdown, Playing, Results }

/** Wave Rider: a one-tap runner whose blocks and orbs land exactly on the song's beats. */
@Composable
fun WaveRiderScreen(container: AppContainer, trackId: Long, onExit: () -> Unit) {
    val track by remember(trackId) { container.library.track(trackId) }.collectAsStateWithLifecycle(null)
    val beats = rememberBeats(container, track)
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { container.player.pause() }

    GameScaffold(title = "Wave Rider", onClose = onExit) {
        when (val b = beats) {
            BeatsState.Loading -> CenterMessage("Mapping the waves…", track?.title, busy = true)
            is BeatsState.Failed -> CenterMessage("Can't ride this one", b.message, action = "Back" to onExit)
            is BeatsState.Ready -> {
                val t = track ?: return@GameScaffold
                key(attempt) { RiderRun(container, t.id, t.title, t.filePath, b.onsets, onRetry = { attempt++ }, onExit = onExit) }
            }
        }
    }
}

@Composable
private fun RiderRun(
    container: AppContainer,
    trackId: Long,
    title: String,
    path: String,
    onsets: List<Onset>,
    onRetry: () -> Unit,
    onExit: () -> Unit,
) {
    val audio = rememberGameAudio()
    val session = remember { RiderSession(RiderCourse.build(onsets)) }
    val strong = remember(onsets) { onsets.filter { it.strength > 0.5f } }
    var phase by remember { mutableStateOf(RiderPhase.Countdown) }
    var paused by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(0L) }
    var completed by remember { mutableStateOf(false) }
    var previousBest by remember { mutableStateOf<Int?>(null) }
    var finalScore by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    LaunchedEffect(Unit) { audio.load(path) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (phase == RiderPhase.Playing) {
            paused = true
            audio.pause()
        }
    }
    BackHandler(enabled = phase == RiderPhase.Playing && !paused) {
        paused = true
        audio.pause()
    }

    fun finish(survived: Boolean) {
        if (phase == RiderPhase.Results) return
        audio.pause()
        completed = survived
        finalScore = session.score + if (survived) 500 * session.lives else 0
        phase = RiderPhase.Results
        scope.launch {
            previousBest =
                container.stats.saveScore(
                    GameScore(game = Game.WAVE_RIDER.id, trackId = trackId, score = finalScore, accuracy = session.accuracy, maxCombo = session.bestStreak)
                ) ?: -1
        }
    }

    LaunchedEffect(phase, paused) {
        if (phase != RiderPhase.Playing || paused) return@LaunchedEffect
        audio.play()
        while (true) {
            withFrameMillis { }
            now = audio.positionMs
            for (e in session.update(now)) {
                if (e is RiderEvent.Crashed) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
            if (!session.alive) {
                finish(survived = false)
                break
            }
            if (audio.isEnded || (session.resolvedCount == session.course.size && now > (session.course.lastOrNull()?.timeMs ?: 0) + 3000)) {
                finish(survived = true)
                break
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (phase == RiderPhase.Results) {
            val best = previousBest
            ResultsPanel(
                headline = if (completed) "$title · cleared" else "$title · wiped out",
                big = formatScore(finalScore),
                stats =
                    listOf(
                        "Blocks cleared" to "${session.cleared}/${session.blocksSeen}",
                        "Orbs caught" to "${session.orbs}/${session.orbsSeen}",
                        "Best streak" to "${session.bestStreak}",
                        "Lives left" to "${session.lives}",
                    ),
                newBest = best != null && finalScore > best && finalScore > 0,
                onRetry = onRetry,
                onDone = onExit,
            )
            return@Box
        }
        val colors = MaterialTheme.colorScheme
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    if (phase == RiderPhase.Playing && !paused && session.jump(audio.positionMs)) {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                }
            }
        ) {
            val t = now
            val groundY = size.height * 0.72f
            val peak = size.height * 0.30f
            val playerSize = 28.dp.toPx()
            val playerX = size.width * 0.22f
            val speed = size.width * 0.7f / 1000f // px per ms

            // Beat rings: every strong onset in the last 600 ms ripples out from the sky.
            for (o in strong) {
                val age = t - o.timeMs
                if (age < 0) break
                if (age > 600) continue
                val p = age / 600f
                drawCircle(
                    colors.onSurface.copy(alpha = (1f - p) * 0.25f * o.strength),
                    radius = size.minDimension * (0.1f + 0.5f * p),
                    center = Offset(size.width * 0.6f, size.height * 0.3f),
                    style = Stroke(2.dp.toPx()),
                )
            }

            // Ground, thicker for a moment on each strong beat.
            val pulse = strong.lastOrNull { it.timeMs <= t }?.let { ((200 - (t - it.timeMs)) / 200f).coerceIn(0f, 1f) } ?: 0f
            drawLine(colors.onSurface, Offset(0f, groundY), Offset(size.width, groundY), (1.5f + 2.5f * pulse).dp.toPx())

            // Obstacles.
            session.course.forEachIndexed { i, o ->
                val x = playerX + (o.timeMs - t) * speed
                if (x < -40 || x > size.width + 40) return@forEachIndexed
                val resolved = session.isResolved(i)
                when (o.kind) {
                    ObstacleKind.BLOCK -> {
                        val h = o.height * peak
                        val w = 22.dp.toPx()
                        val crashed = resolved && session.lastCrashAt == o.timeMs
                        val color = when {
                            crashed -> colors.error
                            resolved -> colors.onSurface.copy(alpha = 0.3f)
                            else -> colors.onSurface
                        }
                        drawRect(color, Offset(x - w / 2, groundY - h), Size(w, h))
                    }
                    ObstacleKind.ORB -> {
                        if (resolved && x < playerX + 4) return@forEachIndexed // caught or passed
                        val cy = groundY - o.height * peak - playerSize / 2
                        drawCircle(colors.onSurface, radius = 6.dp.toPx(), center = Offset(x, cy), style = Stroke(2.dp.toPx()))
                    }
                }
            }

            // Player: a square that flips over each jump and blinks after a crash.
            val h = session.heightAt(t)
            val blink = t - session.lastCrashAt in 0..700 && (t / 80) % 2 == 0L
            if (!blink) {
                val cy = groundY - h * peak - playerSize / 2
                rotate(degrees = 180f * session.jumpProgress(t), pivot = Offset(playerX, cy)) {
                    drawRect(colors.onSurface, Offset(playerX - playerSize / 2, cy - playerSize / 2), Size(playerSize, playerSize))
                }
            }
        }

        // HUD.
        @Suppress("UNUSED_VARIABLE") val frame = now
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(formatScore(session.score), fontFamily = GeistMono, fontSize = 30.sp, fontWeight = FontWeight.Medium)
                if (session.streak >= 2) Text("STREAK ${session.streak}", style = MonoSmall, color = colors.onSurfaceVariant)
            }
            repeat(3) { i ->
                Box(
                    Modifier.padding(start = 6.dp).size(10.dp).background(
                        if (i < session.lives) colors.onSurface else colors.outlineVariant
                    )
                )
            }
        }
        if (phase == RiderPhase.Countdown) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(220.dp)) { Countdown(onDone = { phase = RiderPhase.Playing }) }
                Spacer(Modifier.height(8.dp))
                Text("Tap to jump. Blocks land on the beat.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        if (paused) PausedOverlay(onResume = { paused = false }, onQuit = onExit)
    }
}
