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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tokkie.games.Cell
import app.tokkie.games.Dir
import app.tokkie.games.SnakeGame
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

/** Beat Snake: the snake moves one cell per beat (or half beat). Swipe to turn; turns on the beat score extra. */
class BeatSnakeRun(setup: TrackGameSetup) : TrackGameRun() {
    private val grid = setup.grid
    private val game = SnakeGame(COLS, ROWS, Random(setup.track.id))
    private val baseStep: Long =
        grid.periodMs.let {
            var s = it
            while (s >= 520) s /= 2
            while (s < 260) s *= 2
            s
        }
    private var stepMs = baseStep
    private var level = 0
    private var nextStepAt = Long.MIN_VALUE
    private var lastStepAt = 0L
    private var prevBody: Array<Cell> = game.body.toTypedArray()
    private var now = 0L
    private var deadAt = Long.MAX_VALUE
    private var onBeatTurns = 0
    private var points = 0
    private var ateAt = Long.MIN_VALUE / 2
    private val popup = Popup()
    private var tapSide = 0
    private var tapAt = Long.MIN_VALUE / 2
    private var cell = 1f
    private var origin = Offset.Zero

    private val score = mutableIntStateOf(0)
    private val length = mutableIntStateOf(game.body.size)
    private val speed = mutableIntStateOf(1)

    override val hint = "Swipe to steer, or tap the left or right side to turn that way. Turn on the beat for bonus points."
    override val over get() = deadAt != Long.MAX_VALUE && now > deadAt + 1000

    override fun step(t: Long) {
        now = t
        if (nextStepAt == Long.MIN_VALUE || t - nextStepAt > 1000) {
            nextStepAt = grid.beatTime(grid.indexAt(t) + 1)
            lastStepAt = nextStepAt - stepMs
        }
        while (game.alive && t >= nextStepAt) {
            prevBody = game.body.toTypedArray()
            val s = game.step()
            lastStepAt = nextStepAt
            if (s.died) {
                deadAt = t
                haptic(HapticFeedbackConstants.LONG_PRESS)
                val h = cellCenter(game.head)
                particles.burst(t, h.x, h.y, 26, 520f, 650, 4f)
                break
            }
            if (s.ate) {
                points += 100 + 25 * level
                ateAt = t
                val h = cellCenter(game.head)
                particles.burst(t, h.x, h.y, 12, 320f, 420, 3f)
                popup.show("+${100 + 25 * level}", t, h.x, h.y - cell, 12)
                haptic(HapticFeedbackConstants.CLOCK_TICK)
                if (game.eaten % 12 == 0 && stepMs / 2 >= 140) {
                    stepMs /= 2
                    level++
                    popup.show("FASTER", t, origin.x + COLS * cell / 2, origin.y + ROWS * cell / 2, 20)
                }
            }
            nextStepAt += stepMs
        }
        score.intValue = points
        length.intValue = game.body.size
        speed.intValue = level + 1
    }

    private fun cellCenter(c: Cell) = Offset(origin.x + (c.x + 0.5f) * cell, origin.y + (c.y + 0.5f) * cell)

    private fun turn(d: Dir, t: Long) {
        if (!game.turn(d)) return
        if (grid.distanceToBeat(t) <= ON_BEAT_MS) {
            onBeatTurns++
            points += 15
            val h = cellCenter(game.head)
            popup.show("ON BEAT +15", t, h.x, h.y - cell * 1.2f, 11)
        }
    }

    override suspend fun PointerInputScope.input(songTime: (Long) -> Long, live: () -> Boolean) {
        val threshold = 22.dp.toPx()
        awaitPointerEventScope {
            var anchor: Offset? = null
            var swiped = false
            var downAt = 0L
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: continue
                synchronized(lock) {
                    when {
                        change.changedToDown() -> {
                            anchor = change.position
                            swiped = false
                            downAt = change.uptimeMillis
                        }
                        change.changedToUp() -> {
                            // A quick tap with no swipe: turn relative to where the snake is going.
                            if (!swiped && anchor != null && change.uptimeMillis - downAt < TAP_MS && live() && game.alive) {
                                val clockwise = change.position.x >= size.width / 2
                                turn(game.heading.turned(clockwise), songTime(downAt))
                                tapSide = if (clockwise) 1 else -1
                                tapAt = songTime(change.uptimeMillis)
                            }
                            anchor = null
                        }
                        change.pressed -> {
                            val a = anchor
                            if (a != null) {
                                val d = change.position - a
                                if (abs(d.x) >= threshold || abs(d.y) >= threshold) {
                                    val dir = if (abs(d.x) > abs(d.y)) (if (d.x > 0) Dir.RIGHT else Dir.LEFT) else (if (d.y > 0) Dir.DOWN else Dir.UP)
                                    if (live() && game.alive) turn(dir, songTime(change.uptimeMillis))
                                    swiped = true
                                    anchor = change.position // keep swiping to chain turns
                                }
                            }
                        }
                    }
                }
                change.consume()
            }
        }
    }

    override fun DrawScope.draw(t: Long, c: ColorScheme) {
        val fg = c.onSurface
        val accent = c.primary
        val top = 72.dp.toPx()
        cell = min(size.width / COLS, (size.height - top - 12.dp.toPx()) / ROWS)
        origin = Offset((size.width - cell * COLS) / 2, top)
        val pulse = beatPulse(grid.fraction(t))

        // Board with a dot on every cell; the frame beats.
        drawRect(fg, origin, Size(cell * COLS, cell * ROWS), alpha = 0.03f)
        for (y in 0 until ROWS) for (x in 0 until COLS) {
            drawCircle(c.outlineVariant, 1.dp.toPx(), Offset(origin.x + (x + 0.5f) * cell, origin.y + (y + 0.5f) * cell))
        }
        drawRect(accent, origin - Offset(4.dp.toPx(), 4.dp.toPx()), Size(cell * COLS + 8.dp.toPx(), cell * ROWS + 8.dp.toPx()), alpha = 0.12f * pulse, style = Stroke(8.dp.toPx()))
        drawRect(accent, origin, Size(cell * COLS, cell * ROWS), alpha = 0.3f + 0.5f * pulse, style = Stroke(1.dp.toPx() + 1.5f.dp.toPx() * pulse))
        val tapAge = t - tapAt
        if (tapAge in 0..220) {
            val x = if (tapSide < 0) 0f else size.width * 0.75f
            drawRect(Brush.horizontalGradient(listOf(accent.copy(alpha = if (tapSide < 0) 0.25f else 0f), accent.copy(alpha = if (tapSide < 0) 0f else 0.25f)), startX = x, endX = x + size.width * 0.25f), Offset(x, 0f), Size(size.width * 0.25f, size.height), alpha = 1f - tapAge / 220f)
        }

        // Food.
        val f = cellCenter(game.food)
        drawCircle(accent, cell * (0.6f + 0.2f * pulse), f, alpha = 0.15f)
        drawCircle(accent, cell * (0.22f + 0.1f * pulse), f)
        drawCircle(accent, cell * (0.3f + 0.25f * pulse), f, alpha = 0.4f * pulse, style = Stroke(1.5f.dp.toPx()))

        // Snake, slid smoothly between steps.
        val p = if (game.alive) ((t - lastStepAt).toFloat() / stepMs).coerceIn(0f, 1f) else 1f
        val body = game.body
        val seg = cell * 0.84f
        val dead = !game.alive
        val blink = dead && ((t - deadAt) / 100) % 2 == 0L
        for (i in body.indices.reversed()) {
            val cur = body[i]
            val prev = prevBody[min(i, prevBody.size - 1)]
            val x = prev.x + (cur.x - prev.x) * p
            val y = prev.y + (cur.y - prev.y) * p
            val cx = origin.x + (x + 0.5f) * cell
            val cy = origin.y + (y + 0.5f) * cell
            val s = if (i == 0) seg else seg * (0.92f - 0.25f * i / body.size)
            val alpha = if (i == 0) 1f else 0.95f - 0.45f * i / body.size
            if (!(blink && i == 0)) drawRoundRect(if (i == 0) fg else lerp(accent, fg, 0.15f + 0.6f * i / body.size), Offset(cx - s / 2, cy - s / 2), Size(s, s), CornerRadius(s * 0.3f), alpha = alpha)
        }
        val eatAge = t - ateAt
        if (eatAge in 0..200) {
            val h = cellCenter(game.head)
            drawCircle(accent, cell * (0.6f + eatAge / 200f), h, alpha = 0.6f * (1f - eatAge / 200f), style = Stroke(2.dp.toPx()))
        }
        with(particles) { draw(t, accent, gravity = 0f) }
        with(popup) { draw(labels, t, fg, 700) }
        if (dead) with(labels) { label("GAME OVER", Offset(size.width / 2, origin.y + cell * ROWS / 2), fg, 24) }
    }

    @Composable
    override fun BoxScope.Hud(c: ColorScheme) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("SCORE", style = MonoSmall, color = c.onSurfaceVariant)
                Text(formatScore(score.intValue), fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("LENGTH · SPEED", style = MonoSmall, color = c.onSurfaceVariant)
                Text("${length.intValue} · ${speed.intValue}", fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
        }
    }

    override fun result(completed: Boolean): RunResult =
        RunResult(
            headline = if (completed) "Survived the track" else "Game over",
            big = formatScore(points),
            stats =
                listOf(
                    "Food eaten" to "${game.eaten}",
                    "Length" to "${game.body.size}",
                    "On-beat turns" to "$onBeatTurns",
                    "Tempo" to "${grid.bpm} BPM · ${60_000 / baseStep} steps/min",
                ),
            score = points,
            accuracy = if (game.steps == 0) 0f else min(1f, game.eaten * 10f / game.steps),
            maxCombo = game.eaten,
        )

    private companion object {
        const val COLS = 12
        const val ROWS = 18
        const val ON_BEAT_MS = 90L
        const val TAP_MS = 250L
    }
}
