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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tokkie.games.DodgeCourse
import app.tokkie.games.DodgeEvent
import app.tokkie.games.DodgeGame
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Pulse Dodge: rings burst out of the centre so that they sweep over you exactly on the beat. Drag
 * left and right to slide around the circle into each ring's gap.
 */
class PulseDodgeRun(setup: TrackGameSetup) : TrackGameRun() {
    private val grid = setup.grid
    private val waves =
        DodgeCourse.build(setup.onsets, seed = setup.track.id).map { it.copy(spawnMs = it.spawnMs - (PLAYER_R * DodgeCourse.TRAVEL_MS).toLong()) }
    private val game = DodgeGame(waves)
    private val lastMs = waves.lastOrNull()?.let { it.spawnMs + DodgeCourse.TRAVEL_MS.toLong() } ?: 0L
    private var angle = (-PI / 2).toFloat()
    private var now = 0L
    private var deadAt = Long.MAX_VALUE
    private var firstWave = 0
    private var arenaR = 1f
    private var mid = Offset.Zero
    private val trail = FloatArray(10) { angle }
    private var trailNext = 0
    private val popup = Popup()
    @Volatile private var spin = 0

    private val score = mutableIntStateOf(0)
    private val lives = mutableIntStateOf(game.lives)
    private val streak = mutableIntStateOf(0)

    override val hint = "Hold the left or right side to spin, or drag to slide. Slip through the gaps on the beat."
    override val over get() = deadAt != Long.MAX_VALUE && now > deadAt + 900

    override fun done(t: Long) = game.judged == waves.size && t > lastMs

    override fun step(t: Long) {
        val dt = if (now == 0L) 0L else (t - now).coerceIn(0, 50)
        now = t
        if (spin != 0 && game.alive) angle = DodgeCourse.wrap(angle + spin * HOLD_SPEED * dt)
        trail[trailNext] = angle
        trailNext = (trailNext + 1) % trail.size
        for (e in game.update(t, PLAYER_R, angle)) {
            val p = playerPos()
            when (e) {
                is DodgeEvent.Passed ->
                    if (e.close) {
                        popup.show("CLOSE +50", t, p.x, p.y - 28f, 12)
                        particles.burst(t, p.x, p.y, 10, 300f, 420, 3f)
                        haptic(HapticFeedbackConstants.CLOCK_TICK)
                    }
                is DodgeEvent.Hit -> {
                    particles.burst(t, p.x, p.y, 24, 520f, 600, 4f)
                    haptic(HapticFeedbackConstants.LONG_PRESS)
                    if (!game.alive) deadAt = t
                }
            }
        }
        score.intValue = game.score
        lives.intValue = game.lives
        streak.intValue = game.streak
    }

    private fun playerPos() = Offset(mid.x + cos(angle) * arenaR * PLAYER_R, mid.y + sin(angle) * arenaR * PLAYER_R)

    override suspend fun PointerInputScope.input(songTime: (Long) -> Long, live: () -> Boolean) {
        val turnPerPx = (2 * PI / (size.width * 0.9f)).toFloat()
        val slop = viewConfiguration.touchSlop
        // Per finger: which side it holds (-1, +1), or 0 once it has started dragging.
        val sides = HashMap<Long, Int>()
        val travel = HashMap<Long, Float>()
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                synchronized(lock) {
                    for (change in event.changes) {
                        val id = change.id.value
                        if (!change.pressed) {
                            sides.remove(id)
                            travel.remove(id)
                            continue
                        }
                        change.consume()
                        if (change.changedToDown()) {
                            sides[id] = if (change.position.x < size.width / 2) -1 else 1
                            travel[id] = 0f
                            continue
                        }
                        val d = change.positionChange()
                        val moved = (travel[id] ?: 0f) + abs(d.x)
                        travel[id] = moved
                        if (moved > slop) {
                            sides[id] = 0
                            if (live() && game.alive) angle = DodgeCourse.wrap(angle + d.x * turnPerPx)
                        }
                    }
                    // The latest finger still holding a side wins.
                    spin = sides.values.lastOrNull { it != 0 } ?: 0
                }
            }
        }
    }

    override fun DrawScope.draw(t: Long, c: ColorScheme) {
        val w = size.width
        val h = size.height
        val fg = c.onSurface
        val accent = c.primary
        mid = Offset(w / 2, h * 0.52f)
        arenaR = min(w, h) * 0.46f
        val pulse = beatPulse(grid.fraction(t))
        val jolt = shake(t - game.lastHitAt, 12.dp.toPx())

        translate(jolt.x, jolt.y) {
            // Arena: a beating glow, the edge, the player's orbit, slow spokes.
            drawCircle(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.10f + 0.14f * pulse), Color.Transparent), center = mid, radius = arenaR * 1.1f),
                arenaR * 1.1f,
                mid,
            )
            drawCircle(c.outlineVariant, arenaR, mid, style = Stroke(1.dp.toPx()))
            drawCircle(c.outlineVariant, arenaR * PLAYER_R, mid, alpha = 0.6f, style = Stroke(1.dp.toPx()))
            val spokes = t / 4000f
            for (s in 0 until 12) {
                val a = spokes + s * (PI / 6).toFloat()
                drawLine(c.outlineVariant, mid + Offset(cos(a), sin(a)) * (arenaR * 0.2f), mid + Offset(cos(a), sin(a)) * arenaR, 0.75f.dp.toPx(), alpha = 0.35f)
            }

            // Rings.
            while (firstWave < waves.size && waves[firstWave].radiusAt(t) > 1.15f) firstWave++
            val stroke = 7.dp.toPx()
            var i = firstWave
            while (i < waves.size && waves[i].spawnMs <= t) {
                val wv = waves[i]
                val r = wv.radiusAt(t)
                if (r in 0.02f..1.15f) {
                    val gapDeg = Math.toDegrees(wv.gapWidth.toDouble()).toFloat()
                    val startDeg = Math.toDegrees((wv.gapCenter + wv.gapWidth / 2).toDouble()).toFloat()
                    val rr = r * arenaR
                    val fadeIn = (r / 0.25f).coerceIn(0f, 1f)
                    val fadeOut = if (r > 1f) 1f - (r - 1f) / 0.15f else 1f
                    val past = game.isResolved(i)
                    val danger = !past && r > PLAYER_R - 0.25f
                    drawArc(
                        if (danger) accent else fg,
                        startAngle = startDeg,
                        sweepAngle = 360f - gapDeg,
                        useCenter = false,
                        topLeft = mid - Offset(rr, rr),
                        size = Size(rr * 2, rr * 2),
                        alpha = fadeIn * fadeOut * (if (past) 0.35f else 1f),
                        style = Stroke(stroke * (0.4f + 0.6f * fadeIn), cap = StrokeCap.Round),
                    )
                }
                i++
            }

            // Core, beating.
            drawCircle(accent, arenaR * (0.07f + 0.04f * pulse), mid)
            drawCircle(accent, arenaR * (0.12f + 0.08f * pulse), mid, alpha = 0.35f * pulse, style = Stroke(2.dp.toPx()))

            // Player and trail.
            val pr = 8.dp.toPx()
            for (k in 1 until trail.size) {
                val a = trail[(trailNext - k + trail.size * 2) % trail.size]
                val pos = mid + Offset(cos(a), sin(a)) * (arenaR * PLAYER_R)
                drawCircle(accent, pr * (1f - k / trail.size.toFloat()), pos, alpha = 0.3f * (1f - k / trail.size.toFloat()))
            }
            val hitAge = t - game.lastHitAt
            val blink = hitAge in 0..DodgeGame.INVULNERABLE_MS && (hitAge / 90) % 2 == 0L
            if (game.alive && !blink) {
                val p = mid + Offset(cos(angle), sin(angle)) * (arenaR * PLAYER_R)
                drawCircle(accent, pr * 2.2f, p, alpha = 0.18f)
                drawCircle(fg, pr, p)
                drawCircle(accent, pr * 0.45f, p)
            }
            with(particles) { draw(t, accent, gravity = 0f) }
            with(popup) { draw(labels, t, fg) }
        }
        if (!game.alive) with(labels) { label("CAUGHT", Offset(w / 2, h * 0.12f), fg, 24) }
    }

    @Composable
    override fun BoxScope.Hud(c: ColorScheme) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("SCORE", style = MonoSmall, color = c.onSurfaceVariant)
                Text(formatScore(score.intValue), fontFamily = GeistMono, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                if (streak.intValue >= 5) Text("STREAK ${streak.intValue}", style = MonoSmall, color = c.onSurfaceVariant)
            }
            Lives(lives.intValue, 3, c)
        }
    }

    override fun result(completed: Boolean): RunResult =
        RunResult(
            headline = if (completed) "Untouchable" else "Caught by the beat",
            big = formatScore(game.score),
            stats =
                listOf(
                    "Rings dodged" to "${game.passed} / ${game.judged}",
                    "Close calls" to "${game.close}",
                    "Best streak" to "${game.bestStreak}",
                    "Tempo" to "${grid.bpm} BPM",
                ),
            score = game.score,
            accuracy = game.accuracy,
            maxCombo = game.bestStreak,
        )

    private companion object {
        const val PLAYER_R = 0.62f
        const val HOLD_SPEED = 0.0055f // radians per ms while a side is held
    }
}
