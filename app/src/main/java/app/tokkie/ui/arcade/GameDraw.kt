package app.tokkie.ui.arcade

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.tokkie.ui.theme.GeistMono
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Text on a game canvas. Layouts are cached by text and size, so drawing a label is just a blit. */
class CanvasLabels(private val measurer: TextMeasurer) {
    private val cache = HashMap<String, TextLayoutResult>()

    fun DrawScope.label(text: String, center: Offset, color: Color, sizeSp: Int = 14, alpha: Float = 1f, bold: Boolean = true) {
        if (alpha <= 0.01f) return
        val key = "$sizeSp|$bold|$text"
        val layout =
            cache.getOrPut(key) {
                if (cache.size > 96) cache.clear()
                measurer.measure(
                    text,
                    TextStyle(fontFamily = GeistMono, fontSize = sizeSp.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal),
                )
            }
        drawText(
            layout,
            color = color,
            topLeft = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f),
            alpha = alpha.coerceIn(0f, 1f),
        )
    }
}

/**
 * A vertical gradient (transparent to [color]) rebuilt only when its colour or span changes, so a
 * frame doesn't allocate a new shader for every glow. Vary its strength with drawRect's alpha.
 */
class GlowBrush {
    private var color = Color.Unspecified
    private var start = Float.NaN
    private var end = Float.NaN
    private var brush: Brush = SolidColor(Color.Transparent)

    fun get(color: Color, startY: Float, endY: Float): Brush {
        if (color != this.color || startY != start || endY != end) {
            this.color = color
            start = startY
            end = endY
            brush = Brush.verticalGradient(listOf(Color.Transparent, color), startY = startY, endY = endY)
        }
        return brush
    }
}

/** A floating label that rises and fades: "PERFECT", "+150"… */
class Popup {
    var text = ""
    var at = Long.MIN_VALUE / 2
    var x = 0f
    var y = 0f
    var sizeSp = 14

    fun show(text: String, t: Long, x: Float, y: Float, sizeSp: Int = 14) {
        this.text = text
        at = t
        this.x = x
        this.y = y
        this.sizeSp = sizeSp
    }

    fun DrawScope.draw(labels: CanvasLabels, t: Long, color: Color, lifeMs: Long = 600, rise: Float = 40f) {
        val age = t - at
        if (age !in 0..lifeMs) return
        val p = age.toFloat() / lifeMs
        with(labels) { label(text, Offset(x, y - rise * p), color, sizeSp, alpha = 1f - p * p) }
    }
}

/**
 * Fixed-size particle pool: no allocation while playing. Positions are computed from the spawn
 * time, so a particle is a few floats and drawing needs no per-frame update pass.
 */
class Particles(capacity: Int = 96) {
    private val n = capacity
    private val x0 = FloatArray(n)
    private val y0 = FloatArray(n)
    private val vx = FloatArray(n)
    private val vy = FloatArray(n)
    private val born = LongArray(n) { Long.MIN_VALUE / 2 }
    private val life = LongArray(n)
    private val radius = FloatArray(n)
    private var next = 0
    private val rng = Random(7)

    /** [count] particles flying out from (x, y) at up to [speed] px per second; [gravity] px/s². */
    fun burst(t: Long, x: Float, y: Float, count: Int, speed: Float, lifeMs: Long = 500, size: Float = 4f, upward: Boolean = false) {
        repeat(count) {
            val i = next
            next = (next + 1) % n
            val a = if (upward) (-Math.PI / 2 + (rng.nextFloat() - 0.5f) * 2.2f).toFloat() else rng.nextFloat() * 6.2832f
            val s = speed * (0.35f + rng.nextFloat() * 0.65f)
            x0[i] = x
            y0[i] = y
            vx[i] = cos(a) * s
            vy[i] = sin(a) * s
            born[i] = t
            life[i] = (lifeMs * (0.6f + rng.nextFloat() * 0.4f)).toLong()
            radius[i] = size * (0.5f + rng.nextFloat() * 0.6f)
        }
    }

    fun DrawScope.draw(t: Long, color: Color, gravity: Float = 900f) {
        for (i in 0 until n) {
            val age = t - born[i]
            if (age < 0 || age > life[i]) continue
            val s = age / 1000f
            val p = age.toFloat() / life[i]
            drawCircle(
                color,
                radius = radius[i] * (1f - p * 0.6f),
                center = Offset(x0[i] + vx[i] * s, y0[i] + vy[i] * s + 0.5f * gravity * s * s),
                alpha = (1f - p).coerceIn(0f, 1f),
            )
        }
    }

    fun clear() = born.fill(Long.MIN_VALUE / 2)
}

/** Screen shake offset for [ageMs] after an impact; zero once it settles. */
fun shake(ageMs: Long, amplitude: Float, durationMs: Long = 320): Offset {
    if (ageMs !in 0..durationMs) return Offset.Zero
    val decay = 1f - ageMs.toFloat() / durationMs
    val a = amplitude * decay * decay
    return Offset(sin(ageMs * 0.11f) * a, cos(ageMs * 0.083f) * a * 0.6f)
}

/** 1 on the beat, easing to 0 before the next one: drives pulses. */
fun beatPulse(fraction: Double, sharpness: Int = 3): Float {
    var v = 1.0 - fraction
    repeat(sharpness - 1) { v *= (1.0 - fraction) }
    return v.toFloat()
}
