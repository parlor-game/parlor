package com.parlor.designsystem.components

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryTypeFitTest {
    @Test
    fun binary_search_finds_exact_largest_fitting_size_with_logarithmic_probes() {
        for (threshold in 10..40) {
            var probes = 0
            val result = findFittingFontSize(minimum = 10, maximum = 40) { size ->
                probes++
                size <= threshold
            }
            assertEquals(threshold, result, "Expected largest fitting size $threshold")
            assertTrue(probes <= 6, "Expected O(log N) probes for threshold=$threshold, got $probes")
        }
    }

    @Test
    fun binary_search_returns_minimum_when_nothing_fits_or_range_is_collapsed() {
        assertEquals(12, findFittingFontSize(minimum = 12, maximum = 24) { false })
        assertEquals(14, findFittingFontSize(minimum = 14, maximum = 14) { true })
        assertEquals(14, findFittingFontSize(minimum = 14, maximum = 10) { true })
    }

    @Test
    fun resolve_library_line_height_guards_non_sp_and_unspecified_units() {
        val spStyle = TextStyle(fontSize = 20.sp, lineHeight = 25.sp)
        assertEquals(1.25.em, resolveLibraryLineHeight(spStyle))

        val emStyle = TextStyle(fontSize = 20.sp, lineHeight = 1.4.em)
        assertEquals(1.4.em, resolveLibraryLineHeight(emStyle))

        val unspecifiedLineHeight = TextStyle(fontSize = 20.sp, lineHeight = TextUnit.Unspecified)
        assertEquals(TextUnit.Unspecified, resolveLibraryLineHeight(unspecifiedLineHeight))

        val unspecifiedFontSize = TextStyle(fontSize = TextUnit.Unspecified, lineHeight = 24.sp)
        val resolvedUnspecified = resolveLibraryLineHeight(unspecifiedFontSize)
        assertEquals(24.sp, resolvedUnspecified)
        assertFalse(resolvedUnspecified.value.isNaN())

        val zeroFontSize = TextStyle(fontSize = 0.sp, lineHeight = 24.sp)
        val resolvedZero = resolveLibraryLineHeight(zeroFontSize)
        assertEquals(24.sp, resolvedZero)
        assertFalse(resolvedZero.value.isNaN())
    }
}
