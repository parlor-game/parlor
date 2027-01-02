package com.parlor.designsystem.platform

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ScreenAwakeEffectTest {
    @Test
    fun provided_screen_awake_host_is_disabled_but_never_closed_on_disposal() = runComposeUiTest {
        val host = RecordingScreenAwakeHost()
        var mounted by mutableStateOf(true)

        setContent {
            CompositionLocalProvider(LocalScreenAwakeHost provides host) {
                if (mounted) {
                    ScreenAwakeEffect(sessionId = "match-1", enabled = true)
                }
            }
        }

        waitForIdle()
        assertEquals(1, host.prepareCount)
        assertTrue(host.enabledCalls.last())
        assertEquals(0, host.closeCount)

        runOnIdle { mounted = false }
        waitForIdle()
        assertFalse(host.enabledCalls.last())
        assertEquals(0, host.closeCount)
    }

    @Test
    fun unrelated_parent_recompositions_do_not_repeat_set_enabled_calls() = runComposeUiTest {
        val host = RecordingScreenAwakeHost()
        var tick by mutableIntStateOf(0)
        var enabled by mutableStateOf(true)

        setContent {
            val currentTick = tick
            CompositionLocalProvider(LocalScreenAwakeHost provides host) {
                if (currentTick >= 0) {
                    ScreenAwakeEffect(sessionId = "match-1", enabled = enabled)
                }
            }
        }

        waitForIdle()
        assertEquals(listOf(true), host.enabledCalls)

        repeat(4) {
            runOnIdle { tick += 1 }
            waitForIdle()
        }
        assertEquals(listOf(true), host.enabledCalls)

        runOnIdle { enabled = false }
        waitForIdle()
        assertEquals(listOf(true, false), host.enabledCalls)
    }

    private class RecordingScreenAwakeHost : ScreenAwakeHost {
        var prepareCount = 0
        var closeCount = 0
        val enabledCalls = mutableListOf<Boolean>()

        override fun prepare() {
            prepareCount += 1
        }

        override fun setEnabled(enabled: Boolean) {
            enabledCalls.add(enabled)
        }

        override fun close() {
            closeCount += 1
        }
    }
}
