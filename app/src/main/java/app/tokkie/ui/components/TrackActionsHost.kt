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

/** Handles a [TrackAction] for a track, including the dialogs and the photo picker it needs. */
fun interface TrackActionHandler {
    fun handle(track: Track, action: TrackAction)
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

    val handler = TrackActionHandler { track, action ->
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

    content(handler)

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
