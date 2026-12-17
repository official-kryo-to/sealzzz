package app.tokkie.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.R
import app.tokkie.data.Prefs
import app.tokkie.data.ThemeMode

/*
 * Monochrome design system: pure black / white surfaces, neutral grays, 1 dp hairlines instead
 * of shadows and tints, small corner radii, Geist + Geist Mono (SIL OFL 1.1).
 */

val Geist =
    FontFamily(
        Font(R.font.geist_regular, FontWeight.Normal),
        Font(R.font.geist_medium, FontWeight.Medium),
        Font(R.font.geist_semibold, FontWeight.SemiBold),
        Font(R.font.geist_bold, FontWeight.Bold),
    )

val GeistMono =
    FontFamily(Font(R.font.geist_mono_regular, FontWeight.Normal), Font(R.font.geist_mono_medium, FontWeight.Medium))

/** Small monospace meta text: durations, counts, versions, section labels. */
val MonoSmall = TextStyle(fontFamily = GeistMono, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp)
val MonoMedium = TextStyle(fontFamily = GeistMono, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp)

/** The dark palette, also used on its own by full-screen views that are always dark (Now Playing). */
val TokkieDarkColors: ColorScheme get() = Dark

private val Dark =
    darkColorScheme(
        primary = Color(0xFFEDEDED),
        onPrimary = Color(0xFF0A0A0A),
        primaryContainer = Color(0xFF1F1F1F),
        onPrimaryContainer = Color(0xFFEDEDED),
        inversePrimary = Color(0xFF171717),
        secondary = Color(0xFFEDEDED),
        onSecondary = Color(0xFF0A0A0A),
        secondaryContainer = Color(0xFF1A1A1A),
        onSecondaryContainer = Color(0xFFEDEDED),
        tertiary = Color(0xFF52A8FF),
        onTertiary = Color(0xFF000000),
        tertiaryContainer = Color(0xFF0A2540),
        onTertiaryContainer = Color(0xFFCDE5FF),
        background = Color(0xFF000000),
        onBackground = Color(0xFFEDEDED),
        surface = Color(0xFF000000),
        onSurface = Color(0xFFEDEDED),
        surfaceVariant = Color(0xFF1A1A1A),
        onSurfaceVariant = Color(0xFFA1A1A1),
        surfaceTint = Color.Transparent,
        surfaceBright = Color(0xFF1F1F1F),
        surfaceDim = Color(0xFF000000),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF0A0A0A),
        surfaceContainer = Color(0xFF111111),
        surfaceContainerHigh = Color(0xFF1A1A1A),
        surfaceContainerHighest = Color(0xFF242424),
        inverseSurface = Color(0xFFEDEDED),
        inverseOnSurface = Color(0xFF0A0A0A),
        outline = Color(0xFF3D3D3D),
        outlineVariant = Color(0xFF262626),
        error = Color(0xFFFF6166),
        onError = Color(0xFF000000),
        errorContainer = Color(0xFF3C1618),
        onErrorContainer = Color(0xFFFFB3B5),
        scrim = Color(0xFF000000),
    )

private val Light =
    lightColorScheme(
        primary = Color(0xFF171717),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF2F2F2),
        onPrimaryContainer = Color(0xFF171717),
        inversePrimary = Color(0xFFEDEDED),
        secondary = Color(0xFF171717),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFF2F2F2),
        onSecondaryContainer = Color(0xFF171717),
        tertiary = Color(0xFF0068D6),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE9F4FF),
        onTertiaryContainer = Color(0xFF00305F),
        background = Color(0xFFFFFFFF),
        onBackground = Color(0xFF171717),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF171717),
        surfaceVariant = Color(0xFFF2F2F2),
        onSurfaceVariant = Color(0xFF666666),
        surfaceTint = Color.Transparent,
        surfaceBright = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFF2F2F2),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFAFAFA),
        surfaceContainer = Color(0xFFF5F5F5),
        surfaceContainerHigh = Color(0xFFF0F0F0),
        surfaceContainerHighest = Color(0xFFEBEBEB),
        inverseSurface = Color(0xFF171717),
        inverseOnSurface = Color(0xFFFFFFFF),
        outline = Color(0xFFC9C9C9),
        outlineVariant = Color(0xFFEAEAEA),
        error = Color(0xFFDA2F35),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFEBEC),
        onErrorContainer = Color(0xFF6A0E12),
        scrim = Color(0xFF000000),
    )

private fun TextStyle.geist(size: Int, line: Int, weight: FontWeight, tracking: Float = 0f) =
    copy(fontFamily = Geist, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.sp)

private val base = Typography()

private val TokkieTypography =
    Typography(
        displayLarge = base.displayLarge.geist(52, 56, FontWeight.SemiBold, -2f),
        displayMedium = base.displayMedium.geist(44, 48, FontWeight.SemiBold, -1.6f),
        displaySmall = base.displaySmall.geist(36, 40, FontWeight.SemiBold, -1.2f),
        headlineLarge = base.headlineLarge.geist(32, 38, FontWeight.SemiBold, -1f),
        headlineMedium = base.headlineMedium.geist(28, 34, FontWeight.SemiBold, -0.8f),
        headlineSmall = base.headlineSmall.geist(24, 30, FontWeight.SemiBold, -0.6f),
        titleLarge = base.titleLarge.geist(20, 26, FontWeight.SemiBold, -0.4f),
        titleMedium = base.titleMedium.geist(16, 22, FontWeight.Medium, -0.2f),
        titleSmall = base.titleSmall.geist(14, 20, FontWeight.Medium, -0.1f),
        bodyLarge = base.bodyLarge.geist(15, 22, FontWeight.Normal, -0.1f),
        bodyMedium = base.bodyMedium.geist(14, 20, FontWeight.Normal),
        bodySmall = base.bodySmall.geist(12, 16, FontWeight.Normal),
        labelLarge = base.labelLarge.geist(14, 20, FontWeight.Medium),
        labelMedium = base.labelMedium.geist(12, 16, FontWeight.Medium),
        labelSmall = base.labelSmall.geist(11, 14, FontWeight.Medium),
    )

private val TokkieShapes =
    Shapes(
        extraSmall = RoundedCornerShape(4.dp),
        small = RoundedCornerShape(6.dp),
        medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(12.dp),
        extraLarge = RoundedCornerShape(16.dp),
    )

@Composable
fun TokkieTheme(prefs: Prefs, content: @Composable () -> Unit) {
    val mode by prefs.themeMode.collectAsStateWithLifecycle()
    val dynamic by prefs.dynamicColor.collectAsStateWithLifecycle()
    val dark =
        when (mode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
    val context = LocalContext.current
    val colors: ColorScheme =
        when {
            dynamic && Build.VERSION.SDK_INT >= 31 ->
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dark -> Dark
            else -> Light
        }
    MaterialTheme(colorScheme = colors, typography = TokkieTypography, shapes = TokkieShapes) { InkFor(colors, content) }
}

/**
 * Sets the default text and icon colour to match [colors]. Without it, anything drawn outside a
 * Scaffold or Surface (overlays such as Now Playing, game screens) falls back to black, which is
 * black on black in dark mode.
 */
@Composable
fun InkFor(colors: ColorScheme, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
}

/** A nested theme (Now Playing, games) with its default ink set too. */
@Composable
fun ScopedTheme(colors: ColorScheme, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) { InkFor(colors, content) }
}
