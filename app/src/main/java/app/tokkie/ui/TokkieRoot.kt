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
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.filled.LibraryMusic as LibraryMusicFilled
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.dp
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
import app.tokkie.games.Difficulty
import app.tokkie.ui.arcade.ArcadeScreen
import app.tokkie.stats.Game
import app.tokkie.ui.arcade.CoverMatchScreen
import app.tokkie.ui.arcade.CalibrateScreen
import app.tokkie.ui.arcade.GuessScreen
import app.tokkie.ui.arcade.TitleScrambleScreen
import app.tokkie.ui.arcade.TrackGameScreen
import app.tokkie.ui.arcade.trackGameRun
import app.tokkie.ui.wrapped.WrappedScreen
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Library("library", "Library", Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusicFilled),
    Playlists("playlists", "Playlists", Icons.AutoMirrored.Outlined.QueueMusic, Icons.AutoMirrored.Outlined.QueueMusic),
    Arcade("arcade", "Arcade", Icons.Outlined.SportsEsports, Icons.Filled.SportsEsports),
    Add("add", "Add", Icons.Outlined.AddCircleOutline, Icons.Filled.AddCircle),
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

    /** The one-tap "Paste a link" action used by the empty states. */
    fun pasteLink(playlistId: Long?) {
        val urls = Links.extractUrls(readClipboard(context))
        if (urls.isNotEmpty()) {
            val target = playlistId ?: container.prefs.targetPlaylistId.value
            val added = container.downloads.enqueue(urls, target)
            message(if (added > 0) "Downloading audio…" else "Already in the queue")
        } else {
            draft.playlistOverride = playlistId
            message("Copy a link first, then paste it here")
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

    // Offer a media link (TikTok, YouTube, SoundCloud…) found on the clipboard when the app comes to the foreground.
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(windowInfo) {
        snapshotFlow { windowInfo.isWindowFocused }
            .filter { it }
            .collect {
                val clip = readClipboard(context) ?: return@collect
                val urls = Links.extractMediaUrls(clip)
                if (urls.isEmpty() || clip == container.prefs.lastOfferedClip) return@collect
                container.prefs.lastOfferedClip = clip
                val queued = container.downloads.jobs.value.map { it.url }.toSet()
                val fresh = urls.filter { it !in queued && container.library.findExisting(null, it) == null }
                if (fresh.isEmpty()) return@collect
                val result =
                    snackbar.showSnackbar(
                        message = if (fresh.size == 1) "${Links.label(fresh.first())} link on your clipboard" else "${fresh.size} links on your clipboard",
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

    // Offer a newer Tokkie found by the daily check, once per release.
    LaunchedEffect(Unit) {
        container.appUpdater.state
            .map { st -> st.latest?.takeIf { st.updateAvailable } }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { release ->
                if (container.prefs.appUpdatePromptedTag == release.tag) return@collect
                container.prefs.appUpdatePromptedTag = release.tag
                val result =
                    snackbar.showSnackbar(
                        message = "Tokkie ${release.version} is available",
                        actionLabel = "Update",
                        withDismissAction = true,
                        duration = SnackbarDuration.Long,
                    )
                if (result == SnackbarResult.ActionPerformed) {
                    nowPlaying = false
                    nav.navigate("settings") { launchSingleTop = true }
                }
            }
    }

    BackHandler(enabled = nowPlaying) { nowPlaying = false }

    val entry by nav.currentBackStackEntryAsState()
    val immersive = entry?.destination?.route?.let { it.startsWith("play/") || it == "wrapped" } == true
    LaunchedEffect(immersive) { if (immersive) nowPlaying = false }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (!immersive) Column {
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
                immersive = immersive,
            )
        }

        AnimatedVisibility(
            visible = nowPlaying && player.hasMedia && !immersive,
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
            route == Tab.Arcade.route -> Tab.Arcade
            else -> null
        }
    val colors = MaterialTheme.colorScheme
    HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
    NavigationBar(containerColor = colors.background, tonalElevation = 0.dp) {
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
                label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                colors =
                    NavigationBarItemDefaults.colors(
                        selectedIconColor = colors.onSurface,
                        selectedTextColor = colors.onSurface,
                        unselectedIconColor = colors.onSurfaceVariant,
                        unselectedTextColor = colors.onSurfaceVariant,
                        indicatorColor = colors.surfaceContainerHigh,
                    ),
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
    immersive: Boolean,
) {
    // Games and Wrapped draw edge to edge and pad themselves.
    val top = PaddingValues(top = if (immersive) 0.dp else padding.calculateTopPadding())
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
        composable(Tab.Arcade.route) {
            ArcadeScreen(
                container = container,
                contentPadding = padding,
                onOpenWrapped = { nav.navigate("wrapped") },
                onPlayTrack = { game, id, difficulty -> nav.navigate("play/track/${game.id}/$id/${difficulty.name}") },
                onPlayLibrary = { game -> nav.navigate("play/lib/${game.id}") },
                onPasteLink = { onPasteLink(null) },
                onOpenSettings = { nav.navigate("settings") },
                onCalibrate = { nav.navigate("play/calibrate") },
            )
        }
        composable("play/calibrate") { CalibrateScreen(container, onExit = { nav.popBackStack() }) }
        composable("wrapped") { WrappedScreen(container, onClose = { nav.popBackStack() }) }
        composable(
            "play/track/{game}/{id}/{difficulty}",
            arguments =
                listOf(
                    navArgument("game") { type = NavType.StringType },
                    navArgument("id") { type = NavType.LongType },
                    navArgument("difficulty") { type = NavType.StringType },
                ),
        ) { e ->
            val game = Game.of(e.arguments?.getString("game").orEmpty())?.takeIf { it.needsTrack } ?: return@composable
            val id = e.arguments?.getLong("id") ?: return@composable
            val difficulty = Difficulty.entries.firstOrNull { it.name == e.arguments?.getString("difficulty") } ?: Difficulty.GROOVE
            TrackGameScreen(container, game, id, difficulty, onExit = { nav.popBackStack() }) { setup -> trackGameRun(game, setup) }
        }
        composable("play/lib/{game}", arguments = listOf(navArgument("game") { type = NavType.StringType })) { e ->
            val onExit: () -> Unit = { nav.popBackStack() }
            when (Game.of(e.arguments?.getString("game").orEmpty())) {
                Game.GUESS -> GuessScreen(container, onExit)
                Game.COVER_MATCH -> CoverMatchScreen(container, onExit)
                Game.SCRAMBLE -> TitleScrambleScreen(container, onExit)
                else -> LaunchedEffect(Unit) { onExit() }
            }
        }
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
