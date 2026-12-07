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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tokkie.games.Charts
import app.tokkie.games.Judgement
import app.tokkie.games.RhythmSession
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall

/** Beat Drop: notes fall in four lanes onto the line, placed on the beats Tokkie found in the track. */
class BeatDropRun(private val setup: TrackGameSetup) : TrackGameRun() {
    private val notes = Charts.beatDrop(setup.onsets, setup.difficulty, seed = setup.track.id * 31 + setup.difficulty.ordinal)
    private val session = RhythmSession(notes)
    private val fallMs = setup.difficulty.fallMs
    private val grid = setup.grid
    private val lastNoteMs = notes.lastOrNull()?.timeMs ?: 0L

    // Plain arrays: written from input and the frame loop, read only while drawing.
    private val held = IntArray(Charts.LANES)
    private val pressedAt = LongArray(Charts.LANES) { Long.MIN_VALUE / 2 }
    private val pointerLane = HashMap<Long, Int>()
    private val burstLane = IntArray(12)
    private val burstAt = LongArray(12) { Long.MIN_VALUE / 2 }
    private val burstKind = IntArray(12)
    private var burstNext = 0
    private var firstVisible = 0
    private var judgeText = ""
    private var judgeDetail = ""
    private var judgeAt = Long.MIN_VALUE / 2
    private var comboBreakAt = Long.MIN_VALUE / 2
    private var feverSince = Long.MIN_VALUE / 2
    private var now = 0L

    private val score = mutableIntStateOf(0)
    private val combo = mutableIntStateOf(0)
    private val multiplier = mutableIntStateOf(1)

    override val hint = "Tap the lanes as notes cross the line. Tap on the beat, not when you see it."
    override val over = false

    override fun done(t: Long) = session.finished && t > lastNoteMs + 1500

    override fun step(t: Long) {
        now = t
        val missed = session.update(t)
        if (missed > 0) {
            if (combo.intValue >= 10) comboBreakAt = t
            judgeText = "MISS"
            judgeDetail = ""
            judgeAt = t
        }
        syncHud(t)
    }

    private fun syncHud(t: Long) {
        if (session.combo >= FEVER && combo.intValue < FEVER) feverSince = t
        score.intValue = session.score
        combo.intValue = session.combo
        multiplier.intValue = session.multiplier
    }

    private fun press(lane: Int, t: Long) {
        pressedAt[lane] = t
        val hit = session.press(lane, t) ?: return
        val j = hit.second
        burstLane[burstNext] = lane
        burstAt[burstNext] = t
        burstKind[burstNext] = j.ordinal
        burstNext = (burstNext + 1) % burstAt.size
        judgeText = j.label.uppercase()
        val e = session.lastErrorMs
        judgeDetail = if (j == Judgement.PERFECT) "" else if (e < 0) "EARLY ${-e}" else "LATE $e"
        judgeAt = t
        haptic(if (j == Judgement.PERFECT) HapticFeedbackConstants.CLOCK_TICK else HapticFeedbackConstants.KEYBOARD_TAP)
        syncHud(t)
    }

    override suspend fun PointerInputScope.input(songTime: (Long) -> Long, live: () -> Boolean) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                for (change in event.changes) {
                    if (change.changedToDown()) {
                        val lane = (change.position.x / size.width * Charts.LANES).toInt().coerceIn(0, Charts.LANES - 1)
                        pointerLane[change.id.value] = lane
                        held[lane]++
                        if (live()) press(lane, songTime(change.uptimeMillis))
                        change.consume()
                    } else if (change.changedToUp()) {
                        pointerLane.remove(change.id.value)?.let { held[it] = (held[it] - 1).coerceAtLeast(0) }
                    }
                }
            }
        }
    }

    override fun DrawScope.draw(t: Long, c: ColorScheme) {
        val w = size.width
        val h = size.height
        val laneW = w / Charts.LANES
        val hitY = h * 0.84f
        val fg = c.onSurface
        val pulse = beatPulse(grid.fraction(t))
        val fever = session.combo >= FEVER
        val feverIn = if (fever) ((t - feverSince) / 400f).coerceIn(0f, 1f) else 0f

        // Fever: the playfield glows from the bottom and the edges beat.
        if (fever) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, fg.copy(alpha = 0.10f * feverIn + 0.06f * pulse)), startY = h * 0.3f, endY = h),
            )
            val edge = (3.dp.toPx() + 5.dp.toPx() * pulse) * feverIn
            drawRect(fg, Offset.Zero, Size(edge, h), alpha = 0.6f)
            drawRect(fg, Offset(w - edge, 0f), Size(edge, h), alpha = 0.6f)
        }

        // Beat lines scroll down with the notes: the grid you play to.
        val pxPerMs = hitY / fallMs
        var k = grid.indexAt(t - 200)
        while (true) {
            val bt = grid.beatTime(k)
            val y = hitY - (bt - t) * pxPerMs
            if (y < 0) break
            if (y <= h) drawLine(c.outlineVariant, Offset(0f, y), Offset(w, y), if (k % 4 == 0L) 1.5f.dp.toPx() else 0.75f.dp.toPx(), alpha = if (k % 4 == 0L) 0.9f else 0.45f)
            k++
        }

        // Lanes: dividers and a flash where you tap.
        for (i in 0 until Charts.LANES) {
            if (i > 0) drawLine(c.outlineVariant, Offset(i * laneW, 0f), Offset(i * laneW, h), 1.dp.toPx())
            val age = t - pressedAt[i]
            val a = (if (held[i] > 0) 0.10f else 0f) + (if (age in 0..180) 0.16f * (1f - age / 180f) else 0f)
            if (a > 0f) drawRect(Brush.verticalGradient(listOf(Color.Transparent, fg.copy(alpha = a)), startY = hitY * 0.35f, endY = hitY), Offset(i * laneW, 0f), Size(laneW, hitY))
        }

        // Hit line pulses on the beat.
        val lineW = 2.dp.toPx() + 2.dp.toPx() * pulse
        drawLine(fg, Offset(0f, hitY), Offset(w, hitY), lineW)
        for (i in 0 until Charts.LANES) {
            val cx = (i + 0.5f) * laneW
            val r = laneW * 0.32f
            val down = held[i] > 0
            drawRoundRect(
                fg,
                Offset(cx - r, hitY - 7.dp.toPx()),
                Size(r * 2, 14.dp.toPx()),
                CornerRadius(7.dp.toPx()),
                alpha = if (down) 0.9f else 0.18f + 0.12f * pulse,
                style = if (down) androidx.compose.ui.graphics.drawscope.Fill else Stroke(1.5f.dp.toPx()),
            )
        }

        // Notes.
        while (firstVisible < notes.size && notes[firstVisible].timeMs < t - 400) firstVisible++
        val noteH = 14.dp.toPx()
        val inset = 6.dp.toPx()
        var i = firstVisible
        while (i < notes.size) {
            val n = notes[i]
            val y = hitY - (n.timeMs - t) * pxPerMs
            if (y < -noteH) break
            val j = session.judgementOf(i)
            if (j == null || j == Judgement.MISS) {
                val missed = j == Judgement.MISS
                drawRoundRect(
                    if (missed) c.outline else fg,
                    Offset(n.lane * laneW + inset, y - noteH / 2),
                    Size(laneW - inset * 2, noteH),
                    CornerRadius(4.dp.toPx()),
                    alpha = if (missed) 0.35f else 1f,
                )
            }
            i++
        }

        // Hit bursts.
        for (b in burstAt.indices) {
            val age = t - burstAt[b]
            if (age !in 0..300) continue
            val p = age / 300f
            val cx = (burstLane[b] + 0.5f) * laneW
            val perfect = burstKind[b] == Judgement.PERFECT.ordinal
            drawCircle(fg, radius = laneW * (0.25f + 0.45f * p), center = Offset(cx, hitY), alpha = (1f - p) * (if (perfect) 0.9f else 0.5f), style = Stroke((if (perfect) 3f else 1.5f).dp.toPx() * (1f - p) + 0.5f))
            if (perfect && age < 90) drawRect(fg, Offset(burstLane[b] * laneW, hitY - 2.dp.toPx()), Size(laneW, 4.dp.toPx()), alpha = 1f - age / 90f)
        }

        // Judgement and timing.
        val jAge = t - judgeAt
        if (jAge in 0..550) {
            val p = jAge / 550f
            val scale = if (jAge < 80) 22 else 20
            with(labels) {
                label(judgeText, Offset(w / 2, hitY - h * 0.22f - 10.dp.toPx() * p), fg, scale, alpha = 1f - p * p)
                if (judgeDetail.isNotEmpty()) label(judgeDetail + " MS", Offset(w / 2, hitY - h * 0.22f + 20.dp.toPx() - 10.dp.toPx() * p), c.onSurfaceVariant, 11, alpha = 1f - p)
            }
        }
        val bAge = t - comboBreakAt
        if (bAge in 0..700) with(labels) { label("COMBO BROKEN", Offset(w / 2, h * 0.3f), c.onSurfaceVariant, 12, alpha = 1f - bAge / 700f) }
        if (fever) with(labels) { label("FEVER", Offset(w / 2, h * 0.06f), fg, 13 + (pulse * 3).toInt(), alpha = feverIn) }
    }

    @Composable
    override fun BoxScope.Hud(c: ColorScheme) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("SCORE", style = MonoSmall, color = c.onSurfaceVariant)
                Text(formatScore(score.intValue), fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("COMBO", style = MonoSmall, color = c.onSurfaceVariant)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${combo.intValue}", fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.Medium)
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
