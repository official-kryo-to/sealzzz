package app.tokkie.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.data.db.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Added 3 songs to Late night", or why nothing was added. */
fun addedMessage(added: Int, asked: Int, playlist: String): String =
    when {
        added == 0 && asked == 1 -> "Already in $playlist"
        added == 0 -> "All already in $playlist"
        added == 1 -> "Added 1 song to $playlist"
        added < asked -> "Added $added songs to $playlist (${asked - added} already there)"
        else -> "Added $added songs to $playlist"
    }

/** Handles a [TrackAction] for a track, or a [BulkAction] for a selection, with the dialogs they need. */
interface TrackActionHandler {
    fun handle(track: Track, action: TrackAction)

    /** [onDone] runs once the action went through (not if a dialog was cancelled): clear the selection there. */
    fun handleMany(tracks: List<Track>, action: BulkAction, onDone: () -> Unit)
}

@Composable
fun TrackActionsHost(
    container: AppContainer,
    /** Set when shown inside a playlist, for "Remove from this playlist". */
    playlistId: Long? = null,
    onMessage: (String) -> Unit,
    content: @Composable (TrackActionHandler) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val library = container.library
    val playlists by library.playlistSummaries.collectAsStateWithLifecycle(emptyList())

    var addToPlaylistsFor by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedPlaylists by rememberSaveable { mutableStateOf<Set<Long>?>(null) }
    var createPlaylistFor by rememberSaveable { mutableStateOf<Long?>(null) }
    var editFor by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteFor by rememberSaveable { mutableStateOf<Long?>(null) }
    var coverFor by rememberSaveable { mutableStateOf<Long?>(null) }
    val editTrack by
        remember(editFor) { editFor?.let(library::track) ?: flowOf(null) }.collectAsStateWithLifecycle(null)
    val deleteTrack by
        remember(deleteFor) { deleteFor?.let(library::track) ?: flowOf(null) }.collectAsStateWithLifecycle(null)

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            val id = coverFor ?: return@rememberLauncherForActivityResult
            coverFor = null
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val path = withContext(Dispatchers.IO) { container.covers.importPicked(uri, "track$id") }
                if (path == null) onMessage("Couldn't read that image")
                else {
                    library.setTrackCover(id, path)
                    library.getTrack(id)?.let(container.player::refreshTrack)
                }
            }
        }

    var bulkPlaylistFor by remember { mutableStateOf<List<Long>?>(null) }
    var bulkCreateFor by remember { mutableStateOf<List<Long>?>(null) }
    var bulkDeleteFor by remember { mutableStateOf<List<Long>?>(null) }
    var bulkDone by remember { mutableStateOf<(() -> Unit)?>(null) }

    val handler = object : TrackActionHandler {
        override fun handleMany(tracks: List<Track>, action: BulkAction, onDone: () -> Unit) {
            if (tracks.isEmpty()) return
            val ids = tracks.map { it.id }
            when (action) {
                BulkAction.AddToPlaylist -> {
                    bulkDone = onDone
                    bulkPlaylistFor = ids
                }
                BulkAction.PlayNext -> {
                    container.player.playNext(tracks)
                    onMessage(if (tracks.size == 1) "Playing next" else "${tracks.size} songs playing next")
                    onDone()
                }
                BulkAction.AddToQueue -> {
                    container.player.addToQueue(tracks)
                    onMessage(if (tracks.size == 1) "Added to queue" else "${tracks.size} songs added to queue")
                    onDone()
                }
                BulkAction.Favourite ->
                    scope.launch {
                        val makeFav = !tracks.all { it.isFavorite }
                        tracks.forEach { library.setFavorite(it.id, makeFav) }
                        onMessage(if (makeFav) "Added to Favourites" else "Removed from Favourites")
                        onDone()
                    }
                BulkAction.RemoveFromPlaylist ->
                    playlistId?.let { pid ->
                        scope.launch {
                            ids.forEach { library.removeFromPlaylist(pid, it) }
                            onMessage(if (ids.size == 1) "Removed from playlist" else "${ids.size} songs removed")
                            onDone()
                        }
                    }
                BulkAction.Delete -> {
                    bulkDone = onDone
                    bulkDeleteFor = ids
                }
            }
        }

        override fun handle(track: Track, action: TrackAction) {
            when (action) {
            TrackAction.PlayNext -> {
                container.player.playNext(track)
                onMessage("Playing next")
            }
            TrackAction.AddToQueue -> {
                container.player.addToQueue(track)
                onMessage("Added to queue")
            }
            TrackAction.AddToPlaylists ->
                scope.launch {
                    selectedPlaylists = library.playlistIdsFor(track.id)
                    addToPlaylistsFor = track.id
                }
            TrackAction.RemoveFromPlaylist ->
                playlistId?.let { pid -> scope.launch { library.removeFromPlaylist(pid, track.id) } }
            TrackAction.Edit -> editFor = track.id
            TrackAction.ChangeCover -> {
                coverFor = track.id
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            TrackAction.ResetCover ->
                scope.launch {
                    library.setTrackCover(track.id, null)
                    library.getTrack(track.id)?.let(container.player::refreshTrack)
                }
            TrackAction.Delete -> deleteFor = track.id
            }
        }
    }

    content(handler)

    bulkPlaylistFor?.let { ids ->
        if (bulkCreateFor == null) {
            ChoosePlaylistDialog(
                count = ids.size,
                playlists = playlists.filter { it.playlist.id != playlistId },
                onDismiss = { bulkPlaylistFor = null },
                onCreatePlaylist = {
                    bulkCreateFor = ids
                    bulkPlaylistFor = null
                },
                onPick = { summary ->
                    bulkPlaylistFor = null
                    scope.launch {
                        val added = library.addManyToPlaylist(summary.playlist.id, ids)
                        onMessage(addedMessage(added, ids.size, summary.playlist.name))
                        bulkDone?.invoke()
                        bulkDone = null
                    }
                },
            )
        }
    }
    bulkCreateFor?.let { ids ->
        TextInputDialog(
            title = "New playlist",
            initial = "",
            label = "Name",
            confirmLabel = "Create",
            onDismiss = { bulkCreateFor = null },
            onConfirm = { name ->
                bulkCreateFor = null
                scope.launch {
                    val newId = library.createPlaylist(name)
                    val added = library.addManyToPlaylist(newId, ids)
                    onMessage(addedMessage(added, ids.size, name))
                    bulkDone?.invoke()
                    bulkDone = null
                }
            },
        )
    }
    bulkDeleteFor?.let { ids ->
        ConfirmDialog(
            title = if (ids.size == 1) "Delete 1 song?" else "Delete ${ids.size} songs?",
            message = "They'll be removed from your device and from every playlist. This can't be undone.",
            confirmLabel = "Delete",
            onDismiss = { bulkDeleteFor = null },
            onConfirm = {
                bulkDeleteFor = null
                ids.forEach(container.player::removeTrack)
                scope.launch {
                    ids.forEach {
                        library.deleteTrack(it)
                        container.beatMaps.forget(it)
                    }
                    onMessage(if (ids.size == 1) "Song deleted" else "${ids.size} songs deleted")
                    bulkDone?.invoke()
                    bulkDone = null
                }
            },
        )
    }

    val addId = addToPlaylistsFor
    val selected = selectedPlaylists
    if (addId != null && selected != null && createPlaylistFor == null) {
        AddToPlaylistsDialog(
            playlists = playlists,
            initiallySelected = selected,
            onDismiss = { addToPlaylistsFor = null },
            onCreatePlaylist = { createPlaylistFor = addId },
            onConfirm = { ids ->
                addToPlaylistsFor = null
                scope.launch {
                    library.setMemberships(addId, ids)
                    onMessage("Playlists updated")
                }
            },
        )
    }

    createPlaylistFor?.let { trackId ->
        TextInputDialog(
            title = "New playlist",
            initial = "",
            label = "Name",
            confirmLabel = "Create",
            onDismiss = { createPlaylistFor = null },
            onConfirm = { name ->
                createPlaylistFor = null
                scope.launch {
                    val newId = library.createPlaylist(name)
                    selectedPlaylists = (selectedPlaylists ?: emptySet()) + newId
                    // The checklist comes back with the new playlist ticked.
                    addToPlaylistsFor = trackId
                }
            },
        )
    }

    val editId = editFor
    if (editId != null) {
        val t = editTrack
        if (t != null && t.id == editId) {
            EditTrackDialog(
                title = t.title,
                artist = t.artist,
                onDismiss = { editFor = null },
                onConfirm = { title, artist ->
                    editFor = null
                    scope.launch {
                        library.renameTrack(editId, title, artist)
                        library.getTrack(editId)?.let(container.player::refreshTrack)
                    }
                },
            )
        }
    }

    val deleteId = deleteFor
    if (deleteId != null) {
        val t = deleteTrack
        ConfirmDialog(
            title = "Delete track?",
            message =
                "\"${t?.title ?: "This track"}\" will be removed from your device and from every playlist. This can't be undone.",
            confirmLabel = "Delete",
            onDismiss = { deleteFor = null },
            onConfirm = {
                deleteFor = null
                container.player.removeTrack(deleteId)
                scope.launch {
                    library.deleteTrack(deleteId)
                    container.beatMaps.forget(deleteId)
                    onMessage("Track deleted")
                }
            },
        )
    }
}
