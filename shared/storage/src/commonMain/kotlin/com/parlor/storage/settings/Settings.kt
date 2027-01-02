package com.parlor.storage.settings

import com.parlor.core.ids.GameId
import kotlinx.coroutines.flow.StateFlow

/** A platform preference store rejected or could not apply a requested value. */
class SettingsPersistenceException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * User preferences. Read as [StateFlow]s so the UI reacts to changes without
 * a custom subscription protocol or dummy initial values.
 *
 * Defaults are accessibility safe: reduced motion off and system
 * language/theme. Controls are exposed only for behavior implemented by the
 * shipping application.
 */
interface SettingsStore {
    val reducedMotion: StateFlow<Boolean>
    val languageOverride: StateFlow<String?>
    val preferredDisplayName: StateFlow<String?>

    /**
     * Theme appearance tag — `"system"`, `"light"`, or `"dark"`. Stored as a
     * string so the storage layer does not depend on the design system.
     * Defaults to `"system"`.
     */
    val themeMode: StateFlow<String>
    val partyPlaylistPresets: StateFlow<List<PartyPlaylistPreset>>
    val savedGameRules: StateFlow<Map<GameId, SavedGameRules>>

    suspend fun setReducedMotion(enabled: Boolean)
    suspend fun setLanguageOverride(language: String?)
    suspend fun setThemeMode(tag: String)
    suspend fun setPreferredDisplayName(name: String?)
    suspend fun savePartyPlaylistPreset(preset: PartyPlaylistPreset)
    suspend fun removePartyPlaylistPreset(preset: PartyPlaylistPreset)
    suspend fun setSavedGameRules(gameId: GameId, rules: SavedGameRules?)
}
