package com.ivor.openstream.presentation.navigation

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ivor.openstream.R
import com.ivor.openstream.data.local.entity.LOCAL_MEDIA_TYPE
import com.ivor.openstream.data.settings.NavBarStyle
import com.ivor.openstream.data.settings.StartScreen
import com.ivor.openstream.domain.model.BrowseGenre
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.LocalPageTint
import com.ivor.openstream.presentation.components.LocalScreenTransition
import com.ivor.openstream.presentation.components.LocalSharedTransition
import com.ivor.openstream.presentation.components.LocalWindowWidthClass
import com.ivor.openstream.presentation.components.PageTint
import com.ivor.openstream.presentation.details.DetailsScreen
import com.ivor.openstream.presentation.downloads.DownloadsScreen
import com.ivor.openstream.presentation.home.HomeScreen
import com.ivor.openstream.presentation.library.LibraryScreen
import com.ivor.openstream.presentation.lists.CustomListScreen
import com.ivor.openstream.presentation.marketplace.MarketplaceScreen
import com.ivor.openstream.presentation.marketplace.SourcesPage
import com.ivor.openstream.presentation.person.PersonScreen
import com.ivor.openstream.presentation.player.PlayerScreen
import com.ivor.openstream.presentation.player.session.MiniPlayer
import com.ivor.openstream.presentation.player.session.CarryVideoAway
import com.ivor.openstream.presentation.player.session.LocalVideoFlight
import com.ivor.openstream.presentation.player.session.MiniPlayerViewModel
import com.ivor.openstream.presentation.player.session.RisingDock
import com.ivor.openstream.presentation.player.session.VideoFlightOverlay
import com.ivor.openstream.presentation.player.session.rememberVideoFlight
import com.ivor.openstream.presentation.profiles.ManageProfilesScreen
import com.ivor.openstream.presentation.profiles.ProfilesViewModel
import com.ivor.openstream.presentation.profiles.WhoIsWatchingScreen
import com.ivor.openstream.presentation.search.SearchScreen
import com.ivor.openstream.presentation.settings.SettingsScreen
import com.ivor.openstream.presentation.settings.VideoShaderSettingsScreen
import com.ivor.openstream.presentation.shortcuts.AppShortcut
import com.ivor.openstream.presentation.shortcuts.ShortcutRequest
import com.ivor.openstream.presentation.stats.StatsScreen
import com.ivor.openstream.presentation.update.UpdateScreen
import com.ivor.openstream.presentation.watch_history.WatchHistoryScreen
import com.ivor.openstream.presentation.watch_later.WatchLaterScreen
import com.ivor.openstream.presentation.welcome.WelcomeScreen
import com.ivor.openstream.presentation.widget.ResumeRequest
import com.ivor.openstream.ui.theme.ExpressiveShapes
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

sealed class Screen(
    val route: String,
    val label: String = "",
    @StringRes val labelRes: Int? = null,
    val icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    data object Home : Screen("home", "Home", R.string.nav_home, Icons.Default.Home)
    data object Search : Screen("search", "Search", R.string.nav_search, Icons.Default.Search)
    data object Library : Screen("library")
    data object Genre : Screen("genre/{genre}") {
        fun createRoute(genre: BrowseGenre) = "genre/${genre.name}"
    }
    data object WatchLater : Screen("watch_later", "Saved", R.string.nav_saved, Icons.Default.Bookmark)
    data object Downloads : Screen("downloads", "Downloads", R.string.nav_downloads, Icons.Default.Download)
    data object History : Screen("history", "History", R.string.nav_history, Icons.Default.History)
    data object Update : Screen("update")
    data object Settings : Screen("settings")
    data object VideoShaders : Screen("video_shaders")
    data object Marketplace : Screen("marketplace?page={page}") {
        fun createRoute(page: SourcesPage?) = if (page == null) "marketplace" else "marketplace?page=$page"
    }
    data object Calendar : Screen("calendar")
    data object Stats : Screen("stats")
    data object Person : Screen("person/{personId}") {
        fun createRoute(personId: Int) = "person/$personId"
    }

    data object Profiles : Screen("profiles")

    data object CustomList : Screen("list/{listId}") {
        fun createRoute(listId: Long) = "list/$listId"
    }

    data object Details : Screen("details/{mediaType}/{animeId}") {
        fun createRoute(mediaType: String, animeId: Int) = "details/$mediaType/$animeId"
    }

    data object Player : Screen("player/{mediaType}/{animeId}/{season}/{episode}?downloadId={downloadId}&localMediaId={localMediaId}") {
        fun createRoute(
            mediaType: String = "tv",
            animeId: Int = 0,
            season: Int = 0,
            episode: Int = 0,
            downloadId: String? = null,
            localMediaId: Long? = null
        ): String {
            val base = "player/$mediaType/$animeId/$season/$episode"
            val params = mutableListOf<String>()
            if (downloadId != null) params.add("downloadId=$downloadId")
            if (localMediaId != null) params.add("localMediaId=$localMediaId")
            return if (params.isNotEmpty()) "$base?${params.joinToString("&")}" else base
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun AppNavigation(
    navController: NavHostController = rememberNavController(),
    windowSizeClass: WindowWidthSizeClass = WindowWidthSizeClass.Compact,
    shortcutRequest: ShortcutRequest? = null,
    onShortcutHandled: () -> Unit = {},
    deepLinkRequest: DeepLinkRequest? = null,
    onDeepLinkHandled: () -> Unit = {},
    resumeRequest: ResumeRequest? = null,
    onResumeHandled: () -> Unit = {}
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val currentTab = DockTab.of(currentDestination?.route)
    val isCompact = windowSizeClass == WindowWidthSizeClass.Compact
    val isOnPlayer = currentDestination?.route?.startsWith("player/") == true
    val miniPlayerViewModel: MiniPlayerViewModel = hiltViewModel()
    val nowPlaying by miniPlayerViewModel.session.nowPlaying.collectAsState()
    val pendingPlayback by miniPlayerViewModel.handoff.pending.collectAsState()
    val appViewModel: AppViewModel = hiltViewModel()
    // The tab Settings says to open on; fixed for this NavHost, which can't change its start.
    val startRoute = remember {
        when (appViewModel.startScreen) {
            StartScreen.HOME -> Screen.Home.route
            StartScreen.SEARCH -> Screen.Search.route
            StartScreen.SAVED -> Screen.WatchLater.route
            StartScreen.DOWNLOADS -> Screen.Downloads.route
            StartScreen.HISTORY -> Screen.History.route
        }
    }
    val profilesViewModel: ProfilesViewModel = hiltViewModel()
    val profiles by profilesViewModel.profiles.collectAsState()
    val activeProfile by profilesViewModel.activeProfile.collectAsState()
    val showLaunchPicker by profilesViewModel.showLaunchPicker.collectAsState()
    val access by profilesViewModel.access.collectAsState()
    val profileLocked = access == ProfilesViewModel.Access.LOCKED
    var showProfilePicker by rememberSaveable { mutableStateOf(false) }
    val isOnline by appViewModel.isOnline.collectAsState()
    val navBarStyle by appViewModel.navBarStyle.collectAsState()
    val dockedNavBar = navBarStyle == NavBarStyle.DOCKED
    val dockState = rememberDockState()
    // Every page starts with the whole dock in view.
    LaunchedEffect(currentDestination?.route) { dockState.unfold() }
    // Something on the page has taken the whole screen, so the tabs step aside.
    var pageCovered by remember { mutableStateOf(false) }
    val pageTint = remember { PageTint() }
    var dockedBarHeightPx by remember { mutableIntStateOf(0) }

    fun openTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openTab(screen: Screen) = openTab(screen.route)

    // A second tap on the open tab goes back to its front page, then to the top of it (or, on
    // Search, into the search box).
    fun onTab(tab: DockTab) {
        dockState.unfold()
        val route = currentDestination?.route
        when {
            route == tab.route -> navController.currentBackStackEntry?.savedStateHandle?.set(
                if (tab == DockTab.SEARCH) "focusSearch" else "scrollToTop",
                System.currentTimeMillis()
            )
            currentTab == tab && navController.popBackStack(tab.route, inclusive = false) -> Unit
            else -> openTab(tab.route)
        }
    }

    // Saved, Downloads or History can be the page the app opens on; back from there has nowhere to go.
    fun goBack() {
        if (navController.previousBackStackEntry == null) openTab(DockTab.LIBRARY.route) else navController.popBackStack()
    }

    LaunchedEffect(shortcutRequest) {
        val request = shortcutRequest ?: return@LaunchedEffect
        // Nothing opens, let alone plays, behind the PIN.
        profilesViewModel.access.first { it == ProfilesViewModel.Access.OPEN }
        when (request.shortcut) {
            AppShortcut.SEARCH -> openTab(Screen.Search)
            AppShortcut.DOWNLOADS -> openTab(Screen.Downloads)
            AppShortcut.CONTINUE_WATCHING -> {
                val latest = appViewModel.latestContinueWatching()
                if (latest == null) {
                    openTab(Screen.Home)
                } else {
                    navController.navigate(
                        Screen.Player.createRoute(latest.mediaType, latest.tmdbId, latest.season, latest.episode)
                    ) { launchSingleTop = true }
                }
            }
        }
        onShortcutHandled()
    }

    LaunchedEffect(deepLinkRequest) {
        val request = deepLinkRequest ?: return@LaunchedEffect
        profilesViewModel.access.first { it == ProfilesViewModel.Access.OPEN }
        navController.navigate(Screen.Details.createRoute(request.mediaType, request.tmdbId))
        onDeepLinkHandled()
    }

    // A row tapped on the home screen widget. The row says whose it is, which answers "Who's
    // watching?" too, but never for a profile with a PIN or one that is no longer active.
    LaunchedEffect(resumeRequest) {
        val request = resumeRequest ?: return@LaunchedEffect
        val profile = profilesViewModel.activeProfile.filterNotNull().first()
        if (profile.id == request.profileId && !profile.hasPin) {
            profilesViewModel.dismissLaunchPicker()
            showProfilePicker = false
            val open = navController.currentBackStackEntry
                ?.takeIf { it.destination.route == Screen.Player.route }?.arguments
            val alreadyOpen = open != null &&
                open.getString("mediaType") == request.mediaType && open.getInt("animeId") == request.tmdbId &&
                open.getInt("season") == request.season && open.getInt("episode") == request.episode
            if (!alreadyOpen) {
                navController.navigate(
                    Screen.Player.createRoute(request.mediaType, request.tmdbId, request.season, request.episode)
                ) { popUpTo(Screen.Player.route) { inclusive = true } }
            }
        }
        onResumeHandled()
    }

    // Last top-level tab the user was on, so the rail keeps showing where they came from on Details etc.
    var lastTab by rememberSaveable { mutableStateOf(DockTab.HOME) }
    LaunchedEffect(currentTab) { currentTab?.let { lastTab = it } }
    // Tablets keep the rail on every screen but the player; phones only show the toolbar on tabs.
    val showRail = !isCompact && !isOnPlayer
    // "Remove animations" kills screen transitions as well as in-screen motion.
    val animatedNav = !com.ivor.openstream.presentation.components.ExpressiveMotion.reducedMotion()
    // Set when the mini player opens the player, so it rises out of the card instead of fading in.
    var playerFromMini by remember { mutableStateOf(false) }
    LaunchedEffect(isOnPlayer) { if (!isOnPlayer) playerFromMini = false }
    // The player stays in this list until its exit animation ends. The mini player waits for that, or
    // for the video to land on it: its video view takes the surface from the player.
    val visibleEntries by navController.visibleEntries.collectAsState()
    val playerOnScreen = visibleEntries.any { it.destination.route == Screen.Player.route }
    val flight = rememberVideoFlight()
    val castStatus by miniPlayerViewModel.session.castStatus.collectAsState()
    val nativeHdr by miniPlayerViewModel.session.nativeHdr.collectAsState()
    SideEffect {
        flight.onPlayer = isOnPlayer
        // HDR video is drawn in a window of its own, which can't be shrunk or rounded.
        flight.carries = animatedNav && nowPlaying != null && (!nativeHdr || castStatus.isCasting)
    }
    LaunchedEffect(flight.active) { if (flight.active) flight.liftsDock = true }
    LaunchedEffect(isOnPlayer, playerOnScreen) {
        if (isOnPlayer || !playerOnScreen) {
            flight.landed = false
        } else {
            snapshotFlow { flight.active && flight.progress >= 1f }.first { it }
            flight.landed = true
        }
    }

    CompositionLocalProvider(
        LocalWindowWidthClass provides windowSizeClass,
        LocalPageTint provides pageTint,
        LocalVideoFlight provides flight
    ) {
    Row(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = showRail,
            enter = slideInHorizontally { -it } + fadeIn(),
            exit = slideOutHorizontally { -it } + fadeOut()
        ) {
            // Compact rail (labels under icons) on the page's own background, centered on the
            // edge: it reads as part of the screen rather than a separate drawer strip.
            Box(Modifier.background(MaterialTheme.colorScheme.background)) {
            Crossfade(pageTint.paint, animationSpec = ExpressiveMotion.finiteEffectsSpec(), label = "Rail colour", modifier = Modifier.matchParentSize()) { paint ->
                Box(Modifier.fillMaxSize().drawBehind { paint?.invoke(this) })
            }
            WideNavigationRail(
                modifier = Modifier.fillMaxHeight(),
                // Clear of a display cutout too, which sits on this edge when a phone is on its side.
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
                colors = WideNavigationRailDefaults.colors(
                    containerColor = Color.Transparent
                ),
                arrangement = Arrangement.Center
            ) {
                DockTab.entries.forEach { tab ->
                    val selected = tab == lastTab
                    WideNavigationRailItem(
                        selected = selected,
                        railExpanded = false,
                        onClick = { onTab(tab) },
                        icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                        label = { Text(stringResource(tab.label)) }
                    )
                }
            }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .nestedScroll(dockState.connection)
                // The rail already sits on the start edge, so screens beside it don't pad for it.
                .then(
                    if (showRail) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                    else Modifier
                )
        ) {
            SharedTransitionLayout {
            CompositionLocalProvider(LocalSharedTransition provides this, LocalNavController provides navController) {
            NavHost(
                navController = navController,
                startDestination = startRoute,
                modifier = Modifier.fillMaxSize(),
                enterTransition = { with(NavTransitions) { enter(animatedNav, playerFromMini) } },
                exitTransition = { with(NavTransitions) { exit(animatedNav, playerFromMini) } },
                popEnterTransition = { with(NavTransitions) { popEnter(animatedNav) } },
                popExitTransition = { with(NavTransitions) { popExit(animatedNav) } },
                predictivePopEnterTransition = { NavTransitions.predictivePopEnter() },
                predictivePopExitTransition = { with(NavTransitions) { predictivePopExit(animatedNav) } }
            ) {
                screen(Screen.Home.route) { backStackEntry ->
                    val scrollToTop = backStackEntry.savedStateHandle.getStateFlow("scrollToTop", 0L).collectAsState().value
                    HomeScreen(
                        scrollToTop = scrollToTop,
                        onCover = { pageCovered = it },
                        somethingPlaying = nowPlaying != null || pendingPlayback != null,
                        onAnimeClick = { animeId, mediaType ->
                            navController.navigate(Screen.Details.createRoute(mediaType, animeId))
                        },
                        onResume = { progress ->
                            navController.navigate(
                                Screen.Player.createRoute(
                                    mediaType = progress.mediaType,
                                    animeId = progress.tmdbId,
                                    season = progress.season,
                                    episode = progress.episode
                                )
                            )
                        },
                        onPlay = { mediaType, id ->
                            navController.navigate(Screen.Player.createRoute(mediaType, id, season = 1, episode = 1))
                        },
                        onOpenDownloads = { openTab(Screen.Downloads) },
                        onOpenDetails = { mediaType, id ->
                            navController.navigate(Screen.Details.createRoute(mediaType, id))
                        },
                        onSettingsClick = { navController.navigate(Screen.Settings.route) },
                        profile = activeProfile,
                        onSwitchProfile = { showProfilePicker = true }
                    )
                }

                screen(Screen.Search.route) { backStackEntry ->
                    val focusTrigger =
                        backStackEntry.savedStateHandle.getStateFlow("focusSearch", 0L).collectAsState().value
                    SearchScreen(
                        onBackClick = { navController.popBackStack() },
                        onAnimeClick = { animeId, mediaType ->
                            navController.navigate(Screen.Details.createRoute(mediaType, animeId))
                        },
                        focusTrigger = focusTrigger,
                        onOpenGenre = { genre -> navController.navigate(Screen.Genre.createRoute(genre)) }
                    )
                }

                // A genre tapped on a title page: the same screen, but on top, so Back returns to the title.
                screen(
                    route = Screen.Genre.route,
                    arguments = listOf(navArgument("genre") { type = NavType.StringType })
                ) { backStackEntry ->
                    SearchScreen(
                        onBackClick = { navController.popBackStack() },
                        onAnimeClick = { animeId, mediaType ->
                            navController.navigate(Screen.Details.createRoute(mediaType, animeId))
                        },
                        startGenre = BrowseGenre.entries.firstOrNull { it.name == backStackEntry.arguments?.getString("genre") }
                    )
                }

                screen(Screen.Library.route) { backStackEntry ->
                    val scrollToTop = backStackEntry.savedStateHandle.getStateFlow("scrollToTop", 0L).collectAsState().value
                    LibraryScreen(
                        onOpenTitle = { type, id -> navController.navigate(Screen.Details.createRoute(type, id)) },
                        onPlayDownload = { download ->
                            navController.navigate(
                                Screen.Player.createRoute(
                                    download.mediaType,
                                    download.tmdbId,
                                    download.season,
                                    download.episode,
                                    downloadId = download.downloadId
                                )
                            )
                        },
                        onResume = { entry ->
                            navController.navigate(
                                Screen.Player.createRoute(entry.mediaType, entry.tmdbId, entry.season, entry.episode)
                            )
                        },
                        onOpenSaved = { navController.navigate(Screen.WatchLater.route) },
                        onOpenDownloads = { navController.navigate(Screen.Downloads.route) },
                        onOpenHistory = { navController.navigate(Screen.History.route) },
                        onOpenCalendar = { navController.navigate(Screen.Calendar.route) },
                        onOpenStats = { navController.navigate(Screen.Stats.route) },
                        onOpenList = { listId -> navController.navigate(Screen.CustomList.createRoute(listId)) },
                        onBrowse = { openTab(Screen.Home) },
                        scrollToTop = scrollToTop
                    )
                }

                screen(Screen.WatchLater.route) {
                    WatchLaterScreen(
                        onBackClick = ::goBack,
                        onAnimeClick = { animeId, mediaType ->
                            navController.navigate(Screen.Details.createRoute(mediaType, animeId))
                        }
                    )
                }

                screen(Screen.Calendar.route) {
                    com.ivor.openstream.presentation.calendar.CalendarScreen(
                        onBackClick = { navController.popBackStack() },
                        onOpenDetails = { id, type ->
                            navController.navigate(Screen.Details.createRoute(type, id))
                        },
                        onPlay = { item ->
                            navController.navigate(
                                Screen.Player.createRoute(
                                    mediaType = item.mediaType,
                                    animeId = item.tmdbId,
                                    season = item.season ?: 0,
                                    episode = item.episode ?: 0
                                )
                            )
                        }
                    )
                }

                screen(
                    route = Screen.CustomList.route,
                    arguments = listOf(navArgument("listId") { type = NavType.LongType })
                ) {
                    CustomListScreen(
                        onBackClick = { navController.popBackStack() },
                        onOpenTitle = { id, type ->
                            navController.navigate(Screen.Details.createRoute(type, id))
                        }
                    )
                }

                screen(Screen.Downloads.route) {
                    DownloadsScreen(
                        onBackClick = ::goBack,
                        onDownloadClick = { download ->
                            navController.navigate(
                                Screen.Player.createRoute(
                                    mediaType = download.mediaType,
                                    animeId = download.tmdbId,
                                    season = download.season,
                                    episode = download.episode,
                                    downloadId = download.downloadId
                                )
                            )
                        },
                        onLocalMediaClick = { localMedia ->
                            navController.navigate(
                                Screen.Player.createRoute(
                                    mediaType = LOCAL_MEDIA_TYPE,
                                    animeId = localMedia.id.toInt(),
                                    season = 0,
                                    episode = 0,
                                    localMediaId = localMedia.id
                                )
                            )
                        }
                    )
                }

                screen(Screen.History.route) {
                    WatchHistoryScreen(
                        onBackClick = ::goBack,
                        onOpenStats = { navController.navigate(Screen.Stats.route) },
                        onResume = { entry ->
                            navController.navigate(
                                Screen.Player.createRoute(entry.mediaType, entry.tmdbId, entry.season, entry.episode)
                            )
                        },
                        onOpenDetails = { mediaType, id ->
                            navController.navigate(Screen.Details.createRoute(mediaType, id))
                        }
                    )
                }

                screen(Screen.Stats.route) {
                    StatsScreen(
                        onBackClick = { navController.popBackStack() },
                        onOpenDetails = { mediaType, id ->
                            navController.navigate(Screen.Details.createRoute(mediaType, id))
                        }
                    )
                }

                screen(Screen.Update.route) {
                    UpdateScreen(
                        onBackClick = { navController.popBackStack() }
                    )
                }

                screen(Screen.Settings.route) {
                    SettingsScreen(
                        onBackClick = { navController.popBackStack() },
                        onOpenSources = { navController.navigate(Screen.Marketplace.createRoute(it)) },
                        onOpenProfiles = { navController.navigate(Screen.Profiles.route) },
                        onOpenVideoShaders = { navController.navigate(Screen.VideoShaders.route) },
                        onOpenUpdates = { navController.navigate(Screen.Update.route) }
                    )
                }

                screen(Screen.VideoShaders.route) {
                    VideoShaderSettingsScreen(
                        onBackClick = { navController.popBackStack() }
                    )
                }

                screen(Screen.Profiles.route) {
                    ManageProfilesScreen(
                        viewModel = profilesViewModel,
                        onBackClick = { navController.popBackStack() }
                    )
                }

                screen(
                    route = Screen.Marketplace.route,
                    arguments = listOf(navArgument("page") { type = NavType.StringType; nullable = true })
                ) { entry ->
                    MarketplaceScreen(
                        onBackClick = { navController.popBackStack() },
                        startPage = SourcesPage.entries.firstOrNull { it.name == entry.arguments?.getString("page") }
                    )
                }

                screen(
                    route = Screen.Details.route,
                    arguments = listOf(
                        navArgument("mediaType") { type = NavType.StringType },
                        navArgument("animeId") { type = NavType.IntType }
                    )
                ) { backStackEntry ->
                    val mediaType = backStackEntry.arguments?.getString("mediaType") ?: "tv"
                    val animeId = backStackEntry.arguments?.getInt("animeId") ?: return@screen
                    DetailsScreen(
                        mediaType = mediaType,
                        onBackClick = { navController.popBackStack() },
                        onPlayClick = { season, episode ->
                            navController.navigate(Screen.Player.createRoute(mediaType, animeId, season, episode))
                        },
                        onOpenTitle = { id, type ->
                            navController.navigate(Screen.Details.createRoute(type, id))
                        },
                        onOpenPerson = { personId ->
                            navController.navigate(Screen.Person.createRoute(personId))
                        },
                        onOpenGenre = { genre -> navController.navigate(Screen.Genre.createRoute(genre)) },
                        onOpenDownloads = {
                            navController.navigate(Screen.Downloads.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }

                screen(
                    route = Screen.Person.route,
                    arguments = listOf(navArgument("personId") { type = NavType.IntType })
                ) {
                    PersonScreen(
                        onBackClick = { navController.popBackStack() },
                        onOpenTitle = { id, type ->
                            navController.navigate(Screen.Details.createRoute(type, id))
                        }
                    )
                }

                screen(
                    route = Screen.Player.route,
                    arguments = listOf(
                        navArgument("mediaType") { type = NavType.StringType },
                        navArgument("animeId") { type = NavType.IntType },
                        navArgument("season") { type = NavType.IntType },
                        navArgument("episode") { type = NavType.IntType },
                        navArgument("downloadId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument("localMediaId") {
                            type = NavType.LongType
                            defaultValue = -1L
                        }
                    )
                ) { backStackEntry ->
                    val mediaType = backStackEntry.arguments?.getString("mediaType") ?: "tv"
                    val animeId = backStackEntry.arguments?.getInt("animeId") ?: return@screen
                    val initialSeason = backStackEntry.arguments?.getInt("season") ?: return@screen
                    val initialEpisode = backStackEntry.arguments?.getInt("episode") ?: return@screen
                    val initialDownloadId = backStackEntry.arguments?.getString("downloadId")
                    val initialLocalMediaId = backStackEntry.arguments?.getLong("localMediaId")?.takeIf { it != -1L }
                    var season by rememberSaveable(backStackEntry.id) { mutableIntStateOf(initialSeason) }
                    var episode by rememberSaveable(backStackEntry.id) { mutableIntStateOf(initialEpisode) }
                    var downloadId by rememberSaveable(backStackEntry.id) { mutableStateOf(initialDownloadId) }
                    var localMediaIdArg by rememberSaveable(backStackEntry.id) { mutableStateOf(initialLocalMediaId) }

                    CarryVideoAway(flight) {
                        val current = navController.currentBackStackEntry
                        val below = navController.previousBackStackEntry
                        when {
                            // A back gesture is held: nothing has closed yet.
                            current?.id == backStackEntry.id -> below?.destination?.route != Screen.Player.route
                            // Another episode takes this one's place, and the video stays a page.
                            current?.destination?.route == Screen.Player.route -> false
                            // A page opened on top. Only the video leaves, if there is one.
                            below?.id == backStackEntry.id -> flight.carries
                            else -> true
                        }
                    }
                    PlayerScreen(
                        mediaType = mediaType,
                        tmdbId = animeId,
                        season = season,
                        episode = episode,
                        downloadId = downloadId,
                        localMediaId = localMediaIdArg,
                        onBackClick = { navController.popBackStack() },
                        onOpenDetails = { type, id ->
                            navController.navigate(Screen.Details.createRoute(type, id)) { launchSingleTop = true }
                        },
                        onOpenTitle = { id, type ->
                            navController.navigate(Screen.Details.createRoute(type, id))
                        },
                        onEpisodeClick = { newSeason, newEpisode ->
                            // Switch episodes in place so fullscreen, rotation lock, immersive
                            // window chrome, and swipe brightness survive the transition instead
                            // of being reset when the outgoing PlayerScreen is disposed.
                            season = newSeason
                            episode = newEpisode
                            downloadId = null
                            localMediaIdArg = null
                            backStackEntry.arguments?.apply {
                                putInt("season", newSeason)
                                putInt("episode", newEpisode)
                                remove("downloadId")
                                putLong("localMediaId", -1L)
                            }
                        }
                    )
                }
            }
            }
            }

            val onDownloads = currentDestination?.route == Screen.Downloads.route
            androidx.compose.animation.AnimatedVisibility(
                visible = !isOnline && !isOnPlayer,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                OfflineBanner(
                    showDownloadsAction = !onDownloads,
                    onOpenDownloads = { openTab(Screen.Downloads) }
                )
            }

            // While the video is on its way down, the dock is already the one of the page below.
            val dockTab = if (isOnPlayer && flight.active) {
                DockTab.of(navController.previousBackStackEntry?.destination?.route)
            } else {
                currentTab
            }
            val showTabs = dockTab != null && isCompact && !pageCovered
            val dockInsets = WindowInsets.safeDrawing.union(WindowInsets.navigationBarsIgnoringVisibility)
            val safeBottom = dockInsets.asPaddingValues().calculateBottomPadding()
            val dockedHeight = with(LocalDensity.current) {
                if (dockedBarHeightPx > 0) dockedBarHeightPx.toDp() else safeBottom + DockedBarFallbackHeight
            }
            // The dock makes room for the video as soon as it sets off, but may only take it once it is
            // there. A player that leaves without a flight keeps the video until it is gone.
            val videoReady = !playerOnScreen || flight.landed
            val showPlayer = (flight.active || (!isOnPlayer && videoReady)) && (nowPlaying != null || pendingPlayback != null)
            val dockTabs = showTabs && !dockedNavBar
            val dockBottom by animateDpAsState(
                targetValue = if (showTabs && dockedNavBar) dockedHeight + 8.dp else safeBottom + 12.dp,
                // The video is aimed at the dock's resting place, which must not move meanwhile.
                animationSpec = if (flight.active) snap() else ExpressiveMotion.spatialSpec(),
                label = "Dock clearance"
            )
            val dockFade = ExpressiveMotion.finiteEffectsSpec()
            val dockSlide = ExpressiveMotion.finiteSpatialSpec()
            // Held while the dock leaves, so it does not fall back to the app's own colours on the way out.
            val playingItem = nowPlaying ?: pendingPlayback?.item
            var playingArtwork by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(playingItem) { playingItem?.let { playingArtwork = it.posterPath ?: it.backdropPath } }
            androidx.compose.animation.AnimatedVisibility(
                visible = (!isOnPlayer || flight.active) && (dockTabs || showPlayer),
                // With a flight, RisingDock moves it.
                enter = if (flight.active) EnterTransition.None else slideInVertically(dockSlide) { it } + fadeIn(dockFade),
                exit = if (flight.liftsDock) ExitTransition.None else slideOutVertically(dockSlide) { it } + fadeOut(dockFade),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(dockInsets.only(WindowInsetsSides.Horizontal))
                    .offset { IntOffset(0, -dockBottom.coerceAtLeast(0.dp).roundToPx()) }
                    .padding(horizontal = 16.dp)
            ) {
                RisingDock(flight) {
                AppDock(
                    state = dockState,
                    showTabs = dockTabs,
                    selected = dockTab,
                    onTab = ::onTab,
                    playingArtwork = playingArtwork,
                    showPlayer = showPlayer
                ) {
                    MiniPlayer(
                        viewModel = miniPlayerViewModel,
                        videoReady = videoReady,
                        onLift = { dockState.lift = it },
                        onExpand = { item ->
                            playerFromMini = true
                            navController.navigate(
                                Screen.Player.createRoute(
                                    mediaType = item.mediaType,
                                    animeId = item.tmdbId,
                                    season = item.season,
                                    episode = item.episode,
                                    downloadId = item.downloadId,
                                    // A local file plays under its row id; reopen it as that file.
                                    localMediaId = item.tmdbId.toLong().takeIf { item.mediaType == LOCAL_MEDIA_TYPE }
                                )
                            ) { launchSingleTop = true }
                        }
                    )
                }
                }
            }

            // Standard bar docked to the bottom edge, chosen in Settings instead of the floating dock.
            androidx.compose.animation.AnimatedVisibility(
                visible = showTabs && dockedNavBar,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                ShortNavigationBar(
                    modifier = Modifier.onSizeChanged { dockedBarHeightPx = it.height }
                ) {
                    DockTab.entries.forEach { tab ->
                        val selected = tab == (dockTab ?: lastTab)
                        ShortNavigationBarItem(
                            selected = selected,
                            onClick = { onTab(tab) },
                            icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) }
                        )
                    }
                }
            }

            VideoFlightOverlay(flight)
        }
    }
    }

    // Until it is known whose Home this is, it isn't shown.
    if (access == ProfilesViewModel.Access.LOADING) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))

    // "Who's watching?": on launch with two or more profiles, when the active one is locked, or from
    // the Home avatar.
    androidx.compose.animation.AnimatedVisibility(
        visible = profileLocked || showLaunchPicker || showProfilePicker,
        // Fading in would show the locked profile's Home for a moment.
        enter = if (profileLocked) EnterTransition.None else fadeIn(),
        exit = fadeOut()
    ) {
        WhoIsWatchingScreen(
            profiles = profiles,
            activeId = activeProfile?.id,
            locked = profileLocked,
            viewModel = profilesViewModel,
            // On launch someone has to be chosen.
            onBack = if (showProfilePicker && !showLaunchPicker && !profileLocked) {
                { showProfilePicker = false }
            } else null,
            onSelect = { profile ->
                profilesViewModel.select(profile.id)
                showProfilePicker = false
                openTab(Screen.Home)
            },
            onManage = {
                profilesViewModel.dismissLaunchPicker()
                showProfilePicker = false
                navController.navigate(Screen.Profiles.route) { launchSingleTop = true }
            }
        )
    }

    // Once for everyone, over everything, but not over a video that a link or the widget opened.
    WelcomeScreen(waiting = access != ProfilesViewModel.Access.OPEN || showLaunchPicker || isOnPlayer)
}

/** A page of the app. It hands its own enter and exit down, for posters that travel between pages. */
private fun NavGraphBuilder.screen(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit
) = composable(route = route, arguments = arguments) { entry ->
    CompositionLocalProvider(LocalScreenTransition provides this) {
        if (NavTransitions.peeks(route)) {
            Box(roundedWhileHeld(entry)) { content(entry) }
        } else {
            content(entry)
        }
    }
}

private val LocalNavController = staticCompositionLocalOf<NavController?> { null }

/** Rounds a page off while a back gesture shrinks it, and at no other time. */
@Composable
private fun AnimatedContentScope.roundedWhileHeld(entry: NavBackStackEntry): Modifier {
    val navController = LocalNavController.current
    // On its way out while still the current page: nothing has closed yet, so a gesture is held.
    // Remembered, because letting go closes the page and the corners must not spring back.
    val held = remember(transition.targetState) {
        transition.targetState == EnterExitState.PostExit && navController?.currentBackStackEntry?.id == entry.id
    }
    val away = transition.animateFloat(
        transitionSpec = { tween(NavTransitions.PEEK_MS, easing = LinearEasing) },
        label = "Page corners"
    ) { state -> if (held && state == EnterExitState.PostExit) 1f else 0f }
    return Modifier.graphicsLayer {
        shape = RoundedCornerShape((40 * away.value).dp)
        clip = away.value > 0f
    }
}

/** Height of the docked bar above the navigation bar inset, used until it has been measured. */
private val DockedBarFallbackHeight = 64.dp

@Composable
private fun OfflineBanner(showDownloadsAction: Boolean, onOpenDownloads: () -> Unit) {
    Surface(
        shape = ExpressiveShapes.extraLarge,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 6.dp,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.CloudOff, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.offline_banner), style = MaterialTheme.typography.labelLarge)
            if (showDownloadsAction) {
                TextButton(onClick = onOpenDownloads) {
                    Text(stringResource(R.string.nav_downloads), color = MaterialTheme.colorScheme.inversePrimary)
                }
            } else {
                Spacer(Modifier.size(width = 10.dp, height = 40.dp))
            }
        }
    }
}
