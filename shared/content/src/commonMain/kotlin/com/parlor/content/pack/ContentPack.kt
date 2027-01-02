package com.parlor.content.pack

import com.parlor.core.ids.GameId
import com.parlor.core.random.RandomSource

/** Versions are positive integers, independent of the game and wire protocol versions. */
data class ContentPackMetadata(
    val id: String,
    val version: Int,
    val gameId: GameId,
    val gameVersions: IntRange,
    val locales: Set<String>,
    val itemCount: Int,
) {
    init {
        require(isCanonicalId(id) && isCanonicalId(gameId.raw) && version > 0)
        require(!gameVersions.isEmpty() && gameVersions.first > 0)
        require(locales.isNotEmpty() && locales.all(LOCALE::matches))
        require(itemCount in 1..MAX_ITEMS)
    }

    fun supports(game: GameId, gameVersion: Int, locale: String? = null): Boolean =
        gameId == game && gameVersion in gameVersions && (locale == null || locale in locales)

    companion object {
        const val MAX_ITEMS = 64
        private const val MAX_ID_LENGTH = 40
        private val ID = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
        private val LOCALE = Regex("[a-z]{2,3}")

        internal fun isCanonicalId(value: String): Boolean = value.length <= MAX_ID_LENGTH && ID.matches(value)
    }
}

/** Pack order defines stable, version-scoped ordinals. Keep item identities off public surfaces. */
class ContentPack(
    val metadata: ContentPackMetadata,
    itemIds: List<String>,
) {
    private val items = itemIds.toList()
    private val ordinalById: Map<String, Int> = buildMap(items.size) {
        items.forEachIndexed { index, id -> put(id, index) }
    }

    init {
        require(items.size == metadata.itemCount && ordinalById.size == items.size)
        require(items.all(ContentPackMetadata::isCanonicalId))
    }

    fun ordinal(itemId: String): Int? = ordinalById[itemId]

    fun available(used: Set<Int>, eligible: Set<String>? = null): List<String> {
        val candidates = candidates(eligible)
        return candidates.filter { ordinalById[it] !in used }.ifEmpty { candidates }
    }

    fun draw(used: Set<Int>, random: RandomSource, eligible: Set<String>? = null): String? =
        available(used, eligible).takeIf { it.isNotEmpty() }?.let(random::pick)

    /** Records only new items. At exhaustion the next item starts a fresh cycle. */
    fun record(used: Set<Int>, itemId: String, eligible: Set<String>? = null): Set<Int> {
        val item = requireNotNull(ordinalById[itemId])
        require(eligible == null || itemId in eligible)
        val candidates = candidates(eligible)
        val valid = used.filterTo(mutableSetOf()) { it in items.indices }
        val candidateOrdinals = candidates.mapNotNullTo(mutableSetOf(), ordinalById::get)
        if (valid.containsAll(candidateOrdinals)) valid.removeAll(candidateOrdinals)
        valid += item
        return valid
    }

    fun progress(used: Set<Int>): Int = used.count { it in items.indices }

    private fun candidates(eligible: Set<String>?): List<String> =
        if (eligible == null) items else items.filter { it in eligible }
}

class OfflineContentCatalog(packs: List<ContentPack>) {
    private val installed = packs.associateBy { it.metadata.gameId to it.metadata.id }

    init {
        require(installed.size == packs.size)
    }

    fun compatible(game: GameId, version: Int, locale: String? = null): List<ContentPack> =
        installed.values.filter { it.metadata.supports(game, version, locale) }

    fun resolve(game: GameId, version: Int, packId: String, locale: String? = null): ContentPack? =
        installed[game to packId]?.takeIf { it.metadata.supports(game, version, locale) }
}

/** Local storage boundary. Histories contain only ordinal positions and never authored content. */
interface RepeatHistory {
    fun used(pack: ContentPack): Set<Int>
    /** Returns false when the selected item is no longer available. */
    suspend fun record(pack: ContentPack, itemId: String, eligible: Set<String>? = null): Boolean
    suspend fun reset(pack: ContentPack)
}
