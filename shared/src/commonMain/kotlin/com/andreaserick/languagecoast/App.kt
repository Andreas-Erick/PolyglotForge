package com.andreaserick.languagecoast

import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.filled.Language
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import com.andreaserick.languagecoast.ui.components.LocalOpenTranslationSettings
import com.andreaserick.languagecoast.ui.components.LocalWidthClass
import com.andreaserick.languagecoast.ui.components.ReadingWidth
import com.andreaserick.languagecoast.ui.components.WideWidth
import com.andreaserick.languagecoast.ui.components.WidthClass
import com.andreaserick.languagecoast.ui.components.isTwoColumn
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.outlined.HistoryEdu
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import com.andreaserick.languagecoast.data.PersonalIslandBuilder
import com.andreaserick.languagecoast.data.SettingsDefaults
import com.andreaserick.languagecoast.data.SettingsRepository
import com.andreaserick.languagecoast.data.StarterImporter
import com.andreaserick.languagecoast.navigation.RecapScreenRoute
import com.andreaserick.languagecoast.ui.recap.RecapScreen
import com.andreaserick.languagecoast.ui.theme.ThemeMode
import com.andreaserick.languagecoast.ui.theme.SunLocationUpdates
import com.andreaserick.languagecoast.ui.components.LocalFeedback
import com.andreaserick.languagecoast.ui.components.LocalHapticsEnabled
import com.andreaserick.languagecoast.ui.components.LocalReducedMotion
import com.andreaserick.languagecoast.ui.components.rememberFeedback
import org.koin.compose.koinInject
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.andreaserick.languagecoast.navigation.AboutYouScreenRoute
import com.andreaserick.languagecoast.navigation.CoastScreenRoute
import com.andreaserick.languagecoast.navigation.CreateScreenRoute
import com.andreaserick.languagecoast.navigation.IslandScreenRoute
import com.andreaserick.languagecoast.navigation.MyCoastScreenRoute
import com.andreaserick.languagecoast.navigation.SearchScreenRoute
import com.andreaserick.languagecoast.navigation.SettingsScreenRoute
import com.andreaserick.languagecoast.navigation.StudyScreenRoute
import com.andreaserick.languagecoast.navigation.StudioScreenRoute
import com.andreaserick.languagecoast.navigation.ConversationScreenRoute
import com.andreaserick.languagecoast.navigation.WritingScreenRoute
import com.andreaserick.languagecoast.navigation.ReadingScreenRoute
import com.andreaserick.languagecoast.navigation.PracticeSheetScreenRoute
import com.andreaserick.languagecoast.ui.studio.PracticeSheetScreen
import com.andreaserick.languagecoast.ui.studio.ConversationScreen
import com.andreaserick.languagecoast.ui.studio.ReadingScreen
import com.andreaserick.languagecoast.ui.studio.Studio
import com.andreaserick.languagecoast.ui.studio.StudioScreen
import com.andreaserick.languagecoast.ui.studio.WritingScreen
import com.andreaserick.languagecoast.ui.about.AboutYouScreen
import com.andreaserick.languagecoast.ui.coast.CoastScreen
import com.andreaserick.languagecoast.ui.components.CoastSnackbar
import com.andreaserick.languagecoast.ui.components.KeepScreenOn
import com.andreaserick.languagecoast.ui.components.LocalUndoMessenger
import com.andreaserick.languagecoast.ui.components.OceanBackground
import com.andreaserick.languagecoast.ui.components.UndoMessenger
import com.andreaserick.languagecoast.ui.create.CreateScreen
import com.andreaserick.languagecoast.ui.island.IslandScreen
import com.andreaserick.languagecoast.ui.mycoast.MyCoastScreen
import com.andreaserick.languagecoast.ui.search.SearchScreen
import com.andreaserick.languagecoast.ui.settings.AiSharingPrompt
import com.andreaserick.languagecoast.ui.settings.SETTINGS_FOCUS_TRANSLATION
import com.andreaserick.languagecoast.ui.settings.SettingsScreen
import com.andreaserick.languagecoast.ui.study.StudyScreen
import com.andreaserick.languagecoast.ui.theme.LanguageCoastTheme
import com.andreaserick.languagecoast.ui.theme.CardEdge
import com.andreaserick.languagecoast.ui.theme.NavGround
import com.andreaserick.languagecoast.ui.theme.SunlitText
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.TextSecondary
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import com.andreaserick.languagecoast.ui.theme.SailRed
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background

/** A tab in the bottom navigation bar. */
private data class TopLevelDestination(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val isSelected: (NavDestination) -> Boolean
)

private val topLevelDestinations = listOf(
    TopLevelDestination(
        route = CreateScreenRoute,
        label = "Today",
        selectedIcon = Icons.Filled.WbSunny,
        unselectedIcon = Icons.Outlined.WbSunny
    ) { it.hasRoute<CreateScreenRoute>() },
    // A coast is only opened from Languages, so it keeps that tab selected.
    TopLevelDestination(
        route = MyCoastScreenRoute,
        label = "Languages",
        selectedIcon = Icons.Filled.Language,
        unselectedIcon = Icons.Outlined.Language
    ) { it.hasRoute<MyCoastScreenRoute>() || it.hasRoute<CoastScreenRoute>() || it.hasRoute<RecapScreenRoute>() },
    // A studio is only opened from the Studio tab, so it keeps that tab selected.
    TopLevelDestination(
        route = StudioScreenRoute,
        label = "Studio",
        selectedIcon = Icons.Filled.HistoryEdu,
        unselectedIcon = Icons.Outlined.HistoryEdu
    ) {
        it.hasRoute<StudioScreenRoute>() || it.hasRoute<ConversationScreenRoute>() || it.hasRoute<WritingScreenRoute>() ||
            it.hasRoute<ReadingScreenRoute>() || it.hasRoute<PracticeSheetScreenRoute>()
    },
    TopLevelDestination(
        route = SettingsScreenRoute(),
        label = "Settings",
        selectedIcon = Icons.Filled.Tune,
        unselectedIcon = Icons.Outlined.Tune
    ) { it.hasRoute<SettingsScreenRoute>() }
)

private const val TRANSITION_MILLIS = 300

/** With reduced motion, screens only cross-fade, and quicker. */
private const val REDUCED_TRANSITION_MILLIS = 150

/**
 * A screen opened on top of another: it slides in [towards] that way and back out the opposite way, and while
 * a horizontal screen covers it, it moves aside to the left and comes back from there. Each of the four
 * transitions is set, because a missing one falls back to another and slides the wrong way. A study session
 * covers what is below it from the bottom, so nothing slides sideways for it. With reduced motion everything
 * only fades.
 */
private inline fun <reified T : Any> NavGraphBuilder.detailScreen(
    reducedMotion: Boolean,
    towards: SlideDirection = SlideDirection.Start,
    wide: Boolean = false,
    noinline content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit
) {
    val back = if (towards == SlideDirection.Up) SlideDirection.Down else SlideDirection.End
    composable<T>(
        enterTransition = {
            if (reducedMotion) fadeIn(tween(REDUCED_TRANSITION_MILLIS))
            else slideIntoContainer(towards, tween(TRANSITION_MILLIS)) + fadeIn()
        },
        exitTransition = {
            if (reducedMotion || targetState.destination.hasRoute<StudyScreenRoute>()) {
                fadeOut(tween(if (reducedMotion) REDUCED_TRANSITION_MILLIS else TRANSITION_MILLIS))
            } else slideOutOfContainer(SlideDirection.Start, tween(TRANSITION_MILLIS)) + fadeOut()
        },
        popEnterTransition = {
            if (reducedMotion || initialState.destination.hasRoute<StudyScreenRoute>()) {
                fadeIn(tween(if (reducedMotion) REDUCED_TRANSITION_MILLIS else TRANSITION_MILLIS))
            } else slideIntoContainer(SlideDirection.End, tween(TRANSITION_MILLIS)) + fadeIn()
        },
        popExitTransition = {
            if (reducedMotion) fadeOut(tween(REDUCED_TRANSITION_MILLIS))
            else slideOutOfContainer(back, tween(TRANSITION_MILLIS)) + fadeOut()
        },
        content = { entry -> ScreenWidth(wide) { content(this, entry) } }
    )
}

/** A tab's screen, as wide as [ScreenWidth] lets it be. */
private inline fun <reified T : Any> NavGraphBuilder.tabScreen(
    wide: Boolean,
    noinline content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit
) {
    composable<T> { entry -> ScreenWidth(wide) { content(this, entry) } }
}

/**
 * A screen in the middle of the window. It is a column of [ReadingWidth] at most, so that on a tablet a card or
 * a line of text doesn't stretch across the whole screen; a [wide] screen has two columns or a grid of cards
 * there instead and takes up to [WideWidth]. The background, the tabs and snackbars still span the window.
 */
@Composable
private fun ScreenWidth(wide: Boolean, content: @Composable () -> Unit) {
    Box(contentAlignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.widthIn(max = if (wide && isTwoColumn()) WideWidth else ReadingWidth).fillMaxSize()) {
            content()
        }
    }
}

/** A tab's icon, filled while it is open. */
@Composable
private fun TabIcon(destination: TopLevelDestination, selected: Boolean) {
    Icon(imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon, contentDescription = null)
}

/** A tab's name, a little bolder while it is open. */
@Composable
private fun TabLabel(destination: TopLevelDestination, selected: Boolean) {
    Text(
        text = destination.label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
    )
}

/** Stands in for the phone's haptics while Vibration is off in Settings, so that nothing on a screen buzzes. */
private object NoHaptics : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {}
}

/**
 * The whole app: bottom navigation and the screens, in the app's theme. Each platform shows it in its own window.
 *
 * @param onStudySession Told when a study session, its end screens included, opens and closes, so that a platform
 *     can keep a question of its own (may the app send notifications?) until the user is done with it.
 */
@Composable
fun LanguageCoastApp(onStudySession: (isOpen: Boolean) -> Unit = {}) {
    val settings = koinInject<SettingsRepository>()
    val themeMode by settings.themeMode.collectAsState(initial = SettingsDefaults.THEME_MODE)
    val sunUsesLocation by settings.sunUsesLocation.collectAsState(initial = false)
    val sunLocation by settings.sunLocation.collectAsState(initial = null)
    val legacyDesign by settings.legacyDesign.collectAsState(initial = false)
    val mode = ThemeMode.fromKey(themeMode)
    // The location is read again each time the app comes to the front, but only while it is being used.
    SunLocationUpdates(active = legacyDesign && mode == ThemeMode.Sun && sunUsesLocation)
    LanguageCoastTheme(mode = mode, location = sunLocation.takeIf { sunUsesLocation }, legacy = legacyDesign) {
        // The interface is English only, so it is laid out left to right on every phone. Without this, a phone
        // set to Arabic or Hebrew mirrors the screens and puts the words of a card in reverse order.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            AppContent(onStudySession)
        }
    }
}

/**
 * Keeps the screen on while islands are being written or starter topics added. Both take minutes, run only
 * while the app is in front, and would be cut short by the screen timing out. It sits at the root of the
 * app, so it also holds after the user has left the coast's screen.
 */
@Composable
private fun KeepScreenOnWhileWriting() {
    val building by koinInject<PersonalIslandBuilder>().progress.collectAsState()
    val importing by koinInject<StarterImporter>().progress.collectAsState()
    if (building?.isFinished == false || importing?.isFinished == false) KeepScreenOn()
}

@Composable
private fun AppContent(onStudySession: (isOpen: Boolean) -> Unit) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val rootScope = rememberCoroutineScope()
    val undoMessenger = remember { UndoMessenger(snackbarHostState, rootScope) }
    val settings = koinInject<SettingsRepository>()
    val hapticsEnabled by settings.hapticsEnabled.collectAsState(initial = true)
    val soundsEnabled by settings.soundsEnabled.collectAsState(initial = true)
    val feedback = rememberFeedback(hapticsEnabled, soundsEnabled)
    val systemHaptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    // Provided by LanguageCoastTheme, which this sits inside.
    val reducedMotion = LocalReducedMotion.current
    val fadeMillis = if (reducedMotion) REDUCED_TRANSITION_MILLIS else TRANSITION_MILLIS

    // Opened like its tab, so the tab it was opened from leads back; a screen pushed on top of Today would stay Today's.
    val openSettings: (focus: String) -> Unit = remember(navController) {
        { focus ->
            navController.navigate(SettingsScreenRoute(focus)) {
                popUpTo(navController.graph.startDestinationId) { saveState = true }
                launchSingleTop = true
            }
        }
    }
    val openTranslationSettings: () -> Unit = remember(openSettings) { { openSettings(SETTINGS_FOCUS_TRANSLATION) } }

    CompositionLocalProvider(
        LocalUndoMessenger provides undoMessenger,
        LocalOpenTranslationSettings provides openTranslationSettings,
        LocalFeedback provides feedback,
        LocalHapticsEnabled provides hapticsEnabled,
        // Silences the buzzes of the screens. Sheets and dialogs get the phone's haptics again, so controls there read LocalHapticsEnabled.
        LocalHapticFeedback provides (if (hapticsEnabled) systemHaptics else NoHaptics)
    ) {
        // A tap on anything that doesn't handle taps itself leaves the text field and so closes the keyboard.
        // An iPhone has no back gesture or key for that, and Return in a field of several lines adds a line.
        OceanBackground(modifier = Modifier.pointerInput(Unit) { detectTapGestures(onTap = { focusManager.clearFocus() }) }) {
          BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val widthClass = WidthClass.of(maxWidth)
            // On a tablet or an unfolded phone the tabs sit in a rail at the side: along the bottom of a wide
            // screen the four of them would be spread far apart, and the screens have width to spare but not height.
            val useRail = widthClass != WidthClass.Compact
            val backStack by navController.currentBackStack.collectAsState()
            // A study session is a focus mode, so it gets the whole screen.
            val inStudySession = backStack.lastOrNull()?.destination?.hasRoute<StudyScreenRoute>() == true
            val currentOnStudySession by rememberUpdatedState(onStudySession)
            LaunchedEffect(inStudySession) { currentOnStudySession(inStudySession) }
            // A screen on top of a study session belongs to the tab the session was opened from
            // (Languages or Today's session button), so select the tab of the newest screen that has one.
            val tabDestination = backStack.lastOrNull { entry ->
                topLevelDestinations.any { tab -> entry.destination.hierarchy.any(tab.isSelected) }
            }?.destination
            val openTab: (TopLevelDestination) -> Unit = { destination ->
                navController.navigate(destination.route) {
                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
          CompositionLocalProvider(LocalWidthClass provides widthClass) {
            Scaffold(
                containerColor = Color.Transparent,
                // Can't be worked out from a transparent container, and would default to black.
                contentColor = TextPrimary,
                // The window isn't resized for the keyboard, so the snackbar is lifted over it here; otherwise an
                // Undo shown while typing (a card deleted from Search, say) would sit under the keyboard.
                snackbarHost = {
                    SnackbarHost(
                        snackbarHostState,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars))
                    ) { CoastSnackbar(it) }
                },
                bottomBar = {
                    AnimatedVisibility(
                        visible = !useRail && !inStudySession,
                        // With reduced motion the bar simply goes and comes back.
                        enter = if (reducedMotion) EnterTransition.None else expandVertically(tween(TRANSITION_MILLIS)),
                        exit = if (reducedMotion) ExitTransition.None else shrinkVertically(tween(TRANSITION_MILLIS))
                    ) {
                        val edge = CardEdge
                        val active = topLevelDestinations.indexOfFirst { tabDestination?.hierarchy?.any(it.isSelected) == true }
                        val position = animateFloatAsState(
                            targetValue = active.coerceAtLeast(0).toFloat(),
                            animationSpec = if (reducedMotion) snap() else tween(220),
                            label = "active tab"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().background(NavGround)
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .drawBehind {
                                    drawLine(edge, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
                                    if (active >= 0) {
                                        val tabWidth = size.width / topLevelDestinations.size
                                        val centerX = tabWidth * (position.value + 0.5f)
                                        drawRoundRect(
                                            SailRed, Offset(centerX - 20.dp.toPx(), 0f),
                                            Size(40.dp.toPx(), 4.dp.toPx()), CornerRadius(2.dp.toPx())
                                        )
                                    }
                                }
                                .selectableGroup()
                        ) {
                            topLevelDestinations.forEachIndexed { index, destination ->
                                val selected = index == active
                                CompositionLocalProvider(LocalContentColor provides if (selected) SunlitText else TextSecondary) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                                        modifier = Modifier.weight(1f).heightIn(min = 68.dp)
                                            .selectable(selected, role = Role.Tab) { openTab(destination) }
                                            .padding(vertical = 8.dp)
                                    ) {
                                        TabIcon(destination, selected)
                                        TabLabel(destination, selected)
                                    }
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                val railShown = useRail && !inStudySession
                // The rail pads itself by the start system-bar inset, so the screens beside it leave that side out.
                val layoutDirection = LocalLayoutDirection.current
                val contentPadding = if (railShown) {
                    PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        end = innerPadding.calculateEndPadding(layoutDirection),
                        bottom = innerPadding.calculateBottomPadding()
                    )
                } else {
                    innerPadding
                }
                Row(modifier = Modifier.fillMaxSize()) {
                    AnimatedVisibility(
                        visible = railShown,
                        enter = if (reducedMotion) EnterTransition.None else expandHorizontally(tween(TRANSITION_MILLIS)),
                        exit = if (reducedMotion) ExitTransition.None else shrinkHorizontally(tween(TRANSITION_MILLIS))
                    ) {
                        // See-through, so the background runs under it as it does under the screens; the tabs are
                        // centred on the height, where a thumb holding a tablet by its side reaches them.
                        NavigationRail(containerColor = Color.Transparent, contentColor = TextPrimary) {
                            Spacer(modifier = Modifier.weight(1f))
                            topLevelDestinations.forEach { destination ->
                                val selected = tabDestination?.hierarchy?.any(destination.isSelected) == true
                                NavigationRailItem(
                                    icon = { TabIcon(destination, selected) },
                                    label = { TabLabel(destination, selected) },
                                    selected = selected,
                                    onClick = { openTab(destination) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = TextPrimary,
                                        indicatorColor = TextPrimary.copy(alpha = 0.10f),
                                        selectedTextColor = TextPrimary,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    ),
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                Box(
                    contentAlignment = Alignment.TopCenter,
                    // The window is not resized for the keyboard, so every screen is padded for it here. The bar's
                    // padding is consumed first, so the keyboard only adds what the bottom bar does not already cover.
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(contentPadding)
                        .consumeWindowInsets(innerPadding)
                        .imePadding()
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = CreateScreenRoute,
                        modifier = Modifier.fillMaxSize(),
                        // Tabs cross-fade; screens opened from a list slide in from the side.
                        enterTransition = { fadeIn(tween(fadeMillis)) },
                        exitTransition = { fadeOut(tween(fadeMillis)) }
                    ) {
                        tabScreen<CreateScreenRoute>(wide = true) {
                            CreateScreen(
                                onStartDaily = { id, language -> navController.navigate(StudyScreenRoute.daily(id, language)) },
                                onReviewCoast = { id, name -> navController.navigate(StudyScreenRoute.coast(id, name)) },
                                onReviewAll = { navController.navigate(StudyScreenRoute.Today) },
                                onAboutYou = { navController.navigate(AboutYouScreenRoute()) },
                                onOpenSettings = openSettings,
                                onSearch = { navController.navigate(SearchScreenRoute) }
                            )
                        }
                        tabScreen<MyCoastScreenRoute>(wide = true) {
                            MyCoastScreen(
                                onCoastClick = { id, name ->
                                    navController.navigate(CoastScreenRoute(coastId = id, coastName = name))
                                },
                                onSearchClick = { navController.navigate(SearchScreenRoute) },
                                onLeakyClick = { navController.navigate(StudyScreenRoute.Leaky) },
                                onRecapClick = { navController.navigate(RecapScreenRoute) }
                            )
                        }
                        detailScreen<RecapScreenRoute>(reducedMotion) {
                            RecapScreen(onNavigateBack = { navController.popBackStack() })
                        }
                        detailScreen<SearchScreenRoute>(reducedMotion) {
                            SearchScreen(onNavigateBack = { navController.popBackStack() })
                        }
                        detailScreen<CoastScreenRoute>(reducedMotion, wide = true) {
                            // CoastViewModel reads the route arguments from its SavedStateHandle.
                            CoastScreen(
                                onIslandClick = { id, name ->
                                    navController.navigate(StudyScreenRoute.island(id, name))
                                },
                                onReviewCoast = { id, name ->
                                    navController.navigate(StudyScreenRoute.coast(id, name))
                                },
                                onShowCards = { id, name ->
                                    navController.navigate(IslandScreenRoute(islandId = id, islandName = name))
                                },
                                onAboutYou = { islandId -> navController.navigate(AboutYouScreenRoute(islandId)) },
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                        detailScreen<AboutYouScreenRoute>(reducedMotion) { entry ->
                            AboutYouScreen(
                                openAt = entry.toRoute<AboutYouScreenRoute>().islandId,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                        detailScreen<IslandScreenRoute>(reducedMotion) {
                            // IslandViewModel reads the route arguments from its SavedStateHandle.
                            IslandScreen(onNavigateBack = { navController.popBackStack() })
                        }
                        tabScreen<StudioScreenRoute>(wide = false) {
                            StudioScreen(
                                onOpen = { studio, coastId, coastName, level ->
                                    navController.navigate(
                                        when (studio) {
                                            Studio.Conversation -> ConversationScreenRoute(coastId, level.name)
                                            Studio.Writing -> WritingScreenRoute(coastId, level.name)
                                            Studio.Reading -> ReadingScreenRoute(coastId, level.name)
                                            Studio.PracticeSheets -> PracticeSheetScreenRoute(coastId, coastName)
                                        }
                                    )
                                },
                                onOpenSettings = openTranslationSettings,
                                onAddLanguage = {
                                    navController.navigate(CreateScreenRoute) {
                                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                        }
                        // The studios read their route arguments from their SavedStateHandle.
                        detailScreen<ConversationScreenRoute>(reducedMotion) {
                            ConversationScreen(onNavigateBack = { navController.popBackStack() })
                        }
                        detailScreen<WritingScreenRoute>(reducedMotion) {
                            WritingScreen(onNavigateBack = { navController.popBackStack() })
                        }
                        detailScreen<ReadingScreenRoute>(reducedMotion) {
                            ReadingScreen(onNavigateBack = { navController.popBackStack() })
                        }
                        detailScreen<PracticeSheetScreenRoute>(reducedMotion) {
                            PracticeSheetScreen(onNavigateBack = { navController.popBackStack() })
                        }
                        tabScreen<SettingsScreenRoute>(wide = true) { entry ->
                            SettingsScreen(
                                onAboutYou = { navController.navigate(AboutYouScreenRoute()) },
                                focus = entry.toRoute<SettingsScreenRoute>().focus
                            )
                        }
                        detailScreen<StudyScreenRoute>(reducedMotion, towards = SlideDirection.Up) { entry ->
                            val route = entry.toRoute<StudyScreenRoute>()
                            // StudyViewModel reads the route arguments from its SavedStateHandle.
                            StudyScreen(
                                onNavigateBack = { navController.popBackStack() },
                                onShowCards = if (route.scope == StudyScreenRoute.SCOPE_ISLAND) {
                                    { navController.navigate(IslandScreenRoute(islandId = route.islandId, islandName = route.islandName)) }
                                } else null,
                                // The bonus round takes the finished session's place, so Back leads to where the session was opened from.
                                onKeepGoing = { coastId, language ->
                                    navController.navigate(StudyScreenRoute.bonus(coastId, language)) {
                                        popUpTo<StudyScreenRoute> { inclusive = true }
                                    }
                                }
                            )
                        }
                    }
                }
                }
            }
          }
          }
        }
        // Dialogs and effects that belong to no screen. They are inside the providers above, so they get the app's feedback and undo.
        AiSharingPrompt()
        KeepScreenOnWhileWriting()
    }
}
