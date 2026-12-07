package app.tokkie.ui.player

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

    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectVerticalDragGestures { _, d -> if (d > 24) onCollapse() } }) {
        BlurredBackdrop(state.artwork)
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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
            CoverImage(
                state.artwork,
                Modifier.fillMaxWidth().widthIn(max = 420.dp),
                shape = RoundedCornerShape(12.dp),
                iconSize = 96.dp,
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
                        tint = MaterialTheme.colorScheme.onSurface,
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
