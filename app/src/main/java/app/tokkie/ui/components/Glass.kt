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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File

/**
 * A light "frosted glass" surface: the artwork, heavily blurred (Android 12+), under a
 * translucent tint and a hairline border. Cheap: one blurred image layer, no live backdrop.
 */
@Composable
fun GlassSurface(
    artwork: String?,
    shape: Shape,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    tintAlpha: Float = 0.78f,
    blurRadius: Dp = 40.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier
            .clip(shape)
            .background(tint)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), shape)
    ) {
        if (artwork != null && Build.VERSION.SDK_INT >= 31) {
            AsyncImage(
                model = File(artwork),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().blur(blurRadius),
            )
            Box(Modifier.matchParentSize().background(tint.copy(alpha = tintAlpha)))
        }
        content()
    }
}

/** Full-screen blurred artwork backdrop for Now Playing. */
@Composable
fun BlurredBackdrop(artwork: String?, modifier: Modifier = Modifier) {
    val base = MaterialTheme.colorScheme.surface
    Box(modifier.fillMaxSize().background(base)) {
        if (artwork != null && Build.VERSION.SDK_INT >= 31) {
            AsyncImage(
                model = File(artwork),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(80.dp),
                alpha = 0.55f,
            )
        }
        Box(
            Modifier.fillMaxSize()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(base.copy(alpha = 0.35f), base.copy(alpha = 0.75f), base.copy(alpha = 0.95f))
                    )
                )
        )
    }
}
