package app.tokkie.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File

/** Desaturates artwork so translucent surfaces stay neutral gray, never tinted. */
private val Grayscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/**
 * Neutral frosted surface: the artwork blurred and desaturated (Android 12+) under a mostly opaque
 * background, finished with a 1 dp hairline. One blurred image layer, no live backdrop.
 */
@Composable
fun GlassSurface(
    artwork: String?,
    shape: Shape,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.background,
    tintAlpha: Float = 0.86f,
    blurRadius: Dp = 40.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier
            .clip(shape)
            .background(tint)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    ) {
        if (artwork != null && Build.VERSION.SDK_INT >= 31) {
            AsyncImage(
                model = File(artwork),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = Grayscale,
                modifier = Modifier.matchParentSize().blur(blurRadius),
            )
            Box(Modifier.matchParentSize().background(tint.copy(alpha = tintAlpha)))
        }
        content()
    }
}

/**
 * Full-screen backdrop for Now Playing, always dark: the cover blurred into a wash of its own
 * colours (Android 12+), or a gradient of its accent colour, darkened so white text stays readable.
 */
@Composable
fun BlurredBackdrop(artwork: String?, accent: Color?, modifier: Modifier = Modifier) {
    val base = Color.Black
    val tint = accent ?: Color(0xFF2A2A2A)
    Box(
        modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(tint.copy(alpha = 0.55f).compositeOver(base), tint.copy(alpha = 0.18f).compositeOver(base), base))
        )
    ) {
        if (artwork != null && Build.VERSION.SDK_INT >= 31) {
            AsyncImage(
                model = File(artwork),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(100.dp),
                alpha = 0.55f,
            )
        }
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(base.copy(alpha = 0.25f), base.copy(alpha = 0.55f), base.copy(alpha = 0.88f))))
        )
    }
}
