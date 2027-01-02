package com.parlor.app

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import com.parlor.app.resources.Res
import com.parlor.app.resources.navigation_games_description
import com.parlor.app.resources.navigation_games_label
import com.parlor.app.resources.navigation_profile_description
import com.parlor.app.resources.navigation_profile_label
import com.parlor.app.resources.navigation_settings_description
import com.parlor.app.resources.navigation_settings_label
import com.parlor.app.resources.party_library_caption
import com.parlor.app.resources.party_open
import com.parlor.app.shell.profile.LocalPreferredDisplayName
import com.parlor.designsystem.components.ParlorBottomTab
import com.parlor.designsystem.components.ParlorBottomTabBar
import com.parlor.designsystem.icons.ParlorIcons
import com.parlor.designsystem.theme.ParlorTheme
import org.jetbrains.compose.resources.stringResource

/**
 * The single Navigation 3 renderer for the application shell.
 *
 * Decorated entries are retained independently for each top-level stack. A
 * game route is projected without its previous entry so Nav3 cannot reveal or
 * pop the catalog before the game has completed its save/leave policy.
 */
@Composable
internal fun AppNavDisplay(
    navigator: AppNavigator,
    homeContent: @Composable () -> Unit,
    settingsContent: @Composable () -> Unit,
    profileContent: @Composable () -> Unit,
    recoveryContent: @Composable (AppRoute.LocalResumeFailure) -> Unit,
    gameContent: @Composable (AppRoute.Game) -> Unit,
    onBack: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    partyContent: @Composable () -> Unit = {},
    busyRecovery: Boolean = false,
) {
    val latestPartyContent = rememberUpdatedState(partyContent)
    val latestHomeContent = rememberUpdatedState(homeContent)
    val latestProfileContent = rememberUpdatedState(profileContent)
    val latestSettingsContent = rememberUpdatedState(settingsContent)
    val latestRecoveryContent = rememberUpdatedState(recoveryContent)
    val latestGameContent = rememberUpdatedState(gameContent)
    val routeProvider = remember {
        entryProvider<AppRoute> {
            entry<AppRoute.Home>(metadata = TopLevelRouteMetadata) { latestHomeContent.value() }
            entry<AppRoute.Party>(metadata = TopLevelRouteMetadata) { latestPartyContent.value() }
            entry<AppRoute.Profile>(metadata = TopLevelRouteMetadata) { latestProfileContent.value() }
            entry<AppRoute.Settings>(metadata = TopLevelRouteMetadata) { latestSettingsContent.value() }
            entry<AppRoute.LocalResumeFailure> { route ->
                latestRecoveryContent.value(route)
            }
            entry<AppRoute.Game> { route -> latestGameContent.value(route) }
        }
    }

    val gamesDecorator = rememberSaveableStateHolderNavEntryDecorator<AppRoute>()
    val partyDecorator = rememberSaveableStateHolderNavEntryDecorator<AppRoute>()
    val settingsDecorator = rememberSaveableStateHolderNavEntryDecorator<AppRoute>()
    val gamesEntries = rememberDecoratedNavEntries(
        backStack = navigator.backStack(AppTopLevelDestination.Games),
        entryDecorators = remember(gamesDecorator) { listOf(gamesDecorator) },
        entryProvider = routeProvider,
    )
    val partyEntries = rememberDecoratedNavEntries(
        backStack = navigator.backStack(AppTopLevelDestination.Party),
        entryDecorators = remember(partyDecorator) { listOf(partyDecorator) },
        entryProvider = routeProvider,
    )
    val settingsEntries = rememberDecoratedNavEntries(
        backStack = navigator.backStack(AppTopLevelDestination.Settings),
        entryDecorators = remember(settingsDecorator) { listOf(settingsDecorator) },
        entryProvider = routeProvider,
    )
    val profileDecorator = rememberSaveableStateHolderNavEntryDecorator<AppRoute>()
    val profileEntries = rememberDecoratedNavEntries(
        backStack = navigator.backStack(AppTopLevelDestination.Profile),
        entryDecorators = remember(profileDecorator) { listOf(profileDecorator) },
        entryProvider = routeProvider,
    )
    val currentRoute = navigator.currentRoute
    val activeEntries = when (navigator.selectedDestination) {
        AppTopLevelDestination.Games -> gamesEntries
        AppTopLevelDestination.Party -> partyEntries
        AppTopLevelDestination.Profile -> profileEntries
        AppTopLevelDestination.Settings -> settingsEntries
    }
    val visibleEntries = visibleEntriesForBack(
        currentRoute,
        activeEntries,
        navigator.isPartyFlowGuarded,
        busyRecovery = busyRecovery,
    )
    val layoutDirection = LocalLayoutDirection.current
    val reducedMotion = ParlorTheme.reducedMotion
    val motion = ParlorTheme.motion
    val pushSpec = remember(layoutDirection, reducedMotion, motion) {
        if (reducedMotion) {
            reducedNavigationTransitionSpec<AppRoute>(
                durationMillis = motion.durationFast,
                easing = motion.easingStandard,
            )
        } else {
            platformNavigationTransitionSpec(layoutDirection)
        }
    }
    val popTransitionSpec = remember(layoutDirection, reducedMotion, motion) {
        if (reducedMotion) {
            reducedNavigationTransitionSpec<AppRoute>(
                durationMillis = motion.durationFast,
                easing = motion.easingStandard,
            )
        } else {
            platformNavigationPopTransitionSpec(layoutDirection)
        }
    }
    val tabSwitchSpec = remember(motion) {
        tabSwitchNavigationTransitionSpec<AppRoute>(
            durationMillis = motion.durationFast,
            easing = motion.easingStandard,
        )
    }
    val transitionSpec = remember(pushSpec, popTransitionSpec, tabSwitchSpec) {
        routeAwareTransitionSpec(
            pushSpec = pushSpec,
            popSpec = popTransitionSpec,
            tabSwitchSpec = tabSwitchSpec,
        )
    }
    val predictivePopTransitionSpec = remember(layoutDirection, reducedMotion, motion) {
        if (reducedMotion) {
            reducedNavigationPredictivePopTransitionSpec<AppRoute>(motion.durationFast)
        } else {
            platformNavigationPredictivePopTransitionSpec(layoutDirection)
        }
    }

    NavDisplay(
        entries = visibleEntries,
        onBack = { onBack(currentRoute) },
        modifier = modifier.fillMaxSize(),
        transitionSpec = transitionSpec,
        popTransitionSpec = popTransitionSpec,
        predictivePopTransitionSpec = predictivePopTransitionSpec,
    )
}

/** Localized application dock. */
@Composable
internal fun AppNavigationBar(
    selectedDestination: AppTopLevelDestination,
    onDestinationSelected: (AppTopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
    onParty: () -> Unit = {},
) {
    val destinations = listOf(
        AppTopLevelDestination.Games,
        AppTopLevelDestination.Party,
        AppTopLevelDestination.Profile,
        AppTopLevelDestination.Settings,
    )
    val tabs = listOf(
        ParlorBottomTab(
            label = stringResource(Res.string.navigation_games_label),
            contentDescription = stringResource(Res.string.navigation_games_description),
            icon = ParlorIcons.GamesGrid,
            iosSymbol = "square.grid.2x2",
            iosSelectedSymbol = "square.grid.2x2.fill",
        ),
        ParlorBottomTab(
            label = stringResource(Res.string.party_open),
            contentDescription = stringResource(Res.string.party_open) + ". " + stringResource(Res.string.party_library_caption),
            icon = ParlorIcons.Lantern,
            iosSymbol = "person.3",
            iosSelectedSymbol = "person.3.fill",
        ),
        ParlorBottomTab(
            label = stringResource(Res.string.navigation_profile_label),
            contentDescription = stringResource(Res.string.navigation_profile_description),
            icon = ParlorIcons.Profile,
            hasBadge = LocalPreferredDisplayName.current != null,
            iosSymbol = "person.crop.circle",
            iosSelectedSymbol = "person.crop.circle.fill",
        ),
        ParlorBottomTab(
            label = stringResource(Res.string.navigation_settings_label),
            contentDescription = stringResource(Res.string.navigation_settings_description),
            icon = ParlorIcons.Settings,
            iosSymbol = "gearshape",
            iosSelectedSymbol = "gearshape.fill",
        ),
    )
    ParlorBottomTabBar(
        tabs = tabs,
        selectedIndex = destinations.indexOf(selectedDestination),
        onTabSelected = { index ->
            val destination = destinations[index]
            if (destination == AppTopLevelDestination.Party) {
                onParty()
            } else {
                onDestinationSelected(destination)
            }
        },
        modifier = modifier,
    )
}

private const val TOP_LEVEL_METADATA_KEY = "parlor.topLevel"
private val TopLevelRouteMetadata: Map<String, Any> = mapOf(TOP_LEVEL_METADATA_KEY to true)

private fun Scene<AppRoute>.isTopLevelScene(): Boolean =
    entries.lastOrNull()?.metadata?.get(TOP_LEVEL_METADATA_KEY) == true

private typealias AppSceneTransitionSpec =
    AnimatedContentTransitionScope<Scene<AppRoute>>.() -> ContentTransform

private fun routeAwareTransitionSpec(
    pushSpec: AppSceneTransitionSpec,
    popSpec: AppSceneTransitionSpec,
    tabSwitchSpec: AppSceneTransitionSpec,
): AppSceneTransitionSpec = {
    when (shellTransitionKind(initialState.isTopLevelScene(), targetState.isTopLevelScene())) {
        ShellTransitionKind.TabSwitch -> tabSwitchSpec()
        ShellTransitionKind.Pop -> popSpec()
        ShellTransitionKind.Push -> pushSpec()
    }
}
