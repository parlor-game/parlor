package com.parlor.designsystem.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class InPlaceBackHandlerTest {
    @Test
    fun disabled_handlers_do_not_register_against_the_handler_cap() = runComposeUiTest {
        val owner = InPlaceBackOwner()
        var triggered = 0
        setContent {
            ProvideInPlaceBackOwner(owner) {
                repeat(12) {
                    InPlaceBackHandler(enabled = false) {
                        triggered++
                    }
                }
            }
        }
        runOnIdle {
            assertFalse(owner.handleBack())
            assertEquals(0, triggered)
        }
    }

    @Test
    fun toggling_enabled_registers_and_unregisters_with_most_recent_active_priority() = runComposeUiTest {
        val owner = InPlaceBackOwner()
        val firstEnabled = mutableStateOf(true)
        val secondEnabled = mutableStateOf(true)
        val invocations = mutableListOf<String>()

        setContent {
            ProvideInPlaceBackOwner(owner) {
                InPlaceBackHandler(enabled = firstEnabled.value) {
                    invocations += "first"
                }
                InPlaceBackHandler(enabled = secondEnabled.value) {
                    invocations += "second"
                }
            }
        }

        runOnIdle {
            assertTrue(owner.handleBack())
            assertEquals(listOf("second"), invocations)
            firstEnabled.value = false
        }
        waitForIdle()
        runOnIdle {
            firstEnabled.value = true
        }
        waitForIdle()
        runOnIdle {
            assertTrue(owner.handleBack())
            assertEquals(listOf("second", "first"), invocations)
            firstEnabled.value = false
            secondEnabled.value = false
        }
        waitForIdle()
        runOnIdle {
            assertFalse(owner.handleBack())
            assertEquals(listOf("second", "first"), invocations)
        }
    }
}
