package app.tokkie.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.tokkie.playback.PlayerConnection
import app.tokkie.playback.PlayerUiState
import app.tokkie.ui.components.CoverImage
import app.tokkie.ui.components.GlassSurface
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Persistent mini player above the navigation bar. Tap or swipe up to open Now Playing; swipe
 * left for the next song, right for the previous one.
 */
@Composable
fun MiniPlayer(state: PlayerUiState, player: PlayerConnection, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val slide = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val trigger = with(LocalDensity.current) { 72.dp.toPx() }
    var upDrag by remember { mutableFloatStateOf(0f) }

    val horizontal = rememberDraggableState { d -> scope.launch { slide.snapTo(slide.value + d) } }

    GlassSurface(
        artwork = state.artwork,
        shape = shape,
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Column(
            Modifier.clickable(onClick = onExpand)
                .pointerInput(Unit) {
                    width = size.width.toFloat()
                    detectVerticalDragGestures(
                        onDragStart = { upDrag = 0f },
                        onDragEnd = { if (upDrag < -trigger * 0.4f) onExpand() },
                    ) { change, d ->
                        change.consume()
                        upDrag += d
                    }
                }
                .draggable(
                    horizontal,
                    Orientation.Horizontal,
                    onDragStopped = { velocity ->
                        val v = slide.value
                        val next = v < -trigger || velocity < -1800f
                        val prev = v > trigger || velocity > 1800f
                        if (next && state.hasNext || prev) {
                            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            val out = if (next) -width else width
                            slide.animateTo(out, tween(140))
                            if (next) player.next() else player.previous()
                            slide.snapTo(-out * 0.6f)
                        }
                        slide.animateTo(0f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow))
                    },
                )
        ) {
            Row(Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clipToBounds().offset { IntOffset(slide.value.roundToInt(), 0) }
                        .alpha(1f - (abs(slide.value) / width).coerceIn(0f, 0.8f)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverImage(state.artwork, Modifier.size(44.dp), shape = MaterialTheme.shapes.small)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(state.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            state.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = player::togglePlayPause, modifier = Modifier.size(52.dp)) {
                    Icon(
                        if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        if (state.isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(30.dp),
                    )
                }
                IconButton(onClick = player::next, enabled = state.hasNext, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Outlined.SkipNext, "Next", modifier = Modifier.size(28.dp))
                }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                LinearProgressIndicator(
                    progress = { if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                )
            }
        }
    }
}
