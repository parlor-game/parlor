package com.parlor.games.whodunit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.parlor.content.repository.CaseRepository
import com.parlor.content.repository.CaseUpdate
import com.parlor.content.schema.CaseSummary
import com.parlor.content.schema.IntRangePair
import com.parlor.content.validation.PayloadValidator
import com.parlor.content.validation.ValidatedCase
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.result.DataError
import com.parlor.core.result.Result
import com.parlor.core.versioning.SemVer
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.ui.screens.setup.WhodunitCasePickerScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class WhodunitCasePickerScreenTest {
    @Test
    fun language_filter_without_matching_cases_explains_the_empty_result() =
        runComposeUiTest {
            setContent {
                ProvideAppLanguage(AppLanguage.English) {
                    ParlorTheme(reducedMotion = true) {
                        WhodunitCasePickerScreen(
                            repository = EnglishOnlyCaseRepository,
                            onCasePicked = {},
                            onBack = {},
                        )
                    }
                }
            }

            onNodeWithText(ENGLISH_CASE_TITLE).assertExists()
            onNodeWithContentDescription("Bundled · Offline", substring = true).assertExists()
            onNodeWithText(ARABIC_FILTER_LABEL).performClick()

            onNodeWithText(FILTER_EMPTY_MESSAGE).assertExists()
            onNodeWithText(ARABIC_FILTER_LABEL).assertExists()
            onNodeWithText(ENGLISH_CASE_TITLE).assertDoesNotExist()
            onNodeWithText(CONTINUE_LABEL).assertDoesNotExist()
        }

    @Test
    fun enlarged_rtl_language_filter_labels_fit_without_breaking_words() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                ProvideAppLanguage(AppLanguage.Arabic) {
                    ParlorTheme(reducedMotion = true) {
                        Box(Modifier.size(320.dp, 570.dp)) {
                            WhodunitCasePickerScreen(
                                repository = EnglishOnlyCaseRepository,
                                onCasePicked = {},
                                onBack = {},
                            )
                        }
                    }
                }
            }
        }

        for (label in listOf("English", ARABIC_FILTER_LABEL, "الكل")) {
            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText(label, useUnmergedTree = true)
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(1, layout.lineCount, label)
            assertEquals(label.length, layout.getLineEnd(0, visibleEnd = true), label)
            val lineWidth = layout.getLineRight(0) - layout.getLineLeft(0)
            assertTrue(lineWidth <= layout.size.width + 1f, "$label: $lineWidth exceeds ${layout.size.width}")
        }
        onNodeWithText("English").performClick()
        onNodeWithText(ENGLISH_CASE_TITLE).assertExists()
    }

    @Test
    fun compact_viewport_empty_filter_stays_scrollable_below_pack_controls() = runComposeUiTest {
        setContent {
            ProvideAppLanguage(AppLanguage.English) {
                ParlorTheme(reducedMotion = true) {
                    Box(Modifier.size(320.dp, 568.dp)) {
                        WhodunitCasePickerScreen(
                            repository = EnglishOnlyCaseRepository,
                            onCasePicked = {},
                            onBack = {},
                            packControls = { Box(Modifier.fillMaxWidth().height(260.dp)) },
                        )
                    }
                }
            }
        }

        onNodeWithText(ARABIC_FILTER_LABEL).performClick()
        onNodeWithText(FILTER_EMPTY_MESSAGE).performScrollTo().assertIsDisplayed()
    }

    private object EnglishOnlyCaseRepository : CaseRepository {
        override suspend fun listCases(gameId: GameId): Result<List<CaseSummary>, DataError> =
            Result.Success(
                listOf(
                    CaseSummary(
                        caseId = "english-only",
                        title = ENGLISH_CASE_TITLE,
                        version = SemVer(1, 0, 0),
                        gameId = WhodunitIds.GameId.raw,
                        supportedPlayerCounts = IntRangePair(4, 8),
                        supportedModes = listOf(WhodunitIds.ClassicVoteModeId.raw),
                        language = "en",
                        theme = "test",
                        estimatedDuration = IntRangePair(20, 30),
                        minimumAppVersion = SemVer(1, 0, 0),
                    ),
                ),
            )

        override suspend fun <TPayload> loadCase(
            id: CaseId,
            payloadValidator: PayloadValidator<TPayload>,
        ): Result<ValidatedCase<TPayload>, DataError> = Result.Failure(DataError.NotFound)

        override fun observeCacheUpdates(): Flow<CaseUpdate> = emptyFlow()

        override suspend fun <TPayload> refresh(
            gameId: GameId,
            payloadValidator: PayloadValidator<TPayload>,
        ): Result<Unit, DataError> = Result.Success(Unit)
    }

    private companion object {
        const val ENGLISH_CASE_TITLE = "English-only story"
        const val ARABIC_FILTER_LABEL = "العربية"
        const val FILTER_EMPTY_MESSAGE =
            "No stories are available in this language. Choose another filter."
        const val CONTINUE_LABEL = "Continue with this story"
    }
}
