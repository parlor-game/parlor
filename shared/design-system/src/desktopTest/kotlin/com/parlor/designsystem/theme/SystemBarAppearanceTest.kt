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
    fun ios_interface_style_honors_forced_dark_in_system_and_light_modes() {
        assertEquals(
            IosInterfaceStyleOverride.Unspecified,
            resolveIosInterfaceStyle(ThemeMode.System, isForcedDark = false),
        )
        assertEquals(
            IosInterfaceStyleOverride.Dark,
            resolveIosInterfaceStyle(ThemeMode.System, isForcedDark = true),
        )
        assertEquals(
            IosInterfaceStyleOverride.Light,
            resolveIosInterfaceStyle(ThemeMode.Light, isForcedDark = false),
        )
        assertEquals(
            IosInterfaceStyleOverride.Dark,
            resolveIosInterfaceStyle(ThemeMode.Light, isForcedDark = true),
        )
        assertEquals(
            IosInterfaceStyleOverride.Dark,
            resolveIosInterfaceStyle(ThemeMode.Dark, isForcedDark = false),
        )
        assertEquals(
            IosInterfaceStyleOverride.Dark,
            resolveIosInterfaceStyle(ThemeMode.Dark, isForcedDark = true),
        )
    }

    @Test
    fun force_dark_status_bar_drives_ios_system_mode_override_lifecycle() = runComposeUiTest {
        var showDarkCover by mutableStateOf(false)
        val observed = mutableListOf<IosInterfaceStyleOverride>()

        setContent {
            ParlorTheme(themeMode = ThemeMode.System, reducedMotion = true) {
                val controller = remember { DarkStatusBarController() }
                val overrideStyle = resolveIosInterfaceStyle(ThemeMode.System, controller.isForcedDark)
                SideEffect { observed.add(overrideStyle) }
                CompositionLocalProvider(LocalDarkStatusBarController provides controller) {
                    if (showDarkCover) {
                        ForceDarkStatusBar()
                    }
                }
            }
        }

        waitForIdle()
        assertEquals(IosInterfaceStyleOverride.Unspecified, observed.last())

        runOnIdle { showDarkCover = true }
        waitForIdle()
        assertEquals(IosInterfaceStyleOverride.Dark, observed.last())

        runOnIdle { showDarkCover = false }
        waitForIdle()
        assertEquals(IosInterfaceStyleOverride.Unspecified, observed.last())
    }
}
