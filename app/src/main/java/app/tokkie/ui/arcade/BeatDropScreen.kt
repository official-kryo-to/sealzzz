package app.tokkie.ui.arcade

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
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
import app.tokkie.games.Charts
import app.tokkie.games.Difficulty
import app.tokkie.games.Judgement
import app.tokkie.games.RhythmSession
import app.tokkie.games.rememberGameAudio
import app.tokkie.stats.Game
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall
import kotlinx.coroutines.launch

private enum class Phase { Loading, Countdown, Playing, Results }

private data class Burst(val lane: Int, val at: Long, val judgement: Judgement)

/** Beat Drop: notes fall in four lanes, placed on the beats Tokkie found in the chosen track. */
@Composable
fun BeatDropScreen(container: AppContainer, trackId: Long, difficulty: Difficulty, onExit: () -> Unit) {
    val track by remember(trackId) { container.library.track(trackId) }.collectAsStateWithLifecycle(null)
    val beats = rememberBeats(container, track)
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { container.player.pause() }

    GameScaffold(title = "Beat Drop · ${difficulty.label}", onClose = onExit) {
        when (val b = beats) {
            BeatsState.Loading -> CenterMessage("Finding the beat…", track?.title, busy = true)
            is BeatsState.Failed -> CenterMessage("Can't play this one", b.message, action = "Back" to onExit)
            is BeatsState.Ready -> {
                val t = track ?: return@GameScaffold
                val notes = remember(b, attempt) { Charts.beatDrop(b.onsets, difficulty, seed = t.id * 31 + difficulty.ordinal) }
                androidx.compose.runtime.key(attempt) {
                    BeatDropRun(container, t.id, t.filePath, notes, difficulty, onRetry = { attempt++ }, onExit = onExit, title = t.title)
                }
            }
        }
    }
}

@Composable
private fun BeatDropRun(
    container: AppContainer,
    trackId: Long,
    path: String,
    notes: List<app.tokkie.games.Note>,
    difficulty: Difficulty,
    title: String,
    onRetry: () -> Unit,
    onExit: () -> Unit,
) {
    val audio = rememberGameAudio()
    val session = remember { RhythmSession(notes) }
    var phase by remember { mutableStateOf(Phase.Countdown) }
    var paused by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(1L) }
    val bursts = remember { mutableStateListOf<Burst>() }
    val pressed = remember { mutableStateListOf<Int>() }
    var lastJudgement by remember { mutableStateOf<Pair<Judgement, Long>?>(null) }
    var previousBest by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    LaunchedEffect(Unit) { audio.load(path) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (phase == Phase.Playing) {
            paused = true
            audio.pause()
        }
    }
    BackHandler(enabled = phase == Phase.Playing && !paused) {
        paused = true
        audio.pause()
    }

    fun finish() {
        if (phase == Phase.Results) return
        audio.pause()
        session.update(Long.MAX_VALUE)
        phase = Phase.Results
        scope.launch {
            previousBest =
                container.stats.saveScore(
                    GameScore(game = Game.BEAT_DROP.id, trackId = trackId, score = session.score, accuracy = session.accuracy, maxCombo = session.maxCombo)
                ) ?: -1
        }
    }

    LaunchedEffect(phase, paused) {
        if (phase != Phase.Playing || paused) return@LaunchedEffect
        audio.play()
        while (true) {
            withFrameMillis { }
            now = audio.positionMs
            if (audio.player.duration > 0) duration = audio.player.duration
            if (session.update(now) > 0) lastJudgement = Judgement.MISS to now
            bursts.removeAll { now - it.at > 400 }
            val lastNote = notes.lastOrNull()?.timeMs ?: 0
            if (audio.isEnded || (session.finished && now > lastNote + 2500)) {
                finish()
                break
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (phase) {
            Phase.Countdown, Phase.Playing, Phase.Loading -> {
                val colors = MaterialTheme.colorScheme
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        val lanes = HashMap<PointerId, Int>()
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                for (c in event.changes) {
                                    if (c.changedToDown()) {
                                        val lane = (c.position.x / (size.width / Charts.LANES.toFloat())).toInt().coerceIn(0, Charts.LANES - 1)
                                        lanes[c.id] = lane
                                        pressed += lane
                                        if (phase == Phase.Playing && !paused) {
                                            val hit = session.press(lane, audio.positionMs)
                                            if (hit != null) {
                                                bursts += Burst(lane, now, hit.second)
                                                lastJudgement = hit.second to now
                                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                            }
                                        }
                                        c.consume()
                                    } else if (c.changedToUp()) {
                                        lanes.remove(c.id)?.let { pressed.remove(it) }
                                    }
                                }
                            }
                        }
                    }
                ) {
                    val laneW = size.width / Charts.LANES
                    val hitY = size.height * 0.84f
                    val noteH = 14.dp.toPx()
                    val pad = 8.dp.toPx()
                    // Lanes and the hit line.
                    for (l in 0 until Charts.LANES) {
                        if (l in pressed) {
                            drawRect(colors.surfaceContainerHigh, Offset(l * laneW, 0f), Size(laneW, size.height))
                        }
                        if (l > 0) drawLine(colors.outlineVariant, Offset(l * laneW, 0f), Offset(l * laneW, size.height), 1.dp.toPx())
                    }
                    drawLine(colors.onSurface, Offset(0f, hitY), Offset(size.width, hitY), 2.dp.toPx())
                    for (l in 0 until Charts.LANES) {
                        val tl = Offset(l * laneW + pad, hitY + 12.dp.toPx())
                        val sz = Size(laneW - 2 * pad, size.height - hitY - 24.dp.toPx())
                        if (l in pressed) drawRoundRect(colors.onSurface, tl, sz, CornerRadius(6.dp.toPx()))
                        else drawRoundRect(colors.outline, tl, sz, CornerRadius(6.dp.toPx()), style = Stroke(1.dp.toPx()))
                    }
                    // Notes.
                    val t = now
                    val fall = difficulty.fallMs.toFloat()
                    for (i in notes.indices) {
                        val n = notes[i]
                        val dt = n.timeMs - t
                        if (dt > fall) break
                        if (dt < -600) continue
                        val j = session.judgementOf(i)
                        if (j != null && j != Judgement.MISS) continue
                        val y = hitY - dt / fall * hitY
                        val alpha = if (j == Judgement.MISS) 0.2f else 1f
                        drawRoundRect(
                            colors.onSurface.copy(alpha = alpha),
                            Offset(n.lane * laneW + pad, y - noteH / 2),
                            Size(laneW - 2 * pad, noteH),
                            CornerRadius(4.dp.toPx()),
                        )
                    }
                    // Hit bursts.
                    for (b in bursts) {
                        val p = ((t - b.at) / 400f).coerceIn(0f, 1f)
                        val cx = b.lane * laneW + laneW / 2
                        drawCircle(
                            colors.onSurface.copy(alpha = (1f - p) * 0.8f),
                            radius = laneW * 0.25f + laneW * 0.35f * p,
                            center = Offset(cx, hitY),
                            style = Stroke((if (b.judgement == Judgement.PERFECT) 3f else 1.5f).dp.toPx() * (1f - p) + 0.5f),
                        )
                    }
                    // Song progress.
                    drawLine(colors.outlineVariant, Offset(0f, 0f), Offset(size.width, 0f), 2.dp.toPx())
                    drawLine(colors.onSurface, Offset(0f, 0f), Offset(size.width * (t.toFloat() / duration).coerceIn(0f, 1f), 0f), 2.dp.toPx())
                }

                // HUD (reading `now` recomposes it every frame; session fields are plain values).
                @Suppress("UNUSED_VARIABLE") val frame = now
                Column(Modifier.align(Alignment.TopCenter).padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(formatScore(session.score), fontFamily = GeistMono, fontSize = 34.sp, fontWeight = FontWeight.Medium)
                    if (session.combo >= 2) {
                        Text("${session.combo} COMBO  ×${session.multiplier}", style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                lastJudgement?.let { (j, at) ->
                    val age = now - at
                    if (age in 0..700) {
                        Text(
                            j.label.uppercase(),
                            fontFamily = GeistMono,
                            fontSize = 22.sp,
                            color = if (j == Judgement.MISS) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.align(Alignment.Center).padding(bottom = 80.dp),
                        )
                    }
                }
                if (phase == Phase.Countdown) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.height(220.dp)) { Countdown(onDone = { phase = Phase.Playing }) }
                        Spacer(Modifier.height(8.dp))
                        Text("Tap the lanes as notes cross the line", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (paused) {
                    PausedOverlay(
                        onResume = { paused = false },
                        onQuit = onExit,
                    )
                }
            }
            Phase.Results -> {
                val best = previousBest
                ResultsPanel(
                    headline = title,
                    big = session.grade,
                    stats =
                        listOf(
                            "Score" to formatScore(session.score),
                            "Accuracy" to "${(session.accuracy * 100).toInt()}%",
                            "Max combo" to "${session.maxCombo}",
                            "Perfect · Great · Good · Miss" to
                                Judgement.entries.joinToString(" · ") { "${session.counts[it.ordinal]}" },
                        ),
                    newBest = best != null && session.score > best && session.score > 0,
                    onRetry = onRetry,
                    onDone = onExit,
                )
            }
        }
    }
}
