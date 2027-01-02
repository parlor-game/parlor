package com.parlor.content.datasource

import com.parlor.content.schema.CaseEnvelope
import com.parlor.content.schema.CaseSummary
import com.parlor.content.schema.toSummary
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Bounded LRU in-memory case cache, intentionally lost on process restart.
 * Shipping content is bundled, so a restart safely repopulates this cache
 * through the validated bundled source rather than relying on it for
 * persistence.
 */
class InMemoryCachedCaseDataSource(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) : CachedCaseDataSource {
    private data class CachedEntry(
        val envelope: CaseEnvelope,
        val coverArtUrl: String?,
    )

    private val mutex = Mutex()
    private val byId: LinkedHashMap<CaseId, CachedEntry> = LinkedHashMap()

    init {
        require(maxEntries > 0) { "Cache capacity must be positive" }
    }

    override suspend fun get(id: CaseId): CaseEnvelope? = mutex.withLock {
        val entry = byId.remove(id) ?: return@withLock null
        byId[id] = entry
        entry.envelope
    }

    override suspend fun put(envelope: CaseEnvelope) = put(envelope, coverArtUrl = null)

    override suspend fun put(envelope: CaseEnvelope, coverArtUrl: String?) = mutex.withLock {
        val id = CaseId(envelope.caseId)
        byId.remove(id)
        byId[id] = CachedEntry(envelope = envelope, coverArtUrl = coverArtUrl)
        while (byId.size > maxEntries) {
            val eldest = byId.keys.first()
            byId.remove(eldest)
        }
    }

    override suspend fun invalidate(id: CaseId) = mutex.withLock {
        byId.remove(id)
        Unit
    }

    override suspend fun listSummaries(gameId: GameId): List<CaseSummary> = mutex.withLock {
        byId.values
            .filter { it.envelope.gameId == gameId.raw }
            .map { entry ->
                val summary = entry.envelope.toSummary()
                if (entry.coverArtUrl != null) summary.copy(coverArtUrl = entry.coverArtUrl) else summary
            }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES: Int = 64
    }
}
