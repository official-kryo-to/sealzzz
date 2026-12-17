package app.tokkie.ui.playlists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.data.LibrarySort
import app.tokkie.data.db.Track
import app.tokkie.ui.components.CoverImage
import app.tokkie.ui.components.SelectionLogic
import app.tokkie.ui.components.formatDuration
import app.tokkie.ui.library.filterAndSort
import app.tokkie.ui.theme.MonoSmall
import app.tokkie.ui.theme.tokkieFieldColors

/**
 * Pick songs from the library to add to a playlist: search, tick as many as you like, add them in
 * one go. Songs already in the playlist are shown as added.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSongsSheet(
    container: AppContainer,
    playlistName: String,
    alreadyIn: Set<Long>,
    onDismiss: () -> Unit,
    onAdd: (List<Long>) -> Unit,
) {
    val all by container.library.allTracks.collectAsStateWithLifecycle(emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    val shown = remember(all, query) { filterAndSort(all, query, LibrarySort.RECENT) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.fillMaxHeight(0.92f).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Close") }
                Column(Modifier.weight(1f)) {
                    Text("Add songs", style = MaterialTheme.typography.titleMedium)
                    Text("to $playlistName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val addable = shown.map { it.id }.filter { it !in alreadyIn }
                TextButton(onClick = { picked = SelectionLogic.toggleAll(picked, addable) }, enabled = addable.isNotEmpty()) {
                    Text(if (addable.isNotEmpty() && picked.containsAll(addable)) "None" else "All")
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search your library") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear search") } },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = tokkieFieldColors(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.weight(1f)) {
                if (shown.isEmpty()) {
                    item {
                        Text(
                            if (all.isEmpty()) "Your library is empty. Add music first." else "No songs match \"$query\"",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
                items(shown, key = { it.id }) { t -> PickRow(t, added = t.id in alreadyIn, picked = t.id in picked) { picked = SelectionLogic.toggle(picked, t.id) } }
            }
            Button(
                onClick = { onAdd(all.filter { it.id in picked }.map { it.id }) },
                enabled = picked.isNotEmpty(),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp),
            ) {
                Text(if (picked.isEmpty()) "Pick songs to add" else if (picked.size == 1) "Add 1 song" else "Add ${picked.size} songs")
            }
        }
    }
}

@Composable
private fun PickRow(track: Track, added: Boolean, picked: Boolean, onToggle: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !added, onClick = onToggle).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(
            if (added || picked) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            if (added) "Already in playlist" else if (picked) "Picked" else "Not picked",
            tint = if (added) c.outline else if (picked) c.onSurface else c.outline,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(14.dp))
        CoverImage(track.coverPath, Modifier.size(48.dp), shape = MaterialTheme.shapes.small)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (added) c.onSurfaceVariant else c.onSurface)
            Text(
                if (added) "Already in this playlist" else "${track.artist} · ${formatDuration(track.durationMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
