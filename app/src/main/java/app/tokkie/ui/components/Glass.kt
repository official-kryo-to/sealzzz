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

/** Full-screen backdrop for Now Playing: plain background with a faint grayscale haze of the cover. */
@Composable
fun BlurredBackdrop(artwork: String?, modifier: Modifier = Modifier) {
    val base = MaterialTheme.colorScheme.background
    Box(modifier.fillMaxSize().background(base)) {
        if (artwork != null && Build.VERSION.SDK_INT >= 31) {
            AsyncImage(
                model = File(artwork),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = Grayscale,
                modifier = Modifier.fillMaxSize().blur(90.dp),
                alpha = 0.22f,
            )
        }
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(base.copy(alpha = 0.2f), base.copy(alpha = 0.85f), base)))
        )
    }
}
