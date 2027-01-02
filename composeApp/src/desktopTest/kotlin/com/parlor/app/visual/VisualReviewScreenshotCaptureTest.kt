package com.parlor.app.visual

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import com.parlor.app.shell.profile.LocalPreferredDisplayName
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.ParlorToastState
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.theme.ThemeMode
import java.io.File
import javax.imageio.ImageIO
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Run with ./gradlew :composeApp:desktopTest --tests '*VisualReviewScreenshotCaptureTest'
 * -Dparlor.visualReviewOutDir=/absolute/path
 */
@OptIn(ExperimentalTestApi::class)
class VisualReviewScreenshotCaptureTest {
    private val manifestJson = Json { prettyPrint = true }

    @Test
    fun captureVisualReview() {
        val outputPath = System.getProperty("parlor.visualReviewOutDir")?.takeIf { it.isNotBlank() }
        val output = outputPath?.let { path ->
            File(path).also { directory ->
                require(directory.isAbsolute) { "parlor.visualReviewOutDir must be an absolute path" }
                check(directory.mkdirs() || directory.isDirectory) { "Cannot create $directory" }
            }
        }
        val manifest = output?.resolve("manifest.json")
        if (manifest != null) {
            check(!manifest.exists() || manifest.delete()) { "Cannot replace $manifest" }
        }

        val captures = buildList {
            for (batch in captureMatrix()) addAll(capture(output, batch))
        }
        manifest?.writeText(manifestJson.encodeToString(captures) + "\n")
    }

    private fun capture(output: File?, batch: CaptureBatch): List<CaptureEntry> {
        val captures = mutableListOf<CaptureEntry>()
        val viewport = batch.viewport
        val language = batch.language
        val theme = batch.theme
        val fontScale = batch.fontScale
        runDesktopComposeUiTest(width = viewport.width, height = viewport.height, testTimeout = 30.seconds) {
            val scope = CoroutineScope(EmptyCoroutineContext)
            try {
                val fixture = VisualReviewFixture(language, theme)
                fixture.prepare(scope, batch.screens)
                var screen by mutableStateOf(batch.screens.first())
                setContent {
                    CompositionLocalProvider(
                        LocalDensity provides Density(1f, fontScale),
                        LocalPreferredDisplayName provides fixture.displayName,
                        LocalParlorToastState provides remember { ParlorToastState() },
                    ) {
                        ProvideAppLanguage(language) {
                            check(LocalLayoutDirection.current == language.layoutDirection)
                            ParlorTheme(themeMode = theme, reducedMotion = true) {
                                key(screen) {
                                    Box(
                                        Modifier.fillMaxSize().background(ParlorTheme.colors.surfaceCanvas)
                                            .testTag(VIEWPORT_TAG),
                                    ) {
                                        fixture.Render(screen)
                                    }
                                }
                            }
                        }
                    }
                }
                for (shot in batch.screens) {
                    runOnIdle { screen = shot }
                    if (shot == ReviewScreen.LastLight) {
                        val claim = onNodeWithTag("game-latest-claim").assertIsDisplayed()
                        assertEquals(claim.getUnclippedBoundsInRoot(), claim.getBoundsInRoot(), "Opening claim must clear the hand")
                    }
                    val viewportNode = onNodeWithTag(VIEWPORT_TAG).assertIsDisplayed()
                    if (output != null) {
                        val image = viewportNode.captureToImage().toAwtImage()
                        assertEquals(viewport.width, image.width, shot.id)
                        assertEquals(viewport.height, image.height, shot.id)
                        val file = "${shot.id}-${viewport.name}-${language.tag}-${theme.tag}-${fontScale}.png"
                        check(ImageIO.write(image, "png", output.resolve(file))) { "PNG writer unavailable" }
                        captures += CaptureEntry(file, shot.id, viewport, language.tag, theme.tag, fontScale)
                    }
                }
            } finally {
                scope.cancel()
            }
        }
        return captures
    }
}

private const val VIEWPORT_TAG = "visual-review-viewport"

@Serializable
private data class Viewport(val name: String, val width: Int, val height: Int)

private data class CaptureBatch(
    val viewport: Viewport,
    val language: AppLanguage,
    val theme: ThemeMode,
    val fontScale: Float,
    val screens: List<ReviewScreen>,
)

@Serializable
private data class CaptureEntry(
    val file: String,
    val screen: String,
    val viewport: Viewport,
    val locale: String,
    val theme: String,
    val fontScale: Float,
)

private fun captureMatrix(): List<CaptureBatch> {
    val compact = Viewport("compact", 375, 667)
    val modern = Viewport("modern", 393, 852)
    val large = Viewport("large", 412, 915)
    val home = listOf(ReviewScreen.Home)
    val profile = listOf(ReviewScreen.Profile, ReviewScreen.Settings)
    val multiplayer = listOf(
        ReviewScreen.PlayMode, ReviewScreen.HostLobby, ReviewScreen.PartyLobby, ReviewScreen.Results, ReviewScreen.ShareCard,
    )
    val games = listOf(
        ReviewScreen.Whodunit, ReviewScreen.Mafia, ReviewScreen.LastLight,
        ReviewScreen.WordImpostor, ReviewScreen.Ghamza, ReviewScreen.Dominoes,
    )

    return listOf(
        CaptureBatch(compact, AppLanguage.English, ThemeMode.Light, 1f, home),
        CaptureBatch(modern, AppLanguage.English, ThemeMode.Dark, 1f, home + profile + multiplayer + games),
        CaptureBatch(modern, AppLanguage.Arabic, ThemeMode.Dark, 1f, home + multiplayer),
        CaptureBatch(large, AppLanguage.Arabic, ThemeMode.Light, 1f, profile + games),
        CaptureBatch(large, AppLanguage.English, ThemeMode.Light, 1.6f, home),
    )
}
