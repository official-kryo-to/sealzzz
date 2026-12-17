package app.tokkie.ui.playlists

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.OutlinedButton
import app.tokkie.ui.theme.tokkieTopBarColors
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.data.db.Track
import app.tokkie.ui.components.ConfirmDialog
import app.tokkie.ui.components.EmptyState
import app.tokkie.ui.components.PlaylistCover
import app.tokkie.ui.components.TextInputDialog
import app.tokkie.ui.components.TrackAction
import app.tokkie.ui.components.TrackActionsHost
import app.tokkie.ui.components.TrackRow
import app.tokkie.ui.components.formatDuration
import app.tokkie.ui.components.trackCountLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Checklist
import app.tokkie.ui.components.BulkAction
import app.tokkie.ui.components.SelectionActionBar
import app.tokkie.ui.components.SelectionLogic
import app.tokkie.ui.components.SelectionTopBar
import app.tokkie.ui.components.SwipeActionsBox
import app.tokkie.ui.components.addedMessage
import app.tokkie.ui.components.playNextSwipe
import app.tokkie.ui.components.removeSwipe
import sh.calvin.reorderable.rememberReorderableLazyListState

private val playlistActions =
    listOf(
        TrackAction.PlayNext,
        TrackAction.AddToQueue,
        TrackAction.AddToPlaylists,
        TrackAction.RemoveFromPlaylist,
        TrackAction.Edit,
        TrackAction.ChangeCover,
        TrackAction.ResetCover,
        TrackAction.Delete,
    )

@Composable
fun PlaylistDetailScreen(
    container: AppContainer,
    playlistId: Long,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onPasteLink: (playlistId: Long) -> Unit,
    onMessage: (String) -> Unit,
) {
    val library = container.library
    val playlist by remember(playlistId) { library.playlist(playlistId) }.collectAsStateWithLifecycle(null)
    val tracks by remember(playlistId) { library.playlistTracks(playlistId) }.collectAsStateWithLifecycle(null)
    val player by container.player.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    // Local copy so drags feel instant; written back to the database when the drag ends.
    var ordered by remember { mutableStateOf<List<Track>>(emptyList()) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(tracks) { if (!dragging) tracks?.let { ordered = it } }

    var menu by remember { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selection by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    var addingSongs by rememberSaveable { mutableStateOf(false) }
    fun stopSelecting() {
        selecting = false
        selection = emptySet()
    }
    BackHandler(enabled = selecting) { stopSelecting() }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    val coverPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val path = withContext(Dispatchers.IO) { container.covers.importPicked(uri, "playlist$playlistId") }
                if (path == null) onMessage("Couldn't read that image") else library.setPlaylistCover(playlistId, path)
            }
        }

    val listState = rememberLazyListState()
    val reorderState =
        rememberReorderableLazyListState(listState) { from, to ->
            val fromIdx = ordered.indexOfFirst { it.id == from.key }
            val toIdx = ordered.indexOfFirst { it.id == to.key }
            if (fromIdx >= 0 && toIdx >= 0) {
                ordered = ordered.toMutableList().apply { add(toIdx, removeAt(fromIdx)) }
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            }
        }

    val p = playlist
    TrackActionsHost(container, playlistId = playlistId, onMessage = onMessage) { actions ->
        Scaffold(
            topBar = {
                if (selecting) {
                    SelectionTopBar(
                        count = selection.size,
                        allSelected = ordered.isNotEmpty() && selection.containsAll(ordered.map { it.id }),
                        onClose = ::stopSelecting,
                        onToggleAll = { selection = SelectionLogic.toggleAll(selection, ordered.map { it.id }) },
                    )
                } else TopAppBar(
                    colors = tokkieTopBarColors(),
                    title = {},
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                    actions = {
                        if (p != null) {
                            IconButton(onClick = { addingSongs = true }) { Icon(Icons.Outlined.Add, "Add songs") }
                            if (ordered.isNotEmpty()) IconButton(onClick = { selecting = true }) { Icon(Icons.Outlined.Checklist, "Select songs") }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Playlist options") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    if (!p.isBuiltIn) {
                                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Choose cover from gallery") },
                                        onClick = {
                                            menu = false
                                            coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        },
                                    )
                                    if (p.customCoverPath != null) {
                                        DropdownMenuItem(
                                            text = { Text("Use automatic cover") },
                                            onClick = { menu = false; scope.launch { library.setPlaylistCover(playlistId, null) } },
                                        )
                                    }
                                    if (!p.isBuiltIn) {
                                        DropdownMenuItem(
                                            text = { Text("Delete playlist", color = MaterialTheme.colorScheme.error) },
                                            onClick = { menu = false; confirmDelete = true },
                                        )
                                    }
                                }
                            }
                        }
                    },
                )
            },
            contentWindowInsets = WindowInsets(0),
        ) { inner ->
            if (p == null) {
                Box(Modifier.fillMaxSize())
                return@Scaffold
            }
            val autoCovers = ordered.take(4).map { it.coverPath }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(inner),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp),
            ) {
                item(key = "header") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            PlaylistCover(
                                customCover = p.customCoverPath,
                                autoCovers = autoCovers,
                                isFavourites = p.isBuiltIn,
                                shape = MaterialTheme.shapes.extraLarge,
                                iconSize = 64.dp,
                                modifier = Modifier.size(220.dp).shadow(16.dp, MaterialTheme.shapes.extraLarge),
                            )
                            SmallFloatingActionButton(
                                onClick = { coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).semantics { contentDescription = "Change cover" },
                            ) {
                                Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp))
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        Text(
                            p.name,
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${trackCountLabel(ordered.size)} · ${formatDuration(ordered.sumOf { it.durationMs })}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                shape = MaterialTheme.shapes.small,
                                onClick = { container.player.play(ordered, 0) },
                                enabled = ordered.isNotEmpty(),
                                modifier = Modifier.height(52.dp).width(140.dp),
                            ) {
                                Icon(Icons.Outlined.PlayArrow, null)
                                Spacer(Modifier.size(8.dp))
                                Text("Play")
                            }
                            OutlinedButton(
                                shape = MaterialTheme.shapes.small,
                                onClick = { container.player.play(ordered, shuffle = true) },
                                enabled = ordered.isNotEmpty(),
                                modifier = Modifier.height(52.dp).width(140.dp),
                            ) {
                                Icon(Icons.Outlined.Shuffle, null)
                                Spacer(Modifier.size(8.dp))
                                Text("Shuffle")
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
                if (!selecting) item(key = "addsongs") {
                    Row(
                        Modifier.fillMaxWidth().clickable { addingSongs = true }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(56.dp),
                        ) {
                            Icon(Icons.Outlined.Add, null, Modifier.padding(16.dp))
                        }
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text("Add songs", style = MaterialTheme.typography.bodyLarge)
                            Text("Pick from your library", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (tracks != null && ordered.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            icon = Icons.AutoMirrored.Outlined.QueueMusic,
                            title = if (p.isBuiltIn) "No favourites yet" else "No tracks yet",
                            message =
                                if (p.isBuiltIn) "Tap the heart on any track and it shows up here."
                                else "Paste a link (a song, or a whole playlist or album) and the audio lands straight in this playlist.",
                            actionLabel = "Paste a link",
                            actionIcon = Icons.Outlined.ContentPaste,
                            onAction = { onPasteLink(playlistId) },
                        )
                    }
                }
                items(ordered, key = { it.id }) { track ->
                    ReorderableItem(reorderState, key = track.id) { isDragging ->
                        SwipeActionsBox(
                            start = playNextSwipe { actions.handle(track, TrackAction.PlayNext) },
                            end = removeSwipe(if (p.isBuiltIn) "Unfavourite" else "Remove") {
                                actions.handle(track, TrackAction.RemoveFromPlaylist)
                                onMessage(if (p.isBuiltIn) "Removed from Favourites" else "Removed from ${p.name}")
                            },
                            enabled = !selecting && !isDragging,
                        ) {
                        Surface(
                            color = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
                            shadowElevation = if (isDragging) 8.dp else 0.dp,
                        ) {
                            TrackRow(
                                track = track,
                                isCurrent = player.currentTrackId == track.id,
                                actions = playlistActions,
                                onClick = {
                                    if (selecting) selection = SelectionLogic.toggle(selection, track.id)
                                    else container.player.play(ordered, ordered.indexOf(track))
                                },
                                onFavorite = { scope.launch { library.toggleFavorite(track.id) } },
                                onAction = { actions.handle(track, it) },
                                selected = if (selecting) track.id in selection else null,
                                onLongClick = {
                                    selecting = true
                                    selection = SelectionLogic.toggle(selection, track.id)
                                },
                                trailing = {
                                    IconButton(
                                        onClick = {},
                                        modifier =
                                            Modifier.draggableHandle(
                                                onDragStarted = {
                                                    dragging = true
                                                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                                },
                                                onDragStopped = {
                                                    val ids = ordered.map { it.id }
                                                    scope.launch {
                                                        library.reorderPlaylist(playlistId, ids)
                                                        dragging = false
                                                    }
                                                },
                                            ),
                                    ) {
                                        Icon(Icons.Outlined.DragHandle, "Drag to reorder")
                                    }
                                },
                            )
                        }
                        }
                    }
                }
                if (selecting) item(key = "selpad") { Spacer(Modifier.height(88.dp)) }
            }
        }
        if (selecting) {
            Box(Modifier.fillMaxSize().padding(bottom = contentPadding.calculateBottomPadding()), contentAlignment = Alignment.BottomCenter) {
                SelectionActionBar(
                    count = selection.size,
                    actions = listOf(BulkAction.AddToPlaylist, BulkAction.PlayNext, BulkAction.AddToQueue, BulkAction.RemoveFromPlaylist, BulkAction.Delete),
                    onAction = { a -> actions.handleMany(ordered.filter { it.id in selection }, a, onDone = ::stopSelecting) },
                )
            }
        }
    }

    if (addingSongs && p != null) {
        AddSongsSheet(
            container = container,
            playlistName = p.name,
            alreadyIn = ordered.map { it.id }.toSet(),
            onDismiss = { addingSongs = false },
            onAdd = { ids ->
                addingSongs = false
                scope.launch {
                    val added = library.addManyToPlaylist(playlistId, ids)
                    onMessage(addedMessage(added, ids.size, p.name))
                }
            },
        )
    }

    if (renaming && p != null) {
        TextInputDialog(
            title = "Rename playlist",
            initial = p.name,
            label = "Name",
            confirmLabel = "Save",
            onDismiss = { renaming = false },
            onConfirm = {
                renaming = false
                scope.launch { library.renamePlaylist(playlistId, it) }
            },
        )
    }
    if (confirmDelete && p != null) {
        ConfirmDialog(
            title = "Delete playlist?",
            message = "\"${p.name}\" will be deleted. The tracks stay in your library.",
            confirmLabel = "Delete",
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    library.deletePlaylist(playlistId)
                    onBack()
                }
            },
        )
    }
}
