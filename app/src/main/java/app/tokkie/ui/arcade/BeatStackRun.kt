package app.tokkie.ui.arcade

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tokkie.games.StackGame
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall
import kotlin.math.max
import kotlin.math.min

/** Beat Stack: a slab sweeps edge to edge, touching each edge on a beat. Tap to drop it on the tower. */
class BeatStackRun(setup: TrackGameSetup) : TrackGameRun() {
    private val grid = setup.grid
    private val game = StackGame(grid)
    private var now = 0L
    private var lastT = Long.MIN_VALUE
    private var cam = 0f
    private var deadAt = Long.MAX_VALUE
    private var dropFlashAt = Long.MIN_VALUE / 2
    private val perfectPop = Popup()
    private val pointsPop = Popup()
    private val beatPop = Popup()

    // Falling offcuts: fraction-of-width position, layer index and when they were cut.
    private val debrisLeft = FloatArray(10)
    private val debrisWidth = FloatArray(10)
    private val debrisLayer = IntArray(10)
    private val debrisAt = LongArray(10) { Long.MIN_VALUE / 2 }
    private val debrisSpin = FloatArray(10)
    private var debrisNext = 0

    private var layerPx = 0f
    private var baseY = 0f
    private var areaX = 0f
    private var areaW = 0f

    private val score = mutableIntStateOf(0)
    private val height = mutableIntStateOf(0)
    private val perfectRun = mutableIntStateOf(0)

    override val hint = "Tap to drop the slab. Line it up for PERFECT, drop on the beat for ×2."
    override val over get() = deadAt != Long.MAX_VALUE && now > deadAt + 1100

    override fun step(t: Long) {
        val dt = if (lastT == Long.MIN_VALUE) 0f else ((t - lastT).coerceIn(0, 100)) / 1000f
        lastT = t
        now = t
        // Camera eases up so the top of the tower stays mid-screen.
        val target = max(0f, (game.height + 3) * layerPx - (baseY * 0.55f))
        cam += (target - cam) * min(1f, dt * 7f)
    }

    private fun drop(t: Long) {
        if (game.over) return
        val top = game.layers.last()
        val sl = game.sliderLeft(t)
        val w = top.width
        val result = game.drop(t)
        val layerIndex = game.layers.size - 1 + (if (result.layer == null) 1 else 0)
        // Offcuts on either side.
        if (result.layer == null) {
            addDebris(sl, w, layerIndex, t)
            deadAt = t
            haptic(HapticFeedbackConstants.LONG_PRESS)
        } else if (!result.perfect) {
            if (sl < top.left) addDebris(sl, top.left - sl, layerIndex, t)
            if (sl + w > top.left + w) addDebris(top.left + w, sl - top.left, layerIndex, t)
        }
        if (result.layer != null) {
            dropFlashAt = t
            val cx = areaX + (result.layer.left + result.layer.width / 2) * areaW
            val y = baseY - layerIndex * layerPx + cam - 24 * px1
            if (result.perfect) {
                perfectPop.show(if (result.grew) "PERFECT · WIDER" else "PERFECT", t, cx, y - 26f, 15)
                particles.burst(t, cx, y + 24 * px1, 16, 380f, 450, 3f, upward = true)
                haptic(HapticFeedbackConstants.CLOCK_TICK)
            } else {
                haptic(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            pointsPop.show("+${result.points}", t, cx, y, 12)
            if (result.onBeat) beatPop.show("ON BEAT ×2", t, cx, y + 22f, 11)
        }
        score.intValue = game.score
        height.intValue = game.height
        perfectRun.intValue = game.perfectRun
    }

    private var px1 = 3f // one dp in pixels, from the last frame

    private fun addDebris(left: Float, width: Float, layer: Int, t: Long) {
        if (width <= 0f) return
        val i = debrisNext
        debrisNext = (debrisNext + 1) % debrisAt.size
        debrisLeft[i] = left
        debrisWidth[i] = width
        debrisLayer[i] = layer
        debrisAt[i] = t
        debrisSpin[i] = if (left < 0.5f) -1f else 1f
    }

    override suspend fun PointerInputScope.input(songTime: (Long) -> Long, live: () -> Boolean) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                synchronized(lock) {
                    for (change in event.changes) {
                        if (!change.changedToDown()) continue
                        change.consume()
                        if (live()) drop(songTime(change.uptimeMillis))
                    }
                }
            }
        }
    }

    override fun DrawScope.draw(t: Long, c: ColorScheme) {
        px1 = 1.dp.toPx()
        val w = size.width
        val h = size.height
        val fg = c.onSurface
        val accent = c.primary
        layerPx = 26.dp.toPx()
        baseY = h - 36.dp.toPx()
        areaX = 20.dp.toPx()
        areaW = w - areaX * 2
        val pulse = beatPulse(grid.fraction(t))
        fun yOf(layer: Int) = baseY - (layer + 1) * layerPx + cam

        // Floor markers every 10 floors.
        var m = 10
        while (true) {
            val y = yOf(m - 1)
            if (y < -layerPx) break
            if (y < h) {
                drawLine(c.outlineVariant, Offset(0f, y), Offset(w, y), 1.dp.toPx())
                with(labels) { label("$m", Offset(areaX / 2 + 4.dp.toPx(), y + 9.dp.toPx()), c.onSurfaceVariant, 10, bold = false) }
            }
            m += 10
        }
        // Edges flash on the beat: that's when the slab touches them.
        drawRect(accent, Offset(areaX - 3.dp.toPx(), 0f), Size(2.dp.toPx(), h), alpha = 0.12f + 0.6f * pulse)
        drawRect(accent, Offset(areaX + areaW + 1.dp.toPx(), 0f), Size(2.dp.toPx(), h), alpha = 0.12f + 0.6f * pulse)
        drawRect(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.18f * pulse), Color.Transparent), startX = 0f, endX = areaX + 24.dp.toPx()), Offset.Zero, Size(areaX + 24.dp.toPx(), h))
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.18f * pulse)), startX = w - areaX - 24.dp.toPx(), endX = w), Offset(w - areaX - 24.dp.toPx(), 0f), Size(areaX + 24.dp.toPx(), h))

        // Ground and tower (only the visible layers).
        val groundY = baseY + cam
        if (groundY < h) drawRect(fg, Offset(0f, groundY), Size(w, h - groundY), alpha = 0.06f)
        val layers = game.layers
        val firstVisible = max(0, ((cam - (h - baseY)) / layerPx).toInt() - 2)
        for (i in firstVisible until layers.size) {
            val y = yOf(i - 1) // layer 0 is the base and sits on the ground
            if (y > h) continue
            val l = layers[i]
            val shade = 0.55f + 0.45f * ((i % 10) / 9f)
            val gap = 1.dp.toPx()
            drawRect(lerp(fg, accent, (i % 10) / 12f), Offset(areaX + l.left * areaW, y + gap), Size(l.width * areaW, layerPx - gap), alpha = shade)
        }
        val flash = t - dropFlashAt
        if (flash in 0..220 && layers.size > 1) {
            val l = layers.last()
            drawRect(accent, Offset(areaX + l.left * areaW - 4.dp.toPx(), yOf(layers.size - 2) - 4.dp.toPx()), Size(l.width * areaW + 8.dp.toPx(), layerPx + 8.dp.toPx()), alpha = 0.6f * (1f - flash / 220f), style = Stroke(2.dp.toPx()))
        }

        // The moving slab.
        if (!game.over) {
            val sl = game.sliderLeft(t)
            val y = yOf(layers.size - 1)
            val near = grid.distanceToBeat(t) <= StackGame.ON_BEAT_MS
            drawRect(accent, Offset(areaX + sl * areaW - 4.dp.toPx(), y - 4.dp.toPx()), Size(game.width * areaW + 8.dp.toPx(), layerPx + 7.dp.toPx()), alpha = 0.2f)
            drawRect(fg, Offset(areaX + sl * areaW, y), Size(game.width * areaW, layerPx - 1.dp.toPx()))
            if (near) drawRect(accent, Offset(areaX + sl * areaW - 3.dp.toPx(), y - 3.dp.toPx()), Size(game.width * areaW + 6.dp.toPx(), layerPx + 5.dp.toPx()), alpha = 0.5f, style = Stroke(1.5f.dp.toPx()))
            // Where it would land.
            val top = layers.last()
            drawLine(c.outline, Offset(areaX + top.left * areaW, y + layerPx), Offset(areaX + top.left * areaW, y + layerPx * 0.5f), 1.dp.toPx())
            drawLine(c.outline, Offset(areaX + (top.left + top.width) * areaW, y + layerPx), Offset(areaX + (top.left + top.width) * areaW, y + layerPx * 0.5f), 1.dp.toPx())
        }

        // Offcuts fall and spin away.
        for (i in debrisAt.indices) {
            val age = t - debrisAt[i]
            if (age !in 0..1400) continue
            val s = age / 1000f
            val fall = 0.5f * 2600f * s * s
            val x = areaX + debrisLeft[i] * areaW
            val y = yOf(debrisLayer[i] - 1) + fall
            if (y > h) continue
            val dw = debrisWidth[i] * areaW
            rotate(debrisSpin[i] * s * 140f, Offset(x + dw / 2, y + layerPx / 2)) {
                drawRect(fg, Offset(x, y), Size(dw, layerPx - 1.dp.toPx()), alpha = (1f - age / 1400f) * 0.8f)
            }
        }

        with(particles) { draw(t, accent) }
        with(perfectPop) { draw(labels, t, accent, 700) }
        with(pointsPop) { draw(labels, t, c.onSurfaceVariant, 600) }
        with(beatPop) { draw(labels, t, fg, 650) }
        if (game.over) with(labels) { label("TOWER DOWN", Offset(w / 2, h * 0.3f), fg, 24) }
    }

    @Composable
    override fun BoxScope.Hud(c: ColorScheme) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("SCORE", style = MonoSmall, color = c.onSurfaceVariant)
                Text(formatScore(score.intValue), fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("FLOORS", style = MonoSmall, color = c.onSurfaceVariant)
                Text("${height.intValue}", fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                if (perfectRun.intValue >= 2) Text("PERFECT ×${perfectRun.intValue}", style = MonoSmall, color = c.onSurfaceVariant)
            }
        }
    }

    override fun result(completed: Boolean): RunResult =
        RunResult(
            headline = if (completed) "Built to the last beat" else "Tower down",
            big = "${game.height}",
            stats =
                listOf(
                    "Score" to formatScore(game.score),
                    "Floors" to "${game.height}",
                    "Best perfect run" to "${game.bestPerfectRun}",
                    "On-beat drops" to "${game.onBeatDrops}",
                    "Tempo" to "${grid.bpm} BPM",
                ),
            score = game.score,
            accuracy = if (game.height == 0) 0f else game.onBeatDrops.toFloat() / game.height,
            maxCombo = game.bestPerfectRun,
        )
}
