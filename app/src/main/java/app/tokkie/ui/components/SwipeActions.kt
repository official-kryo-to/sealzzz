package app.tokkie.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** What a swipe on a row does: shown under the row as it slides. */
class SwipeAction(val label: String, val icon: ImageVector, val background: Color, val content: Color, val onSwipe: () -> Unit)

/** Distance past which letting go triggers a swipe action. */
fun swipeTriggered(offsetPx: Float, thresholdPx: Float): Boolean = abs(offsetPx) >= thresholdPx

/**
 * A list row you can swipe like in Apple Music: drag right for [start], left for [end]. Past the
 * threshold it ticks (haptic); letting go there runs the action and the row springs back.
 */
@Composable
fun SwipeActionsBox(
    start: SwipeAction?,
    end: SwipeAction?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { 88.dp.toPx() }
    var width by remember { mutableStateOf(1f) }
    var armed by remember { mutableStateOf(false) }

    val dragState = rememberDraggableState { delta ->
        val allowed = when {
            offset.value + delta > 0 && start == null -> 0f
            offset.value + delta < 0 && end == null -> 0f
            else -> offset.value + delta
        }
        // Rubber band past the threshold.
        val limited = if (abs(allowed) > threshold) {
            val over = abs(allowed) - threshold
            (threshold + over * 0.45f).coerceAtMost(width * 0.7f) * if (allowed < 0) -1 else 1
        } else allowed
        scope.launch { offset.snapTo(limited) }
        val now = swipeTriggered(limited, threshold)
        if (now != armed) {
            armed = now
            if (now) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
    }

    Box(modifier.fillMaxWidth().clipToBounds().onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }) {
        val o = offset.value
        val action = if (o > 0) start else if (o < 0) end else null
        if (action != null) {
            val progress = (abs(o) / threshold).coerceIn(0f, 1f)
            Row(
                Modifier.matchParentSize().background(if (armed) action.background else action.background.copy(alpha = 0.35f + 0.45f * progress)).padding(horizontal = 24.dp),
                horizontalArrangement = if (o > 0) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(action.icon, null, tint = action.content, modifier = Modifier.size(24.dp).scale(0.8f + 0.25f * progress))
                Spacer(Modifier.width(10.dp))
                Text(action.label, style = MaterialTheme.typography.labelLarge, color = action.content)
            }
        }
        Box(
            Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }
                .background(MaterialTheme.colorScheme.background)
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = enabled && (start != null || end != null),
                    onDragStopped = {
                        val o2 = offset.value
                        val fire = swipeTriggered(o2, threshold)
                        armed = false
                        if (fire) (if (o2 > 0) start else end)?.onSwipe?.invoke()
                        offset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
                    },
                )
        ) {
            content()
        }
    }
}

/** Swipe colours: saturated enough to read as actions, dark enough for white text (≥ 4.5:1). */
object SwipeColors {
    val PlayNext = Color(0xFF0060C7)
    val Queue = Color(0xFF5B45D9)
    val Remove = Color(0xFFD70015)
    val OnAction = Color.White
}

fun playNextSwipe(onSwipe: () -> Unit) =
    SwipeAction("Play next", androidx.compose.material.icons.Icons.Outlined.PlaylistPlay, SwipeColors.PlayNext, SwipeColors.OnAction, onSwipe)

fun queueSwipe(onSwipe: () -> Unit) =
    SwipeAction("Add to queue", androidx.compose.material.icons.Icons.AutoMirrored.Outlined.QueueMusic, SwipeColors.Queue, SwipeColors.OnAction, onSwipe)

fun removeSwipe(label: String = "Remove", onSwipe: () -> Unit) =
    SwipeAction(label, androidx.compose.material.icons.Icons.Outlined.RemoveCircleOutline, SwipeColors.Remove, SwipeColors.OnAction, onSwipe)
