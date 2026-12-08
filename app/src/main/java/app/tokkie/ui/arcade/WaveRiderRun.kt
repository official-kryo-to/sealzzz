package app.tokkie.ui.arcade

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tokkie.games.ObstacleKind
import app.tokkie.games.RiderCourse
import app.tokkie.games.RiderEvent
import app.tokkie.games.RiderSession
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall

/** Wave Rider: the track scrolls in from the right; blocks land on the kick, orbs float on the groove. */
class WaveRiderRun(private val setup: TrackGameSetup) : TrackGameRun() {
    private val course = RiderCourse.build(setup.onsets)
    private val session = RiderSession(course)
    private val onsets = setup.onsets
    private val grid = setup.grid
    private val lastMs = course.lastOrNull()?.timeMs ?: 0L
    private val caughtFlags = BooleanArray(course.size)
    private var firstObstacle = 0
    private var firstOnset = 0
    private var deadAt = Long.MAX_VALUE
    private var lastJumpAt = Long.MIN_VALUE / 2
    private val popup = Popup()
    private var px = 0f
    private var groundY = 0f
    private var peakPx = 0f
    private var msToPx = 0f

    private val score = mutableIntStateOf(0)
    private val lives = mutableIntStateOf(session.lives)
    private val streak = mutableIntStateOf(0)

    override val hint = "Tap or swipe up to jump. Swipe down mid-air to slam back to the ground."
    override val over get() = deadAt != Long.MAX_VALUE && now > deadAt + 900
    private var now = 0L
    private var slamAt = Long.MIN_VALUE / 2

    override fun done(t: Long) = session.resolvedCount == course.size && t > lastMs + 1200

    override fun step(t: Long) {
        now = t
        for (e in session.update(t)) {
            when (e) {
                is RiderEvent.Cleared -> if (session.streak % 10 == 0) popup.show("STREAK ${session.streak}", t, px, groundY - peakPx * 1.3f, 13)
                is RiderEvent.Caught -> {
                    caughtFlags[e.index] = true
                    val y = groundY - course[e.index].height * peakPx
                    particles.burst(t, px, y, 14, 420f, 520, 3.5f)
                    popup.show("+50", t, px + 30f, y - 20f, 12)
                    haptic(HapticFeedbackConstants.CLOCK_TICK)
                }
                is RiderEvent.Crashed -> {
                    particles.burst(t, px, groundY - 10f, 22, 600f, 650, 4f, upward = true)
                    haptic(HapticFeedbackConstants.LONG_PRESS)
                    if (!session.alive) deadAt = t
                }
            }
        }
        score.intValue = session.score
        lives.intValue = session.lives
        streak.intValue = session.streak
    }

    override suspend fun PointerInputScope.input(songTime: (Long) -> Long, live: () -> Boolean) {
        val swipePx = 28.dp.toPx()
        val downY = HashMap<Long, Float>()
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                synchronized(lock) {
                    for (change in event.changes) {
                        val id = change.id.value
                        if (change.changedToDown()) {
                            change.consume()
                            downY[id] = change.position.y
                            if (!live() || !session.alive) continue
                            val t = songTime(change.uptimeMillis)
                            if (session.jump(t)) {
                                lastJumpAt = t
                                particles.burst(t, px, groundY, 6, 160f, 300, 2.5f, upward = true)
                            }
                        } else if (change.pressed) {
                            val y0 = downY[id] ?: continue
                            if (change.position.y - y0 > swipePx) {
                                downY.remove(id)
                                if (!live() || !session.alive) continue
                                val t = songTime(change.uptimeMillis)
                                if (session.slam(t)) {
                                    slamAt = t
                                    haptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                            }
                        } else {
                            downY.remove(id)
                        }
                    }
                }
            }
        }
    }

    override fun DrawScope.draw(t: Long, c: ColorScheme) {
        val w = size.width
        val h = size.height
        val fg = c.onSurface
        val accent = c.primary
        px = w * 0.24f
        groundY = h * 0.70f
        peakPx = h * 0.30f
        msToPx = w * 0.62f / 1000f
        val pulse = beatPulse(grid.fraction(t))
        val crashAge = t - session.lastCrashAt

        val jolt = shake(crashAge, 14.dp.toPx())
        translate(jolt.x, jolt.y) {
            // Skyline: the song's own onsets, scrolling past behind everything.
            while (firstOnset < onsets.size && onsets[firstOnset].timeMs < t - 700) firstOnset++
            val barW = 3.dp.toPx()
            var i = firstOnset
            while (i < onsets.size) {
                val o = onsets[i]
                val x = px + (o.timeMs - t) * msToPx * 0.5f // half speed: parallax
                if (x > w + barW) break
                val bh = h * 0.08f + h * 0.30f * o.strength
                drawRect(if (o.bass) accent else c.outlineVariant, Offset(x, groundY - bh), Size(barW, bh), alpha = if (o.bass) 0.35f + 0.25f * pulse else 0.5f)
                i++
            }

            // Ground, with a glow that beats and ticks on the beat grid.
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.10f + 0.12f * pulse)), startY = groundY - h * 0.25f, endY = groundY),
                Offset(0f, groundY - h * 0.25f),
                Size(w, h * 0.25f),
            )
            drawLine(fg, Offset(0f, groundY), Offset(w, groundY), 1.5f.dp.toPx() + 1.5f.dp.toPx() * pulse)
            var k = grid.indexAt(t - (px / msToPx).toLong())
            while (true) {
                val x = px + (grid.beatTime(k) - t) * msToPx
                if (x > w) break
                if (x >= 0) drawLine(c.outline, Offset(x, groundY), Offset(x, groundY + (if (k % 4 == 0L) 12 else 6).dp.toPx()), 1.dp.toPx())
                k++
            }
            drawRect(fg, Offset(0f, groundY), Size(w, h - groundY), alpha = 0.04f)

            // Obstacles.
            while (firstObstacle < course.size && course[firstObstacle].timeMs < t - 1200) firstObstacle++
            val blockW = 22.dp.toPx()
            var j = firstObstacle
            while (j < course.size) {
                val o = course[j]
                val x = px + (o.timeMs - t) * msToPx
                if (x > w + blockW) break
                val done = session.isResolved(j)
                when (o.kind) {
                    ObstacleKind.BLOCK -> {
                        val bh = o.height * peakPx * 0.92f
                        drawRoundRect(fg, Offset(x - blockW / 2, groundY - bh), Size(blockW, bh), CornerRadius(3.dp.toPx()), alpha = if (done) 0.35f else 1f)
                    }
                    ObstacleKind.ORB -> {
                        if (!caughtFlags[j]) {
                            val y = groundY - o.height * peakPx
                            val r = 7.dp.toPx() * (1f + 0.25f * pulse)
                            if (!done) drawCircle(accent, radius = r * 2.2f, center = Offset(x, y), alpha = 0.12f + 0.1f * pulse)
                            drawCircle(accent, radius = r, center = Offset(x, y), style = Stroke(2.dp.toPx()), alpha = if (done) 0.3f else 1f)
                            if (!done) drawCircle(accent, radius = r * 0.35f, center = Offset(x, y))
                        }
                    }
                }
                j++
            }

            // Rider and its ghost trail.
            val size = 22.dp.toPx()
            for (g in 6 downTo 1) {
                val gt = t - g * 28L
                val gy = groundY - session.heightAt(gt) * peakPx - size
                drawRoundRect(accent, Offset(px - size / 2 - g * 28 * msToPx, gy), Size(size, size), CornerRadius(5.dp.toPx()), alpha = 0.08f * (7 - g))
            }
            val air = session.jumpProgress(t)
            val y = groundY - session.heightAt(t) * peakPx - size
            val blink = crashAge in 0..700 && (crashAge / 80) % 2 == 0L
            val slamAge = t - slamAt
            if (slamAge in 0..260) {
                val p = slamAge / 260f
                drawLine(accent, Offset(px, y - size * 1.5f), Offset(px, y), size * 0.5f, alpha = 0.5f * (1f - p))
                if (slamAge > RiderSession.SLAM_MS) drawCircle(accent, radius = size * (0.6f + 1.4f * p), center = Offset(px, groundY), style = Stroke(3.dp.toPx() * (1f - p) + 0.5f), alpha = 1f - p)
            }
            if (!blink && session.alive) {
                drawRoundRect(accent, Offset(px - size / 2 - 4.dp.toPx(), y - 4.dp.toPx()), Size(size + 8.dp.toPx(), size + 8.dp.toPx()), CornerRadius(8.dp.toPx()), alpha = 0.25f + 0.15f * pulse)
                rotateAbout(air * 180f, Offset(px, y + size / 2)) {
                    drawRoundRect(fg, Offset(px - size / 2, y), Size(size, size), CornerRadius(5.dp.toPx()))
                }
            }
            // Landing squash shadow.
            drawOval(fg, Offset(px - size * 0.6f, groundY + 3.dp.toPx()), Size(size * 1.2f * (1f - air * 0.5f), 4.dp.toPx()), alpha = 0.15f)

            with(particles) { draw(t, accent) }
            with(popup) { draw(labels, t, fg) }
        }
        if (!session.alive) with(labels) { label("WIPEOUT", Offset(w / 2, h * 0.3f), fg, 24) }
    }

    private inline fun DrawScope.rotateAbout(degrees: Float, pivot: Offset, block: DrawScope.() -> Unit) {
        drawContext.transform.rotate(degrees, pivot)
        block()
        drawContext.transform.rotate(-degrees, pivot)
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
            headline = if (completed) "You rode it out" else "Wiped out",
            big = formatScore(session.score),
            stats =
                listOf(
                    "Blocks cleared" to "${session.cleared} / ${session.blocksSeen}",
                    "Orbs" to "${session.orbs} / ${session.orbsSeen}",
                    "Best streak" to "${session.bestStreak}",
                    "Lives left" to "${session.lives}",
                ),
            score = session.score,
            accuracy = session.accuracy,
            maxCombo = session.bestStreak,
        )
}

/** Hearts, drawn as squares: filled for each life left. */
@Composable
fun Lives(left: Int, total: Int, c: ColorScheme) {
    Row(Modifier.padding(top = 6.dp)) {
        repeat(total) { i ->
            if (i > 0) Spacer(Modifier.width(6.dp))
            Canvas(Modifier.size(12.dp)) {
                if (i < left) drawRect(c.onSurface) else drawRect(c.outline, style = Stroke(1.dp.toPx()))
            }
        }
    }
}
