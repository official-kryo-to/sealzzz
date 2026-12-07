package app.tokkie.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.data.Prefs
import app.tokkie.data.ThemeMode

// Fallback palette for devices without dynamic color (Android 11 and lower): night violet + pink.
private val LightColors =
    lightColorScheme(
        primary = Color(0xFF6D3FC0),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFEBDDFF),
        onPrimaryContainer = Color(0xFF250059),
        secondary = Color(0xFFB0306A),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFD9E3),
        onSecondaryContainer = Color(0xFF3E0020),
        tertiary = Color(0xFF006A6A),
        background = Color(0xFFFCF8FB),
        surface = Color(0xFFFCF8FB),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7F1F8),
        surfaceContainer = Color(0xFFF1EBF3),
        surfaceContainerHigh = Color(0xFFEBE5ED),
        surfaceContainerHighest = Color(0xFFE6E0E8),
        outlineVariant = Color(0xFFCBC4D0),
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFFD3BBFF),
        onPrimary = Color(0xFF3F008D),
        primaryContainer = Color(0xFF5523A7),
        onPrimaryContainer = Color(0xFFEBDDFF),
        secondary = Color(0xFFFFB0C9),
        onSecondary = Color(0xFF640036),
        secondaryContainer = Color(0xFF8E1552),
        onSecondaryContainer = Color(0xFFFFD9E3),
        tertiary = Color(0xFF4CDADA),
        background = Color(0xFF141218),
        surface = Color(0xFF141218),
        surfaceContainerLowest = Color(0xFF0F0D13),
        surfaceContainerLow = Color(0xFF1D1B20),
        surfaceContainer = Color(0xFF211F26),
        surfaceContainerHigh = Color(0xFF2B2930),
        surfaceContainerHighest = Color(0xFF36343B),
        outlineVariant = Color(0xFF49454F),
    )

private val base = Typography()

private val TokkieTypography =
    base.copy(
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium),
        labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
    )

private val TokkieShapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(32.dp),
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
    val colors =
        when {
            dynamic && Build.VERSION.SDK_INT >= 31 ->
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dark -> DarkColors
            else -> LightColors
        }
    MaterialTheme(colorScheme = colors, typography = TokkieTypography, shapes = TokkieShapes, content = content)
}
