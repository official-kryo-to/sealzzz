package app.tokkie.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.tokkie.AppContainer
import app.tokkie.LaunchRequest
import app.tokkie.download.Links
import app.tokkie.ui.add.AddDraft
import app.tokkie.ui.add.AddScreen
import app.tokkie.ui.add.readClipboard
import app.tokkie.ui.library.LibraryScreen
import app.tokkie.ui.player.MiniPlayer
import app.tokkie.ui.player.NowPlayingScreen
import app.tokkie.ui.playlists.PlaylistDetailScreen
import app.tokkie.ui.playlists.PlaylistsScreen
import app.tokkie.ui.settings.AboutScreen
import app.tokkie.ui.settings.LicenseScreen
import app.tokkie.ui.settings.SettingsScreen
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Library("library", "Library", Icons.Outlined.LibraryMusic, Icons.Rounded.LibraryMusic),
    Playlists("playlists", "Playlists", Icons.AutoMirrored.Rounded.QueueMusic, Icons.AutoMirrored.Rounded.QueueMusic),
    Add("add", "Add", Icons.Rounded.AddCircleOutline, Icons.Rounded.AddCircle),
}

@Composable
fun TokkieRoot(container: AppContainer, launchRequest: LaunchRequest?, onLaunchRequestHandled: () -> Unit) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val player by container.player.state.collectAsStateWithLifecycle()
    var nowPlaying by rememberSaveable { mutableStateOf(false) }
    val draft = remember { AddDraft() }

    fun message(text: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text, duration = SnackbarDuration.Short)
        }
    }

    fun openTab(tab: Tab) {
        nav.navigate(tab.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    /** The one-tap "Paste a TikTok link" action used by the empty states. */
    fun pasteLink(playlistId: Long?) {
        val urls = Links.extractUrls(readClipboard(context))
        if (urls.isNotEmpty()) {
            val target = playlistId ?: container.prefs.targetPlaylistId.value
            val added = container.downloads.enqueue(urls, target)
            message(if (added > 0) "Downloading audio…" else "Already in the queue")
        } else {
            draft.playlistOverride = playlistId
            message("Copy a TikTok link first, then paste it here")
        }
        openTab(Tab.Add)
    }

    LaunchedEffect(launchRequest) {
        if (launchRequest == null) return@LaunchedEffect
        nav.currentBackStackEntryFlow.first() // wait until the nav graph exists
        when (launchRequest) {
            LaunchRequest.OpenPlayer -> nowPlaying = true
            LaunchRequest.OpenAdd -> {
                nowPlaying = false
                openTab(Tab.Add)
            }
        }
        onLaunchRequestHandled()
    }

    // Offer a TikTok link found on the clipboard when the app comes to the foreground.
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(windowInfo) {
        snapshotFlow { windowInfo.isWindowFocused }
            .filter { it }
            .collect {
                val clip = readClipboard(context) ?: return@collect
                val urls = Links.extractTikTokUrls(clip)
                if (urls.isEmpty() || clip == container.prefs.lastOfferedClip) return@collect
                container.prefs.lastOfferedClip = clip
                val queued = container.downloads.jobs.value.map { it.url }.toSet()
                val fresh = urls.filter { it !in queued && container.library.findExisting(null, it) == null }
                if (fresh.isEmpty()) return@collect
                val result =
                    snackbar.showSnackbar(
                        message = if (fresh.size == 1) "TikTok link on your clipboard" else "${fresh.size} TikTok links on your clipboard",
                        actionLabel = "Add",
                        withDismissAction = true,
                        duration = SnackbarDuration.Long,
                    )
                if (result == SnackbarResult.ActionPerformed) {
                    container.downloads.enqueue(fresh, container.prefs.targetPlaylistId.value)
                    openTab(Tab.Add)
                }
            }
    }

    BackHandler(enabled = nowPlaying) { nowPlaying = false }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column {
                    AnimatedVisibility(
                        visible = player.hasMedia,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                    ) {
                        MiniPlayer(player, container.player, onExpand = { nowPlaying = true })
                    }
                    BottomNav(nav)
                }
            },
        ) { padding ->
            TokkieNavHost(
                nav = nav,
                container = container,
                draft = draft,
                padding = padding,
                onMessage = ::message,
                onPasteLink = ::pasteLink,
                onOpenTab = ::openTab,
            )
        }

        AnimatedVisibility(
            visible = nowPlaying && player.hasMedia,
            enter = slideInVertically(tween(320)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(280)) { it } + fadeOut(tween(200)),
        ) {
            NowPlayingScreen(container, onCollapse = { nowPlaying = false })
        }
    }
}

@Composable
private fun BottomNav(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val current =
        when {
            route == null -> Tab.Library
            route.startsWith("playlist") -> Tab.Playlists
            route == Tab.Add.route -> Tab.Add
            route == Tab.Library.route -> Tab.Library
            else -> null
        }
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Tab.entries.forEach { tab ->
            val selected = tab == current
            NavigationBarItem(
                selected = selected,
                onClick = {
                    nav.navigate(tab.route) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(if (selected) tab.selectedIcon else tab.icon, null) },
                label = { Text(tab.label) },
            )
        }
    }
}

@Composable
private fun TokkieNavHost(
    nav: NavHostController,
    container: AppContainer,
    draft: AddDraft,
    padding: PaddingValues,
    onMessage: (String) -> Unit,
    onPasteLink: (Long?) -> Unit,
    onOpenTab: (Tab) -> Unit,
) {
    val top = PaddingValues(top = padding.calculateTopPadding())
    NavHost(
        navController = nav,
        startDestination = Tab.Library.route,
        modifier = Modifier.padding(top),
        enterTransition = { fadeIn(tween(180)) },
        exitTransition = { fadeOut(tween(120)) },
    ) {
        composable(Tab.Library.route) {
            LibraryScreen(
                container = container,
                contentPadding = padding,
                onPasteLink = { onPasteLink(null) },
                onOpenSettings = { nav.navigate("settings") },
                onMessage = onMessage,
            )
        }
        composable(Tab.Playlists.route) {
            PlaylistsScreen(
                container = container,
                contentPadding = padding,
                onOpenPlaylist = { nav.navigate("playlist/$it") },
                onOpenSettings = { nav.navigate("settings") },
            )
        }
        composable(Tab.Add.route) { AddScreen(container, draft, padding, onMessage) }
        composable("playlist/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments?.getLong("id") ?: return@composable
            PlaylistDetailScreen(
                container = container,
                playlistId = id,
                contentPadding = padding,
                onBack = { nav.popBackStack() },
                onPasteLink = { onPasteLink(it) },
                onMessage = onMessage,
            )
        }
        composable("settings") {
            SettingsScreen(container, padding, onBack = { nav.popBackStack() }, onOpenAbout = { nav.navigate("about") })
        }
        composable("about") {
            AboutScreen(padding, onBack = { nav.popBackStack() }, onOpenLicense = { nav.navigate("license") })
        }
        composable("license") { LicenseScreen(padding, onBack = { nav.popBackStack() }) }
    }
}
