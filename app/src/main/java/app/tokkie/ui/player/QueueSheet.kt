package app.tokkie.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.playback.QueueEntry
import app.tokkie.ui.components.CoverImage
import sh.calvin.reorderable.ReorderableItem
import app.tokkie.ui.components.SwipeActionsBox
import app.tokkie.ui.components.removeSwipe
import sh.calvin.reorderable.rememberReorderableLazyListState

/** The play queue: tap to jump, drag the handle to reorder, swipe left or × to remove. */
@Composable
fun QueueSheet(container: AppContainer, onDismiss: () -> Unit) {
    val state by container.player.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    var items by remember { mutableStateOf<List<QueueEntry>>(emptyList()) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(state.queue) { if (!dragging) items = state.queue }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentIndex.coerceAtLeast(0))
    val reorder =
        rememberReorderableLazyListState(listState) { from, to ->
            val f = items.indexOfFirst { it.uid == from.key }
            val t = items.indexOfFirst { it.uid == to.key }
            if (f >= 0 && t >= 0) {
                items = items.toMutableList().apply { add(t, removeAt(f)) }
                container.player.moveQueueItem(f, t)
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            }
        }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column {
            Text("Queue", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                itemsIndexed(items, key = { _, e -> e.uid }) { index, entry ->
                    ReorderableItem(reorder, key = entry.uid) { isDragging ->
                        val current = index == state.currentIndex && !dragging
                        SwipeActionsBox(start = null, end = removeSwipe { container.player.removeQueueItem(index) }, enabled = !isDragging && !current) {
                        Surface(
                            color = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerLow,
                            shadowElevation = if (isDragging) 8.dp else 0.dp,
                        ) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { container.player.skipToQueueIndex(index) }
                                    .padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CoverImage(entry.artwork, Modifier.size(48.dp))
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        entry.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        entry.artist,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (current) Icon(Icons.Outlined.GraphicEq, "Playing", tint = MaterialTheme.colorScheme.primary)
                                IconButton(onClick = { container.player.removeQueueItem(index) }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Outlined.Close, "Remove from queue")
                                }
                                IconButton(
                                    onClick = {},
                                    modifier =
                                        Modifier.size(48.dp)
                                            .draggableHandle(onDragStarted = { dragging = true }, onDragStopped = { dragging = false }),
                                ) {
                                    Icon(Icons.Outlined.DragHandle, "Drag to reorder")
                                }
                            }
                        }
                        }
                    }
                }
            }
            Spacer(Modifier.size(24.dp))
        }
    }
}
