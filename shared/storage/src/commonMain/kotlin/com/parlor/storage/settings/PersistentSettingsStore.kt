package com.parlor.storage.settings

import com.parlor.core.ids.GameId
import com.parlor.core.text.DisplayNamePolicy
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Minimal typed persistence boundary implemented by each platform.
 *
 * Reads occur once while the store is constructed; platform implementations
 * should use their small, cached preferences API. Writes are suspending so a
 * backing that must flush a file can move that work off the main thread.
 */
interface SettingsKeyValueBacking {
    fun readBoolean(key: String): Boolean?
    fun readString(key: String): String?
    suspend fun writeBoolean(key: String, value: Boolean)
    suspend fun writeString(key: String, value: String?)
}

/**
 * Validating, serialized production [SettingsStore].
 *
 * A backing mutation returns before its flow changes, so a failure reported by
 * a backing is not published to the running UI. Some native preference APIs
 * persist accepted mutations asynchronously and expose no durability
 * acknowledgement. One mutex serializes all keys, giving concurrent toggles a
 * deterministic order. Cancellation is deliberately not caught or translated.
 */
class PersistentSettingsStore(
    private val backing: SettingsKeyValueBacking,
) : SettingsStore {

    private val writes = Mutex()
    private val _reducedMotion =
        MutableStateFlow(backing.readBoolean(KEY_REDUCED_MOTION) ?: DEFAULT_REDUCED_MOTION)
    private val _language = MutableStateFlow(
        SettingsPolicy.canonicalStoredLanguage(backing.readString(KEY_LANGUAGE)),
    )
    private val _themeMode = MutableStateFlow(
        SettingsPolicy.canonicalStoredTheme(backing.readString(KEY_THEME)),
    )
    private val _partyPlaylistPresets = MutableStateFlow(
        PartyPlaylistPresetPolicy.decode(backing.readString(KEY_PARTY_PLAYLIST_PRESETS)),
    )
    private val _savedGameRules = MutableStateFlow(SavedGameRulesPolicy.decode(backing.readString(KEY_SAVED_GAME_RULES)))

    private val _preferredDisplayName = MutableStateFlow(
        SettingsPolicy.canonicalStoredDisplayName(backing.readString(KEY_DISPLAY_NAME)),
    )

    override val reducedMotion = _reducedMotion.asStateFlow()
    override val languageOverride = _language.asStateFlow()
    override val themeMode = _themeMode.asStateFlow()
    override val preferredDisplayName = _preferredDisplayName.asStateFlow()
    override val partyPlaylistPresets = _partyPlaylistPresets.asStateFlow()
    override val savedGameRules = _savedGameRules.asStateFlow()

    override suspend fun setReducedMotion(enabled: Boolean) {
        writes.withLock {
            if (enabled == _reducedMotion.value) return
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                backing.writeBoolean(KEY_REDUCED_MOTION, enabled)
                _reducedMotion.value = enabled
            }
        }
    }

    override suspend fun setLanguageOverride(language: String?) {
        val canonical = SettingsPolicy.requireCanonicalLanguage(language)
        writes.withLock {
            if (canonical == _language.value) return
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                backing.writeString(KEY_LANGUAGE, canonical)
                _language.value = canonical
            }
        }
    }

    override suspend fun setThemeMode(tag: String) {
        val canonical = SettingsPolicy.requireCanonicalTheme(tag)
        writes.withLock {
            if (canonical == _themeMode.value) return
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                backing.writeString(KEY_THEME, canonical)
                _themeMode.value = canonical
            }
        }
    }

    override suspend fun setPreferredDisplayName(name: String?) {
        val canonical = SettingsPolicy.requireCanonicalDisplayName(name)
        writes.withLock {
            if (canonical == _preferredDisplayName.value) return
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                backing.writeString(KEY_DISPLAY_NAME, canonical)
                _preferredDisplayName.value = canonical
            }
        }
    }

    override suspend fun savePartyPlaylistPreset(preset: PartyPlaylistPreset) = updatePresets { saved ->
        PartyPlaylistPresetPolicy.add(saved, preset)
    }

    override suspend fun removePartyPlaylistPreset(preset: PartyPlaylistPreset) = updatePresets { saved -> saved - preset }

    private suspend fun updatePresets(change: (List<PartyPlaylistPreset>) -> List<PartyPlaylistPreset>) {
        writes.withLock {
            val current = _partyPlaylistPresets.value
            val updated = change(current)
            if (updated != current) {
                currentCoroutineContext().ensureActive()
                val encoded = updated.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) }
                withContext(NonCancellable) {
                    backing.writeString(KEY_PARTY_PLAYLIST_PRESETS, encoded)
                    _partyPlaylistPresets.value = updated
                }
            }
        }
    }

    override suspend fun setSavedGameRules(gameId: GameId, rules: SavedGameRules?) {
        writes.withLock {
            val current = _savedGameRules.value
            val updated = SavedGameRulesPolicy.update(current, gameId, rules)
            if (updated != current) {
                currentCoroutineContext().ensureActive()
                val encoded = updated.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) }
                withContext(NonCancellable) {
                    backing.writeString(KEY_SAVED_GAME_RULES, encoded)
                    _savedGameRules.value = updated
                }
            }
        }
    }

    private companion object {
        const val KEY_REDUCED_MOTION = "reduced_motion"
        const val KEY_LANGUAGE = "language_override"
        const val KEY_THEME = "theme_mode"
        const val KEY_DISPLAY_NAME = "preferred_display_name"
        const val KEY_PARTY_PLAYLIST_PRESETS = "party_playlist_presets_v1"
        const val KEY_SAVED_GAME_RULES = "saved_game_rules_v1"

        const val DEFAULT_REDUCED_MOTION = false
    }
}

internal object SettingsPolicy {
    private val supportedLanguages = setOf("en", "ar")
    private val supportedThemes = setOf("system", "light", "dark")

    fun canonicalStoredDisplayName(name: String?): String? = name
        ?.let(DisplayNamePolicy::normalizeDisplayName)
        ?.takeIf(DisplayNamePolicy::isValidDisplayName)

    fun requireCanonicalDisplayName(name: String?): String? {
        if (name == null) return null
        return canonicalStoredDisplayName(name) ?: throw IllegalArgumentException("Invalid display name preference")
    }

    fun canonicalStoredLanguage(language: String?): String? =
        language
            ?.trim()
            ?.lowercase()
            ?.takeIf(supportedLanguages::contains)

    fun canonicalStoredTheme(theme: String?): String =
        theme
            ?.trim()
            ?.lowercase()
            ?.takeIf(supportedThemes::contains)
            ?: "system"

    fun requireCanonicalLanguage(language: String?): String? {
        if (language == null) return null
        return canonicalStoredLanguage(language)
            ?: throw IllegalArgumentException("Unsupported language preference")
    }

    fun requireCanonicalTheme(theme: String): String =
        theme
            .trim()
            .lowercase()
            .takeIf(supportedThemes::contains)
            ?: throw IllegalArgumentException("Unsupported theme preference")
}
