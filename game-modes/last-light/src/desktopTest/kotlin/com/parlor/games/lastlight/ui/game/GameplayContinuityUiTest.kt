package com.parlor.games.lastlight.ui.game

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.parlor.designsystem.platform.LocalScreenAwakeHost
import com.parlor.designsystem.platform.ScreenAwakeHost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class GameplayContinuityUiTest {
    @Test
    fun awakeOptionDefaultsOffAndReleasesForBackgroundResultsExitAndNewMatch() = runComposeUiTest {
        val output = RecordingScreenAwake()
        var isForeground by mutableStateOf(true)
        var privacyEpoch by mutableLongStateOf(0L)
        var view by mutableStateOf(playingView())
        var sessionId by mutableStateOf("first-match")
        var mounted by mutableStateOf(true)
        setContent {
            LastLightTestFrame {
                CompositionLocalProvider(LocalScreenAwakeHost provides output) {
                    if (mounted) {
                        TestSessionTable(
                            view = view,
                            sessionId = sessionId,
                            isForeground = isForeground,
                            privacyEpoch = privacyEpoch,
                        )
                    }
                }
            }
        }
        runOnIdle { assertFalse(output.awake) }
        onNodeWithTag("game-options").performClick()
        onNodeWithText("Keep screen awake").bringIntoView().assertIsOff().performClick().assertIsOn()
        runOnIdle { assertTrue(output.awake) }
        onNodeWithTag("game-options-close").bringIntoView().performClick()
        runOnIdle {
            isForeground = false
            privacyEpoch = 1L
        }
        runOnIdle {
            assertFalse(output.awake)
            isForeground = true
        }
        runOnIdle {
            assertTrue(output.awake)
            view = roundResultView()
        }
        runOnIdle {
            assertFalse(output.awake)
            view = finishedView()
        }
        runOnIdle {
            assertFalse(output.awake)
            view = playingView()
        }
        runOnIdle {
            assertTrue(output.awake)
            sessionId = "new-match"
        }
        runOnIdle {
            assertFalse(output.awake)
            mounted = false
        }
        runOnIdle {
            assertFalse(output.awake)
            assertEquals(1, output.closes)
        }
    }

    @Test
    fun staleOptionCallbackCannotEnableAwakeAfterNativeVisibilityChanged() = runComposeUiTest {
        val output = RecordingScreenAwake()
        var liveForeground = true
        var liveEpoch = 0L
        setContent {
            LastLightTestFrame {
                CompositionLocalProvider(LocalScreenAwakeHost provides output) {
                    TestSessionTable(
                        view = playingView(),
                        isForeground = true,
                        privacyEpoch = 0L,
                        canToggleAwake = { liveForeground && liveEpoch == 0L },
                    )
                }
            }
        }
        onNodeWithTag("game-options").performClick()
        val toggle = onNodeWithText("Keep screen awake").bringIntoView()
        val callback = checkNotNull(toggle.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        runOnIdle {
            liveForeground = false
            liveEpoch = 1L
            callback()
        }
        toggle.assertIsOff()
        runOnIdle { assertFalse(output.awake) }
        runOnIdle {
            liveForeground = true
            liveEpoch = 1L
            callback()
        }
        toggle.assertIsOff()
        runOnIdle { assertFalse(output.awake) }
    }

    private class RecordingScreenAwake : ScreenAwakeHost {
        var awake = false
        var closes = 0
        override fun prepare() = Unit
        override fun setEnabled(enabled: Boolean) {
            awake = enabled
        }
        override fun close() {
            awake = false
            closes++
        }
    }
}
