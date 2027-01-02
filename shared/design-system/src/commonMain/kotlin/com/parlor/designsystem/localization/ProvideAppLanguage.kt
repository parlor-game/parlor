package com.parlor.designsystem.localization

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import com.parlor.designsystem.tokens.CozyNoirPalette
import com.parlor.designsystem.tokens.LightCozyNoirPalette

/**
 * Drives runtime language switching. Wraps content with:
 *  - the platform-owned locale boundary (so `stringResource(Res.string.X)`
 *    resolves against the right `values-XX/strings.xml`)
 *  - `LocalLayoutDirection` set from [AppLanguage.layoutDirection] (so the
 *    whole UI mirrors when Arabic is selected; per the official RTL docs)
 *  - a stable composition boundary so runtime changes do not recreate
 *    navigation, sessions, or screen-local state
 *
 * Pass the persisted override, or `null` to follow the platform language.
 * Pass [loadingCanvas] when the persisted theme canvas is known before first
 * frame to avoid a dark/light startup flash while the locale effect commits.
 *
 * **Sources used:**
 *  - *Localizing strings | Kotlin Multiplatform Documentation*
 *  - *Manage local resource environment | Kotlin Multiplatform Documentation*
 *  - *Handling Right-to-left languages | Kotlin Multiplatform Documentation*
 */
@Composable
fun ProvideAppLanguage(
    language: AppLanguage?,
    loadingCanvas: Color? = null,
    content: @Composable () -> Unit,
) {
    ProvideAppLanguage(
        language = language,
        loading = {
            // Before the first platform locale effect commits, do not render
            // resource-bearing content against the process default.
            val canvas = loadingCanvas
                ?: if (isSystemInDarkTheme()) CozyNoirPalette.surfaceCanvas else LightCozyNoirPalette.surfaceCanvas
            Surface(modifier = Modifier.fillMaxSize(), color = canvas) {}
        },
        content = content,
    )
}

/** Internal loading seam used by platform-composition tests. */
@Composable
internal fun ProvideAppLanguage(
    language: AppLanguage?,
    loading: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    PlatformAppLocale(
        languageTag = language?.tag,
        loading = loading,
    ) { activeLanguageTag ->
        val resolved = resolveAppLanguage(
            languageOverride = null,
            systemLanguageTag = activeLanguageTag,
        )

        CompositionLocalProvider(LocalLayoutDirection provides resolved.layoutDirection) {
            content()
        }
    }
}
