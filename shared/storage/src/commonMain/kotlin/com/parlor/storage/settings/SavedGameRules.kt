package com.parlor.storage.settings

import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.serialization.requireBoundedJsonNesting
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val ruleId = Regex("[a-z0-9][a-z0-9-]{0,127}")

/** Public rule choices only. The owning game validates them again before use. */
@Serializable
data class SavedGameRules(val gameVersion: Int, val caseId: CaseId) {
    init {
        require(gameVersion > 0 && ruleId.matches(caseId.raw)) { "Invalid saved game rules" }
    }
}

internal object SavedGameRulesPolicy {
    private const val MAX_GAMES = 32
    private const val MAX_STORED_CHARS = 8_000

    fun update(
        saved: Map<GameId, SavedGameRules>,
        gameId: GameId,
        rules: SavedGameRules?,
    ): Map<GameId, SavedGameRules> {
        gameId.requireCanonical()
        if (rules == null) return saved - gameId
        if (gameId !in saved && saved.size >= MAX_GAMES) throw SettingsPersistenceException("Saved game rules are full")
        return saved + (gameId to rules)
    }

    fun decode(raw: String?): Map<GameId, SavedGameRules> {
        if (raw == null || raw.length > MAX_STORED_CHARS) return emptyMap()
        return try {
            requireBoundedJsonNesting(raw.encodeToByteArray())
            val saved = Json.decodeFromString<Map<GameId, SavedGameRules>>(raw)
            if (saved.size <= MAX_GAMES && saved.keys.all { GameId.isCanonical(it.raw) }) saved else emptyMap()
        } catch (_: IllegalArgumentException) {
            emptyMap()
        }
    }
}
