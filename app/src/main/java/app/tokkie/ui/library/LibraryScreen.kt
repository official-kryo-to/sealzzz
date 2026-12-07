package app.tokkie.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.data.LibrarySort
import app.tokkie.data.db.Track
import app.tokkie.ui.components.EmptyState
import app.tokkie.ui.components.TrackAction
import app.tokkie.ui.components.TrackActionsHost
import app.tokkie.ui.components.TrackRow
import app.tokkie.ui.components.trackCountLabel
import kotlinx.coroutines.launch

/** Search + sort, pure so it can be unit tested. */
fun filterAndSort(tracks: List<Track>, query: String, sort: LibrarySort): List<Track> {
    val q = query.trim()
    val filtered =
        if (q.isEmpty()) tracks
        else tracks.filter { it.title.contains(q, true) || it.artist.contains(q, true) || it.uploader.contains(q, true) }
    return when (sort) {
        LibrarySort.RECENT -> filtered.sortedByDescending { it.addedAt }
        LibrarySort.TITLE -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        LibrarySort.ARTIST ->
            filtered.sortedWith(
                compareBy<Track, String>(String.CASE_INSENSITIVE_ORDER) { it.artist }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            )
    }
}

private val libraryActions =
    listOf(
        TrackAction.PlayNext,
        TrackAction.AddToQueue,
        TrackAction.AddToPlaylists,
        TrackAction.Edit,
        TrackAction.ChangeCover,
        TrackAction.ResetCover,
        TrackAction.Delete,
    )

@Composable
fun LibraryScreen(
    container: AppContainer,
    contentPadding: PaddingValues,
    onPasteLink: () -> Unit,
    onOpenSettings: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val tracks by container.library.allTracks.collectAsStateWithLifecycle(null)
    val sort by container.prefs.librarySort.collectAsStateWithLifecycle()
    val player by container.player.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val shown = remember(tracks, query, sort) { filterAndSort(tracks.orEmpty(), query, sort) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    TrackActionsHost(container, onMessage = onMessage) { actions ->
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                LargeTopAppBar(
                    title = { Text("Library") },
                    actions = {
                        IconButton(onClick = onOpenSettings) { Icon(Icons.Rounded.Settings, "Settings") }
                    },
                    scrollBehavior = scrollBehavior,
                )
            },
            contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        ) { inner ->
            val all = tracks
            when {
                all == null -> Box(Modifier.fillMaxSize())
                all.isEmpty() ->
                    Box(Modifier.fillMaxSize().padding(inner).padding(contentPadding), contentAlignment = Alignment.Center) {
                        EmptyState(
                            icon = Icons.Rounded.LibraryMusic,
                            title = "Your library is empty",
                            message = "Copy a TikTok link, or share one to Tokkie from TikTok.",
                            actionLabel = "Paste a TikTok link",
                            actionIcon = Icons.Rounded.ContentPaste,
                            onAction = onPasteLink,
                        )
                    }
                else ->
                    LazyColumn(
                        Modifier.fillMaxSize().padding(inner),
                        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp),
                    ) {
                        item(key = "search") {
                            SearchAndSort(
                                query = query,
                                onQuery = { query = it },
                                sort = sort,
                                onSort = container.prefs::setLibrarySort,
                            )
                        }
                        item(key = "actions") {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilledTonalButton(
                                    onClick = { container.player.play(shown, 0) },
                                    enabled = shown.isNotEmpty(),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                                    Spacer(Modifier.size(8.dp))
                                    Text("Play")
                                }
                                FilledTonalButton(
                                    onClick = { container.player.play(shown, shuffle = true) },
                                    enabled = shown.isNotEmpty(),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.Shuffle, null, Modifier.size(20.dp))
                                    Spacer(Modifier.size(8.dp))
                                    Text("Shuffle")
                                }
                                Spacer(Modifier.weight(1f))
                                Text(
                                    trackCountLabel(shown.size),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (shown.isEmpty()) {
                            item(key = "nomatch") {
                                Text(
                                    "No tracks match \"$query\"",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(32.dp),
                                )
                            }
                        }
                        items(shown, key = { it.id }) { track ->
                            TrackRow(
                                track = track,
                                isCurrent = player.currentTrackId == track.id,
                                actions = libraryActions,
                                onClick = { container.player.play(shown, shown.indexOf(track)) },
                                onFavorite = { scope.launch { container.library.toggleFavorite(track.id) } },
                                onAction = { actions.handle(track, it) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
            }
        }
    }
}

@Composable
private fun SearchAndSort(query: String, onQuery: (String) -> Unit, sort: LibrarySort, onSort: (LibrarySort) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        TextField(
            value = query,
            onValueChange = onQuery,
            placeholder = { Text("Search title or artist") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, "Clear search") }
            },
            singleLine = true,
            shape = CircleShape,
            colors =
                TextFieldDefaults.colors(
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    disabledIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
            modifier = Modifier.weight(1f).height(56.dp),
        )
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.padding(start = 4.dp).size(56.dp)) {
                Icon(Icons.AutoMirrored.Rounded.Sort, "Sort: ${sort.label}")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                LibrarySort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        trailingIcon = { if (option == sort) Icon(Icons.Rounded.Check, null) },
                        onClick = {
                            menu = false
                            onSort(option)
                        },
                    )
                }
            }
        }
    }
}
