package com.parlor.designsystem.localization

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Desktop Compose resources read the JVM default locale. The effect scopes an
 * explicit development-target override via [ScopedLocaleOverrides] so
 * overlapping compositions cannot clobber each other on disposal.
 */
@Composable
internal actual fun PlatformAppLocale(
    languageTag: String?,
    loading: @Composable () -> Unit,
    content: @Composable (activeLanguageTag: String?) -> Unit,
) {
    var appliedLanguageTag by remember { mutableStateOf<String?>(null) }

    DisposableEffect(languageTag) {
        val requestedLocale = languageTag?.let(Locale::forLanguageTag) ?: Locale.getDefault()
        val releaseLocale = desktopLocaleOverrides.acquire(requestedLocale)
        appliedLanguageTag = requestedLocale.toLanguageTag()

        onDispose {
            releaseLocale()
        }
    }

    val activeTag = appliedLanguageTag ?: run {
        loading()
        return
    }
    content(activeTag)
}

private val desktopLocaleOverrides = ScopedLocaleOverrides(
    read = { Locale.getDefault() },
    write = { locale: Locale -> Locale.setDefault(locale) },
)
