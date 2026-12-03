package com.parlor.transport.p2p

import com.parlor.core.ids.GameId
import com.parlor.core.ids.PartyId
import com.parlor.core.ids.RoomId
import com.parlor.core.result.Result
import com.parlor.core.serialization.requireBoundedJsonNesting
import com.parlor.networking.room.RoomInputPolicy
import com.parlor.networking.transport.ResumableSessionSelection
import com.parlor.storage.secure.SecureStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Device-protected client capability for one logical room membership.
 *
 * The secret is never exposed through public room/UI state. Host code stores
 * only its SHA-256 digest. The record can hold two generations so a process
 * death between offer and commit never destroys the last committed winner.
 */
@Serializable
internal data class ResumableSessionCredential(
    val schemaVersion: Int = CREDENTIAL_SCHEMA_VERSION,
    val offerId: String,
    /** Starts at the first offer and stays stable across credential rotations. */
    val membershipId: String = offerId,
    val roomCode: String,
    val displayName: String,
    val playerId: String,
    val hostPeerId: String,
    val hostFingerprint: String,
    val secret: String,
    val generation: Long,
    val issuedAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
    val gameId: String? = null,
    val gameVersion: Int? = null,
    val roomId: RoomId? = null,
    val partyId: PartyId? = null,
) {
    override fun toString(): String = "ResumableSessionCredential(redacted)"

    fun requireValid(): ResumableSessionCredential = apply {
        require(schemaVersion == CREDENTIAL_SCHEMA_VERSION)
        require(offerId.isSafeIdentifier())
        require(membershipId.isSafeIdentifier())
        require(RoomInputPolicy.isValidRoomCode(roomCode))
        require(displayName == RoomInputPolicy.normalizeDisplayName(displayName))
        require(RoomInputPolicy.isValidDisplayName(displayName))
        require(playerId.isSafeIdentifier())
        require(hostPeerId.isSafeIdentifier())
        require(hostFingerprint.length == HOST_FINGERPRINT_LENGTH)
        require(hostFingerprint.startsWith(HOST_FINGERPRINT_PREFIX))
        require(secret.length == SECRET_HEX_LENGTH && secret.all(::isLowerHex))
        require(generation > 0L)
        require(issuedAtEpochMillis > 0L)
        require(expiresAtEpochMillis > issuedAtEpochMillis)
        require(gameId == null || GameId.isCanonical(gameId))
        require((gameId == null) == (gameVersion == null))
        require(gameVersion == null || gameVersion > 0)
        require(partyId == null || (roomId != null && gameId == null))
    }
}

@Serializable
private data class StoredCredentialRecord(
    val schemaVersion: Int = CREDENTIAL_SCHEMA_VERSION,
    val active: ResumableSessionCredential? = null,
    val pending: ResumableSessionCredential? = null,
) {
    fun requireValid(): StoredCredentialRecord = apply {
        require(schemaVersion == CREDENTIAL_SCHEMA_VERSION)
        require(active != null || pending != null)
        active?.requireValid()
        pending?.requireValid()
        if (
            active != null &&
            pending != null &&
            active.ownsSameMembershipAs(pending)
        ) {
            require(pending.generation > active.generation)
        }
    }
}

internal sealed interface CredentialStoreError {
    data object Unavailable : CredentialStoreError
    data object Corrupted : CredentialStoreError
    data object TransactionMismatch : CredentialStoreError
}

/** Result of an ownership-checked credential invalidation transaction. */
internal enum class CredentialInvalidationResult {
    Invalidated,
    NotOwned,
}

/**
 * Matches one issued capability generation without comparing its secret.
 *
 * Game metadata may be attached after admission, so it is deliberately not
 * part of the ownership key. The logical membership and issued generation are
 * all required: a delayed collector from generation N must never invalidate a
 * rotated generation N+1, even when both belong to the same logical room.
 */
internal fun ResumableSessionCredential.ownsSameGenerationAs(
    other: ResumableSessionCredential,
): Boolean =
    offerId == other.offerId &&
        membershipId == other.membershipId &&
        generation == other.generation &&
        roomCode == other.roomCode &&
        playerId == other.playerId &&
        hostPeerId == other.hostPeerId &&
        hostFingerprint == other.hostFingerprint

/**
 * Matches every rotated generation of one logical membership.
 *
 * This broader ownership key is reserved for an active room's authoritative
 * terminal/final-leave transaction. Routine retry, expiry, and stale-operation
 * cleanup must continue to use [ownsSameGenerationAs].
 */
internal fun ResumableSessionCredential.ownsSameMembershipAs(
    other: ResumableSessionCredential,
): Boolean =
    membershipId == other.membershipId &&
        roomCode == other.roomCode &&
        roomId == other.roomId &&
        partyId == other.partyId &&
        playerId == other.playerId &&
        hostPeerId == other.hostPeerId &&
        hostFingerprint == other.hostFingerprint

internal class ResumableCredentialStore(
    private val storage: SecureStorage,
    private val json: Json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
        isLenient = false
        explicitNulls = true
    },
) {
    /** Serializes read/modify/write transactions across lifecycle and game flows. */
    private val mutex = Mutex()

    suspend fun loadResumeCandidate(
        selection: CredentialDeletionSelection? = null,
    ): Result<ResumableSessionCredential?, CredentialStoreError> =
        mutex.withLock {
            when (val loaded = loadRecord()) {
                is Result.Failure -> loaded
                is Result.Success -> {
                    val candidate = loaded.data?.resumeCandidate()
                    if (selection != null && candidate != null && !selection.matchesMembership(candidate)) {
                        Result.Failure(CredentialStoreError.TransactionMismatch)
                    } else {
                        Result.Success(candidate)
                    }
                }
            }
        }

    /** Reads metadata and the complete non-secret deletion ownership shape under one lock. */
    suspend fun loadSelectedResumeCandidate(): Result<SelectedResumeCredential?, CredentialStoreError> =
        mutex.withLock {
            when (val loaded = loadRecord()) {
                is Result.Failure -> loaded
                is Result.Success -> {
                    val record = loaded.data ?: return Result.Success(null)
                    val candidate = record.resumeCandidate() ?: return Result.Success(null)
                    Result.Success(SelectedResumeCredential(
                        candidate,
                        CredentialDeletionSelection(candidate, record.active, record.pending),
                    ))
                }
            }
        }

    suspend fun stage(
        credential: ResumableSessionCredential,
    ): Result<Unit, CredentialStoreError> = mutex.withLock {
        val valid = credential.validOrNull()
            ?: return Result.Failure(CredentialStoreError.Corrupted)
        val current = when (val loaded = loadRecord()) {
            is Result.Failure -> return loaded
            is Result.Success -> loaded.data
        }
        return writeRecord(
            StoredCredentialRecord(
                active = current?.active,
                pending = valid,
            ),
        )
    }

    suspend fun commit(offerId: String, generation: Long): Result<Unit, CredentialStoreError> =
        mutex.withLock {
            val current = when (val loaded = loadRecord()) {
                is Result.Failure -> return loaded
                is Result.Success -> loaded.data
            }
            val pending = current?.pending
                ?.takeIf { it.offerId == offerId && it.generation == generation }
                ?: return Result.Failure(CredentialStoreError.TransactionMismatch)
            return writeRecord(StoredCredentialRecord(active = pending))
        }

    suspend fun discardPending(offerId: String): Result<Unit, CredentialStoreError> = mutex.withLock {
        val current = when (val loaded = loadRecord()) {
            is Result.Failure -> return loaded
            is Result.Success -> loaded.data
        } ?: return Result.Success(Unit)
        if (current.pending?.offerId != offerId) {
            return Result.Failure(CredentialStoreError.TransactionMismatch)
        }
        val active = current.active
        return if (active == null) {
            removeRecord()
        } else {
            writeRecord(StoredCredentialRecord(active = active))
        }
    }

    suspend fun updateGame(
        gameId: String,
        gameVersion: Int,
    ): Result<Unit, CredentialStoreError> = mutex.withLock {
        require(gameId.isSafeIdentifier() && gameVersion > 0)
        val current = when (val loaded = loadRecord()) {
            is Result.Failure -> return loaded
            is Result.Success -> loaded.data
        } ?: return Result.Success(Unit)
        return writeRecord(
            current.copy(
                active = current.active?.copy(gameId = gameId, gameVersion = gameVersion),
                pending = current.pending?.copy(gameId = gameId, gameVersion = gameVersion),
            ),
        )
    }

    /**
     * Removes only the capability generation owned by [credential].
     *
     * The load/compare/write operation is serialized with staging, rotation,
     * and game-metadata updates. A stale room therefore cannot erase a newer
     * generation or a credential belonging to another logical room. If the
     * record contains both an old active generation and a new pending one,
     * invalidating the old generation preserves the pending replacement.
     */
    suspend fun invalidateOwned(
        credential: ResumableSessionCredential,
    ): Result<CredentialInvalidationResult, CredentialStoreError> = mutex.withLock {
        val valid = credential.validOrNull()
            ?: return Result.Failure(CredentialStoreError.Corrupted)
        val current = when (val loaded = loadRecord()) {
            is Result.Failure -> return loaded
            is Result.Success -> loaded.data
        } ?: return Result.Success(CredentialInvalidationResult.NotOwned)

        val activeMatches = current.active?.ownsSameGenerationAs(valid) == true
        val pendingMatches = current.pending?.ownsSameGenerationAs(valid) == true
        if (!activeMatches && !pendingMatches) {
            return Result.Success(CredentialInvalidationResult.NotOwned)
        }

        val remainingActive = current.active?.takeUnless { activeMatches }
        val remainingPending = current.pending?.takeUnless { pendingMatches }
        val persisted = if (remainingActive == null && remainingPending == null) {
            removeRecord()
        } else {
            writeRecord(
                StoredCredentialRecord(
                    active = remainingActive,
                    pending = remainingPending,
                ),
            )
        }
        return when (persisted) {
            is Result.Success -> Result.Success(CredentialInvalidationResult.Invalidated)
            is Result.Failure -> persisted
        }
    }

    /**
     * Revokes every stored rotation owned by [credential]'s logical membership.
     *
     * A resume connector durably commits generation N+1 before the room adopts
     * its replacement physical session. If an authenticated terminal frame or
     * explicit final Leave wins in that gap, exact-generation invalidation of N
     * would leave N+1 resumable. This serialized transaction removes N and any
     * pending/active descendant with the same stable
     * [ResumableSessionCredential.membershipId], while a
     * credential for another room/membership is preserved even if its player,
     * host, and room-code fields happen to match.
     *
     * Callers must be the room that currently owns [credential]. Authenticated
     * terminal frames, explicit final Leave, and the winning lifecycle-expiry
     * transaction use this scope; delayed non-terminal cleanup continues to
     * use [invalidateOwned] so it cannot revoke a live rotation.
     */
    suspend fun invalidateMembershipOwned(
        credential: ResumableSessionCredential,
    ): Result<CredentialInvalidationResult, CredentialStoreError> = mutex.withLock {
        val valid = credential.validOrNull()
            ?: return Result.Failure(CredentialStoreError.Corrupted)
        val current = when (val loaded = loadRecord()) {
            is Result.Failure -> return loaded
            is Result.Success -> loaded.data
        }
        invalidateMembership(CredentialDeletionSelection(valid, current?.active, current?.pending), current)
    }

    /** Final Leave retains logical ownership across rotations, never across membership replacement. */
    suspend fun invalidateSelectedMembership(
        selection: CredentialDeletionSelection,
    ): Result<CredentialInvalidationResult, CredentialStoreError> = mutex.withLock {
        when (val loaded = loadRecord()) {
            is Result.Failure -> loaded
            is Result.Success -> invalidateMembership(selection, loaded.data)
        }
    }

    /** Home must still own the exact candidate it displayed, not a later replacement/rotation. */
    suspend fun invalidateSelection(
        selection: CredentialDeletionSelection,
    ): Result<CredentialInvalidationResult, CredentialStoreError> = mutex.withLock {
        val current = when (val loaded = loadRecord()) {
            is Result.Failure -> return loaded
            is Result.Success -> loaded.data
        } ?: return Result.Success(CredentialInvalidationResult.NotOwned)
        if (!selection.matchesRecord(current.active, current.pending)) {
            return Result.Success(CredentialInvalidationResult.NotOwned)
        }
        invalidateMembership(selection, current)
    }

    private suspend fun invalidateMembership(
        selection: CredentialDeletionSelection,
        current: StoredCredentialRecord?,
    ): Result<CredentialInvalidationResult, CredentialStoreError> {
        current ?: return Result.Success(CredentialInvalidationResult.NotOwned)
        val activeMatches = current.active?.let(selection::matchesMembership) == true
        val pendingMatches = current.pending?.let(selection::matchesMembership) == true
        if (!activeMatches && !pendingMatches) {
            return Result.Success(CredentialInvalidationResult.NotOwned)
        }

        val remainingActive = current.active?.takeUnless { activeMatches }
        val remainingPending = current.pending?.takeUnless { pendingMatches }
        val persisted = if (remainingActive == null && remainingPending == null) {
            removeRecord()
        } else {
            writeRecord(
                StoredCredentialRecord(
                    active = remainingActive,
                    pending = remainingPending,
                ),
            )
        }
        return when (persisted) {
            is Result.Success -> Result.Success(CredentialInvalidationResult.Invalidated)
            is Result.Failure -> persisted
        }
    }

    suspend fun clear(): Result<Unit, CredentialStoreError> = mutex.withLock { removeRecord() }

    private suspend fun removeRecord(): Result<Unit, CredentialStoreError> =
        when (storage.remove(STORAGE_KEY)) {
            is Result.Success -> Result.Success(Unit)
            is Result.Failure -> Result.Failure(CredentialStoreError.Unavailable)
        }

    private suspend fun loadRecord(): Result<StoredCredentialRecord?, CredentialStoreError> {
        val bytes = when (val loaded = storage.get(STORAGE_KEY)) {
            is Result.Failure -> return Result.Failure(CredentialStoreError.Unavailable)
            is Result.Success -> loaded.data ?: return discardObsoleteCredential()
        }
        return try {
            if (bytes.size !in 1..MAX_RECORD_BYTES) {
                Result.Failure(CredentialStoreError.Corrupted)
            } else {
                requireBoundedJsonNesting(bytes)
                val decoded = json.decodeFromString<StoredCredentialRecord>(
                    bytes.decodeToString(throwOnInvalidSequence = true),
                )
                    .requireValid()
                Result.Success(decoded)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            Result.Failure(CredentialStoreError.Corrupted)
        } finally {
            bytes.fill(0)
        }
    }

    /** Called under the store lock. A v1 membership has no room instance. */
    private suspend fun discardObsoleteCredential(): Result<Nothing?, CredentialStoreError> {
        when (val legacy = storage.get(OBSOLETE_STORAGE_KEY)) {
            is Result.Failure -> return Result.Failure(CredentialStoreError.Unavailable)
            is Result.Success -> legacy.data?.fill(0) ?: return Result.Success(null)
        }
        return when (storage.remove(OBSOLETE_STORAGE_KEY)) {
            is Result.Success -> Result.Success(null)
            is Result.Failure -> Result.Failure(CredentialStoreError.Unavailable)
        }
    }

    private suspend fun writeRecord(
        record: StoredCredentialRecord,
    ): Result<Unit, CredentialStoreError> {
        val encoded = try {
            json.encodeToString(record.requireValid()).encodeToByteArray()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            return Result.Failure(CredentialStoreError.Corrupted)
        }
        return try {
            if (encoded.size > MAX_RECORD_BYTES) {
                Result.Failure(CredentialStoreError.Corrupted)
            } else {
                when (storage.put(STORAGE_KEY, encoded)) {
                    is Result.Success -> Result.Success(Unit)
                    is Result.Failure -> Result.Failure(CredentialStoreError.Unavailable)
                }
            }
        } finally {
            encoded.fill(0)
        }
    }

    private companion object {
        const val STORAGE_KEY = "p2p-resumable-session-v2"
        const val OBSOLETE_STORAGE_KEY = "p2p-resumable-session-v1"
        const val MAX_RECORD_BYTES = 8 * 1024
    }
}

/**
 * Selects the only candidate whose recovery cannot strand a newly committed
 * membership after process death.
 *
 * A pending rotation of the active membership is deliberately not preferred:
 * the last locally committed generation remains the safe first attempt and a
 * host rejection exposes the pending rotation on the next attempt. A pending
 * admission for a different membership is preferred, because its host may
 * already have committed the new seat. Resuming the unrelated old membership
 * first could overwrite that pending capability and permanently ghost the new
 * seat. Exact pending rollback still restores the old active credential when
 * the new host did not commit.
 */
private fun StoredCredentialRecord.resumeCandidate(): ResumableSessionCredential? = when {
    pending == null -> active
    active == null -> pending
    active.ownsSameMembershipAs(pending) -> active
    else -> pending
}

/** Validation failures are corrupted input; VM/runtime failures remain fatal. */
private fun ResumableSessionCredential.validOrNull(): ResumableSessionCredential? =
    try {
        requireValid()
    } catch (_: IllegalArgumentException) {
        null
    }

private const val CREDENTIAL_SCHEMA_VERSION = 2
private const val SECRET_HEX_LENGTH = 64
private const val HOST_FINGERPRINT_PREFIX = "p2f1-"
private const val HOST_FINGERPRINT_LENGTH = 57

private fun String.isSafeIdentifier(): Boolean =
    length in 1..128 && all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }

private fun isLowerHex(character: Char): Boolean = character in '0'..'9' || character in 'a'..'f'

/** Adapter-only observation: only its non-secret selection crosses the UI boundary. */
internal class SelectedResumeCredential(
    val credential: ResumableSessionCredential,
    val selection: CredentialDeletionSelection,
) {
    override fun toString(): String = "SelectedResumeCredential(redacted)"
}

/** Contains no secret and deliberately redacts even non-secret membership identifiers. */
internal class CredentialDeletionSelection(
    credential: ResumableSessionCredential,
    active: ResumableSessionCredential?,
    pending: ResumableSessionCredential?,
) : ResumableSessionSelection {
    private val membership = CredentialOwnership(credential)
    private val activeOwnership = active?.let(::CredentialOwnership)
    private val pendingOwnership = pending?.let(::CredentialOwnership)

    fun matchesMembership(other: ResumableSessionCredential): Boolean = membership.matchesMembership(other)

    fun matchesRecord(active: ResumableSessionCredential?, pending: ResumableSessionCredential?): Boolean =
        activeOwnership.matchesNullable(active) && pendingOwnership.matchesNullable(pending)

    override fun toString(): String = "ResumableSessionSelection(redacted)"
}

private class CredentialOwnership(credential: ResumableSessionCredential) {
    private val membershipId = credential.membershipId
    private val roomCode = credential.roomCode
    private val playerId = credential.playerId
    private val hostPeerId = credential.hostPeerId
    private val hostFingerprint = credential.hostFingerprint
    private val offerId = credential.offerId
    private val generation = credential.generation

    fun matchesMembership(other: ResumableSessionCredential): Boolean =
        membershipId == other.membershipId && roomCode == other.roomCode &&
            playerId == other.playerId && hostPeerId == other.hostPeerId &&
            hostFingerprint == other.hostFingerprint

    fun matchesGeneration(other: ResumableSessionCredential): Boolean =
        matchesMembership(other) && offerId == other.offerId && generation == other.generation
}

private fun CredentialOwnership?.matchesNullable(other: ResumableSessionCredential?): Boolean = when {
    this == null -> other == null
    other == null -> false
    else -> matchesGeneration(other)
}
