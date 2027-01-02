package com.parlor.designsystem.theme

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.parlor.designsystem.components.ParlorPrivacyCover
import com.parlor.designsystem.components.SessionExitConfirmation
import com.parlor.designsystem.components.SessionExitKind
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.tokens.isLight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SystemBarAppearanceTest {
    @Test
    fun controller_reference_counts_and_never_underflows() {
        val controller = DarkStatusBarController()
        assertFalse(controller.isForcedDark)
        assertEquals(0, controller.activeCount)

        controller.release()
        assertFalse(controller.isForcedDark)
        assertEquals(0, controller.activeCount)

        controller.acquire()
        controller.acquire()
        assertTrue(controller.isForcedDark)
        assertEquals(2, controller.activeCount)

        controller.release()
        assertTrue(controller.isForcedDark)
        assertEquals(1, controller.activeCount)

        controller.release()
        assertFalse(controller.isForcedDark)
        assertEquals(0, controller.activeCount)
    }

    @Test
    fun force_dark_status_bar_handles_overlapping_surfaces_and_toggling() = runComposeUiTest {
        var firstVisible by mutableStateOf(false)
        var secondEnabled by mutableStateOf(false)
        val observedLightStates = mutableListOf<Boolean>()

        setContent {
            ParlorTheme(themeMode = ThemeMode.Light, reducedMotion = true) {
                val controller = remember { DarkStatusBarController() }
                val effectiveLight = ParlorTheme.colors.isLight && !controller.isForcedDark
                SideEffect { observedLightStates.add(effectiveLight) }
                CompositionLocalProvider(LocalDarkStatusBarController provides controller) {
                    if (firstVisible) {
                        ForceDarkStatusBar()
                    }
                    ForceDarkStatusBar(enabled = secondEnabled)
                }
            }
        }

        waitForIdle()
        assertTrue(observedLightStates.last())

        runOnIdle { firstVisible = true }
        waitForIdle()
        assertFalse(observedLightStates.last())

        runOnIdle { secondEnabled = true }
        waitForIdle()
        assertFalse(observedLightStates.last())

        runOnIdle { firstVisible = false }
        waitForIdle()
        assertFalse(observedLightStates.last())

        runOnIdle { secondEnabled = false }
        waitForIdle()
        assertTrue(observedLightStates.last())
    }

    @Test
    fun privacy_cover_and_exit_confirmation_request_dark_status_bar() = runComposeUiTest {
        var showPrivacy by mutableStateOf(false)
        var showExit by mutableStateOf(false)
        val controller = DarkStatusBarController()

        setContent {
            ParlorTheme(themeMode = ThemeMode.Light, reducedMotion = true) {
                CompositionLocalProvider(LocalDarkStatusBarController provides controller) {
                    if (showPrivacy) {
                        ParlorPrivacyCover(
                            label = "For your eyes only.",
                            title = "Pass to Sam",
                            subtitle = "Tap when ready.",
                            revealLabel = "Reveal",
                            onReveal = {},
                            artwork = ParlorArtwork.CaseFile,
                            scrollModifier = Modifier,
                        )
                    }
                    if (showExit) {
                        SessionExitConfirmation(
                            kind = SessionExitKind.Local,
                            onStay = {},
                            onExit = {},
                            exitInFlight = false,
                            destructive = false,
                        )
                    }
                }
            }
        }

        waitForIdle()
        assertFalse(controller.isForcedDark)

        runOnIdle { showPrivacy = true }
        waitForIdle()
        assertTrue(controller.isForcedDark)

        runOnIdle {
            showPrivacy = false
            showExit = true
        }
        waitForIdle()
        assertTrue(controller.isForcedDark)

        runOnIdle { showExit = false }
        waitForIdle()
        assertFalse(controller.isForcedDark)
    }

    @Test
    fun ios_interface_style_follows_only_theme_mode() {
        assertEquals(
            IosInterfaceStyleOverride.Unspecified,
            resolveIosInterfaceStyle(ThemeMode.System),
        )
        assertEquals(
            IosInterfaceStyleOverride.Light,
            resolveIosInterfaceStyle(ThemeMode.Light),
        )
        assertEquals(
            IosInterfaceStyleOverride.Dark,
            resolveIosInterfaceStyle(ThemeMode.Dark),
        )
    }

    @Test
    fun ios_status_bar_style_honors_forced_dark_across_all_theme_modes() {
        assertEquals(
            IosStatusBarStyleOverride.Default,
            resolveIosStatusBarStyle(isLightStatusBar = true, themeMode = ThemeMode.System, isForcedDark = false),
        )
        assertEquals(
            IosStatusBarStyleOverride.Default,
            resolveIosStatusBarStyle(isLightStatusBar = false, themeMode = ThemeMode.System, isForcedDark = false),
        )
        assertEquals(
            IosStatusBarStyleOverride.LightContent,
            resolveIosStatusBarStyle(isLightStatusBar = true, themeMode = ThemeMode.System, isForcedDark = true),
        )
        assertEquals(
            IosStatusBarStyleOverride.LightContent,
            resolveIosStatusBarStyle(isLightStatusBar = false, themeMode = ThemeMode.System, isForcedDark = true),
        )
        assertEquals(
            IosStatusBarStyleOverride.DarkContent,
            resolveIosStatusBarStyle(isLightStatusBar = true, themeMode = ThemeMode.Light, isForcedDark = false),
        )
        assertEquals(
            IosStatusBarStyleOverride.LightContent,
            resolveIosStatusBarStyle(isLightStatusBar = false, themeMode = ThemeMode.Light, isForcedDark = true),
        )
        assertEquals(
            IosStatusBarStyleOverride.LightContent,
            resolveIosStatusBarStyle(isLightStatusBar = false, themeMode = ThemeMode.Dark, isForcedDark = false),
        )
        assertEquals(
            IosStatusBarStyleOverride.LightContent,
            resolveIosStatusBarStyle(isLightStatusBar = false, themeMode = ThemeMode.Dark, isForcedDark = true),
        )
    }

    @Test
    fun force_dark_status_bar_updates_ios_status_bar_without_mutating_system_interface_style() = runComposeUiTest {
        var showDarkCover by mutableStateOf(false)
        val observedInterfaceStyles = mutableListOf<IosInterfaceStyleOverride>()
        val observedStatusBarStyles = mutableListOf<IosStatusBarStyleOverride>()

        setContent {
            ParlorTheme(themeMode = ThemeMode.System, reducedMotion = true) {
                val controller = remember { DarkStatusBarController() }
                val isLightStatusBar = ParlorTheme.colors.isLight && !controller.isForcedDark
                val interfaceStyle = resolveIosInterfaceStyle(ThemeMode.System)
                val statusBarStyle = resolveIosStatusBarStyle(
                    isLightStatusBar = isLightStatusBar,
                    themeMode = ThemeMode.System,
                    isForcedDark = controller.isForcedDark,
                )
                SideEffect {
                    observedInterfaceStyles.add(interfaceStyle)
                    observedStatusBarStyles.add(statusBarStyle)
                }
                CompositionLocalProvider(LocalDarkStatusBarController provides controller) {
                    if (showDarkCover) {
                        ForceDarkStatusBar()
                    }
                }
            }
        }

        waitForIdle()
        assertEquals(IosInterfaceStyleOverride.Unspecified, observedInterfaceStyles.last())
        assertEquals(IosStatusBarStyleOverride.Default, observedStatusBarStyles.last())

        runOnIdle { showDarkCover = true }
        waitForIdle()
        assertEquals(IosInterfaceStyleOverride.Unspecified, observedInterfaceStyles.last())
        assertEquals(IosStatusBarStyleOverride.LightContent, observedStatusBarStyles.last())

        runOnIdle { showDarkCover = false }
        waitForIdle()
        assertEquals(IosInterfaceStyleOverride.Unspecified, observedInterfaceStyles.last())
        assertEquals(IosStatusBarStyleOverride.Default, observedStatusBarStyles.last())
    }

    @Test
    fun force_dark_status_bar_preserves_light_interface_style_while_requesting_light_status_icons() = runComposeUiTest {
        var showDarkCover by mutableStateOf(false)
        val observedInterfaceStyles = mutableListOf<IosInterfaceStyleOverride>()
        val observedStatusBarStyles = mutableListOf<IosStatusBarStyleOverride>()

        setContent {
            ParlorTheme(themeMode = ThemeMode.Light, reducedMotion = true) {
                val controller = remember { DarkStatusBarController() }
                val isLightStatusBar = ParlorTheme.colors.isLight && !controller.isForcedDark
                val interfaceStyle = resolveIosInterfaceStyle(ThemeMode.Light)
                val statusBarStyle = resolveIosStatusBarStyle(
                    isLightStatusBar = isLightStatusBar,
                    themeMode = ThemeMode.Light,
                    isForcedDark = controller.isForcedDark,
                )
                SideEffect {
                    observedInterfaceStyles.add(interfaceStyle)
                    observedStatusBarStyles.add(statusBarStyle)
                }
                CompositionLocalProvider(LocalDarkStatusBarController provides controller) {
                    if (showDarkCover) {
                        ForceDarkStatusBar()
                    }
                }
            }
        }

        waitForIdle()
        assertEquals(IosInterfaceStyleOverride.Light, observedInterfaceStyles.last())
        assertEquals(IosStatusBarStyleOverride.DarkContent, observedStatusBarStyles.last())

        runOnIdle { showDarkCover = true }
        waitForIdle()
        assertEquals(IosInterfaceStyleOverride.Light, observedInterfaceStyles.last())
        assertEquals(IosStatusBarStyleOverride.LightContent, observedStatusBarStyles.last())

        runOnIdle { showDarkCover = false }
        waitForIdle()
        assertEquals(IosInterfaceStyleOverride.Light, observedInterfaceStyles.last())
        assertEquals(IosStatusBarStyleOverride.DarkContent, observedStatusBarStyles.last())
    }

    @Test
    fun nested_dark_status_bar_transitions_do_not_recompose_forced_dark_observers() = runComposeUiTest {
        val controller = DarkStatusBarController()
        var observerRecompositions = 0
        var latestForcedDark = false

        setContent {
            latestForcedDark = controller.isForcedDark
            observerRecompositions += 1
        }

        waitForIdle()
        assertEquals(1, observerRecompositions)
        assertFalse(latestForcedDark)

        runOnIdle { controller.acquire() }
        waitForIdle()
        assertEquals(2, observerRecompositions)
        assertTrue(latestForcedDark)
        assertEquals(1, controller.activeCount)

        runOnIdle { controller.acquire() }
        waitForIdle()
        assertEquals(2, observerRecompositions)
        assertTrue(latestForcedDark)
        assertEquals(2, controller.activeCount)

        runOnIdle { controller.release() }
        waitForIdle()
        assertEquals(2, observerRecompositions)
        assertTrue(latestForcedDark)
        assertEquals(1, controller.activeCount)

        runOnIdle { controller.release() }
        waitForIdle()
        assertEquals(3, observerRecompositions)
        assertFalse(latestForcedDark)
        assertEquals(0, controller.activeCount)
    }
}
