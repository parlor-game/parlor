package com.parlor.designsystem.localization

import kotlin.test.Test
import kotlin.test.assertEquals

class AppLanguageSelectionTest {
    @Test
    fun null_override_follows_a_supported_system_language() {
        assertEquals(
            AppLanguage.Arabic,
            resolveAppLanguage(languageOverride = null, systemLanguageTag = "ar-EG"),
        )
    }

    @Test
    fun explicit_override_wins_over_the_system_language() {
        assertEquals(
            AppLanguage.English,
            resolveAppLanguage(languageOverride = "en", systemLanguageTag = "ar-EG"),
        )
    }

    @Test
    fun unsupported_system_language_falls_back_to_english() {
        assertEquals(
            AppLanguage.English,
            resolveAppLanguage(languageOverride = null, systemLanguageTag = "fr-FR"),
        )
    }

    @Test
    fun three_letter_iso639_codes_starting_with_ar_or_en_are_not_misclassified() {
        listOf("arc", "arg", "arn", "arz-EG", "enm", "enm-GB").forEach { tag ->
            assertEquals(
                AppLanguage.Default,
                AppLanguage.fromTag(tag),
                "Expected $tag to fall back to default language",
            )
        }
    }

    @Test
    fun bcp47_subtag_separators_and_case_resolve_correctly() {
        listOf("ar", "AR", "ar-EG", "ar_SA", " ar-LB ").forEach { tag ->
            assertEquals(AppLanguage.Arabic, AppLanguage.fromTag(tag), "Expected Arabic for $tag")
        }
        listOf("en", "EN", "en-US", "en_GB", " en ").forEach { tag ->
            assertEquals(AppLanguage.English, AppLanguage.fromTag(tag), "Expected English for $tag")
        }
        assertEquals(AppLanguage.Default, AppLanguage.fromTag(""))
        assertEquals(AppLanguage.Default, AppLanguage.fromTag(null))
    }
}
