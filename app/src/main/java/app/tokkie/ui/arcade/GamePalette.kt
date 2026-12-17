package app.tokkie.ui.arcade

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import app.tokkie.ui.theme.TokkieDarkColors
import kotlin.math.max
import kotlin.math.min

/**
 * Games are always drawn on black, whatever the app theme: white ink plus one accent taken from
 * the track's cover, so every song's level has its own colour.
 */
fun gameColors(@Suppress("UNUSED_PARAMETER") base: ColorScheme, accent: Color): ColorScheme =
    // Built from the full dark palette, not the app's current one: copying only some colours left
    // light-theme containers (cards, chips, dialogs) under white text when the phone was in light mode.
    TokkieDarkColors.copy(
        background = Color(0xFF050505),
        surface = Color(0xFF0B0B0B),
        onBackground = Color.White,
        onSurface = Color.White,
        onSurfaceVariant = Color(0xFFA6A6A6),
        outline = Color(0xFF4A4A4A),
        outlineVariant = Color(0xFF262626),
        primary = accent,
        onPrimary = Color.Black,
        primaryContainer = accent.copy(alpha = 0.22f).compositeOver(Color(0xFF0B0B0B)),
        onPrimaryContainer = Color.White,
        secondary = Color.White,
        onSecondary = Color.Black,
        inverseSurface = Color.White,
        inverseOnSurface = Color.Black,
        surfaceContainerLowest = Color(0xFF050505),
        surfaceContainerLow = Color(0xFF0B0B0B),
        surfaceContainer = Color(0xFF111111),
        surfaceContainerHigh = Color(0xFF181818),
        surfaceContainerHighest = Color(0xFF222222),
        error = Color(0xFFFF6B6B),
    )

/** A bright accent from a cover image, or null if the cover is missing or grey. */
object CoverAccent {
    val FALLBACK = Color(0xFF7CF5FF)

    fun of(path: String?): Color? {
        if (path == null) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
        val bmp = runCatching { BitmapFactory.decodeFile(path, opts) }.getOrNull() ?: return null
        val small = Bitmap.createScaledBitmap(bmp, 24, 24, true)
        val hsv = FloatArray(3)
        // Weight hues by saturation × brightness; pick the strongest hue bucket.
        val weight = FloatArray(12)
        val sat = FloatArray(12)
        for (y in 0 until small.height) for (x in 0 until small.width) {
            android.graphics.Color.colorToHSV(small.getPixel(x, y), hsv)
            val w = hsv[1] * hsv[2]
            if (hsv[1] < 0.25f || hsv[2] < 0.25f) continue
            val b = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
            weight[b] += w
            sat[b] = max(sat[b], hsv[1])
        }
        if (small != bmp) small.recycle()
        bmp.recycle()
        val best = weight.indices.maxByOrNull { weight[it] } ?: return null
        if (weight[best] < 4f) return null
        val hue = best * 30f + 15f
        val c = android.graphics.Color.HSVToColor(floatArrayOf(hue, min(0.85f, max(0.55f, sat[best])), 1f))
        return Color(c)
    }
}
