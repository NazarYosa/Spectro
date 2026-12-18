package com.spectro.app.core.navigation

// Compose animation and layouts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
// Material 3 components
import androidx.compose.material3.MaterialTheme
// Compose state and runtime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
// UI utilities
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.lerp
// Navigation
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
// Project resources
import com.spectro.app.core.designsystem.components.ConfirmDialog
import com.spectro.app.core.designsystem.components.Toasts
import com.spectro.app.core.designsystem.theme.SpectroMotion
import com.spectro.app.core.designsystem.theme.backgroundGlow
import com.spectro.app.core.playback.PlayerConnection
import com.spectro.app.features.artist.ui.ArtistScreen
import com.spectro.app.features.artist.ui.ChannelScreen
import com.spectro.app.features.collection.ui.CollectionMenuHost
import com.spectro.app.features.collection.ui.CollectionScreen
import com.spectro.app.features.discography.ui.DiscographyScreen
import com.spectro.app.features.discover.ui.DiscoverScreen
import com.spectro.app.features.discover.ui.ExploreScreen
import com.spectro.app.features.discover.ui.ShelfScreen
import com.spectro.app.R
import com.spectro.app.features.history.ui.HistoryScreen
import com.spectro.app.features.radio.ui.RadiosPlaceScreen
import com.spectro.app.features.radio.ui.RadiosScreen
import com.spectro.app.features.library.ui.LibraryScreen
import com.spectro.app.core.designsystem.components.ToastHost
import com.spectro.app.features.playlist.ui.AddSongHost
import com.spectro.app.features.playlist.ui.EditPlaylistHost
import com.spectro.app.features.playlist.ui.NewPlaylistHost
import com.spectro.app.features.playlist.ui.SaveToPlaylistHost
import com.spectro.app.features.home.ui.HomeScreen
import com.spectro.app.core.designsystem.components.OverlaySheetHost
import com.spectro.app.features.menu.ItemMenuHost
import com.spectro.app.features.player.ui.LocalMiniPlayerInset
import com.spectro.app.features.player.ui.MiniPlayerShade
import com.spectro.app.features.player.ui.PlayerSheet
import com.spectro.app.features.player.ui.components.PlayerDimens
import com.spectro.app.features.profile.ui.LocalProfile
import com.spectro.app.features.profile.ui.ProfileList
import com.spectro.app.features.profile.ui.ProfileListScreen
import com.spectro.app.features.profile.ui.ProfilePeriod
import com.spectro.app.features.profile.ui.ProfileScreen
import com.spectro.app.features.profile.ui.ProfileSheet
import com.spectro.app.features.search.ui.SearchScreen
import com.spectro.app.features.settings.ui.AboutSettingsScreen
import com.spectro.app.features.settings.ui.AppearanceSettingsScreen
import com.spectro.app.features.settings.ui.ContentSettingsScreen
import com.spectro.app.features.settings.ui.DesktopSyncScreen
import com.spectro.app.features.settings.ui.PlayerSettingsScreen
import com.spectro.app.features.settings.ui.PrivacySettingsScreen
import com.spectro.app.features.settings.ui.SettingsScreen
import com.spectro.app.features.settings.ui.SettingsSection
import com.spectro.app.features.settings.ui.StorageSettingsScreen
import com.spectro.app.features.settings.ui.SponsorBlockScreen
import com.spectro.app.features.settings.ui.SponsorBlockSection

// Height of the bar of the tabs under the content, which the keyboard covers, so a screen that makes room for the keyboard does not count the bar twice
val LocalNavBarInset = compositionLocalOf { PlayerDimens.None }

// Main app, the current tab with the navigation bar below it, or the rail on the side in landscape, the mini player above them and the profile menu over it
@Composable
fun MainScaffold(
    onSignOut: () -> Unit,
    onSignIn: () -> Unit,
    startTab: MainTab = MainTab.HOME
) {
    val navController = rememberNavController()
    var profileOpen by rememberSaveable { mutableStateOf(false) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // A page opened from a tab keeps that tab selected
    val routeTab = MainTab.entries.firstOrNull { it.route == currentRoute }
    var lastTab by rememberSaveable { mutableStateOf(startTab) }
    LaunchedEffect(routeTab) { routeTab?.let { lastTab = it } }
    val selected = routeTab ?: lastTab
    val context = LocalContext.current
    val density = LocalDensity.current

    // Connects to the player, so a song that kept playing in the background shows up again
    LaunchedEffect(Unit) {
        PlayerConnection.connect(context)
        com.spectro.app.core.connect.SpectroConnectManager.start(context)
    }

    // The cards of every screen open their pages through this navigation
    DisposableEffect(navController) {
        ItemNavigator.attach(navController)
        onDispose { ItemNavigator.attach(null) }
    }

    // A link of YouTube or YouTube Music that opened the app or came while it was open
    val link by LinkOpener.pending.collectAsState()
    LaunchedEffect(link) { link?.let { LinkOpener.open(context, it) } }

    val track by PlayerConnection.track.collectAsState()
    val hasPlayer = track != null

    // Real height of the bar, which grows with the system font size and the system bars, and real width of the rail
    var navBarHeight by remember { mutableStateOf(PlayerDimens.None) }
    var railWidth by remember { mutableStateOf(PlayerDimens.None) }

    val onSelect: (MainTab) -> Unit = { tab ->
        // A page that was opened from this tab goes away and brings the tab back, which restoring the saved state would put back
        val closedPages = routeTab == null && tab == selected && navController.popBackStack(tab.route, inclusive = false)

        // The bar shows the tab that was tapped
        val leaving = selected
        lastTab = tab
        if (tab != leaving) ItemNavigator.leaveTab(leaving.route)

        if (!closedPages) {
            // Leaving a tab from one of its pages closes the pages first, so coming back to the tab shows its first screen
            if (routeTab == null && tab != leaving) navController.popBackStack(leaving.route, inclusive = false)

            navController.navigate(tab.route) {
                // Keep one entry per tab and restore its state, except for the first tab, which stays in the stack and whose
                // saved state would put back the pages that were just left, since popping to it saves them under its own name
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = tab != startTab
            }
        }
    }

    // The glow is only on the Home for now, behind the content, the bar and the rail are solid, the pages opened from it have none
    val glowStrength by animateFloatAsState(
        targetValue = if (routeTab == MainTab.HOME) 1f else 0f,
        animationSpec = tween(SpectroMotion.TabSwitchMillis),
        label = "HomeGlow"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .backgroundGlow { glowStrength }
    ) {
        val isLandscape = maxWidth > maxHeight
        // Bottom navigation bar & side rail are removed; Search & Library live in the top bar
        val showsBar = false
        val barShare by animateFloatAsState(
            targetValue = if (showsBar) 1f else 0f,
            animationSpec = tween(SpectroMotion.TabSwitchMillis),
            label = "BarShare"
        )
        val shadeVisible = false
        val navSystemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val pillBottom: Dp = if (isLandscape) PlayerDimens.MiniBottomLandscape else lerp(navSystemBottom + PlayerDimens.MiniGap, navBarHeight + PlayerDimens.MiniGap, barShare)
        // Lying down, the camera cutout on the end side is left out of the content, and the pill sits in the middle of what is left between it and the rail
        // Without the rail the start edge of the content is the cutout on that side, when there is one
        val cutout = WindowInsets.displayCutout.asPaddingValues()
        val endCutout = cutout.calculateEndPadding(LocalLayoutDirection.current)
        val startEdge = lerp(cutout.calculateStartPadding(LocalLayoutDirection.current), railWidth, barShare)
        val pillShift = if (isLandscape) (startEdge - endCutout) / 2 else PlayerDimens.None
        val contentInset = if (!hasPlayer) {
            navSystemBottom
        } else if (isLandscape) {
            PlayerDimens.MiniHeight + PlayerDimens.MiniBottomLandscape
        } else {
            PlayerDimens.MiniHeight + PlayerDimens.MiniGap + navSystemBottom
        }

        CompositionLocalProvider(
            LocalMiniPlayerInset provides contentInset,
            LocalNavBarInset provides if (isLandscape || !showsBar) PlayerDimens.None else navBarHeight
        ) {
            if (isLandscape) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (showsBar) {
                        SpectroNavRail(
                            selected = selected,
                            onSelect = onSelect,
                            modifier = Modifier.onSizeChanged { railWidth = with(density) { it.width.toDp() } }
                        )
                    }

                    // The rail already makes room for the camera cutout on its side, the content keeps away from it on the other, and on both without the rail
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .then(if (showsBar) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier)
                            .windowInsetsPadding(WindowInsets.displayCutout.only(if (showsBar) WindowInsetsSides.End else WindowInsetsSides.Horizontal))
                    ) {
                        MainNavHost(
                            navController = navController,
                            startTab = startTab,
                            onProfileClick = { profileOpen = true },
                            modifier = Modifier.fillMaxSize()
                        )
                        MiniPlayerShade(visible = shadeVisible, isLandscape = true, modifier = Modifier.align(Alignment.BottomCenter))
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f)) {
                        MainNavHost(
                            navController = navController,
                            startTab = startTab,
                            onProfileClick = { profileOpen = true },
                            modifier = Modifier.fillMaxSize()
                        )
                        MiniPlayerShade(visible = shadeVisible, isLandscape = false, modifier = Modifier.align(Alignment.BottomCenter))
                    }
                    if (showsBar) {
                        SpectroNavBar(
                            selected = selected,
                            onSelect = onSelect,
                            modifier = Modifier.onSizeChanged { navBarHeight = with(density) { it.height.toDp() } }
                        )
                    }
                }
            }
        }

        // Above the bar and the content, opening over the whole screen, below the profile menu
        PlayerSheet(bottomPadding = pillBottom, isLandscape = isLandscape, pillShift = pillShift)

        // Over the bar and the rail, so the whole screen dims behind it
        ProfileSheet(
            visible = profileOpen,
            profile = LocalProfile.current,
            onDismiss = { profileOpen = false },
            onSignOut = {
                profileOpen = false
                onSignOut()
            },
            onSignIn = {
                profileOpen = false
                onSignIn()
            },
            onProfile = {
                profileOpen = false
                ItemNavigator.openProfile()
            },
            onHistory = {
                profileOpen = false
                ItemNavigator.openHistory()
            },
            onSettings = {
                profileOpen = false
                ItemNavigator.openSettings()
            }
        )

        // The menu of a song of the Home, over everything including the player
        ItemMenuHost()

        // The sheets that the pages ask for, the countries of the charts and the menu of a podcast among them
        OverlaySheetHost()

        // The menu of the page of an album or of a playlist
        CollectionMenuHost()

        // The notice of what just happened, as an island at the top that opens over everything
        ToastHost(modifier = Modifier.align(Alignment.TopCenter))

        // The playlists to save songs to and the sheet of a new one, which any menu opens
        SaveToPlaylistHost()
        NewPlaylistHost()
        EditPlaylistHost()
        AddSongHost()
    }
}

// The screen that comes back slides a little and fades, to the side it is on
private fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(routeIndexMap: Map<String, Int>): EnterTransition {
    val currentRouteIndex = routeIndexMap[targetState.destination.route] ?: -1
    val previousRouteIndex = routeIndexMap[initialState.destination.route] ?: -1

    return if (previousRouteIndex != -1 && previousRouteIndex < currentRouteIndex) {
        slideInHorizontally { it / SpectroMotion.PageSlideDivisor } + fadeIn(tween(SpectroMotion.TabSwitchMillis))
    } else {
        slideInHorizontally { -it / SpectroMotion.PageSlideDivisor } + fadeIn(tween(SpectroMotion.TabSwitchMillis))
    }
}

// The screen that leaves slides a little and fades, to the side it came from
private fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(routeIndexMap: Map<String, Int>): ExitTransition {
    val currentRouteIndex = routeIndexMap[initialState.destination.route] ?: -1
    val targetRouteIndex = routeIndexMap[targetState.destination.route] ?: -1

    return if (currentRouteIndex != -1 && currentRouteIndex < targetRouteIndex) {
        slideOutHorizontally { -it / SpectroMotion.PageSlideDivisor } + fadeOut(tween(SpectroMotion.TabSwitchMillis))
    } else {
        slideOutHorizontally { it / SpectroMotion.PageSlideDivisor } + fadeOut(tween(SpectroMotion.TabSwitchMillis))
    }
}

// The four tabs, with a short fade when switching between them
@Composable
private fun MainNavHost(
    navController: NavHostController,
    startTab: MainTab,
    onProfileClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The place of each tab in the bar, which tells to which side a screen moves
    val routeIndexMap = remember { MainTab.entries.mapIndexed { index, tab -> tab.route to index }.toMap() }

    NavHost(
        navController = navController,
        startDestination = startTab.route,
        modifier = modifier,
        // Slides a little and fades, to the side the destination is on, as Metrolist does it, a page that is not a tab counts as the one after
        enterTransition = {
            val currentRouteIndex = routeIndexMap[targetState.destination.route] ?: -1
            val previousRouteIndex = routeIndexMap[initialState.destination.route] ?: -1

            if (currentRouteIndex == -1 || currentRouteIndex > previousRouteIndex) {
                slideInHorizontally { it / SpectroMotion.PageSlideDivisor } + fadeIn(tween(SpectroMotion.TabSwitchMillis))
            } else {
                slideInHorizontally { -it / SpectroMotion.PageSlideDivisor } + fadeIn(tween(SpectroMotion.TabSwitchMillis))
            }
        },
        exitTransition = {
            val currentRouteIndex = routeIndexMap[initialState.destination.route] ?: -1
            val targetRouteIndex = routeIndexMap[targetState.destination.route] ?: -1

            if (targetRouteIndex == -1 || targetRouteIndex > currentRouteIndex) {
                slideOutHorizontally { -it / SpectroMotion.PageSlideDivisor } + fadeOut(tween(SpectroMotion.TabSwitchMillis))
            } else {
                slideOutHorizontally { it / SpectroMotion.PageSlideDivisor } + fadeOut(tween(SpectroMotion.TabSwitchMillis))
            }
        },
        popEnterTransition = { popEnter(routeIndexMap) },
        popExitTransition = { popExit(routeIndexMap) },
        // The back gesture plays the same transitions as the back button, following the finger, instead of the shrinking of the library
        predictivePopEnterTransition = { popEnter(routeIndexMap) },
        predictivePopExitTransition = { popExit(routeIndexMap) }
    ) {
        composable(MainTab.HOME.route) {
            HomeScreen(
                onProfileClick = onProfileClick,
                onSearchClick = { navController.navigate(MainTab.EXPLORE.route) { launchSingleTop = true } },
                onLibraryClick = { navController.navigate(MainTab.LIBRARY.route) { launchSingleTop = true } }
            )
        }

        composable(MainTab.EXPLORE.route) { SearchScreen(onBack = { navController.popBackStack() }) }

        composable(MainTab.LIBRARY.route) {
            LibraryScreen(
                onProfileClick = onProfileClick,
                onFindMusic = { ItemNavigator.openTab(MainTab.EXPLORE.route) },
                onHistoryClick = { ItemNavigator.openHistory() },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = CollectionRoute,
            arguments = listOf(
                navArgument(CollectionKindArg) { type = NavType.StringType },
                navArgument(CollectionIdArg) { type = NavType.StringType },
                navArgument(CollectionTitleArg) { type = NavType.StringType; defaultValue = "" }
            )
        ) { CollectionScreen(onBack = { navController.popBackStack() }) }

        composable(
            route = ExploreRoute,
            arguments = listOf(
                navArgument(ExploreIdArg) { type = NavType.StringType },
                navArgument(ExploreParamsArg) { type = NavType.StringType; defaultValue = "" },
                navArgument(ExploreTitleArg) { type = NavType.StringType; defaultValue = "" },
                navArgument(ExploreLargeArg) { type = NavType.BoolType; defaultValue = false },
                navArgument(ExploreColorArg) { type = NavType.StringType; defaultValue = "" }
            )
        ) { ExploreScreen(onBack = { navController.popBackStack() }) }

        composable(ShelfRoute) { ShelfScreen(onBack = { navController.popBackStack() }) }

        composable(HistoryRoute) { HistoryScreen(onBack = { navController.popBackStack() }) }

        composable(ProfileRoute) { ProfileScreen(onBack = { navController.popBackStack() }) }

        composable(
            route = ProfileListRoute,
            arguments = listOf(
                navArgument(ProfileListKindArg) { type = NavType.StringType },
                navArgument(ProfileListPeriodArg) { type = NavType.StringType; defaultValue = "" },
                navArgument(ProfileListChannelArg) { type = NavType.StringType; defaultValue = "" },
                navArgument(ProfileListSectionArg) { type = NavType.IntType; defaultValue = 0 }
            )
        ) { entry ->
            val list = ProfileList.entries.firstOrNull { it.name == entry.arguments?.getString(ProfileListKindArg) } ?: ProfileList.Songs
            val period = ProfilePeriod.entries.firstOrNull { it.name == entry.arguments?.getString(ProfileListPeriodArg) }
            ProfileListScreen(
                list = list,
                period = period,
                channel = entry.arguments?.getString(ProfileListChannelArg).orEmpty().ifEmpty { null },
                section = entry.arguments?.getInt(ProfileListSectionArg) ?: 0,
                onBack = { navController.popBackStack() }
            )
        }

        composable(SettingsRoute) {
            val context = LocalContext.current
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onSectionClick = { section ->
                    if (section == SettingsSection.Links) LinkOpener.openSystemSettings(context)
                    else if (section.isReady) ItemNavigator.openSettingsSection(section.name)
                }
            )
        }

        composable(
            route = SettingsSectionRoute,
            arguments = listOf(navArgument(SettingsSectionArg) { type = NavType.StringType })
        ) { entry ->
            when (entry.arguments?.getString(SettingsSectionArg)) {
                SettingsSection.Player.name -> PlayerSettingsScreen(onBack = { navController.popBackStack() })
                SettingsSection.Content.name -> ContentSettingsScreen(onBack = { navController.popBackStack() })
                SettingsSection.Storage.name -> StorageSettingsScreen(onBack = { navController.popBackStack() })
                SettingsSection.Privacy.name -> PrivacySettingsScreen(onBack = { navController.popBackStack() })
                SettingsSection.Appearance.name -> AppearanceSettingsScreen(onBack = { navController.popBackStack() })
                SettingsSection.About.name -> AboutSettingsScreen(onBack = { navController.popBackStack() })
                SettingsSection.DesktopSync.name -> DesktopSyncScreen(onBack = { navController.popBackStack() })
                SponsorBlockSection -> SponsorBlockScreen(onBack = { navController.popBackStack() })
            }
        }

        composable(
            route = ArtistRoute,
            arguments = listOf(navArgument(ArtistIdArg) { type = NavType.StringType })
        ) { ArtistScreen(onBack = { navController.popBackStack() }) }

        composable(
            route = ChannelRoute,
            arguments = listOf(
                navArgument(ArtistIdArg) { type = NavType.StringType },
                navArgument(ChannelHandleArg) { type = NavType.StringType; defaultValue = "" }
            )
        ) { entry -> ChannelScreen(handle = entry.arguments?.getString(ChannelHandleArg).orEmpty(), onBack = { navController.popBackStack() }) }

        composable(
            route = DiscographyRoute,
            arguments = listOf(
                navArgument(DiscographyIdArg) { type = NavType.StringType },
                navArgument(DiscographyParamsArg) { type = NavType.StringType; defaultValue = "" },
                navArgument(DiscographyTitleArg) { type = NavType.StringType; defaultValue = "" },
                navArgument(DiscographyFilterArg) { type = NavType.StringType; defaultValue = "" }
            )
        ) { DiscographyScreen(onBack = { navController.popBackStack() }) }

        MainTab.entries.filter { it != MainTab.HOME && it != MainTab.EXPLORE && it != MainTab.LIBRARY }.forEach { tab ->
            composable(tab.route) { TabPlaceholder() }
        }
    }
}

// Pages that take the whole screen, without the bar or the rail
private val RoutesWithoutBar = setOf(HistoryRoute)
