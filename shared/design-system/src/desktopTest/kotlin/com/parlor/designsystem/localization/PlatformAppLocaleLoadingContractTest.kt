package com.parlor.designsystem.localization

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class PlatformAppLocaleLoadingContractTest {
    @Test
    fun every_platform_loads_initially_without_keying_applied_state_to_language_changes() {
        platformActuals.forEach { relativePath ->
            val source = repositoryRoot().resolve(relativePath).readText().replace("\r\n", "\n")

            assertTrue("loading: @Composable () -> Unit" in source, relativePath)
            assertTrue("var appliedLanguageTag by remember {" in source, relativePath)
            assertTrue("val activeTag = appliedLanguageTag ?: run {" in source, relativePath)
            assertTrue("loading()\n        return" in source, relativePath)
        }
    }

    @Test
    fun production_provider_supplies_a_full_screen_loading_surface() {
        val source = repositoryRoot()
            .resolve("shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/localization/" +
                "ProvideAppLanguage.kt")
            .readText()

        assertTrue("Surface(modifier = Modifier.fillMaxSize(), color = canvas) {}" in source)
        assertTrue("isSystemInDarkTheme()" in source)
    }

    @Test
    fun ios_provider_keeps_uikit_start_edge_in_sync_with_runtime_language() {
        val source = repositoryRoot()
            .resolve(
                "shared/design-system/src/iosMain/kotlin/com/parlor/designsystem/localization/" +
                    "LocalAppLocale.ios.kt",
            )
            .readText()

        assertTrue("LocalUIViewController.current" in source)
        assertTrue("UISemanticContentAttributeForceRightToLeft" in source)
        assertTrue("UISemanticContentAttributeForceLeftToRight" in source)
        assertTrue("if (view.semanticContentAttribute == semanticAttribute) return" in source)
        assertTrue("if (view.window != null)" in source)
        assertTrue("view.didMoveToWindow()" in source)
    }

    private fun repositoryRoot(): File {
        var directory = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (!File(directory, "settings.gradle.kts").isFile) {
            directory = checkNotNull(directory.parentFile) {
                "Could not locate the repository root from ${File(".").absoluteFile}"
            }
        }
        return directory
    }

    private companion object {
        val platformActuals = listOf(
            "shared/design-system/src/androidMain/kotlin/com/parlor/designsystem/localization/" +
                "LocalAppLocale.android.kt",
            "shared/design-system/src/iosMain/kotlin/com/parlor/designsystem/localization/" +
                "LocalAppLocale.ios.kt",
            "shared/design-system/src/desktopMain/kotlin/com/parlor/designsystem/localization/" +
                "LocalAppLocale.desktop.kt",
        )
    }
}
