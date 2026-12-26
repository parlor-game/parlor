package com.parlor.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DialogReflowLayoutTest {
    @Test
    fun continue_without_dialog_stacks_buttons_without_clipping_at_320dp_and_200_percent_in_en_and_ar() {
        verifyContinueWithoutDialogStacked(
            language = AppLanguage.English,
            title = "Continue without Alex?",
            body = "Ending the room removes Alex from this game.",
            cancelLabel = "Cancel",
            confirmLabel = "Continue without Alex",
        )
        verifyContinueWithoutDialogStacked(
            language = AppLanguage.Arabic,
            title = "المتابعة بدون أليكس؟",
            body = "سيؤدي هذا الإجراء إلى إزالة أليكس من هذه الجلسة.",
            cancelLabel = "إلغاء",
            confirmLabel = "المتابعة بدون أليكس",
        )
    }

    @Test
    fun invite_dialog_stacks_buttons_without_clipping_at_320dp_and_200_percent_in_en_and_ar() {
        verifyInviteDialogStacked(
            language = AppLanguage.English,
            shareLabel = "Share invitation",
            closeLabel = "Close",
        )
        verifyInviteDialogStacked(
            language = AppLanguage.Arabic,
            shareLabel = "شارك الدعوة",
            closeLabel = "إغلاق",
        )
    }

    @Test
    fun wide_viewport_at_normal_scale_keeps_dialog_buttons_side_by_side() {
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 1f)) {
                    ProvideAppLanguage(AppLanguage.English) {
                        ParlorTheme(reducedMotion = true) {
                            Box(modifier = Modifier.size(width = WIDE_VIEWPORT_WIDTH, height = VIEWPORT_HEIGHT)) {
                                InviteDialogContent(
                                    invite = SAMPLE_INVITE,
                                    unavailable = "Unavailable",
                                    onClose = {},
                                    onShare = {},
                                )
                            }
                        }
                    }
                }
            }

            assertSideBySide(
                startBounds = onNodeWithContentDescription("Close").getUnclippedBoundsInRoot(),
                endBounds = onNodeWithContentDescription("Share invitation").getUnclippedBoundsInRoot(),
                context = "InviteDialog(wide)",
            )
        }

        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 1f)) {
                    ProvideAppLanguage(AppLanguage.English) {
                        ParlorTheme(reducedMotion = true) {
                            Box(modifier = Modifier.size(width = WIDE_VIEWPORT_WIDTH, height = VIEWPORT_HEIGHT)) {
                                ContinueWithoutDialog(
                                    title = "Continue without Alex?",
                                    body = "Ending the room removes Alex from this game.",
                                    cancelLabel = "Cancel",
                                    confirmLabel = "Continue",
                                    confirmContentDescription = "Continue",
                                    onCancel = {},
                                    onConfirm = {},
                                )
                            }
                        }
                    }
                }
            }

            assertSideBySide(
                startBounds = onNodeWithContentDescription("Cancel").getUnclippedBoundsInRoot(),
                endBounds = onNodeWithContentDescription("Continue").getUnclippedBoundsInRoot(),
                context = "ContinueWithoutDialog(wide)",
            )
        }
    }

    private fun verifyContinueWithoutDialogStacked(
        language: AppLanguage,
        title: String,
        body: String,
        cancelLabel: String,
        confirmLabel: String,
    ) = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = LARGE_FONT_SCALE)) {
                ProvideAppLanguage(language) {
                    ParlorTheme(reducedMotion = true) {
                        Box(modifier = Modifier.size(width = COMPACT_VIEWPORT_WIDTH, height = VIEWPORT_HEIGHT)) {
                            ContinueWithoutDialog(
                                title = title,
                                body = body,
                                cancelLabel = cancelLabel,
                                confirmLabel = confirmLabel,
                                confirmContentDescription = confirmLabel,
                                onCancel = {},
                                onConfirm = {},
                            )
                        }
                    }
                }
            }
        }

        val cancelBounds = onNodeWithContentDescription(cancelLabel).getUnclippedBoundsInRoot()
        val confirmBounds = onNodeWithContentDescription(confirmLabel).getUnclippedBoundsInRoot()

        assertStackedWithinViewport(
            firstBounds = cancelBounds,
            secondBounds = confirmBounds,
            viewportWidth = COMPACT_VIEWPORT_WIDTH,
            context = "ContinueWithoutDialog(${language.tag})",
        )
        assertButtonLabelHasNoOverflow(cancelLabel)
        assertButtonLabelHasNoOverflow(confirmLabel)
        onNodeWithContentDescription(cancelLabel).performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription(confirmLabel).performScrollTo().assertIsDisplayed()
    }

    private fun verifyInviteDialogStacked(
        language: AppLanguage,
        shareLabel: String,
        closeLabel: String,
    ) = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = LARGE_FONT_SCALE)) {
                ProvideAppLanguage(language) {
                    ParlorTheme(reducedMotion = true) {
                        Box(modifier = Modifier.size(width = COMPACT_VIEWPORT_WIDTH, height = VIEWPORT_HEIGHT)) {
                            InviteDialogContent(
                                invite = SAMPLE_INVITE,
                                unavailable = "Unavailable",
                                onClose = {},
                                onShare = {},
                            )
                        }
                    }
                }
            }
        }

        val shareBounds = onNodeWithContentDescription(shareLabel).getUnclippedBoundsInRoot()
        val closeBounds = onNodeWithContentDescription(closeLabel).getUnclippedBoundsInRoot()

        assertStackedWithinViewport(
            firstBounds = shareBounds,
            secondBounds = closeBounds,
            viewportWidth = COMPACT_VIEWPORT_WIDTH,
            context = "InviteDialog(${language.tag})",
        )
        assertButtonLabelHasNoOverflow(shareLabel)
        assertButtonLabelHasNoOverflow(closeLabel)
        onNodeWithContentDescription(shareLabel).performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription(closeLabel).performScrollTo().assertIsDisplayed()
    }

    private fun ComposeUiTest.assertButtonLabelHasNoOverflow(label: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(label, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.size, "Expected single text layout for '$label'")
        val layout = layouts.single()
        assertFalse(layout.didOverflowHeight, "Button label '$label' overflowed vertically")
        assertTrue(layout.size.width > 0, "Button label '$label' collapsed to zero width")
        assertTrue(layout.lineCount in 1..MAX_STACKED_BUTTON_LINES, "Button label '$label' wrapped into ${layout.lineCount} lines")
        for (line in 0 until layout.lineCount) {
            assertFalse(layout.isLineEllipsized(line), "Button label '$label' ellipsized on line $line")
            val renderedLineWidth = layout.getLineRight(line) - layout.getLineLeft(line)
            assertTrue(
                renderedLineWidth <= layout.size.width + 1f,
                "Button label '$label' line $line width $renderedLineWidth exceeded ${layout.size.width}",
            )
        }
    }

    private fun assertSideBySide(
        startBounds: DpRect,
        endBounds: DpRect,
        context: String,
    ) {
        assertTrue(
            startBounds.right <= endBounds.left,
            "$context expected buttons side by side: start=$startBounds, end=$endBounds",
        )
        assertTrue(
            startBounds.top < endBounds.bottom && endBounds.top < startBounds.bottom,
            "$context expected buttons in the same row: start=$startBounds, end=$endBounds",
        )
    }

    private fun assertStackedWithinViewport(
        firstBounds: DpRect,
        secondBounds: DpRect,
        viewportWidth: Dp,
        context: String,
    ) {
        assertTrue(
            firstBounds.bottom <= secondBounds.top,
            "$context expected stacked buttons without overlap: first=$firstBounds, second=$secondBounds",
        )
        listOf(firstBounds, secondBounds).forEach { bounds ->
            assertTrue(bounds.left >= 0.dp, "$context button clipped on left: $bounds")
            assertTrue(bounds.right <= viewportWidth, "$context button clipped on right: $bounds")
            assertTrue(
                bounds.right - bounds.left >= MIN_STACKED_BUTTON_WIDTH,
                "$context button squeezed horizontally: $bounds",
            )
            assertTrue(
                bounds.bottom - bounds.top >= ParlorButtonMinimumHeight,
                "$context button shorter than minimum touch target: $bounds",
            )
        }
    }

    private companion object {
        const val LARGE_FONT_SCALE: Float = 2.0f
        const val MAX_STACKED_BUTTON_LINES: Int = 3
        const val SAMPLE_INVITE: String = "parlor://join?code=ABCDEF"
        val COMPACT_VIEWPORT_WIDTH: Dp = 320.dp
        val WIDE_VIEWPORT_WIDTH: Dp = 480.dp
        val VIEWPORT_HEIGHT: Dp = 640.dp
        val MIN_STACKED_BUTTON_WIDTH: Dp = 200.dp
    }
}
