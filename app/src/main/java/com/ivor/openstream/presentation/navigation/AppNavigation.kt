package com.ivor.openstream.presentation.navigation

import com.ivor.openstream.data.local.entity.LOCAL_MEDIA_TYPE
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import com.ivor.openstream.R
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import com.ivor.openstream.presentation.details.DetailsScreen
import com.ivor.openstream.presentation.stats.StatsScreen
import com.ivor.openstream.presentation.widget.ResumeRequest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import com.ivor.openstream.presentation.person.PersonScreen
import com.ivor.openstream.presentation.home.HomeScreen
import com.ivor.openstream.presentation.downloads.DownloadsScreen
import com.ivor.openstream.presentation.player.PlayerScreen
import com.ivor.openstream.presentation.search.SearchScreen
import com.ivor.openstream.presentation.watch_history.WatchHistoryScreen
import com.ivor.openstream.presentation.watch_later.WatchLaterScreen
import com.ivor.openstream.presentation.update.UpdateScreen
import com.ivor.openstream.presentation.settings.SettingsScreen
import com.ivor.openstream.presentation.settings.VideoShaderSettingsScreen
import com.ivor.openstream.presentation.marketplace.MarketplaceScreen
import com.ivor.openstream.presentation.player.session.MiniPlayer
import com.ivor.openstream.presentation.lists.CustomListScreen
import com.ivor.openstream.data.settings.NavBarStyle
import com.ivor.openstream.data.settings.StartScreen
import com.ivor.openstream.presentation.profiles.ManageProfilesScreen
import com.ivor.openstream.presentation.profiles.ProfilesViewModel
import com.ivor.openstream.presentation.profiles.WhoIsWatchingScreen
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import com.ivor.openstream.presentation.welcome.WelcomeSheet
import com.ivor.openstream.presentation.shortcuts.AppShortcut
import com.ivor.openstream.presentation.shortcuts.ShortcutRequest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.ivor.openstream.ui.theme.ExpressiveShapes
import com.ivor.openstream.presentation.player.session.MiniPlayerViewModel
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.unit.IntOffset
import com.ivor.openstream.presentation.components.ExpressiveMotion
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.runtime.CompositionLocalProvider
import com.ivor.openstream.presentation.components.LocalWindowWidthClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

sealed class Screen(
    val route: String,
    val label: String = "",
    @StringRes val labelRes: Int? = null,
    val icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    data object Home : Screen("home", "Home", R.string.nav_home, Icons.Default.Home)
    data object Search : Screen("search", "Search", R.string.nav_search, Icons.Default.Search)
    data object WatchLater : Screen("watch_later", "Saved", R.string.nav_saved, Icons.Default.Bookmark)
    data object Downloads : Screen("downloads", "Downloads", R.string.nav_downloads, Icons.Default.Download)
    data object History : Screen("history", "History", R.string.nav_history, Icons.Default.History)
    data object Update : Screen("update")
    data object Settings : Screen("settings")
    data object VideoShaders : Screen("video_shaders")
    data object Marketplace : Screen("marketplace")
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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

    val bottomNavItems = listOf(Screen.Home, Screen.Search, Screen.WatchLater, Screen.Downloads, Screen.History)
    val showBottomBar = currentDestination?.route in bottomNavItems.map { it.route }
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
    var showProfilePicker by rememberSaveable { mutableStateOf(false) }
    val isOnline by appViewModel.isOnline.collectAsState()
    val navBarStyle by appViewModel.navBarStyle.collectAsState()
    val dockedNavBar = navBarStyle == NavBarStyle.DOCKED
    var toolbarHeightPx by remember { mutableIntStateOf(0) }
    var dockedBarHeightPx by remember { mutableIntStateOf(0) }

    fun openTab(screen: Screen) {
        navController.navigate(screen.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(shortcutRequest) {
        val request = shortcutRequest ?: return@LaunchedEffect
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
    var lastTabRoute by rememberSaveable { mutableStateOf(Screen.Home.route) }
    LaunchedEffect(currentDestination?.route) {
        currentDestination?.route?.takeIf { route -> bottomNavItems.any { it.route == route } }?.let { lastTabRoute = it }
    }
    // Tablets keep the rail on every screen but the player; phones only show the toolbar on tabs.
    val showRail = !isCompact && !isOnPlayer
    // "Remove animations" kills screen transitions as well as in-screen motion.
    val animatedNav = !com.ivor.openstream.presentation.components.ExpressiveMotion.reducedMotion()
    // Set when the mini player opens the player, so it rises out of the card instead of fading in.
    var playerFromMini by remember { mutableStateOf(false) }
    LaunchedEffect(isOnPlayer) { if (!isOnPlayer) playerFromMini = false }
    // The player stays in this list until its exit animation ends. The mini player waits for that:
    // its video view would take the surface from the player while it is still sliding away.
    val visibleEntries by navController.visibleEntries.collectAsState()
    val playerOnScreen = visibleEntries.any { it.destination.route == Screen.Player.route }

    CompositionLocalProvider(LocalWindowWidthClass provides windowSizeClass) {
    Row(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = showRail,
            enter = slideInHorizontally { -it } + fadeIn(),
            exit = slideOutHorizontally { -it } + fadeOut()
        ) {
            // Compact rail (labels under icons) on the page's own background, centered on the
            // edge: it reads as part of the screen rather than a separate drawer strip.
            WideNavigationRail(
                modifier = Modifier.fillMaxHeight(),
                // Clear of a display cutout too, which sits on this edge when a phone is on its side.
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
                colors = WideNavigationRailDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                arrangement = Arrangement.Center
            ) {
                bottomNavItems.forEach { screen ->
                    val selected = screen.route == lastTabRoute
                    WideNavigationRailItem(
                        selected = selected,
                        railExpanded = false,
                        onClick = {
                            if (selected && screen.route == Screen.Search.route) {
                                navController.currentBackStackEntry?.savedStateHandle?.set(
                                    "focusSearch",
                                    System.currentTimeMillis()
                                )
                            }
                            openTab(screen)
                        },
                        icon = { Icon(screen.icon!!, contentDescription = null) },
                        label = { screen.labelRes?.let { Text(stringResource(it)) } ?: Text(screen.label) }
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                // The rail already sits on the start edge, so screens beside it don't pad for it.
                .then(
                    if (showRail) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                    else Modifier
                )
        ) {
            NavHost(
                navController = navController,
                startDestination = startRoute,
                modifier = Modifier.fillMaxSize(),
                enterTransition = { with(NavTransitions) { enter(animatedNav, playerFromMini) } },
                exitTransition = { with(NavTransitions) { exit(animatedNav, playerFromMini) } },
                popEnterTransition = { with(NavTransitions) { popEnter(animatedNav) } },
                popExitTransition = { with(NavTransitions) { popExit(animatedNav) } }
            ) {
                composable(Screen.Home.route) {
                    HomeScreen(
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
                        onOpenDetails = { mediaType, id ->
                            navController.navigate(Screen.Details.createRoute(mediaType, id))
                        },
                        onSettingsClick = { navController.navigate(Screen.Settings.route) },
                        profile = activeProfile,
                        onSwitchProfile = { showProfilePicker = true }
                    )
                }

                composable(Screen.Search.route) { backStackEntry ->
                    val focusTrigger =
                        backStackEntry.savedStateHandle.getStateFlow("focusSearch", 0L).collectAsState().value
                    SearchScreen(
                        onBackClick = { navController.popBackStack() },
                        onAnimeClick = { animeId, mediaType ->
                            navController.navigate(Screen.Details.createRoute(mediaType, animeId))
                        },
                        focusTrigger = focusTrigger
                    )
                }

                composable(Screen.WatchLater.route) {
                    WatchLaterScreen(
                        onBackClick = { navController.popBackStack() },
                        onAnimeClick = { animeId, mediaType ->
                            navController.navigate(Screen.Details.createRoute(mediaType, animeId))
                        },
                        onOpenList = { listId ->
                            navController.navigate(Screen.CustomList.createRoute(listId))
                        },
                        onOpenCalendar = { navController.navigate(Screen.Calendar.route) }
                    )
                }

                composable(Screen.Calendar.route) {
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

                composable(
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

                composable(Screen.Downloads.route) {
                    DownloadsScreen(
                        onBackClick = { navController.popBackStack() },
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

                composable(Screen.History.route) {
                    WatchHistoryScreen(
                        onBackClick = { navController.popBackStack() },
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

                composable(Screen.Stats.route) {
                    StatsScreen(
                        onBackClick = { navController.popBackStack() },
                        onOpenDetails = { mediaType, id ->
                            navController.navigate(Screen.Details.createRoute(mediaType, id))
                        }
                    )
                }

                composable(Screen.Update.route) {
                    UpdateScreen(
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(Screen.Settings.route) {
                    SettingsScreen(
                        onBackClick = { navController.popBackStack() },
                        onOpenMarketplace = { navController.navigate(Screen.Marketplace.route) },
                        onOpenProfiles = { navController.navigate(Screen.Profiles.route) },
                        onOpenVideoShaders = { navController.navigate(Screen.VideoShaders.route) },
                        onOpenUpdates = { navController.navigate(Screen.Update.route) }
                    )
                }

                composable(Screen.VideoShaders.route) {
                    VideoShaderSettingsScreen(
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(Screen.Profiles.route) {
                    ManageProfilesScreen(
                        viewModel = profilesViewModel,
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(Screen.Marketplace.route) {
                    MarketplaceScreen(
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Screen.Details.route,
                    arguments = listOf(
                        navArgument("mediaType") { type = NavType.StringType },
                        navArgument("animeId") { type = NavType.IntType }
                    )
                ) { backStackEntry ->
                    val mediaType = backStackEntry.arguments?.getString("mediaType") ?: "tv"
                    val animeId = backStackEntry.arguments?.getInt("animeId") ?: return@composable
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
                        onOpenDownloads = {
                            navController.navigate(Screen.Downloads.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }

                composable(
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

                composable(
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
                    val animeId = backStackEntry.arguments?.getInt("animeId") ?: return@composable
                    val season = backStackEntry.arguments?.getInt("season") ?: return@composable
                    val episode = backStackEntry.arguments?.getInt("episode") ?: return@composable
                    val downloadId = backStackEntry.arguments?.getString("downloadId")
                    val localMediaIdArg = backStackEntry.arguments?.getLong("localMediaId")?.takeIf { it != -1L }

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
                            navController.navigate(Screen.Player.createRoute(mediaType, animeId, newSeason, newEpisode)) {
                                popUpTo(Screen.Player.route) { inclusive = true }
                            }
                        }
                    )
                }
            }

            // First launch only: sets expectations about which titles can play.
            WelcomeSheet()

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

            val showToolbar = showBottomBar && isCompact
            val miniPlayerInsets = WindowInsets.safeDrawing.union(WindowInsets.navigationBarsIgnoringVisibility)
            val safeBottom = miniPlayerInsets.asPaddingValues().calculateBottomPadding()
            val floatingBottom = maxOf(ToolbarBottomOffset, safeBottom + 8.dp)
            val floatingHeight = with(LocalDensity.current) {
                if (toolbarHeightPx > 0) toolbarHeightPx.toDp() else 66.dp
            }
            val dockedHeight = with(LocalDensity.current) {
                if (dockedBarHeightPx > 0) dockedBarHeightPx.toDp() else safeBottom + DockedBarFallbackHeight
            }
            // Keep the system clearance fixed while the card settles above the app's toolbar.
            val miniPlayerBase = safeBottom + 8.dp
            val miniPlayerBottom = when {
                showToolbar && dockedNavBar -> dockedHeight + 8.dp
                showToolbar -> floatingBottom + floatingHeight + 12.dp
                else -> safeBottom + 16.dp
            }
            val miniPlayerLift by animateDpAsState(
                targetValue = (miniPlayerBottom - miniPlayerBase).coerceAtLeast(0.dp),
                animationSpec = ExpressiveMotion.spatialSpec(),
                label = "Mini-player toolbar clearance"
            )
            val miniPlayerFade = ExpressiveMotion.finiteEffectsSpec()
            androidx.compose.animation.AnimatedVisibility(
                visible = !isOnPlayer && !playerOnScreen && (nowPlaying != null || pendingPlayback != null),
                enter = fadeIn(miniPlayerFade),
                exit = fadeOut(miniPlayerFade),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(miniPlayerInsets.only(WindowInsetsSides.Horizontal))
                    .padding(start = 16.dp, end = 16.dp, bottom = miniPlayerBase)
                    .offset { IntOffset(0, -miniPlayerLift.coerceAtLeast(0.dp).roundToPx()) }
                    .widthIn(max = 560.dp)
            ) {
                MiniPlayer(
                    viewModel = miniPlayerViewModel,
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

            // Standard bar docked to the bottom edge, chosen in Settings instead of the toolbar.
            androidx.compose.animation.AnimatedVisibility(
                visible = showToolbar && dockedNavBar,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                val currentIndex = bottomNavItems.indexOfFirst { screen ->
                    currentDestination?.hierarchy?.any { it.route == screen.route } == true
                }
                ShortNavigationBar(
                    modifier = Modifier.onSizeChanged { dockedBarHeightPx = it.height }
                ) {
                    bottomNavItems.forEachIndexed { index, screen ->
                        val isSelected = index == currentIndex
                        ShortNavigationBarItem(
                            selected = isSelected,
                            onClick = {
                                if (isSelected && screen.route == Screen.Search.route) {
                                    navController.currentBackStackEntry?.savedStateHandle?.set(
                                        "focusSearch",
                                        System.currentTimeMillis()
                                    )
                                }
                                openTab(screen)
                            },
                            icon = { Icon(screen.icon!!, contentDescription = null) },
                            label = { Text(screen.labelRes?.let { stringResource(it) } ?: screen.label) }
                        )
                    }
                }
            }

            // Expressive Floating Navigation for Mobile (Compact screens)
            androidx.compose.animation.AnimatedVisibility(
                visible = showToolbar && !dockedNavBar,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                // Tap a tab, or drag across the toolbar to scrub between them (one tick per tab,
                // switching when the finger lifts).
                val haptics = LocalHapticFeedback.current
                val currentIndex = bottomNavItems.indexOfFirst { screen ->
                    currentDestination?.hierarchy?.any { it.route == screen.route } == true
                }
                var scrubIndex by remember { mutableStateOf<Int?>(null) }
                var scrubTravel by remember { mutableFloatStateOf(0f) }
                val stepPx = with(LocalDensity.current) { 50.dp.toPx() }
                val latestIndex by rememberUpdatedState(currentIndex)
                HorizontalFloatingToolbar(
                    expanded = true,
                    modifier = Modifier
                        .padding(bottom = floatingBottom)
                        .onSizeChanged { toolbarHeightPx = it.height }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    scrubTravel = 0f
                                    scrubIndex = latestIndex.coerceAtLeast(0)
                                },
                                onDragEnd = {
                                    val target = scrubIndex
                                    scrubIndex = null
                                    if (target != null && target != latestIndex) openTab(bottomNavItems[target])
                                },
                                onDragCancel = { scrubIndex = null },
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    scrubTravel += amount
                                    val start = latestIndex.coerceAtLeast(0)
                                    val next = (start + (scrubTravel / stepPx).toInt()).coerceIn(0, bottomNavItems.lastIndex)
                                    if (next != scrubIndex) {
                                        scrubIndex = next
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    }
                                }
                            )
                        },
                    content = {
                        val shownIndex = scrubIndex ?: currentIndex
                        bottomNavItems.forEachIndexed { index, screen ->
                            val isSelected = index == shownIndex
                            val onClick = {
                                if (!isSelected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                if (isSelected && screen.route == Screen.Search.route) {
                                    navController.currentBackStackEntry?.savedStateHandle?.set(
                                        "focusSearch",
                                        System.currentTimeMillis()
                                    )
                                }
                                openTab(screen)
                            }
                            // Icon-only tabs: expose which one is active so screen readers
                            // announce e.g. "Home, selected" instead of five bare buttons.
                            val tabSemantics = Modifier.semantics { selected = isSelected }
                            if (isSelected) {
                                FilledIconButton(onClick = onClick, modifier = Modifier.size(50.dp).then(tabSemantics)) {
                                    Icon(screen.icon!!, contentDescription = screen.labelRes?.let { stringResource(it) } ?: screen.label)
                                }
                            } else {
                                IconButton(onClick = onClick, modifier = Modifier.size(50.dp).then(tabSemantics)) {
                                    Icon(screen.icon!!, contentDescription = screen.labelRes?.let { stringResource(it) } ?: screen.label)
                                }
                            }
                        }
                    }
                )
            }
        }
    }
    }

    // "Who's watching?": on launch with two or more profiles, or from the Home avatar.
    androidx.compose.animation.AnimatedVisibility(
        visible = showLaunchPicker || showProfilePicker,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        BackHandler(enabled = showProfilePicker && !showLaunchPicker) { showProfilePicker = false }
        WhoIsWatchingScreen(
            profiles = profiles,
            activeId = activeProfile?.id,
            viewModel = profilesViewModel,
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
}

/** Gap between the floating toolbar and the bottom edge of the window. */
private val ToolbarBottomOffset = 50.dp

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
