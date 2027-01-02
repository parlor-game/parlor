package com.parlor.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.parlor.designsystem.tokens.ParlorColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

@OptIn(ExperimentalTestApi::class)
class ParlorThemeStabilityTest {
    @Test
    fun parlor_accent_scope_reuses_identical_color_scheme_across_parent_recompositions() {
        for (mode in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            verifyAccentScopeSchemeIdentity(mode)
        }
    }

    private fun verifyAccentScopeSchemeIdentity(mode: ThemeMode) = runComposeUiTest {
        var tick by mutableIntStateOf(0)
        var accent by mutableStateOf(ParlorAccent.Amber)
        val observedSchemes = mutableListOf<ColorScheme>()
        val observedColors = mutableListOf<ParlorColors>()
        val counter = RecompositionCounter()

        setContent {
            val currentTick = tick
            ParlorTheme(themeMode = mode, reducedMotion = true) {
                ParlorAccentScope(accent) {
                    val scheme = MaterialTheme.colorScheme
                    val colors = ParlorTheme.colors
                    if (currentTick >= 0) {
                        observedSchemes.add(scheme)
                        observedColors.add(colors)
                    }
                    SchemeConsumer(counter)
                }
            }
        }

        waitForIdle()
        val firstAmberScheme = observedSchemes.last()
        val firstAmberColors = observedColors.last()
        assertEquals(1, counter.count)

        runOnIdle { tick += 1 }
        waitForIdle()
        assertSame(firstAmberScheme, observedSchemes.last())
        assertSame(firstAmberColors, observedColors.last())
        assertEquals(1, counter.count)

        runOnIdle { accent = ParlorAccent.Crimson }
        waitForIdle()
        val crimsonScheme = observedSchemes.last()
        assertNotSame(firstAmberScheme, crimsonScheme)
        assertEquals(2, counter.count)

        runOnIdle { accent = ParlorAccent.Amber }
        waitForIdle()
        assertSame(firstAmberScheme, observedSchemes.last())
        assertSame(firstAmberColors, observedColors.last())
        assertEquals(3, counter.count)
    }

    @Test
    fun parlor_theme_reuses_identical_color_scheme_when_reduced_motion_changes() = runComposeUiTest {
        var reducedMotion by mutableStateOf(false)
        val observedSchemes = mutableListOf<ColorScheme>()

        setContent {
            ParlorTheme(themeMode = ThemeMode.Dark, reducedMotion = reducedMotion) {
                observedSchemes.add(MaterialTheme.colorScheme)
            }
        }

        waitForIdle()
        val initialScheme = observedSchemes.last()

        runOnIdle { reducedMotion = true }
        waitForIdle()
        assertSame(initialScheme, observedSchemes.last())
    }
}

@Stable
private class RecompositionCounter {
    var count: Int = 0
}

@Composable
private fun SchemeConsumer(counter: RecompositionCounter) {
    // Reading MaterialTheme.colorScheme subscribes to LocalColorScheme.
    val primary = MaterialTheme.colorScheme.primary
    if (primary.alpha >= 0f) {
        counter.count += 1
    }
}
