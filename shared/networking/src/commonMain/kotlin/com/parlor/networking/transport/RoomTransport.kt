package com.parlor.networking.transport

import com.parlor.core.ids.GameId
import com.parlor.core.ids.PartyId
import com.parlor.core.ids.RoomId
import com.parlor.core.result.Result
import com.parlor.networking.invitation.JoinInvitation
import com.parlor.networking.invitation.PartyJoinInvitation
import com.parlor.networking.protocol.AdmissionLobbyInfo
import com.parlor.networking.protocol.PartyAdmissionContext
import com.parlor.networking.room.DiscoveredRoom
import com.parlor.networking.room.DiscoveredRoomSelection
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.NetError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.TimeMark

private val unreportedLocalNetworkAccess =
    MutableStateFlow<LocalNetworkAccess>(LocalNetworkAccess.NotApplicable)

/**
 * Pluggable transport — the production app currently supplies the P2pKit
 * authenticated LAN adapter; in-memory implementations remain test-only.
 *
 * The interface deliberately stays independent of P2pKit so additional
 * transports can be added without changing game/session code.
 */
interface RoomTransport {
    val capability: TransportCapability

    /**
     * Evidence available to the app about the LAN path used by this transport.
     *
     * Apple exposes no truthful Local Network preflight API. Implementations
     * therefore report [LocalNetworkAccess.Operational] only after a real
     * advertise/connect operation succeeds and must not turn a timeout into a
     * claimed permission denial. The default keeps non-LAN/test transports
     * source compatible.
     */
    val localNetworkAccess: StateFlow<LocalNetworkAccess>
        get() = unreportedLocalNetworkAccess

    suspend fun host(config: HostConfig): Result<LocalRoom, NetError>
    suspend fun join(code: String, displayName: String): Result<LocalRoom, NetError>

    suspend fun join(config: JoinConfig): Result<LocalRoom, NetError> =
        if (config.hasScopedTarget()) {
            Result.Failure(NetError.IncompatibleProtocol)
        } else {
            join(config.code, config.displayName)
        }

    /** Non-secret metadata for an encrypted resumable membership, if present. */
    suspend fun resumableSession(): Result<ResumableSessionInfo?, NetError> =
        Result.Success(null)

    /** Party resume has a separate target and never resolves through a game binding. */
    suspend fun resumablePartySession(): Result<ResumablePartySessionInfo?, NetError> =
        Result.Success(null)

    suspend fun resumeParty(
        expectedPartyId: PartyId,
        selection: ResumableSessionSelection,
    ): Result<LocalRoom, NetError> = Result.Failure(NetError.IncompatibleProtocol)

    /** Separate from the guest's resumable membership. The ID grants no authority. */
    suspend fun resumableHostedPartyId(): Result<PartyId?, NetError> = Result.Success(null)

    suspend fun restoreHostedParty(expected: PartyId): Result<LocalRoom, NetError> =
        Result.Failure(NetError.NotConnected)

    /** Resume the last protected membership on a fresh physical connection. */
    suspend fun resumeLastSession(): Result<LocalRoom, NetError> =
        Result.Failure(NetError.NotConnected)

    /**
     * Resume only a membership belonging to the selected shipping game/version.
     * Implementations must check the same credential used to authenticate the
     * connection, before LAN startup, without deleting a mismatched membership.
     * A metadata read followed by unbound resume is not an atomic substitute.
     * Transports without this capability fail closed; shipping flows use this overload.
     */
    suspend fun resumeLastSession(expectedGameProtocol: HostedGameProtocol): Result<LocalRoom, NetError> =
        Result.Failure(NetError.IncompatibleProtocol)

    /**
     * Resume the selected logical membership, allowing its authenticated rotations.
     * The selection is transport-owned and non-persistent. Check it against the
     * same loaded credential used for authentication, never a separate UI read.
     * Unsupported/foreign/stale selections fail closed without touching LAN.
     */
    suspend fun resumeLastSession(
        expectedGameProtocol: HostedGameProtocol,
        selection: ResumableSessionSelection,
    ): Result<LocalRoom, NetError> = Result.Failure(NetError.NotConnected)

    /**
     * Final Leave for an observed logical membership when no room was opened.
     * Unlike Home's exact-generation deletion, this revokes its rotations but
     * preserves unrelated replacements; an already absent selection succeeds.
     */
    suspend fun discardResumableMembership(selection: ResumableSessionSelection): Result<Unit, NetError> =
        Result.Failure(NetError.SecureStorageUnavailable)

    /**
     * Permanently discards the protected membership returned by
     * [resumableSession], even when no [LocalRoom] could be reconstructed.
     * Implementations must use an ownership-checked transaction so a stale
     * discard cannot erase a concurrently replaced membership. The default is
     * only appropriate for transports that never persist resumable sessions.
     */
    suspend fun discardResumableSession(): Result<Unit, NetError> = Result.Success(Unit)

    /** Deletes only the observed selection; implementations without ownership support fail closed. */
    suspend fun discardResumableSession(selection: ResumableSessionSelection): Result<Unit, NetError> =
        Result.Failure(NetError.SecureStorageUnavailable)

    /**
     * Stream of rooms currently visible to this transport. Transports that
     * don't support discovery emit an empty list once and complete. A UI may
     * still collect a human room code, but the transport remains responsible
     * for locating the endpoint; this is not a raw-IP/manual-endpoint fallback.
     *
     * The default no-op keeps existing transports source-compatible — only
     * transports that actually expose discovery override this.
     */
    fun discoverRooms(): Flow<List<DiscoveredRoom>> = flowOf(emptyList())

    /** Browse only the selected game's compatible advertisements. */
    fun discoverRooms(game: HostedGameProtocol): Flow<Result<List<DiscoveredRoom>, NetError>> =
        flowOf(Result.Success(emptyList()))

    /** Browse all compatible active party and game rooms visible on the local network. */
    fun discoverActiveRooms(): Flow<Result<List<DiscoveredRoom>, NetError>> =
        flowOf(Result.Success(emptyList()))

    /** Ordered app lifecycle inputs. Implementations must be idempotent. */
    fun notifyAppBackgrounded() = Unit

    fun notifyAppForegrounded() = Unit

    /** Whether a host or peer room is currently active and owned by this transport. */
    val hasActiveRoom: Boolean get() = false

    /** Signals that the OS background execution window is about to expire; suspend retained sockets now. */
    fun notifyAppBackgroundTimeExpiring() = Unit

    /** Registers a callback invoked once background teardown/suspension or foreground return settles. */
    fun setOnBackgroundWorkSettled(callback: (() -> Unit)?) = Unit
}

private fun JoinConfig.hasScopedTarget(): Boolean = isPartyTarget() || isGameTarget()

private fun JoinConfig.isPartyTarget(): Boolean = party != null || partyInvitation != null

private fun JoinConfig.isGameTarget(): Boolean =
    expectedGameProtocol != null || expectedRoomId != null || discoveredRoom != null || invitation != null

/** Truthful, transport-observed local-network state; never a guessed OS grant. */
sealed interface LocalNetworkAccess {
    /** This transport/platform does not expose LAN-operational evidence. */
    data object NotApplicable : LocalNetworkAccess

    /** No real LAN operation has completed in this process yet. */
    data object Unknown : LocalNetworkAccess

    /** A host, join, or resume attempt is currently touching the LAN. */
    data object Attempting : LocalNetworkAccess

    /** Advertising or an authenticated peer connection succeeded. */
    data object Operational : LocalNetworkAccess

    /** A stable platform/API signal proved that user action is required. */
    data object PermissionDenied : LocalNetworkAccess

    /**
     * LAN startup/discovery failed without proof of permission denial. This
     * can be denial, Wi-Fi state, routing, Bonjour, firewall, or transport.
     */
    data object FailureUnclassified : LocalNetworkAccess
}

val LocalNetworkAccess.needsRecoveryGuidance: Boolean
    get() = this == LocalNetworkAccess.PermissionDenied ||
        this == LocalNetworkAccess.FailureUnclassified

data class TransportCapability(
    /** True only when [RoomTransport.discoverRooms] exposes a browsable room list. */
    val supportsDiscovery: Boolean,
    val latencyHintMs: Int,
    val maxPayloadBytes: Int,
    /**
     * True only when callers can supply a host endpoint plus authenticated
     * identity pin without LAN discovery. Typing a room code does not imply
     * this capability: [RoomTransport.join] may still discover the endpoint.
     */
    val supportsManualEndpointConnection: Boolean = false,
)

data class HostConfig(
    /** Canonical player-facing name of the authoritative host. */
    val hostDisplayName: String,
    val visible: Boolean = true,
    /** Product seat limit excluding the host; enforced atomically by the transport. */
    val maxRemotePlayers: Int = MAX_REMOTE_PLAYERS,
    /** Shipping game identity persisted into resumable membership credentials. */
    val gameProtocol: HostedGameProtocol? = null,
    /** A group is a separate room scope. Its initial selection does not identify the group. */
    val partyProtocol: HostedPartyProtocol? = null,
) {
    init {
        require(gameProtocol == null || partyProtocol == null) { "A physical room has exactly one configured scope" }
        require((partyProtocol?.initialSeatLimit ?: maxRemotePlayers + 1) in 2..(maxRemotePlayers + 1)) {
            "Party capacity must fit the physical room"
        }
        require(maxRemotePlayers in 1..MAX_REMOTE_PLAYERS) {
            "maxRemotePlayers must be in 1..$MAX_REMOTE_PLAYERS"
        }
    }

    companion object {
        const val MAX_REMOTE_PLAYERS: Int = 15
    }
}

data class HostedPartyProtocol(
    val id: PartyId,
    val initialGame: HostedGameProtocol,
    val initialSeatLimit: Int? = null,
)

data class HostedGameProtocol(
    val gameId: GameId,
    val gameVersion: Int,
) {
    init {
        gameId.requireCanonical()
        require(gameVersion > 0) { "gameVersion must be positive" }
    }
}

data class JoinConfig(
    val code: String,
    val displayName: String,
    val rejoinToken: String? = null,
    /**
     * Selected game binding, sent in the authenticated admission request and
     * checked again against the offer before confirming membership. Null is reserved for game-agnostic callers;
     * shipping game join flows must supply this. Transports without binding
     * support must reject before opening a room. The wire request carries the validated tuple.
     */
    val expectedGameProtocol: HostedGameProtocol? = null,
    val expectedRoomId: RoomId? = null,
    val discoveredRoom: DiscoveredRoomSelection? = null,
    val invitation: JoinInvitation? = null,
    val party: PartyAdmissionContext? = null,
    val partyInvitation: PartyJoinInvitation? = null,
    val onApprovalPending: ((ApprovalWait) -> Unit)? = null,
) {
    override fun toString(): String = "JoinConfig(redacted)"
}

/** Host-authenticated lobby details. This local countdown is indicative. */
data class ApprovalWait(val lobby: AdmissionLobbyInfo, val deadline: TimeMark)

data class ResumableSessionInfo(
    val gameId: GameId,
    val gameVersion: Int,
    val displayName: String,
    val expiresAtEpochMillis: Long,
    /** Opaque, non-secret ownership capability; never reconstructed from presentation fields. */
    val deletionSelection: ResumableSessionSelection? = null,
)

data class ResumablePartySessionInfo(
    val partyId: PartyId,
    val displayName: String,
    val expiresAtEpochMillis: Long,
    val selection: ResumableSessionSelection,
)

/** Non-persistent implementation-owned membership handle; never a credential or serialized identity. */
interface ResumableSessionSelection
