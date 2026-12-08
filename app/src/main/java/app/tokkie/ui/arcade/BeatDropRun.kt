package app.tokkie.ui.arcade

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tokkie.games.Charts
import app.tokkie.games.Judgement
import app.tokkie.games.NoteKind
import app.tokkie.games.RhythmSession
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall
import kotlin.math.hypot

/**
 * Beat Drop: notes fall in four lanes onto the line, placed on the beats Tokkie found in the track.
 * Tap notes are tapped, hold notes held to their end, arrow notes swiped (any direction).
 */
class BeatDropRun(private val setup: TrackGameSetup) : TrackGameRun() {
    private val notes = Charts.beatDrop(setup.onsets, setup.difficulty, seed = setup.track.id * 31 + setup.difficulty.ordinal)
    private val session = RhythmSession(notes)
    private val fallMs = setup.difficulty.fallMs
    private val grid = setup.grid
    private val lastNoteMs = notes.maxOfOrNull { it.endMs } ?: 0L

    private class Finger(val lane: Int, val downT: Long, val x: Float, val y: Float, var waitingForSwipe: Boolean, var holding: Boolean)

    private val fingers = HashMap<Long, Finger>()
    private val held = IntArray(Charts.LANES)
    private val pressedAt = LongArray(Charts.LANES) { Long.MIN_VALUE / 2 }
    private val burstLane = IntArray(16)
    private val burstAt = LongArray(16) { Long.MIN_VALUE / 2 }
    private val burstKind = IntArray(16)
    private var burstNext = 0
    private var firstVisible = 0
    private var judgeText = ""
    private var judgeDetail = ""
    private var judgeAt = Long.MIN_VALUE / 2
    private var comboBreakAt = Long.MIN_VALUE / 2
    private var feverSince = Long.MIN_VALUE / 2
    private var lastSparkAt = 0L
    private var laneW = 1f
    private var hitY = 1f
    private var swipePx = 60f

    private val score = mutableIntStateOf(0)
    private val combo = mutableIntStateOf(0)
    private val multiplier = mutableIntStateOf(1)

    override val hint = "Tap notes on the line. Keep holding long notes. Swipe the arrows."
    override val over = false

    override fun done(t: Long) = session.finished && t > lastNoteMs + 1500

    override fun step(t: Long) {
        val missed = session.update(t)
        if (missed > 0) {
            if (combo.intValue >= 10) comboBreakAt = t
            judgeText = "MISS"
            judgeDetail = ""
            judgeAt = t
        }
        // Sparks off notes being held.
        if (t - lastSparkAt > 45) {
            lastSparkAt = t
            for (lane in 0 until Charts.LANES) {
                if (session.heldNote(lane) != null) particles.burst(t, (lane + 0.5f) * laneW, hitY, 2, 260f, 380, 2.5f, upward = true)
            }
        }
        syncHud(t)
    }

    private fun syncHud(t: Long) {
        if (session.combo >= FEVER && combo.intValue < FEVER) feverSince = t
        score.intValue = session.score
        combo.intValue = session.combo
        multiplier.intValue = session.multiplier
    }

    private fun judged(lane: Int, t: Long, j: Judgement) {
        burstLane[burstNext] = lane
        burstAt[burstNext] = t
        burstKind[burstNext] = j.ordinal
        burstNext = (burstNext + 1) % burstAt.size
        judgeText = j.label.uppercase()
        val e = session.lastErrorMs
        judgeDetail = if (j == Judgement.PERFECT) "" else if (e < 0) "EARLY ${-e}" else "LATE $e"
        judgeAt = t
        if (j == Judgement.PERFECT) particles.burst(t, (lane + 0.5f) * laneW, hitY, 10, 520f, 420, 3f, upward = true)
        haptic(if (j == Judgement.PERFECT) HapticFeedbackConstants.CLOCK_TICK else HapticFeedbackConstants.KEYBOARD_TAP)
        syncHud(t)
    }

    override suspend fun PointerInputScope.input(songTime: (Long) -> Long, live: () -> Boolean) {
        swipePx = 26.dp.toPx()
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                synchronized(lock) {
                    for (change in event.changes) {
                        val id = change.id.value
                        when {
                            change.changedToDown() -> {
                                change.consume()
                                val lane = (change.position.x / size.width * Charts.LANES).toInt().coerceIn(0, Charts.LANES - 1)
                                held[lane]++
                                val t = songTime(change.uptimeMillis)
                                pressedAt[lane] = t
                                val f = Finger(lane, t, change.position.x, change.position.y, waitingForSwipe = false, holding = false)
                                fingers[id] = f
                                if (!live()) continue
                                if (session.flickNear(lane, t)) {
                                    f.waitingForSwipe = true
                                } else {
                                    session.press(lane, t)?.let { (_, j) ->
                                        judged(lane, t, j)
                                        f.holding = session.heldNote(lane) != null
                                    }
                                }
                            }
                            change.changedToUp() -> {
                                val f = fingers.remove(id) ?: continue
                                held[f.lane] = (held[f.lane] - 1).coerceAtLeast(0)
                                if (f.holding && live()) {
                                    val t = songTime(change.uptimeMillis)
                                    when (session.release(f.lane, t)) {
                                        true -> particles.burst(t, (f.lane + 0.5f) * laneW, hitY, 12, 420f, 450, 3f, upward = true)
                                        false -> {
                                            judgeText = "HOLD BROKEN"
                                            judgeDetail = ""
                                            judgeAt = t
                                        }
                                        null -> {}
                                    }
                                    syncHud(t)
                                }
                            }
                            change.pressed -> {
                                val f = fingers[id] ?: continue
                                if (f.waitingForSwipe && hypot(change.position.x - f.x, change.position.y - f.y) > swipePx) {
                                    f.waitingForSwipe = false
                                    if (live()) session.press(f.lane, f.downT, flick = true)?.let { (_, j) -> judged(f.lane, f.downT, j) }
                                }
                                change.consume()
                            }
                        }
                    }
                }
            }
        }
    }

    override fun DrawScope.draw(t: Long, c: ColorScheme) {
        val w = size.width
        val h = size.height
        laneW = w / Charts.LANES
        hitY = h * 0.84f
        val fg = c.onSurface
        val accent = c.primary
        val pulse = beatPulse(grid.fraction(t))
        val fever = session.combo >= FEVER
        val feverIn = if (fever) ((t - feverSince) / 400f).coerceIn(0f, 1f) else 0f

        // Glow from the hit line, beating; stronger in fever.
        drawRect(
            Brush.verticalGradient(
                listOf(Color.Transparent, accent.copy(alpha = 0.05f + 0.07f * pulse + 0.12f * feverIn)),
                startY = h * 0.35f,
                endY = hitY,
            ),
            Offset.Zero,
            Size(w, hitY),
        )
        if (fever) {
            val edge = (3.dp.toPx() + 5.dp.toPx() * pulse) * feverIn
            drawRect(accent, Offset.Zero, Size(edge, h), alpha = 0.8f)
            drawRect(accent, Offset(w - edge, 0f), Size(edge, h), alpha = 0.8f)
        }

        // Beat lines scroll down with the notes: the grid you play to.
        val pxPerMs = hitY / fallMs
        var k = grid.indexAt(t - 200)
        while (true) {
            val y = hitY - (grid.beatTime(k) - t) * pxPerMs
            if (y < 0) break
            if (y <= h) {
                val bar = k % 4 == 0L
                drawLine(if (bar) c.outline else c.outlineVariant, Offset(0f, y), Offset(w, y), if (bar) 1.5f.dp.toPx() else 0.75f.dp.toPx())
            }
            k++
        }

        // Lanes: dividers and a flash where you touch.
        for (i in 0 until Charts.LANES) {
            if (i > 0) drawLine(c.outlineVariant, Offset(i * laneW, 0f), Offset(i * laneW, h), 1.dp.toPx())
            val age = t - pressedAt[i]
            val a = (if (held[i] > 0) 0.12f else 0f) + (if (age in 0..180) 0.22f * (1f - age / 180f) else 0f)
            if (a > 0f) drawRect(Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = a)), startY = hitY * 0.3f, endY = hitY), Offset(i * laneW, 0f), Size(laneW, hitY))
        }

        // Hit line and receptors.
        drawLine(accent, Offset(0f, hitY), Offset(w, hitY), 10.dp.toPx(), alpha = 0.12f + 0.15f * pulse)
        drawLine(fg, Offset(0f, hitY), Offset(w, hitY), 2.dp.toPx() + 1.5f.dp.toPx() * pulse)
        for (i in 0 until Charts.LANES) {
            val cx = (i + 0.5f) * laneW
            val r = laneW * 0.32f
            val down = held[i] > 0
            drawRoundRect(
                if (down) accent else fg,
                Offset(cx - r, hitY - 7.dp.toPx()),
                Size(r * 2, 14.dp.toPx()),
                CornerRadius(7.dp.toPx()),
                alpha = if (down) 0.95f else 0.2f + 0.15f * pulse,
                style = if (down) Fill else Stroke(1.5f.dp.toPx()),
            )
        }

        // Notes (hold bodies first so heads sit on top).
        while (firstVisible < notes.size && notes[firstVisible].endMs < t - 400) firstVisible++
        val noteH = 14.dp.toPx()
        val inset = 7.dp.toPx()
        var i = firstVisible
        while (i < notes.size) {
            val n = notes[i]
            val y = hitY - (n.timeMs - t) * pxPerMs
            if (y < -noteH) break
            val j = session.judgementOf(i)
            val x = n.lane * laneW + inset
            val nw = laneW - inset * 2
            if (n.kind == NoteKind.HOLD) {
                val holding = session.heldNote(n.lane) == i
                val headY = if (holding) hitY else y
                val endY = hitY - (n.endMs - t) * pxPerMs
                run {
                    val dead = j == Judgement.MISS || (j != null && !holding && t < n.endMs)
                    val top = endY.coerceAtLeast(-10f)
                    if (headY > top) {
                        drawRect(
                            if (dead) c.outline else accent,
                            Offset(x + nw * 0.3f, top),
                            Size(nw * 0.4f, headY - top),
                            alpha = if (dead) 0.3f else if (holding) 0.9f else 0.55f,
                        )
                        drawRoundRect(if (dead) c.outline else accent, Offset(x + nw * 0.2f, top - 3.dp.toPx()), Size(nw * 0.6f, 6.dp.toPx()), CornerRadius(3.dp.toPx()), alpha = if (dead) 0.3f else 0.9f)
                    }
                }
                if (j == null) drawNote(x, y, nw, noteH, fg, accent, glow = true)
                i++
                continue
            }
            if (j == null || j == Judgement.MISS) {
                val missed = j == Judgement.MISS
                if (n.kind == NoteKind.FLICK && !missed) drawFlick(x, y, nw, noteH, accent)
                else if (missed) drawRoundRect(c.outline, Offset(x, y - noteH / 2), Size(nw, noteH), CornerRadius(4.dp.toPx()), alpha = 0.35f)
                else drawNote(x, y, nw, noteH, fg, accent, glow = false)
            }
            i++
        }

        // Hit bursts.
        for (b in burstAt.indices) {
            val age = t - burstAt[b]
            if (age !in 0..320) continue
            val p = age / 320f
            val cx = (burstLane[b] + 0.5f) * laneW
            val perfect = burstKind[b] == Judgement.PERFECT.ordinal
            drawCircle(if (perfect) accent else fg, radius = laneW * (0.25f + 0.5f * p), center = Offset(cx, hitY), alpha = (1f - p) * (if (perfect) 0.9f else 0.5f), style = Stroke((if (perfect) 4f else 1.5f).dp.toPx() * (1f - p) + 0.5f))
            if (perfect && age < 110) drawRect(accent, Offset(burstLane[b] * laneW, hitY - 3.dp.toPx()), Size(laneW, 6.dp.toPx()), alpha = 1f - age / 110f)
        }
        with(particles) { draw(t, accent) }

        // Judgement and timing.
        val jAge = t - judgeAt
        if (jAge in 0..550) {
            val p = jAge / 550f
            val sizeSp = if (jAge < 80) 24 else 21
            val color = if (judgeText == "PERFECT") accent else fg
            with(labels) {
                label(judgeText, Offset(w / 2, hitY - h * 0.22f - 10.dp.toPx() * p), color, sizeSp, alpha = 1f - p * p)
                if (judgeDetail.isNotEmpty()) label("$judgeDetail MS", Offset(w / 2, hitY - h * 0.22f + 22.dp.toPx() - 10.dp.toPx() * p), c.onSurfaceVariant, 11, alpha = 1f - p)
            }
        }
        val bAge = t - comboBreakAt
        if (bAge in 0..700) with(labels) { label("COMBO BROKEN", Offset(w / 2, h * 0.3f), c.onSurfaceVariant, 12, alpha = 1f - bAge / 700f) }
        if (fever) with(labels) { label("FEVER", Offset(w / 2, h * 0.06f), accent, 13 + (pulse * 3).toInt(), alpha = feverIn) }
    }

    private fun DrawScope.drawNote(x: Float, y: Float, nw: Float, nh: Float, fg: Color, accent: Color, glow: Boolean) {
        drawRoundRect(accent, Offset(x - 3.dp.toPx(), y - nh / 2 - 3.dp.toPx()), Size(nw + 6.dp.toPx(), nh + 6.dp.toPx()), CornerRadius(7.dp.toPx()), alpha = if (glow) 0.45f else 0.22f)
        drawRoundRect(if (glow) accent else fg, Offset(x, y - nh / 2), Size(nw, nh), CornerRadius(4.dp.toPx()))
    }

    private val chevron = Path()

    private fun DrawScope.drawFlick(x: Float, y: Float, nw: Float, nh: Float, accent: Color) {
        drawRoundRect(accent, Offset(x, y - nh / 2), Size(nw, nh), CornerRadius(4.dp.toPx()), alpha = 0.25f, style = Stroke(2.dp.toPx()))
        val cx = x + nw / 2
        val s = nh * 0.9f
        chevron.reset()
        chevron.moveTo(cx - s, y + s * 0.35f)
        chevron.lineTo(cx, y - s * 0.45f)
        chevron.lineTo(cx + s, y + s * 0.35f)
        drawPath(chevron, accent, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    @Composable
    override fun BoxScope.Hud(c: ColorScheme) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("SCORE", style = MonoSmall, color = c.onSurfaceVariant)
                Text(formatScore(score.intValue), fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.Medium, color = c.onSurface)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("COMBO", style = MonoSmall, color = c.onSurfaceVariant)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${combo.intValue}", fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.Medium, color = if (combo.intValue >= FEVER) c.primary else c.onSurface)
                    if (multiplier.intValue > 1) {
                        Spacer(Modifier.width(6.dp))
                        Text("×${multiplier.intValue}", fontFamily = GeistMono, fontSize = 14.sp, color = c.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp))
                    }
                }
            }
        }
    }

    override fun result(completed: Boolean): RunResult {
        session.update(Long.MAX_VALUE)
        val c = session.counts
        return RunResult(
            headline = if (completed) "Track complete" else "Run ended",
            big = session.grade,
            stats =
                listOf(
                    "Score" to formatScore(session.score),
                    "Accuracy" to "${(session.accuracy * 100).toInt()}%",
                    "Max combo" to "${session.maxCombo}",
                    "Perfect · Great · Good · Miss" to "${c[0]} · ${c[1]} · ${c[2]} · ${c[3]}",
                    "Holds" to "${session.holdsDone} done · ${session.holdsBroken} broken",
                    "Tempo" to "${grid.bpm} BPM",
                ),
            score = session.score,
            accuracy = session.accuracy,
            maxCombo = session.maxCombo,
            syncChange = session.suggestedOffsetChange,
        )
    }

    private companion object {
        const val FEVER = 30
    }
}
