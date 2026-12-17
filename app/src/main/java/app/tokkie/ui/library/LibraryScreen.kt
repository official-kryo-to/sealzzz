package app.tokkie.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.outlined.Checklist
import app.tokkie.ui.components.BulkAction
import app.tokkie.ui.components.SelectionActionBar
import app.tokkie.ui.components.SelectionLogic
import app.tokkie.ui.components.SelectionTopBar
import app.tokkie.ui.components.SwipeActionsBox
import app.tokkie.ui.components.playNextSwipe
import app.tokkie.ui.components.queueSwipe
import androidx.compose.material3.OutlinedButton
import app.tokkie.ui.theme.tokkieTopBarColors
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import app.tokkie.ui.theme.MonoSmall
import app.tokkie.ui.theme.tokkieFieldColors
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
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selection by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    fun stopSelecting() {
        selecting = false
        selection = emptySet()
    }
    BackHandler(enabled = selecting) { stopSelecting() }

    TrackActionsHost(container, onMessage = onMessage) { actions ->
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                if (selecting) {
                    SelectionTopBar(
                        count = selection.size,
                        allSelected = shown.isNotEmpty() && selection.containsAll(shown.map { it.id }),
                        onClose = ::stopSelecting,
                        onToggleAll = { selection = SelectionLogic.toggleAll(selection, shown.map { it.id }) },
                    )
                } else LargeTopAppBar(
                    colors = tokkieTopBarColors(),
                    title = { Text("Library") },
                    actions = {
                        if (!tracks.isNullOrEmpty()) {
                            IconButton(onClick = { selecting = true }) { Icon(Icons.Outlined.Checklist, "Select songs") }
                        }
                        IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "Settings") }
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
                            icon = Icons.Outlined.LibraryMusic,
                            title = "Your library is empty",
                            message = "Copy a link from TikTok, YouTube, SoundCloud or 1,000+ other sites, or share it to Tokkie.",
                            actionLabel = "Paste a link",
                            actionIcon = Icons.Outlined.ContentPaste,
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
                                Button(
                                    shape = MaterialTheme.shapes.small,
                                    onClick = { container.player.play(shown, 0) },
                                    enabled = shown.isNotEmpty(),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(20.dp))
                                    Spacer(Modifier.size(8.dp))
                                    Text("Play")
                                }
                                OutlinedButton(
                                    shape = MaterialTheme.shapes.small,
                                    onClick = { container.player.play(shown, shuffle = true) },
                                    enabled = shown.isNotEmpty(),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Outlined.Shuffle, null, Modifier.size(20.dp))
                                    Spacer(Modifier.size(8.dp))
                                    Text("Shuffle")
                                }
                                Spacer(Modifier.weight(1f))
                                Text(
                                    trackCountLabel(shown.size),
                                    style = MonoSmall,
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
                            SwipeActionsBox(
                                start = playNextSwipe { actions.handle(track, TrackAction.PlayNext) },
                                end = queueSwipe { actions.handle(track, TrackAction.AddToQueue) },
                                enabled = !selecting,
                                modifier = Modifier.animateItem(),
                            ) {
                                TrackRow(
                                    track = track,
                                    isCurrent = player.currentTrackId == track.id,
                                    actions = libraryActions,
                                    onClick = {
                                        if (selecting) selection = SelectionLogic.toggle(selection, track.id)
                                        else container.player.play(shown, shown.indexOf(track))
                                    },
                                    onFavorite = { scope.launch { container.library.toggleFavorite(track.id) } },
                                    onAction = { actions.handle(track, it) },
                                    selected = if (selecting) track.id in selection else null,
                                    onLongClick = {
                                        selecting = true
                                        selection = SelectionLogic.toggle(selection, track.id)
                                    },
                                )
                            }
                        }
                        if (selecting) item(key = "selpad") { Spacer(Modifier.height(88.dp)) }
                    }
            }
        }
        if (selecting) {
            Box(Modifier.fillMaxSize().padding(bottom = contentPadding.calculateBottomPadding()), contentAlignment = Alignment.BottomCenter) {
                SelectionActionBar(
                    count = selection.size,
                    actions = listOf(BulkAction.AddToPlaylist, BulkAction.PlayNext, BulkAction.AddToQueue, BulkAction.Favourite, BulkAction.Delete),
                    onAction = { a ->
                        val chosen = shown.filter { it.id in selection }.ifEmpty { tracks.orEmpty().filter { it.id in selection } }
                        actions.handleMany(chosen, a, onDone = ::stopSelecting)
                    },
                )
            }
        }
    }
}

@Composable
private fun SearchAndSort(query: String, onQuery: (String) -> Unit, sort: LibrarySort, onSort: (LibrarySort) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            placeholder = { Text("Search title or artist") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Outlined.Close, "Clear search") }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            colors = tokkieFieldColors(),
            modifier = Modifier.weight(1f),
        )
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.padding(start = 4.dp).size(56.dp)) {
                Icon(Icons.AutoMirrored.Outlined.Sort, "Sort: ${sort.label}")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                LibrarySort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        trailingIcon = { if (option == sort) Icon(Icons.Outlined.Check, null) },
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
