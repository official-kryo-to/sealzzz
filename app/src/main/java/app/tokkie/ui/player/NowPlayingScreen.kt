package app.tokkie.ui.player

import android.app.Activity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import app.tokkie.ui.arcade.CoverAccent
import app.tokkie.ui.theme.TokkieDarkColors
import app.tokkie.ui.theme.ScopedTheme
import app.tokkie.ui.components.FavouriteRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.BedtimeOff
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import app.tokkie.ui.theme.MonoSmall
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import app.tokkie.AppContainer
import app.tokkie.playback.SleepTimer
import app.tokkie.ui.components.BlurredBackdrop
import app.tokkie.ui.components.CoverImage
import app.tokkie.ui.components.GlassSurface
import app.tokkie.ui.components.formatDuration
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun NowPlayingScreen(container: AppContainer, onCollapse: () -> Unit) {
    val state by container.player.state.collectAsStateWithLifecycle()
    val player = container.player
    val scope = rememberCoroutineScope()
    val track by
        remember(state.currentTrackId) { state.currentTrackId?.let(container.library::track) ?: flowOf(null) }
            .collectAsStateWithLifecycle(null)
    val sleep by container.sleepTimer.state.collectAsStateWithLifecycle()
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showSleep by rememberSaveable { mutableStateOf(false) }
    var scrub by remember { mutableStateOf<Float?>(null) }

    // Drag the whole screen down to close it, like a card.
    val density = LocalDensity.current
    val dismissPx = with(density) { 140.dp.toPx() }
    val drop = remember { Animatable(0f) }
    val vertical = rememberDraggableState { d -> scope.launch { drop.snapTo((drop.value + d).coerceAtLeast(0f)) } }
    var screenH by remember { mutableFloatStateOf(1f) }
    val accent by produceState<Color?>(null, state.artwork) { value = withContext(Dispatchers.IO) { CoverAccent.of(state.artwork) } }
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val before = controller?.isAppearanceLightStatusBars
        val navBefore = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (before != null) controller.isAppearanceLightStatusBars = before
            if (navBefore != null) controller.isAppearanceLightNavigationBars = navBefore
        }
    }

    ScopedTheme(TokkieDarkColors.copy(primary = Color.White, onPrimary = Color.Black, onSurfaceVariant = Color(0xFFC4C4C4))) {
    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { screenH = it.height.toFloat() }
            .graphicsLayer {
                translationY = drop.value
                val p = (drop.value / screenH).coerceIn(0f, 1f)
                scaleX = 1f - p * 0.08f
                scaleY = 1f - p * 0.08f
                shape = RoundedCornerShape((28 * p).dp)
                clip = p > 0f
            }
            .draggable(
                vertical,
                Orientation.Vertical,
                onDragStopped = { velocity ->
                    if (drop.value > dismissPx || velocity > 2200f) {
                        drop.animateTo(screenH, tween(180))
                        onCollapse()
                    } else drop.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                },
            )
    ) {
        BlurredBackdrop(state.artwork, accent)
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.padding(top = 6.dp).size(width = 40.dp, height = 5.dp).background(Color.White.copy(alpha = 0.35f), CircleShape))
            Row(Modifier.fillMaxWidth().padding(top = 0.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCollapse, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.KeyboardArrowDown, "Collapse", Modifier.size(32.dp))
                }
                Text(
                    "Now playing",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                IconButton(onClick = { showSleep = true }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (sleep is SleepTimer.State.Off) Icons.Outlined.BedtimeOff else Icons.Outlined.Bedtime,
                        "Sleep timer",
                        tint = if (sleep is SleepTimer.State.Off) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(Modifier.weight(0.6f))
            ArtworkPager(
                artwork = state.artwork,
                playing = state.isPlaying,
                hasNext = state.hasNext,
                onNext = player::next,
                onPrevious = player::previous,
            )
            Spacer(Modifier.weight(0.5f))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(state.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        state.artist,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val fav = track?.isFavorite == true
                IconButton(
                    onClick = { state.currentTrackId?.let { id -> scope.launch { container.library.toggleFavorite(id) } } },
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        if (fav) "Remove from Favourites" else "Add to Favourites",
                        tint = if (fav) FavouriteRed else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            GlassSurface(
                artwork = null,
                shape = RoundedCornerShape(12.dp),
                tint = MaterialTheme.colorScheme.surfaceContainerLow,
                tintAlpha = 0.7f,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    val duration = state.durationMs.coerceAtLeast(1)
                    SeekBar(
                        fraction = scrub ?: (state.positionMs.toFloat() / duration).coerceIn(0f, 1f),
                        onScrub = { scrub = it },
                        onScrubEnd = {
                            scrub?.let { player.seekTo((it * duration).toLong()) }
                            scrub = null
                        },
                        enabled = state.hasMedia,
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            formatDuration(scrub?.let { (it * duration).toLong() } ?: state.positionMs),
                            style = MonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            formatDuration(state.durationMs),
                            style = MonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = player::toggleShuffle, modifier = Modifier.size(52.dp)) {
                            Icon(
                                Icons.Outlined.Shuffle,
                                if (state.shuffle) "Shuffle on" else "Shuffle off",
                                tint = if (state.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = player::previous, enabled = state.hasMedia, modifier = Modifier.size(60.dp)) {
                            Icon(Icons.Outlined.SkipPrevious, "Previous", Modifier.size(36.dp))
                        }
                        FilledIconButton(
                            onClick = player::togglePlayPause,
                            modifier = Modifier.size(64.dp),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(),
                        ) {
                            Icon(
                                if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                if (state.isPlaying) "Pause" else "Play",
                                Modifier.size(32.dp),
                            )
                        }
                        IconButton(onClick = player::next, enabled = state.hasNext, modifier = Modifier.size(60.dp)) {
                            Icon(Icons.Outlined.SkipNext, "Next", Modifier.size(36.dp))
                        }
                        IconButton(onClick = player::cycleRepeat, modifier = Modifier.size(52.dp)) {
                            val (icon, label) =
                                when (state.repeatMode) {
                                    Player.REPEAT_MODE_ONE -> Icons.Outlined.RepeatOne to "Repeat one"
                                    Player.REPEAT_MODE_ALL -> Icons.Outlined.Repeat to "Repeat all"
                                    else -> Icons.Outlined.Repeat to "Repeat off"
                                }
                            Icon(
                                icon,
                                label,
                                tint =
                                    if (state.repeatMode == Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { showQueue = true }, modifier = Modifier.height(48.dp)) {
                Icon(Icons.AutoMirrored.Outlined.QueueMusic, null)
                Spacer(Modifier.size(8.dp))
                Text("Up next · ${(state.queue.size - state.currentIndex - 1).coerceAtLeast(0)}")
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showQueue) QueueSheet(container, onDismiss = { showQueue = false })
    if (showSleep) SleepTimerSheet(container.sleepTimer, sleep, onDismiss = { showSleep = false })
    }
}

/**
 * The cover: swipe it left for the next song, right for the previous one. It shrinks a little
 * while paused and springs back when playing, so the state reads at a glance.
 */
@Composable
private fun ArtworkPager(artwork: String?, playing: Boolean, hasNext: Boolean, onNext: () -> Unit, onPrevious: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val slide = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val scale by animateFloatAsState(if (playing) 1f else 0.86f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow), label = "art")
    val drag = rememberDraggableState { d -> scope.launch { slide.snapTo(slide.value + d) } }
    CoverImage(
        artwork,
        Modifier.fillMaxWidth()
            .widthIn(max = 420.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .graphicsLayer {
                translationX = slide.value
                scaleX = scale
                scaleY = scale
                rotationZ = slide.value / width * 6f
                alpha = 1f - (kotlin.math.abs(slide.value) / width).coerceIn(0f, 0.7f)
                shadowElevation = 24.dp.toPx() * scale
                shape = RoundedCornerShape(14.dp)
                clip = false
            }
            .draggable(
                drag,
                Orientation.Horizontal,
                onDragStopped = { velocity ->
                    val v = slide.value
                    val next = v < -width * 0.25f || velocity < -1800f
                    val prev = v > width * 0.25f || velocity > 1800f
                    if (next && hasNext || prev) {
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        val out = if (next) -width * 1.2f else width * 1.2f
                        slide.animateTo(out, tween(150))
                        if (next) onNext() else onPrevious()
                        slide.snapTo(-out)
                    }
                    slide.animateTo(0f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow))
                },
            ),
        shape = RoundedCornerShape(14.dp),
        iconSize = 96.dp,
    )
}
