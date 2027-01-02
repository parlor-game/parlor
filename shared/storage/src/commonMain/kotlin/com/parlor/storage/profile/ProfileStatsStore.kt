package com.parlor.storage.profile

import com.parlor.core.serialization.requireBoundedJsonNesting
import com.parlor.storage.snapshot.SnapshotFileSystem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

interface ProfileStatsStore {
    val ledger: StateFlow<PlayerProfileLedger>
    suspend fun load()
    suspend fun recordMatch(record: MatchHistoryRecord)
    suspend fun recordPartyNight(completionId: String, finalMatchId: String)
    suspend fun reset(): Boolean
}

/** Uses an independent protected file slot, outside the saved-game filename namespace. */
class PersistentProfileStatsStore(
    private val files: SnapshotFileSystem,
    private val serializationContext: CoroutineContext = Dispatchers.Default,
) : ProfileStatsStore {
    private val writes = Mutex()
    private val visible = MutableStateFlow(PlayerProfileLedger())
    private var saved: StoredProfile? = null
    override val ledger = visible.asStateFlow()

    override suspend fun load() = writes.withLock { loadLocked() }

    override suspend fun recordMatch(record: MatchHistoryRecord) = update { it.withMatch(record) }

    override suspend fun recordPartyNight(completionId: String, finalMatchId: String) {
        if (!completionId.isCompletionId(NIGHT_PREFIX) || !finalMatchId.isCompletionId(MATCH_PREFIX)) return
        update {
            if (finalMatchId !in it.receipts) it else it.withReceipt(completionId) { profile ->
                profile.copy(statistics = profile.statistics.copy(partyNights = profile.statistics.partyNights + 1))
            }
        }
    }

    override suspend fun reset(): Boolean = writes.withLock {
        loadLocked()
        // Keep anonymous receipts across normal resets so rejoin cannot restore erased history,
        // but clear a full receipt index so explicit reset recovers from ProfileHistoryStatus.Full.
        val preservedReceipts = saved?.receipts
            ?.takeIf { it.size < MAX_RECEIPTS }
            .orEmpty()
        persist(StoredProfile(receipts = preservedReceipts))
    }

    private suspend fun update(change: (StoredProfile) -> StoredProfile) = writes.withLock {
        loadLocked()
        saved?.let { current ->
            val next = change(current)
            if (next !== current || visible.value.status == ProfileHistoryStatus.Unavailable) persist(next)
        }
        Unit
    }

    private suspend fun loadLocked() {
        if (saved != null) return
        profileIo {
            val bytes = files.readAuthenticated(FILE_NAME)
            val profile = if (bytes == null) {
                StoredProfile()
            } else {
                withContext(serializationContext) { decodeProfile(bytes) }
            }
            if (profile.version != CURRENT_VERSION) {
                persist(profile.copy(version = CURRENT_VERSION))
            } else {
                publish(profile)
            }
        }
    }

    private suspend fun persist(profile: StoredProfile): Boolean = withContext(NonCancellable) {
        profileIo {
            val bytes = withContext(serializationContext) {
                Json.encodeToString(profile).encodeToByteArray().also { encoded ->
                    check(encoded.size <= MAX_PROFILE_BYTES)
                }
            }
            files.write(FILE_NAME, bytes)
            publish(profile)
        }
    }

    private fun publish(profile: StoredProfile) {
        saved = profile
        visible.value = PlayerProfileLedger(
            profile.statistics,
            profile.history.asReversed(),
            if (profile.receipts.size == MAX_RECEIPTS) ProfileHistoryStatus.Full else ProfileHistoryStatus.Ready,
        )
    }

    private suspend fun profileIo(operation: suspend () -> Unit): Boolean {
        return try {
            operation()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            visible.value = visible.value.copy(status = ProfileHistoryStatus.Unavailable)
            false
        }
    }

    internal companion object {
        const val FILE_NAME = "player-profile-ledger.json"
        const val MAX_PROFILE_BYTES = 2 * 1024 * 1024
    }
}

class InMemoryProfileStatsStore : ProfileStatsStore by PersistentProfileStatsStore(MemoryProfileFile(), EmptyCoroutineContext)

private class MemoryProfileFile : SnapshotFileSystem {
    private var bytes: ByteArray? = null
    override suspend fun read(name: String): ByteArray? = bytes
    override suspend fun readAuthenticated(name: String): ByteArray? = bytes
    override suspend fun write(name: String, bytes: ByteArray) { this.bytes = bytes }
    override suspend fun delete(name: String) { bytes = null }
    override suspend fun list(): List<String> = emptyList()
}

private const val LEGACY_VERSION = 1
private const val CURRENT_VERSION = 2

@Serializable
private data class LegacyProfile(val version: Int, val matches: List<MatchHistoryRecord>)

@Serializable
private data class StoredProfile(
    @kotlinx.serialization.EncodeDefault val version: Int = CURRENT_VERSION,
    val receipts: Set<String> = emptySet(),
    val statistics: PlayerStatistics = PlayerStatistics(),
    val history: List<MatchHistoryRecord> = emptyList(),
) {
    init {
        require(receipts.size <= MAX_RECEIPTS && receipts.all {
            it.isCompletionId(MATCH_PREFIX) || it.isCompletionId(NIGHT_PREFIX)
        })
        require(history.size <= MAX_HISTORY && history.map { it.completionId }.toSet().size == history.size)
        require(history.all { it.completionId in receipts } && history.size <= statistics.matchesPlayed)
        require(statistics.matchesPlayed + statistics.partyNights <= receipts.size)
    }

    fun withMatch(record: MatchHistoryRecord): StoredProfile {
        if (record.completionId in receipts) return enrichRecentStandings(record)
        return withReceipt(record.completionId) {
            it.copy(statistics = statistics.withMatch(record), history = (history + record).takeLast(MAX_HISTORY))
        }
    }

    private fun enrichRecentStandings(record: MatchHistoryRecord): StoredProfile {
        val previous = history.find { it.completionId == record.completionId } ?: return this
        if (previous.gameId != record.gameId || previous.localStanding != record.localStanding ||
            previous.localParticipant?.displayName != record.localParticipant?.displayName ||
            previous.participants.none { it.standing == MatchStanding.Unknown }
        ) return this
        val standings = record.participants.associateBy(MatchParticipant::displayName)
        val previousLabels = previous.participants.mapTo(mutableSetOf(), MatchParticipant::displayName)
        if (standings.size != record.participants.size || previousLabels.size != previous.participants.size ||
            standings.keys != previousLabels
        ) return this
        val updated = previous.copy(participants = previous.participants.map { seat ->
            if (seat.standing == MatchStanding.Unknown) standings.getValue(seat.displayName) else seat
        })
        return if (previous == updated) this else copy(history = history.map { if (it === previous) updated else it })
    }

    // Never evict an idempotency receipt. At capacity stop recording rather than count old results again.
    inline fun withReceipt(id: String, change: (StoredProfile) -> StoredProfile): StoredProfile =
        if (id in receipts || receipts.size == MAX_RECEIPTS) this else change(copy(receipts = receipts + id))
}

@Serializable
private data class StoredProfileWire(
    val version: Int,
    val receipts: Set<String> = emptySet(),
    val statistics: PlayerStatistics = PlayerStatistics(),
    val history: List<MatchHistoryRecord> = emptyList(),
)

private fun decodeProfile(bytes: ByteArray): StoredProfile {
    require(bytes.size <= PersistentProfileStatsStore.MAX_PROFILE_BYTES)
    requireBoundedJsonNesting(bytes)
    val raw = bytes.decodeToString(throwOnInvalidSequence = true)
    val current = try {
        Json.decodeFromString(StoredProfileWire.serializer(), raw)
    } catch (_: SerializationException) {
        null
    }
    if (current != null) {
        require(current.version == CURRENT_VERSION) { "Unsupported player profile schema" }
        return StoredProfile(
            version = current.version,
            receipts = current.receipts,
            statistics = current.statistics,
            history = current.history,
        )
    }
    val legacy = Json.decodeFromString(LegacyProfile.serializer(), raw)
    require(legacy.version == LEGACY_VERSION) { "Unsupported player profile schema" }
    require(legacy.matches.size <= MAX_RECEIPTS)
    val matches = legacy.matches.distinctBy(MatchHistoryRecord::completionId)
    return StoredProfile(
        version = LEGACY_VERSION,
        receipts = matches.mapTo(mutableSetOf(), MatchHistoryRecord::completionId),
        statistics = matches.fold(PlayerStatistics(), PlayerStatistics::withMatch),
        history = matches.takeLast(MAX_HISTORY),
    )
}
