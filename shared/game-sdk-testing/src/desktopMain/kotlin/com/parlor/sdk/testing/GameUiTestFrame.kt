package com.parlor.sdk.testing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.components.InPlaceBackOwner
import com.parlor.designsystem.components.ProvideInPlaceBackOwner
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.engine.state.Player
import java.io.File
import org.jetbrains.skia.Image
import kotlin.math.ceil
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

const val GAME_VIEWPORT_TEST_TAG: String = "game-viewport"

private const val DEFAULT_VIEWPORT_WIDTH_DP: Int = 360
private const val DEFAULT_VIEWPORT_HEIGHT_DP: Int = 740
private const val DEFAULT_DENSITY: Float = 1f
private const val DEFAULT_FONT_SCALE: Float = 1f
private const val MIN_TOUCH_TARGET_DP: Int = 48

fun uiPlayers(count: Int): List<Player> =
    List(count) { seat -> Player(PlayerId("seat-$seat"), "Player $seat", seat) }

@Composable
fun GameUiFrame(
    language: AppLanguage = AppLanguage.English,
    width: Int = DEFAULT_VIEWPORT_WIDTH_DP,
    height: Int = DEFAULT_VIEWPORT_HEIGHT_DP,
    fontScale: Float = DEFAULT_FONT_SCALE,
    reducedMotion: Boolean = true,
    themeMode: ThemeMode = ThemeMode.Default,
    backOwner: InPlaceBackOwner? = null,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalDensity provides Density(DEFAULT_DENSITY, fontScale)) {
        ProvideAppLanguage(language) {
            ParlorTheme(themeMode = themeMode, reducedMotion = reducedMotion) {
                Box(Modifier.size(width.dp, height.dp).testTag(GAME_VIEWPORT_TEST_TAG)) {
                    if (backOwner == null) {
                        content()
                    } else {
                        ProvideInPlaceBackOwner(backOwner, content)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTestApi::class)
fun SemanticsNodeInteraction.reachable(): SemanticsNodeInteraction = apply {
    performScrollTo()
    val bounds = getUnclippedBoundsInRoot()
    assertTrue(
        bounds.bottom - bounds.top >= MIN_TOUCH_TARGET_DP.dp,
        "Primary controls need a real touch target: $bounds",
    )
}

@OptIn(ExperimentalTestApi::class)
fun SemanticsNodeInteraction.assertFullText() {
    val layouts = mutableListOf<TextLayoutResult>()
    performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    val bounds = fetchSemanticsNode().size
    val widest = (0 until layout.lineCount).maxOf { layout.getLineRight(it) - layout.getLineLeft(it) }
    assertTrue(bounds.width >= ceil(widest), "Text crosses its layout width")
    assertTrue(bounds.height >= ceil(layout.multiParagraph.height), "Text crosses its layout height")
    assertFalse((0 until layout.lineCount).any(layout::isLineEllipsized))
    assertEquals(layout.layoutInput.text.length, layout.getLineEnd(layout.lineCount - 1))
}

@OptIn(ExperimentalTestApi::class)
fun SemanticsNodeInteraction.assertWordOnSingleLine(word: String) {
    val layouts = mutableListOf<TextLayoutResult>()
    performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    val start = layout.layoutInput.text.text.indexOf(word)
    assertTrue(start >= 0, "Expected a complete visible word")
    assertEquals(
        layout.getLineForOffset(start),
        layout.getLineForOffset(start + word.length - 1),
        "Compact heading must not break a common word across lines",
    )
}

/** Rendered evidence: call only for covered/public screens with synthetic players. */
@OptIn(ExperimentalTestApi::class)
fun ComposeUiTest.capturePublicGameFrame(gamePrefix: String, name: String) {
    require(gamePrefix.isNotBlank() && name.isNotBlank()) { "Screenshot prefix and name must not be blank" }
    val directory = System.getenv("PARLOR_UI_SCREENSHOT_DIR")?.takeIf { it.isNotBlank() }
        ?: "build/reports/tests/public-ux"
    val output = File(directory, "$gamePrefix-$name.png")
    check(output.parentFile.mkdirs() || output.parentFile.isDirectory)
    Image.makeFromBitmap(onNodeWithTag(GAME_VIEWPORT_TEST_TAG).captureToImage().asSkiaBitmap()).use { image ->
        checkNotNull(image.encodeToData()).use { data -> output.writeBytes(data.bytes) }
    }
}
