package com.parlor.transport.p2p

import com.parlor.core.ids.PartyId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.RoomId
import com.parlor.core.ids.SessionId
import com.parlor.core.result.DataError
import com.parlor.core.result.EmptyResult
import com.parlor.core.result.Result
import com.parlor.networking.invitation.JoinInvitation
import com.parlor.networking.invitation.PartyJoinInvitation
import com.parlor.networking.invitation.JoinLinkCodec
import com.parlor.networking.protocol.AdmissionLobbyInfo
import com.parlor.networking.protocol.AdmissionRejection
import com.parlor.networking.protocol.CommandStatus
import com.parlor.networking.protocol.GameProtocolRef
import com.parlor.networking.protocol.HostMessage
import com.parlor.networking.protocol.MAX_COMMAND_PAYLOAD_BYTES
import com.parlor.networking.protocol.PARTY_WIRE_VERSION
import com.parlor.networking.protocol.PartyAdmissionContext
import com.parlor.networking.protocol.PeerMessage
import com.parlor.networking.protocol.ProtocolVersion
import com.parlor.networking.protocol.ResumableCredentialOffer
import com.parlor.networking.protocol.RoomMessage
import com.parlor.networking.protocol.RoomMessageCodec
import com.parlor.networking.room.DiscoveredRoom
import com.parlor.networking.room.DiscoveredRoomSelection
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.LobbyAdvertisement
import com.parlor.networking.room.ForegroundConnectionValidator
import com.parlor.networking.room.HostedPartyCheckpoint
import com.parlor.networking.protocol.PublicPartySeat
import com.parlor.networking.room.NetError
import com.parlor.networking.room.PartyMatchAdmission
import com.parlor.networking.room.PendingAdmission
import com.parlor.networking.room.PeerEvent
import com.parlor.networking.room.RoomInfo
import com.parlor.networking.room.RoomInputPolicy
import com.parlor.networking.room.RoomLifecycleState
import com.parlor.networking.room.RoomMember
import com.parlor.networking.room.SendTarget
import com.parlor.networking.room.SessionEndCommitStatus
import com.parlor.networking.transport.ApprovalWait
import com.parlor.networking.transport.HostConfig
import com.parlor.networking.transport.HostedGameProtocol
import com.parlor.networking.transport.HostedPartyProtocol
import com.parlor.networking.transport.JoinConfig
import com.parlor.networking.transport.LocalNetworkAccess
import com.parlor.networking.transport.RoomTransport
import com.parlor.networking.transport.ResumablePartySessionInfo
import com.parlor.networking.transport.ResumableSessionInfo
import com.parlor.networking.transport.ResumableSessionSelection
import com.parlor.networking.transport.TransportCapability
import com.parlor.networking.security.SecureHashes
import com.parlor.networking.security.SecureIds
import com.parlor.storage.secure.SecureStorage
import com.parlor.storage.snapshot.SnapshotFileSystem
import dev.p2pkit.core.AppId
import dev.p2pkit.core.ConnectionState
import dev.p2pkit.core.FeatureState
import dev.p2pkit.core.NetworkPathStatus
import dev.p2pkit.core.P2pKit
import dev.p2pkit.core.P2pError
import dev.p2pkit.core.P2pMessage
import dev.p2pkit.core.P2pSession
import dev.p2pkit.core.Peer
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal interface AppLifecycleAwareRoom {
    suspend fun appBackgrounded(atEpochMillis: Long)
    suspend fun appBackgrounded(atEpochMillis: Long, observedAtEpochMillis: Long) = appBackgrounded(atEpochMillis)
    suspend fun appForegrounded(atEpochMillis: Long)
    suspend fun retainInBackground(atEpochMillis: Long, deadlineEpochMillis: Long): RetainedRoomConnection? = null
    suspend fun retainInBackground(
        atEpochMillis: Long,
        deadlineEpochMillis: Long,
        budget: ConnectionGraceBudget,
    ): RetainedRoomConnection? = retainInBackground(atEpochMillis, deadlineEpochMillis)
    suspend fun resumeRetainedConnection(atEpochMillis: Long): Boolean = false
}

private const val REJOIN_SECRET_HEX_LENGTH: Int = 64
private const val RETAINED_ADVERTISING_CLEANUP_TIMEOUT_MS: Long = 2_000L
private const val BACKGROUND_TEARDOWN_TIMEOUT_MS: Long = 2_000L
private const val TERMINAL_RESPONSE_FLUSH_MS: Long = 150L
private const val MAX_RESUME_BACKOFF_MS: Long = 3_000L
private const val ADVERTISING_RETRY_INITIAL_MS: Long = 500L
private const val ADVERTISING_RETRY_MAX_MS: Long = 4_000L
private const val MAX_CONCURRENT_REJECTIONS: Int = 8
private const val MAX_STAGED_TERMINAL_FRAMES: Int =
    P2pTrafficLimits.PEER_APPLICATION_QUEUE_CAPACITY + 2

/**
 * Adapts P2pKit (`dev.p2pkit.core.P2pKit`) to Parlor's [RoomTransport].
 *
 * The mapping:
 *  - **host(config)** generates a short room code, builds a P2pKit with the
 *    `lan()` transport, advertises the exact game and protocol,
 *    and returns a [HostP2pRoom]. Approved inbound sessions become Parlor
 *    [RoomMember]s; outbound `HostMessage` rides each session's binary channel.
 *  - **join(code, displayName)** builds a P2pKit with `lan()`, discovers
 *    nearby Parlor peers, connects, and proves the room code inside the
 *    encrypted channel before returning a [PeerP2pRoom].
 *
 * Wire format: `RoomMessage` is compact CBOR encoded and shipped as
 * `P2pMessage.Binary`. P2pKit's text channel is reserved; only the binary
 * path is used so Parlor can enforce a smaller application-frame ceiling than
 * P2pKit's general transfer API.
 */
@Suppress("LargeClass") // Cohesive single-owner transport lifecycle; protocol branches are isolated and race-tested.
class P2pKitRoomTransport @Suppress("LongParameterList") private constructor(
    private val appId: AppId,
    private val deviceName: String,
    private val scope: CoroutineScope,
    private val kitFactory: P2pKitFactory,
    secureStorage: SecureStorage,
    private val codec: RoomMessageCodec,
    private val diagnostics: P2pDiagnostics,
    @Suppress("UNUSED_PARAMETER") privateMarker: Unit,
    // Upper bound on how long [join] will wait for a matching, *fresh*
    // host advertisement before failing with [NetError.Timeout]. Kept
    // configurable so tests can fail quickly instead of waiting the full
    // production budget (30s). Production wiring uses the default.
    private val joinTimeoutMs: Long,
    // Maximum age of a cached observation when discovery STARTS. rc3 LAN
    // discovery owns peer lifetime until Lost; lastSeen is not a heartbeat.
    // Keep that cutoff fixed for the bounded discovery operation, otherwise
    // the first slow dial makes a still-advertised host ineligible for retry.
    // A missing timestamp is accepted on the strength of the current snapshot.
    private val peerFreshnessWindowMs: Long,
    private val hostedPartyStore: HostedPartyStore?,
) : RoomTransport {
    /** Public constructor retained without exposing the internal diagnostics contract. */
    constructor(
        appId: AppId,
        deviceName: String,
        scope: CoroutineScope,
        kitFactory: P2pKitFactory,
        secureStorage: SecureStorage = UnavailableSecureStorage,
        codec: RoomMessageCodec = RoomMessageCodec(),
        joinTimeoutMs: Long = DEFAULT_JOIN_TIMEOUT_MS,
        peerFreshnessWindowMs: Long = DEFAULT_PEER_FRESHNESS_WINDOW_MS,
    ) : this(
        appId = appId,
        deviceName = deviceName,
        scope = scope,
        kitFactory = kitFactory,
        secureStorage = secureStorage,
        codec = codec,
        diagnostics = NoOpP2pDiagnostics,
        privateMarker = Unit,
        joinTimeoutMs = joinTimeoutMs,
        peerFreshnessWindowMs = peerFreshnessWindowMs,
        hostedPartyStore = null,
    )

    /** Production/test wiring with a privacy-safe recorder. */
    internal constructor(
        appId: AppId,
        deviceName: String,
        scope: CoroutineScope,
        kitFactory: P2pKitFactory,
        diagnostics: P2pDiagnostics,
        secureStorage: SecureStorage = UnavailableSecureStorage,
        codec: RoomMessageCodec = RoomMessageCodec(),
        joinTimeoutMs: Long = DEFAULT_JOIN_TIMEOUT_MS,
        peerFreshnessWindowMs: Long = DEFAULT_PEER_FRESHNESS_WINDOW_MS,
        hostedPartyFiles: SnapshotFileSystem? = null,
    ) : this(
        appId = appId,
        deviceName = deviceName,
        scope = scope,
        kitFactory = kitFactory,
        secureStorage = secureStorage,
        codec = codec,
        diagnostics = diagnostics,
        privateMarker = Unit,
        joinTimeoutMs = joinTimeoutMs,
        peerFreshnessWindowMs = peerFreshnessWindowMs,
        hostedPartyStore = hostedPartyFiles?.let(::HostedPartyStore),
    )

    private val credentialStore = ResumableCredentialStore(secureStorage)
    private val _localNetworkAccess =
        MutableStateFlow<LocalNetworkAccess>(LocalNetworkAccess.Unknown)
    override val localNetworkAccess = _localNetworkAccess.asStateFlow()

    private sealed interface AppLifecycleEvent {
        data class Backgrounded(val atEpochMillis: Long) : AppLifecycleEvent
        data class BackgroundExpiring(val atEpochMillis: Long) : AppLifecycleEvent
        data class Foregrounded(val atEpochMillis: Long) : AppLifecycleEvent
    }

    private val lifecycleEvents = Channel<AppLifecycleEvent>(
        capacity = APP_LIFECYCLE_EVENT_CAPACITY,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val lifecycleRooms = AppLifecycleRoomCoordinator(scope, ::nowMillis, onFailure = {
        diagnostics.event(P2pDiagnosticEventName.CLEANUP_FAILED, reason = P2pDiagnosticReason.LIFECYCLE)
    })

    init {
        collectLifecycleEvents()
    }

    // A named collector keeps Kotlin's suspend class distinct from the
    // anonymous class names D8 gives this type's desugared Java lambdas.
    private fun collectLifecycleEvents() {
        scope.launch {
            for (event in lifecycleEvents) {
                try {
                    when (event) {
                        is AppLifecycleEvent.Backgrounded ->
                            lifecycleRooms.backgrounded(event.atEpochMillis)
                        is AppLifecycleEvent.BackgroundExpiring ->
                            lifecycleRooms.backgroundTimeExpiring(event.atEpochMillis)
                        is AppLifecycleEvent.Foregrounded ->
                            lifecycleRooms.foregrounded(event.atEpochMillis)
                    }
                } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                    failure.rethrowIfCancellation()
                    diagnostics.event(
                        P2pDiagnosticEventName.CLEANUP_FAILED,
                        reason = P2pDiagnosticReason.LIFECYCLE,
                    )
                }
            }
        }
    }

    override val hasActiveRoom: Boolean
        get() = lifecycleRooms.hasActiveRoom

    override fun notifyAppBackgrounded() {
        lifecycleEvents.trySend(AppLifecycleEvent.Backgrounded(nowMillis()))
    }

    override fun notifyAppBackgroundTimeExpiring() {
        lifecycleEvents.trySend(AppLifecycleEvent.BackgroundExpiring(nowMillis()))
    }

    override fun notifyAppForegrounded() {
        lifecycleEvents.trySend(AppLifecycleEvent.Foregrounded(nowMillis()))
    }

    override fun setOnBackgroundWorkSettled(callback: (() -> Unit)?) {
        lifecycleRooms.onBackgroundWorkSettled = callback
    }

    private suspend fun registerLifecycleRoom(
        registrationId: String,
        room: AppLifecycleAwareRoom,
    ) = lifecycleRooms.register(registrationId, room)

    private suspend fun roomClosed(registrationId: String) {
        // Ownership teardown is terminal state, not a best-effort lifecycle
        // hint. It must never share the DROP_OLDEST signal queue above: a
        // foreground/background burst could otherwise evict this removal and
        // retain a closed room until another room happened to register.
        lifecycleRooms.roomClosed(registrationId)
    }

    private fun markLocalNetworkAttempting() {
        _localNetworkAccess.update { current ->
            when (current) {
                LocalNetworkAccess.Operational,
                LocalNetworkAccess.PermissionDenied -> current
                else -> LocalNetworkAccess.Attempting
            }
        }
    }

    private fun recordLocalNetworkFailure(failure: Throwable? = null) {
        // An authenticated connection or successful advertisement already
        // proved the LAN path. A later application/protocol failure must not
        // relabel that evidence as a permission or network problem, nor erase
        // an already-proven PermissionDenied until Operational is observed.
        val permissionWasProven = failure != null &&
            generateSequence(failure as Throwable?) { it.cause }
                .any { it is P2pError.PermissionMissing }
        _localNetworkAccess.update { current ->
            when {
                current == LocalNetworkAccess.Operational -> current
                permissionWasProven -> LocalNetworkAccess.PermissionDenied
                current == LocalNetworkAccess.PermissionDenied -> current
                else -> LocalNetworkAccess.FailureUnclassified
            }
        }
    }

    override val capability: TransportCapability = TransportCapability(
        supportsDiscovery = true,
        latencyHintMs = 25,
        maxPayloadBytes = MAX_ROOM_FRAME_BYTES,
        // Room-code entry still discovers a generic LAN advertisement. Parlor
        // does not configure P2pKit's platform provisioning sidecars or expose
        // a host:port + authenticated-fingerprint input contract.
        supportsManualEndpointConnection = false,
    )

    override fun discoverRooms(game: HostedGameProtocol): Flow<Result<List<DiscoveredRoom>, NetError>> =
        flow<Result<List<DiscoveredRoom>, NetError>> {
            val startedAt = nowMillis()
            val kit = kitFactory.createKit(appId = appId, deviceName = BROWSER_DEVICE_NAME)
            try {
                kit.start()
                kit.startDiscovery()
                withDiscoveryRecoveryWatchers(kit) {
                    collectScopedRooms(kit, startedAt, game)
                }
            } finally {
                kit.stopAfterFailure(diagnostics)
            }
        }.catch { failure ->
            if (failure !is Exception) throw failure
            failure.rethrowIfCancellation()
            recordLocalNetworkFailure(failure)
            emit(Result.Failure(NetError.TransportFailure("Room discovery failed")))
        }

    private suspend fun FlowCollector<Result<List<DiscoveredRoom>, NetError>>.collectScopedRooms(
        kit: P2pKit,
        startedAt: Long,
        game: HostedGameProtocol,
    ) {
        var rows = emptyList<DiscoveredRoom>()
        combine(kit.peers, kit.networkPathStatus) { peers, path ->
            rows = if (path is NetworkPathStatus.Unsatisfied) emptyList() else {
                scopedLobbyRows(kit, peers, startedAt, game, rows)
            }
            if (path !is NetworkPathStatus.Unsatisfied && rows.isEmpty() &&
                peers.any { it.isIncompatibleNearbyGame(kit, startedAt, game) }
            ) {
                Result.Failure(NetError.IncompatibleProtocol)
            } else {
                Result.Success(rows)
            }
        }.distinctUntilChanged().collect { emit(it) }
    }

    private fun Peer.isIncompatibleNearbyGame(kit: P2pKit, startedAt: Long, game: HostedGameProtocol): Boolean {
        if (!hasFreshAdvertisement(kit, startedAt)) return false
        return when (val entry = LobbyAdvertisement.parse(name)) {
            LobbyAdvertisement.Entry.Legacy -> true
            is LobbyAdvertisement.Entry.GameRoom -> entry.game.gameId == game.gameId &&
                (entry.game != game || entry.protocol != ProtocolVersion())
            else -> false
        }
    }

    private fun scopedLobbyRows(
        kit: P2pKit,
        peers: List<Peer>,
        discoveryStartedAt: Long,
        game: HostedGameProtocol,
        previous: List<DiscoveredRoom>,
    ): List<DiscoveredRoom> {
        val current = LinkedHashMap<PeerId, DiscoveredRoom>()
        for (peer in peers) {
            val entry = peer.compatibleGameAdvertisement(game)
            if (entry != null && peer.hasFreshAdvertisement(kit, discoveryStartedAt)) {
                current.getOrPut(peer.id) {
                    val selection = NearbyLobbySelection(this, game, peer.id, peer.endpointVersion())
                    DiscoveredRoom("", entry.roomTag, roomTag = entry.roomTag, selection = selection)
                }
            }
            if (current.size >= MAX_BROWSER_ROOMS) break
        }
        val retained = previous.mapNotNull { row -> current.remove((row.selection as NearbyLobbySelection).peerId) }
        return retained + current.values
    }

    override fun discoverActiveRooms(): Flow<Result<List<DiscoveredRoom>, NetError>> =
        flow<Result<List<DiscoveredRoom>, NetError>> {
            val startedAt = nowMillis()
            val kit = kitFactory.createKit(appId = appId, deviceName = BROWSER_DEVICE_NAME)
            try {
                kit.start()
                kit.startDiscovery()
                withDiscoveryRecoveryWatchers(kit) {
                    collectActiveRooms(kit, startedAt)
                }
            } finally {
                kit.stopAfterFailure(diagnostics)
            }
        }.catch { failure ->
            if (failure !is Exception) throw failure
            failure.rethrowIfCancellation()
            recordLocalNetworkFailure(failure)
            emit(Result.Failure(NetError.TransportFailure("Room discovery failed")))
        }

    private suspend fun FlowCollector<Result<List<DiscoveredRoom>, NetError>>.collectActiveRooms(
        kit: P2pKit,
        startedAt: Long,
    ) {
        var rows = emptyList<DiscoveredRoom>()
        combine(kit.peers, kit.networkPathStatus) { peers, path ->
            rows = if (path is NetworkPathStatus.Unsatisfied) emptyList() else {
                allActiveLobbyRows(kit, peers, startedAt, rows)
            }
            if (path !is NetworkPathStatus.Unsatisfied && rows.isEmpty() &&
                peers.any { it.isIncompatibleNearbyRoom(kit, startedAt) }
            ) {
                Result.Failure(NetError.IncompatibleProtocol)
            } else {
                Result.Success(rows)
            }
        }.distinctUntilChanged().collect { emit(it) }
    }

    private fun Peer.isIncompatibleNearbyRoom(kit: P2pKit, startedAt: Long): Boolean {
        if (!hasFreshAdvertisement(kit, startedAt)) return false
        return when (val entry = LobbyAdvertisement.parse(name)) {
            LobbyAdvertisement.Entry.Legacy,
            LobbyAdvertisement.Entry.UnsupportedSchema,
            -> true
            is LobbyAdvertisement.Entry.GameRoom -> entry.protocol != ProtocolVersion()
            is LobbyAdvertisement.Entry.PartyRoom -> entry.protocol != PARTY_WIRE_VERSION
            LobbyAdvertisement.Entry.Unrecognized -> false
        }
    }

    private fun allActiveLobbyRows(
        kit: P2pKit,
        peers: List<Peer>,
        discoveryStartedAt: Long,
        previous: List<DiscoveredRoom>,
    ): List<DiscoveredRoom> {
        val current = LinkedHashMap<PeerId, DiscoveredRoom>()
        for (peer in peers) {
            if (!peer.hasFreshAdvertisement(kit, discoveryStartedAt)) continue
            val row = when (val entry = LobbyAdvertisement.parse(peer.name)) {
                is LobbyAdvertisement.Entry.PartyRoom -> entry
                    .takeIf { it.protocol == PARTY_WIRE_VERSION }
                    ?.let {
                        DiscoveredRoom(
                            code = "",
                            displayName = it.roomTag,
                            roomTag = it.roomTag,
                            selection = NearbyPartySelection(this, peer.id, peer.endpointVersion()),
                            gameId = null,
                        )
                    }
                is LobbyAdvertisement.Entry.GameRoom -> entry
                    .takeIf { it.protocol == ProtocolVersion() }
                    ?.let {
                        DiscoveredRoom(
                            code = "",
                            displayName = it.roomTag,
                            roomTag = it.roomTag,
                            selection = NearbyLobbySelection(this, it.game, peer.id, peer.endpointVersion()),
                            gameId = it.game.gameId,
                        )
                    }
                else -> null
            }
            if (row != null && peer.id !in current) current[peer.id] = row
            if (current.size >= MAX_BROWSER_ROOMS) break
        }
        val retained = previous.mapNotNull { row ->
            val peerId = when (val sel = row.selection) {
                is NearbyLobbySelection -> sel.peerId
                is NearbyPartySelection -> sel.peerId
                else -> null
            }
            peerId?.let(current::remove)
        }
        return retained + current.values
    }

    override suspend fun host(config: HostConfig): Result<LocalRoom, NetError> = openHost(config)

    override suspend fun resumableHostedPartyId(): Result<PartyId?, NetError> =
        when (val saved = hostedPartyStore?.load()) {
            is Result.Failure -> saved
            is Result.Success -> Result.Success(saved.data?.takeIf { it.canRestoreAt(nowMillis()) }?.partyId)
            null -> Result.Success(null)
        }

    override suspend fun restoreHostedParty(expected: PartyId): Result<LocalRoom, NetError> {
        val saved = when (val loaded = hostedPartyStore?.load()) {
            is Result.Failure -> return loaded
            is Result.Success -> loaded.data
            null -> null
        } ?: return Result.Failure(NetError.NotConnected)
        if (saved.partyId != expected) return Result.Failure(NetError.StaleRoom)
        if (!saved.canRestoreAt(nowMillis())) return Result.Failure(NetError.RejoinExpired)
        val lobby = saved.checkpoint.lobby
        val config = HostConfig(
            hostDisplayName = lobby.members.first().displayName,
            maxRemotePlayers = saved.maxRemotePlayers,
            partyProtocol = HostedPartyProtocol(saved.partyId,
                HostedGameProtocol(lobby.selectedGame.gameId, lobby.selectedGame.gameVersion), lobby.seatLimit),
        )
        return openHost(config, saved)
    }

    private suspend fun openHost(config: HostConfig, saved: StoredHostedParty? = null): Result<LocalRoom, NetError> {
        val hostDisplayName = RoomInputPolicy.normalizeDisplayName(config.hostDisplayName)
        if (!RoomInputPolicy.isValidDisplayName(hostDisplayName)) {
            return Result.Failure(NetError.InvalidInput)
        }
        val advertisedDeviceName = hostAdvertisement(config.gameProtocol, config.partyProtocol, saved?.roomTag)
            ?: return Result.Failure(NetError.InvalidInput)
        markLocalNetworkAttempting()
        diagnostics.event(P2pDiagnosticEventName.SESSION_CREATE_STARTED, P2pDiagnosticRole.HOST)
        return try {
            val roomCode = saved?.roomCode ?: generateRoomCode()
            val lifecycleRegistrationId = SecureIds.id128()
            val kit = kitFactory.createKit(
                appId = appId,
                deviceName = advertisedDeviceName,
            )
            // Creation owns the kit and room until lifecycle registration also
            // succeeds. Cancellation there must close the unreturned room just
            // like an earlier start/advertising failure.
            var room: HostP2pRoom? = null
            var ownershipTransferred = false
            try {
                kit.start()
                val localFingerprint = checkNotNull(kit.localFingerprint) {
                    "P2pKit authenticated identity is unavailable"
                }
                if (saved != null && (saved.host.raw != kit.localPeerId.value || saved.hostFingerprint != localFingerprint.value)) {
                    return Result.Failure(NetError.Unauthorized)
                }
                // Construct the room first so its incomingSessions collector is
                // subscribed before the service becomes discoverable. Otherwise a
                // fast peer can connect into P2pKit's replay-zero session flow.
                room = HostP2pRoom(
                    kit = kit,
                    roomCode = roomCode,
                    hostDisplayName = hostDisplayName,
                    hostPlayerId = PlayerId(kit.localPeerId.value),
                    maxRemotePlayers = config.maxRemotePlayers,
                    gameProtocol = config.gameProtocol,
                    partyProtocol = config.partyProtocol,
                    roomId = saved?.roomId ?: RoomId(SecureIds.id128()),
                    roomTag = advertisedRoomTag(advertisedDeviceName),
                    hostedPartyStore = hostedPartyStore?.takeIf { config.partyProtocol != null },
                    restoredParty = saved,
                    scope = scope,
                    codec = codec,
                    diagnostics = diagnostics,
                    onClosed = { roomClosed(lifecycleRegistrationId) },
                )
                if (saved == null) kit.startAdvertising()
                _localNetworkAccess.value = LocalNetworkAccess.Operational
                val hostedRoom = checkNotNull(room)
                registerLifecycleRoom(lifecycleRegistrationId, hostedRoom)
                diagnostics.event(
                    P2pDiagnosticEventName.SESSION_CREATE_SUCCEEDED,
                    P2pDiagnosticRole.HOST,
                    P2pDiagnosticResult.SUCCESS,
                )
                val result = Result.Success(hostedRoom)
                ownershipTransferred = true
                result
            } finally {
                if (!ownershipTransferred) withContext(NonCancellable) {
                    if (room == null) {
                        kit.stopAfterFailure(diagnostics)
                    } else {
                        attemptCleanup(
                            diagnostics,
                            P2pDiagnosticRole.HOST,
                            preserveCancellation = false,
                        ) { room.leave() }
                    }
                }
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            recordLocalNetworkFailure(failure)
            diagnostics.event(
                P2pDiagnosticEventName.SESSION_CREATE_FAILED,
                P2pDiagnosticRole.HOST,
                P2pDiagnosticResult.FAILURE,
                failure.toDiagnosticReason(),
            )
            Result.Failure(NetError.TransportFailure("host failed"))
        }
    }

    override suspend fun join(code: String, displayName: String): Result<LocalRoom, NetError> {
        return join(JoinConfig(code = code, displayName = displayName))
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod", "LoopWithTooManyJumpStatements")
    override suspend fun join(config: JoinConfig): Result<LocalRoom, NetError> {
        if (!config.hasValidTarget()) return Result.Failure(NetError.InvalidInput)
        if (config.rejoinToken != null) {
            return Result.Failure(NetError.Unauthorized)
        }
        val normalizedCode = config.code.trim().uppercase()
        val normalizedName = RoomInputPolicy.normalizeDisplayName(config.displayName)
        if (
            !RoomInputPolicy.isValidRoomCode(normalizedCode) ||
            !RoomInputPolicy.isValidDisplayName(normalizedName)
        ) {
            return Result.Failure(NetError.InvalidInput)
        }
        val selectedGameRoom = config.discoveredRoom?.takeIf { config.party == null }?.let { token ->
            (token as? NearbyLobbySelection)?.takeIf {
                it.owner === this && it.game == config.expectedGameProtocol
            } ?: return Result.Failure(NetError.StaleRoom)
        }
        val selectedPartyRoom = config.discoveredRoom?.takeIf { config.party != null }?.let { token ->
            (token as? NearbyPartySelection)?.takeIf {
                it.owner === this
            } ?: return Result.Failure(NetError.StaleRoom)
        }
        val invitation = config.invitation
        if (invitation != null && !invitation.matches(config, normalizedCode)) {
            return Result.Failure(NetError.InvalidInput)
        }
        val partyInvitation = config.partyInvitation
        if (partyInvitation != null && !partyInvitation.matches(config, normalizedCode)) {
            return Result.Failure(NetError.InvalidInput)
        }
        val pinnedFingerprint = (invitation?.hostFingerprint ?: partyInvitation?.hostFingerprint)?.let(::PeerFingerprint)
        val pinnedTag = invitation?.roomTag ?: partyInvitation?.roomTag
        val effectiveConfig = config.copy(
            code = normalizedCode,
            displayName = normalizedName,
            expectedRoomId = invitation?.roomId ?: partyInvitation?.roomId ?: config.expectedRoomId,
            party = config.party?.let { target ->
                partyInvitation?.let { target.copy(expectedPartyId = it.partyId) } ?: target
            },
        )
        markLocalNetworkAttempting()
        diagnostics.event(P2pDiagnosticEventName.SESSION_CREATE_STARTED, P2pDiagnosticRole.PEER)
        val kit = try {
            kitFactory.createKit(appId = appId, deviceName = effectiveConfig.displayName)
        } catch (@Suppress("TooGenericExceptionCaught") t: Exception) {
            t.rethrowIfCancellation()
            recordLocalNetworkFailure(t)
            diagnostics.event(
                P2pDiagnosticEventName.SESSION_CREATE_FAILED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.FAILURE,
                t.toDiagnosticReason(),
            )
            return Result.Failure(NetError.TransportFailure("kit initialization failed"))
        }
        val discoveryStartedAtEpochMillis = nowMillis()
        try {
            var initializationComplete = false
            try {
                kit.start()
                kit.startDiscovery()
                diagnostics.event(P2pDiagnosticEventName.DISCOVERY_STARTED, P2pDiagnosticRole.PEER)
                initializationComplete = true
            } finally {
                if (!initializationComplete) kit.stopAfterFailure(diagnostics)
            }
        } catch (@Suppress("TooGenericExceptionCaught") t: Exception) {
            t.rethrowIfCancellation()
            recordLocalNetworkFailure(t)
            diagnostics.event(
                P2pDiagnosticEventName.SESSION_CREATE_FAILED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.FAILURE,
                t.toDiagnosticReason(),
            )
            return Result.Failure(NetError.TransportFailure("join failed"))
        }
        var openingRoom: PeerP2pRoom? = null
        var keepKitRunning = false
        val discoveryWakeup = Channel<Unit>(Channel.CONFLATED)
        return try {
            val result = withDiscoveryRecoveryWatchers(kit, discoveryWakeup) {
                runJoinDiscoveryLoop(
                    kit = kit,
                    effectiveConfig = effectiveConfig,
                    selectedGameRoom = selectedGameRoom,
                    selectedPartyRoom = selectedPartyRoom,
                    pinnedFingerprint = pinnedFingerprint,
                    pinnedTag = pinnedTag,
                    discoveryStartedAtEpochMillis = discoveryStartedAtEpochMillis,
                    discoveryWakeup = discoveryWakeup,
                    onOpeningRoom = { openingRoom = it },
                )
            }
            if (result is Result.Failure) {
                attemptCleanup(diagnostics, P2pDiagnosticRole.PEER) { kit.stopDiscovery() }
                recordLocalNetworkFailure()
            }
            result.also { completed ->
                when (completed) {
                    is Result.Success -> {
                        diagnostics.event(
                            P2pDiagnosticEventName.DISCOVERY_FINISHED,
                            P2pDiagnosticRole.PEER,
                            P2pDiagnosticResult.SUCCESS,
                        )
                        diagnostics.event(
                            P2pDiagnosticEventName.SESSION_CREATE_SUCCEEDED,
                            P2pDiagnosticRole.PEER,
                            P2pDiagnosticResult.SUCCESS,
                        )
                        keepKitRunning = true
                    }
                    is Result.Failure -> {
                        diagnostics.event(
                            P2pDiagnosticEventName.DISCOVERY_FINISHED,
                            P2pDiagnosticRole.PEER,
                            completed.error.toDiagnosticResult(),
                            completed.error.toDiagnosticReason(),
                        )
                        diagnostics.event(
                            P2pDiagnosticEventName.SESSION_CREATE_FAILED,
                            P2pDiagnosticRole.PEER,
                            completed.error.toDiagnosticResult(),
                            completed.error.toDiagnosticReason(),
                        )
                    }
                }
            }
        } catch (@Suppress("TooGenericExceptionCaught") t: Exception) {
            t.rethrowIfCancellation()
            recordLocalNetworkFailure(t)
            diagnostics.event(
                P2pDiagnosticEventName.SESSION_CREATE_FAILED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.FAILURE,
                t.toDiagnosticReason(),
            )
            Result.Failure(NetError.TransportFailure("join failed"))
        } finally {
            discoveryWakeup.close()
            if (!keepKitRunning) kit.closeUnreturnedPeerRoom(openingRoom, diagnostics)
        }
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod", "LoopWithTooManyJumpStatements")
    private suspend fun runJoinDiscoveryLoop(
        kit: P2pKit,
        effectiveConfig: JoinConfig,
        selectedGameRoom: NearbyLobbySelection?,
        selectedPartyRoom: NearbyPartySelection?,
        pinnedFingerprint: PeerFingerprint?,
        pinnedTag: String?,
        discoveryStartedAtEpochMillis: Long,
        discoveryWakeup: Channel<Unit>,
        onOpeningRoom: (PeerP2pRoom) -> Unit,
    ): Result<LocalRoom, NetError> {
        val startedAt = TimeSource.Monotonic.markNow()
        val scheduler = DiscoveryCandidateScheduler(
            totalDeadlineMs = joinTimeoutMs,
            perAttemptTimeoutMs = DIAL_AND_HANDSHAKE_TIMEOUT_MS,
        )
        var result: Result<LocalRoom, NetError>? = null
        var lastVisibleCount: Int? = null
        while (result == null && startedAt.elapsedNow().inWholeMilliseconds < joinTimeoutMs) {
            val elapsedMs = startedAt.elapsedNow().inWholeMilliseconds
            val peersSnapshot = kit.peers.value
            val visiblePeers = peersSnapshot.mapNotNull { peer ->
                val matches = peer.hasFreshAdvertisement(kit, discoveryStartedAtEpochMillis) &&
                    peer.matchesJoinAdvertisement(effectiveConfig) &&
                    (selectedGameRoom == null || selectedGameRoom.matches(peer)) &&
                    (selectedPartyRoom == null || selectedPartyRoom.matches(peer)) &&
                    (pinnedTag == null || advertisedRoomTag(peer.name) == pinnedTag)
                if (matches) peer to peer.endpointVersion() else null
            }
            if (lastVisibleCount != visiblePeers.size) {
                lastVisibleCount = visiblePeers.size
                diagnostics.event(
                    P2pDiagnosticEventName.DISCOVERY_CANDIDATES,
                    P2pDiagnosticRole.PEER,
                    count = diagnosticCount(visiblePeers.size),
                )
            }
            scheduler.update(
                visiblePeers.map { (peer, version) -> DiscoveryCandidate(peer.id.value, version) },
                nowMs = elapsedMs,
            )
            val scheduledAttempt = scheduler.next(elapsedMs)
            if (scheduledAttempt == null) {
                val remainingMs = joinTimeoutMs - elapsedMs
                val wakeDelayMs = minOf(
                    scheduler.nextWakeDelayMs(elapsedMs),
                    DISCOVERY_REFRESH_POLL_MS,
                    remainingMs,
                ).coerceAtLeast(1L)
                awaitNextPeerOrWakeup(kit, peersSnapshot, discoveryWakeup, wakeDelayMs)
                continue
            }
            val candidate = scheduledAttempt.candidate
            val hostPeer = visiblePeers.firstOrNull { (peer, version) ->
                peer.id.value == candidate.key && version == candidate.endpointVersion
            }?.first
            if (hostPeer == null) {
                scheduler.recordResult(
                    scheduledAttempt,
                    DiscoveryAttemptResult.TransientFailure,
                    elapsedMs,
                )
                continue
            }
            val remainingDialBudgetMs = scheduledAttempt.deadlineAtMs -
                startedAt.elapsedNow().inWholeMilliseconds
            if (remainingDialBudgetMs <= 0L) {
                scheduler.recordResult(
                    scheduledAttempt,
                    DiscoveryAttemptResult.TransientFailure,
                    startedAt.elapsedNow().inWholeMilliseconds,
                )
                continue
            }
            diagnostics.event(
                P2pDiagnosticEventName.DISCOVERY_ATTEMPTED,
                P2pDiagnosticRole.PEER,
            )
            val session = try {
                withTimeoutOrNull(remainingDialBudgetMs) {
                    if (pinnedFingerprint == null) kit.connect(hostPeer) else kit.connect(hostPeer, pinnedFingerprint)
                }
            } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                failure.rethrowIfCancellation()
                null
            }
            if (session == null) {
                diagnostics.event(
                    P2pDiagnosticEventName.DISCOVERY_ATTEMPTED,
                    P2pDiagnosticRole.PEER,
                    P2pDiagnosticResult.FAILURE,
                    P2pDiagnosticReason.TRANSPORT,
                )
                scheduler.recordResult(
                    scheduledAttempt,
                    DiscoveryAttemptResult.TransientFailure,
                    startedAt.elapsedNow().inWholeMilliseconds,
                )
                continue
            }
            if (pinnedFingerprint != null && !session.matchesPinnedHost(hostPeer, pinnedFingerprint)) {
                attemptCleanup(diagnostics, P2pDiagnosticRole.PEER) { session.close() }
                scheduler.recordResult(
                    scheduledAttempt,
                    DiscoveryAttemptResult.WrongRoom,
                    startedAt.elapsedNow().inWholeMilliseconds,
                )
                continue
            }
            // A completed authenticated P2pKit connection is stronger
            // evidence than any permission preflight Apple makes public.
            _localNetworkAccess.value = LocalNetworkAccess.Operational
            diagnostics.event(
                P2pDiagnosticEventName.CONNECTION_SECURE,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.SUCCESS,
            )
            val remainingFirstResponseBudgetMs = joinTimeoutMs -
                startedAt.elapsedNow().inWholeMilliseconds
            if (remainingFirstResponseBudgetMs <= 0L) {
                attemptCleanup(diagnostics, P2pDiagnosticRole.PEER) { session.close() }
                break
            }
            when (
                val admission = awaitAdmission(
                    session = session,
                    hostPeer = hostPeer,
                    config = effectiveConfig,
                    selfPlayerId = PlayerId(kit.localPeerId.value),
                    firstResponseTimeoutMs = minOf(
                        FIRST_ADMISSION_RESPONSE_TIMEOUT_MS,
                        remainingFirstResponseBudgetMs,
                    ),
                )
            ) {
                is AdmissionOutcome.Accepted -> {
                    kit.stopDiscovery()
                    val lifecycleRegistrationId = SecureIds.id128()
                    val peerRoom = PeerP2pRoom(
                        kit = kit,
                        session = session,
                        hostPeer = hostPeer,
                        roomCode = effectiveConfig.code,
                        initialCredential = admission.credential,
                        credentialStore = credentialStore,
                        resumeConnector = { credential ->
                            resumeConnectionDetailed(kit, credential)
                        },
                        scope = scope,
                        codec = codec,
                        diagnostics = diagnostics,
                        onClosed = { roomClosed(lifecycleRegistrationId) },
                        hostDisplayName = admission.hostDisplayName,
                    )
                    onOpeningRoom(peerRoom)
                    if (!peerRoom.finishInitialAdmissionHandoff(admission.credential)) {
                        result = Result.Failure(
                            NetError.TransportFailure("admission handoff failed"),
                        )
                    } else {
                        registerLifecycleRoom(lifecycleRegistrationId, peerRoom)
                        result = Result.Success(peerRoom)
                    }
                }
                is AdmissionOutcome.Rejected -> {
                    attemptCleanup(diagnostics, P2pDiagnosticRole.PEER) { session.close() }
                    when (admission.reason) {
                        AdmissionRejection.WrongCode -> scheduler.recordResult(
                            scheduledAttempt,
                            DiscoveryAttemptResult.WrongRoom,
                            startedAt.elapsedNow().inWholeMilliseconds,
                        )
                        AdmissionRejection.IncompatibleProtocol -> scheduler.recordResult(
                            scheduledAttempt,
                            DiscoveryAttemptResult.IncompatibleProtocol,
                            startedAt.elapsedNow().inWholeMilliseconds,
                        )
                        else -> result = Result.Failure(admission.reason.toNetError())
                    }
                }
                is AdmissionOutcome.TransientFailure -> {
                    attemptCleanup(diagnostics, P2pDiagnosticRole.PEER) { session.close() }
                    scheduler.recordResult(
                        scheduledAttempt,
                        DiscoveryAttemptResult.TransientFailure,
                        startedAt.elapsedNow().inWholeMilliseconds,
                    )
                }
                is AdmissionOutcome.Failed -> {
                    attemptCleanup(diagnostics, P2pDiagnosticRole.PEER) { session.close() }
                    result = Result.Failure(admission.error)
                }
            }
        }
        return result ?: Result.Failure(scheduler.finalError().toNetError())
    }

    private suspend fun awaitNextPeerOrWakeup(
        kit: P2pKit,
        peersSnapshot: List<Peer>,
        wakeup: Channel<Unit>,
        wakeDelayMs: Long,
    ) {
        withTimeoutOrNull(wakeDelayMs) {
            merge(
                kit.peers.filter { it != peersSnapshot }.map { Unit },
                wakeup.receiveAsFlow(),
            ).first()
        }
    }

    override suspend fun resumableSession(): Result<ResumableSessionInfo?, NetError> = resumableSummary { observed ->
        val credential = observed.credential
        if (credential.partyId != null) return@resumableSummary Result.Success(null)
        val gameId = credential.gameId?.let(::GameId)
            ?: return@resumableSummary Result.Failure(NetError.IncompatibleProtocol)
        val gameVersion = credential.gameVersion
            ?: return@resumableSummary Result.Failure(NetError.IncompatibleProtocol)
        Result.Success(ResumableSessionInfo(
            gameId, gameVersion, credential.displayName, credential.expiresAtEpochMillis, observed.selection,
        ))
    }

    override suspend fun resumablePartySession(): Result<ResumablePartySessionInfo?, NetError> =
        resumableSummary { observed ->
            val credential = observed.credential
            Result.Success(credential.partyId?.let { id ->
                ResumablePartySessionInfo(id, credential.displayName, credential.expiresAtEpochMillis, observed.selection)
            })
        }

    private suspend fun <T> resumableSummary(
        summarize: (SelectedResumeCredential) -> Result<T?, NetError>,
    ): Result<T?, NetError> = when (val loaded = credentialStore.loadSelectedResumeCandidate()) {
        is Result.Failure -> Result.Failure(NetError.SecureStorageUnavailable)
        is Result.Success -> {
            val observed = loaded.data ?: return Result.Success(null)
            val credential = observed.credential
            if (credential.expiresAtEpochMillis > nowMillis()) {
                summarize(observed)
            } else {
                when (invalidateStoredCredential(credential, P2pDiagnosticReason.LIFECYCLE)) {
                    is Result.Success -> Result.Success(null)
                    is Result.Failure -> Result.Failure(NetError.SecureStorageUnavailable)
                }
            }
        }
    }

    override suspend fun discardResumableSession(
        selection: ResumableSessionSelection,
    ): Result<Unit, NetError> {
        if (selection !is CredentialDeletionSelection) {
            return Result.Failure(NetError.SecureStorageUnavailable)
        }
        val invalidated = try {
            credentialStore.invalidateSelection(selection)
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            return Result.Failure(NetError.SecureStorageUnavailable)
        }
        return when (val result = invalidated) {
            is Result.Failure -> Result.Failure(NetError.SecureStorageUnavailable)
            is Result.Success -> when (result.data) {
                CredentialInvalidationResult.Invalidated -> Result.Success(Unit)
                CredentialInvalidationResult.NotOwned -> Result.Failure(NetError.SecureStorageUnavailable)
            }
        }
    }

    override suspend fun discardResumableMembership(
        selection: ResumableSessionSelection,
    ): Result<Unit, NetError> {
        if (selection !is CredentialDeletionSelection) return Result.Failure(NetError.SecureStorageUnavailable)
        val invalidated = try {
            credentialStore.invalidateSelectedMembership(selection)
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            return Result.Failure(NetError.SecureStorageUnavailable)
        }
        return when (invalidated) {
            is Result.Success -> Result.Success(Unit)
            is Result.Failure -> Result.Failure(NetError.SecureStorageUnavailable)
        }
    }

    override suspend fun discardResumableSession(): Result<Unit, NetError> {
        val credential = when (val loaded = credentialStore.loadResumeCandidate()) {
            is Result.Failure -> return Result.Failure(NetError.SecureStorageUnavailable)
            is Result.Success -> loaded.data ?: return Result.Success(Unit)
        }
        val invalidated = try {
            credentialStore.invalidateMembershipOwned(credential)
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            diagnostics.event(
                P2pDiagnosticEventName.CREDENTIAL_INVALIDATION_FAILED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.FAILURE,
                P2pDiagnosticReason.INTERNAL,
            )
            return Result.Failure(NetError.SecureStorageUnavailable)
        }
        return when (invalidated) {
            is Result.Success -> {
                diagnostics.event(
                    P2pDiagnosticEventName.CREDENTIAL_INVALIDATED,
                    P2pDiagnosticRole.PEER,
                    if (invalidated.data == CredentialInvalidationResult.Invalidated) {
                        P2pDiagnosticResult.SUCCESS
                    } else {
                        P2pDiagnosticResult.DUPLICATE
                    },
                    P2pDiagnosticReason.SESSION_ENDED,
                )
                Result.Success(Unit)
            }
            is Result.Failure -> {
                diagnostics.event(
                    P2pDiagnosticEventName.CREDENTIAL_INVALIDATION_FAILED,
                    P2pDiagnosticRole.PEER,
                    P2pDiagnosticResult.FAILURE,
                    P2pDiagnosticReason.INTERNAL,
                )
                Result.Failure(NetError.SecureStorageUnavailable)
            }
        }
    }

    override suspend fun resumeLastSession(): Result<LocalRoom, NetError> = resumeMembership(null)

    override suspend fun resumeLastSession(
        expectedGameProtocol: HostedGameProtocol,
    ): Result<LocalRoom, NetError> = resumeMembership(expectedGameProtocol)

    override suspend fun resumeLastSession(
        expectedGameProtocol: HostedGameProtocol,
        selection: ResumableSessionSelection,
    ): Result<LocalRoom, NetError> {
        if (selection !is CredentialDeletionSelection) return Result.Failure(NetError.NotConnected)
        return resumeMembership(expectedGameProtocol, selection)
    }

    override suspend fun resumeParty(
        expectedPartyId: PartyId,
        selection: ResumableSessionSelection,
    ): Result<LocalRoom, NetError> {
        if (selection !is CredentialDeletionSelection) return Result.Failure(NetError.NotConnected)
        return resumeMembership(null, selection, expectedPartyId)
    }

    private fun CredentialStoreError.resumeLoadError(): NetError =
        if (this == CredentialStoreError.TransactionMismatch) NetError.NotConnected else NetError.SecureStorageUnavailable

    @Suppress("LongMethod") // One transactional resume path owns kit cleanup on every exit.
    private suspend fun resumeMembership(
        expectedGameProtocol: HostedGameProtocol?,
        selection: CredentialDeletionSelection? = null,
        expectedPartyId: PartyId? = null,
    ): Result<LocalRoom, NetError> {
        val credential = when (val loaded = credentialStore.loadResumeCandidate(selection)) {
            is Result.Failure -> return Result.Failure(loaded.error.resumeLoadError())
            is Result.Success -> loaded.data ?: return Result.Failure(NetError.NotConnected)
        }
        if (!credential.matchesResumeTarget(expectedGameProtocol, expectedPartyId)) {
            return Result.Failure(NetError.IncompatibleProtocol)
        }
        if (credential.expiresAtEpochMillis <= nowMillis()) {
            if (
                invalidateStoredCredential(
                    credential,
                    P2pDiagnosticReason.LIFECYCLE,
                ) is Result.Failure
            ) {
                return Result.Failure(NetError.SecureStorageUnavailable)
            }
            diagnostics.event(
                P2pDiagnosticEventName.LIFECYCLE_EXPIRED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.REJECTED,
                P2pDiagnosticReason.LIFECYCLE,
            )
            return Result.Failure(NetError.RejoinExpired)
        }
        diagnostics.event(
            P2pDiagnosticEventName.LIFECYCLE_RESUME_STARTED,
            P2pDiagnosticRole.PEER,
        )
        markLocalNetworkAttempting()
        val kit = try {
            kitFactory.createKit(appId = appId, deviceName = credential.displayName)
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            recordLocalNetworkFailure(failure)
            diagnostics.event(
                P2pDiagnosticEventName.SESSION_CREATE_FAILED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.FAILURE,
                failure.toDiagnosticReason(),
            )
            return Result.Failure(
                NetError.TransportFailure("resume initialization failed"),
            )
        }
        try {
            var initializationComplete = false
            try {
                kit.start()
                initializationComplete = true
            } finally {
                if (!initializationComplete) kit.stopAfterFailure(diagnostics)
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            recordLocalNetworkFailure(failure)
            diagnostics.event(
                P2pDiagnosticEventName.SESSION_CREATE_FAILED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.FAILURE,
                failure.toDiagnosticReason(),
            )
            return Result.Failure(
                NetError.TransportFailure("resume initialization failed"),
            )
        }
        var openingRoom: PeerP2pRoom? = null
        var keepKitRunning = false
        return try {
            when (val resumed = resumeConnectionDetailed(kit, credential)) {
                is Result.Failure -> {
                    val resumeError = resumed.error.error
                    recordLocalNetworkFailure()
                    if (resumed.error.invalidatesCredential) {
                        val reason = if (resumeError == NetError.Unauthorized) {
                            P2pDiagnosticReason.UNAUTHORIZED
                        } else {
                            P2pDiagnosticReason.LIFECYCLE
                        }
                        if (invalidateStoredCredential(credential, reason) is Result.Failure) {
                            return Result.Failure(NetError.SecureStorageUnavailable)
                        }
                    }
                    diagnostics.event(
                        if (resumeError == NetError.RejoinExpired) {
                            P2pDiagnosticEventName.LIFECYCLE_EXPIRED
                        } else {
                            P2pDiagnosticEventName.SESSION_CREATE_FAILED
                        },
                        P2pDiagnosticRole.PEER,
                        resumeError.toDiagnosticResult(),
                        resumeError.toDiagnosticReason(),
                    )
                    Result.Failure(resumeError)
                }
                is Result.Success -> {
                    val lifecycleRegistrationId = SecureIds.id128()
                    val room = PeerP2pRoom(
                        kit = kit,
                        session = resumed.data.session,
                        hostPeer = resumed.data.hostPeer,
                        roomCode = resumed.data.credential.roomCode,
                        scope = scope,
                        codec = codec,
                        diagnostics = diagnostics,
                        initialCredential = resumed.data.credential,
                        credentialStore = credentialStore,
                        resumeConnector = { next -> resumeConnectionDetailed(kit, next) },
                        onClosed = { roomClosed(lifecycleRegistrationId) },
                        hostDisplayName = resumed.data.hostDisplayName,
                    )
                    openingRoom = room
                    if (!room.finishInitialResumeHandoff(resumed.data)) {
                        Result.Failure(NetError.TransportFailure("resume handoff failed"))
                    } else {
                        registerLifecycleRoom(lifecycleRegistrationId, room)
                        diagnostics.event(
                            P2pDiagnosticEventName.LIFECYCLE_RESUMED,
                            P2pDiagnosticRole.PEER,
                            P2pDiagnosticResult.SUCCESS,
                        )
                        keepKitRunning = true
                        Result.Success(room)
                    }
                }
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            recordLocalNetworkFailure(failure)
            diagnostics.event(
                P2pDiagnosticEventName.SESSION_CREATE_FAILED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.FAILURE,
                failure.toDiagnosticReason(),
            )
            Result.Failure(NetError.TransportFailure("resume failed"))
        } finally {
            if (!keepKitRunning) kit.closeUnreturnedPeerRoom(openingRoom, diagnostics)
        }
    }

    /** Invalidates one loaded capability without allowing a stale caller to clear a replacement. */
    private suspend fun invalidateStoredCredential(
        credential: ResumableSessionCredential,
        reason: P2pDiagnosticReason,
    ): Result<CredentialInvalidationResult, NetError> {
        val invalidated = try {
            credentialStore.invalidateOwned(credential)
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            diagnostics.event(
                P2pDiagnosticEventName.CREDENTIAL_INVALIDATION_FAILED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.FAILURE,
                P2pDiagnosticReason.INTERNAL,
            )
            return Result.Failure(NetError.SecureStorageUnavailable)
        }
        return when (invalidated) {
            is Result.Success -> {
                diagnostics.event(
                    P2pDiagnosticEventName.CREDENTIAL_INVALIDATED,
                    P2pDiagnosticRole.PEER,
                    if (invalidated.data == CredentialInvalidationResult.Invalidated) {
                        P2pDiagnosticResult.SUCCESS
                    } else {
                        P2pDiagnosticResult.DUPLICATE
                    },
                    reason,
                )
                invalidated
            }
            is Result.Failure -> {
                diagnostics.event(
                    P2pDiagnosticEventName.CREDENTIAL_INVALIDATION_FAILED,
                    P2pDiagnosticRole.PEER,
                    P2pDiagnosticResult.FAILURE,
                    P2pDiagnosticReason.INTERNAL,
                )
                Result.Failure(NetError.SecureStorageUnavailable)
            }
        }
    }

    private sealed interface AdmissionOutcome {
        data class Accepted(
            val credential: ResumableSessionCredential,
            val hostDisplayName: String,
        ) : AdmissionOutcome
        data class Rejected(val reason: AdmissionRejection) : AdmissionOutcome
        data class TransientFailure(val error: NetError) : AdmissionOutcome
        data class Failed(val error: NetError) : AdmissionOutcome
    }

    private fun CoroutineScope.launchHandshakeCollector(
        session: P2pSession,
        responses: Channel<HostMessage>,
        accept: (HostMessage) -> Boolean,
    ): Job = launch(start = CoroutineStart.UNDISPATCHED) {
        session.incoming
            .filterIsInstance<P2pMessage.Binary>()
            .collect { frame ->
                if (frame.bytes.size > MAX_ROOM_FRAME_BYTES) return@collect
                val decoded = try {
                    codec.decode(frame.bytes)
                } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                    failure.rethrowIfCancellation()
                    return@collect
                } as? HostMessage ?: return@collect
                if (accept(decoded)) responses.send(decoded)
            }
    }

    private fun CoroutineScope.launchTerminalStateWatcher(
        session: P2pSession,
        responses: Channel<HostMessage>,
    ): Job = launch(start = CoroutineStart.UNDISPATCHED) {
        session.state.first {
            it == ConnectionState.Closed || it == ConnectionState.Failed
        }
        delay(TERMINAL_RESPONSE_FLUSH_MS)
        responses.close()
    }

    private fun isAdmissionHandshakeMessage(message: HostMessage): Boolean = when (message) {
        is HostMessage.AdmissionOffered,
        is HostMessage.AdmissionPending,
        is HostMessage.AdmissionCommitted,
        is HostMessage.AdmissionRejected,
        is HostMessage.AdmissionAccepted -> true
        else -> false
    }

    private fun isResumeHandshakeMessage(message: HostMessage): Boolean = when (message) {
        is HostMessage.ResumeOffered,
        is HostMessage.ResumeCommitted,
        is HostMessage.AdmissionRejected -> true
        else -> false
    }

    @Suppress(
        "LongMethod",
        // Intentional one-way compatibility: a protocol-0 acceptance receives
        // an explicit IncompatibleProtocol result instead of timing out.
        "DEPRECATION",
    )
    private suspend fun awaitAdmission(
        session: P2pSession,
        hostPeer: Peer,
        config: JoinConfig,
        selfPlayerId: PlayerId,
        firstResponseTimeoutMs: Long,
    ): AdmissionOutcome = coroutineScope {
        val expectedGameProtocol = config.expectedGameProtocol
        val expectedRoomId = config.expectedRoomId
        val party = config.party
        val responses = Channel<HostMessage>(capacity = 8)
        val collector = launchHandshakeCollector(session, responses, ::isAdmissionHandshakeMessage)
        val stateWatcher = launchTerminalStateWatcher(session, responses)
        var stagedOfferId: String? = null
        var committedCredential = false
        var confirmationSent = false
        try {
            val first = sendUntilResponse(
                session = session,
                responses = responses,
                message = PeerMessage.AdmissionRequest(
                    protocol = if (party == null) ProtocolVersion() else PARTY_WIRE_VERSION,
                    actor = selfPlayerId,
                    roomCode = config.code,
                    displayName = config.displayName,
                    expectedGame = expectedGameProtocol?.toGameProtocolRef(),
                    expectedRoomId = expectedRoomId,
                    party = party,
                ),
                timeoutMs = firstResponseTimeoutMs,
                accepts = { response ->
                    when (response) {
                        is HostMessage.AdmissionPending ->
                            response.playerId == selfPlayerId
                        is HostMessage.AdmissionOffered ->
                            response.offer.playerId == selfPlayerId
                        is HostMessage.AdmissionAccepted ->
                            response.playerId == selfPlayerId
                        // Rejections are terminal for this physical session:
                        // the host flushes the frame and immediately closes it.
                        is HostMessage.AdmissionRejected -> true
                        else -> false
                    }
                },
            ) ?: return@coroutineScope AdmissionOutcome.TransientFailure(NetError.Timeout)
            val pending = first as? HostMessage.AdmissionPending
            val decision = if (pending != null) {
                pending.validateLobby(expectedGameProtocol, expectedRoomId, party)?.let {
                    return@coroutineScope AdmissionOutcome.Failed(it)
                }
                val window = minOf(pending.approvalWindowMillis ?: HOST_APPROVAL_TIMEOUT_MS, HOST_APPROVAL_TIMEOUT_MS)
                pending.lobby?.let {
                    config.onApprovalPending?.invoke(ApprovalWait(it, TimeSource.Monotonic.markNow() + window.milliseconds))
                }
                val decisionFromWait = try {
                    withTimeoutOrNull(window) {
                        responses.receiveMatching { response ->
                            when (response) {
                                is HostMessage.AdmissionOffered ->
                                    response.offer.playerId == selfPlayerId
                                is HostMessage.AdmissionAccepted ->
                                    response.playerId == selfPlayerId
                                is HostMessage.AdmissionRejected -> true
                                // AdmissionPending is a duplicate of the current
                                // phase; AdmissionCommitted belongs to a later
                                // offer/generation and must not poison this wait.
                                else -> false
                            }
                        }
                    }
                } catch (_: ClosedReceiveChannelException) {
                    return@coroutineScope AdmissionOutcome.Failed(NetError.NotConnected)
                }
                decisionFromWait ?: return@coroutineScope AdmissionOutcome.Failed(NetError.Timeout)
            } else {
                first
            }
            when (decision) {
                is HostMessage.AdmissionRejected -> AdmissionOutcome.Rejected(decision.reason)
                is HostMessage.AdmissionAccepted ->
                    AdmissionOutcome.Rejected(AdmissionRejection.IncompatibleProtocol)
                is HostMessage.AdmissionOffered -> {
                    val hostDisplayName = decision.hostDisplayName
                    if (!hostDisplayName.isCanonicalDisplayName()) {
                        return@coroutineScope AdmissionOutcome.Rejected(
                            AdmissionRejection.InvalidCredential,
                        )
                    }
                    val credential = decision.offer.toStoredCredentialOrNull(
                        session = session,
                        hostPeer = hostPeer,
                        roomCode = config.code,
                        displayName = config.displayName,
                        selfPlayerId = selfPlayerId,
                    ) ?: return@coroutineScope AdmissionOutcome.Rejected(
                        AdmissionRejection.InvalidCredential,
                    )
                    // The encrypted offer identifies the authoritative game. Reject
                    // before staging secrets or confirming membership: discovery text
                    // is not authority and waiting for SessionStarting is too late.
                    decision.validateOfferedLobby(pending?.lobby, expectedGameProtocol, expectedRoomId, party)?.let {
                        return@coroutineScope AdmissionOutcome.Failed(it)
                    }
                    stagedOfferId = credential.offerId
                    when (credentialStore.stage(credential)) {
                        is Result.Failure ->
                            return@coroutineScope AdmissionOutcome.Failed(
                                NetError.SecureStorageUnavailable,
                            )
                        is Result.Success -> Unit
                    }
                    val committed = sendUntilResponse(
                        session = session,
                        responses = responses,
                        message = PeerMessage.AdmissionConfirmed(
                            actor = selfPlayerId,
                            offerId = credential.offerId,
                            generation = credential.generation,
                        ),
                        timeoutMs = ADMISSION_CONFIRM_TIMEOUT_MS,
                        onSent = { confirmationSent = true },
                        accepts = { response ->
                            when (response) {
                                is HostMessage.AdmissionCommitted ->
                                    response.matches(selfPlayerId, credential)
                                // The rejection has no correlation fields in the
                                // current wire schema, but is terminal and is
                                // followed by closure of this physical session.
                                is HostMessage.AdmissionRejected -> true
                                else -> false
                            }
                        },
                    ) ?: run {
                        if (!confirmationSent) {
                            credentialStore.discardPending(credential.offerId)
                            stagedOfferId = null
                        }
                        return@coroutineScope AdmissionOutcome.Failed(NetError.Timeout)
                    }
                    when (committed) {
                        is HostMessage.AdmissionRejected -> {
                            credentialStore.discardPending(credential.offerId)
                            stagedOfferId = null
                            AdmissionOutcome.Rejected(committed.reason)
                        }
                        is HostMessage.AdmissionCommitted -> {
                            if (!committed.matches(selfPlayerId, credential)) {
                                credentialStore.discardPending(credential.offerId)
                                stagedOfferId = null
                                AdmissionOutcome.Rejected(AdmissionRejection.InvalidCredential)
                            } else if (
                                credentialStore.commit(
                                    credential.offerId,
                                    credential.generation,
                                ) is Result.Failure
                            ) {
                                AdmissionOutcome.Failed(NetError.SecureStorageUnavailable)
                            } else {
                                committedCredential = true
                                AdmissionOutcome.Accepted(credential, hostDisplayName)
                            }
                        }
                        else -> AdmissionOutcome.Rejected(AdmissionRejection.InvalidCredential)
                    }
                }
                else -> AdmissionOutcome.Rejected(AdmissionRejection.InvalidCredential)
            }
        } finally {
            withContext(NonCancellable) {
                stateWatcher.cancel()
                attemptCleanup(
                    diagnostics,
                    P2pDiagnosticRole.PEER,
                    preserveCancellation = false,
                ) { collector.cancelAndJoin() }
                responses.close()
                val pendingOffer = stagedOfferId
                // Once AdmissionConfirmed has been transmitted, the host may have
                // committed generation-1 membership. Retain the staged pending
                // credential so recovery can resume rather than stranding a ghost seat.
                if (pendingOffer != null && !committedCredential && !confirmationSent) {
                    attemptCleanup(
                        diagnostics,
                        P2pDiagnosticRole.PEER,
                        preserveCancellation = false,
                    ) { credentialStore.discardPending(pendingOffer) }
                }
            }
        }
    }

    private suspend fun sendUntilResponse(
        session: P2pSession,
        responses: Channel<HostMessage>,
        message: PeerMessage,
        timeoutMs: Long,
        onSent: () -> Unit = {},
        accepts: (HostMessage) -> Boolean,
    ): HostMessage? {
        val bytes = codec.encode(message)
        check(bytes.size <= MAX_ROOM_FRAME_BYTES)
        val payload = P2pMessage.Binary(bytes)
        return withTimeoutOrNull(timeoutMs) {
            var response: HostMessage? = null
            while (response == null) {
                try {
                    session.send(payload)
                    onSent()
                } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                    failure.rethrowIfCancellation()
                    return@withTimeoutOrNull null
                }
                response = try {
                    withTimeoutOrNull(ADMISSION_RETRY_MS) {
                        responses.receiveMatching(accepts)
                    }
                } catch (_: ClosedReceiveChannelException) {
                    return@withTimeoutOrNull null
                }
            }
            response
        }
    }

    private suspend inline fun Channel<HostMessage>.receiveMatching(
        crossinline accepts: (HostMessage) -> Boolean,
    ): HostMessage {
        while (true) {
            val response = receive()
            if (accepts(response)) return response
        }
    }

    /**
     * Replaces a terminal physical connection without changing logical player
     * identity. Discovery is used only to locate the recorded host peer id;
     * the connection is cryptographically pinned to the fingerprint captured
     * during initial admission.
     */
    private suspend fun resumeConnectionDetailed(
        kit: P2pKit,
        credential: ResumableSessionCredential,
    ): Result<ResumedPeerConnection, ResumeConnectionFailure> {
        if (credential.expiresAtEpochMillis <= nowMillis()) {
            return Result.Failure(
                ResumeConnectionFailure(NetError.RejoinExpired, invalidatesCredential = true),
            )
        }
        val expectedFingerprint = try {
            PeerFingerprint(credential.hostFingerprint)
        } catch (_: IllegalArgumentException) {
            return Result.Failure(
                ResumeConnectionFailure(NetError.Unauthorized, invalidatesCredential = true),
            )
        }
        val discoveryStartedAtEpochMillis = nowMillis()
        val wakeup = Channel<Unit>(Channel.CONFLATED)
        val remainingTimeoutMs = (credential.expiresAtEpochMillis - discoveryStartedAtEpochMillis)
            .coerceIn(1L, REJOIN_GRACE_MS)
        return try {
            kit.startDiscovery()
            diagnostics.event(P2pDiagnosticEventName.DISCOVERY_STARTED, P2pDiagnosticRole.PEER)
            withDiscoveryRecoveryWatchers(kit, wakeup) {
                try {
                    withTimeoutOrNull(remainingTimeoutMs) {
                        runResumeDiscoveryLoop(
                            kit = kit,
                            credential = credential,
                            expectedFingerprint = expectedFingerprint,
                            discoveryStartedAtEpochMillis = discoveryStartedAtEpochMillis,
                            wakeup = wakeup,
                        )
                    } ?: Result.Failure(ResumeConnectionFailure(NetError.Timeout))
                } finally {
                    wakeup.close()
                }
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            Result.Failure(
                ResumeConnectionFailure(
                    NetError.TransportFailure("resume failed"),
                ),
            )
        } finally {
            withContext(NonCancellable) {
                attemptCleanup(
                    diagnostics,
                    P2pDiagnosticRole.PEER,
                    preserveCancellation = false,
                ) { kit.stopDiscovery() }
            }
        }
    }

    private suspend fun <T> withDiscoveryRecoveryWatchers(
        kit: P2pKit,
        wakeup: Channel<Unit>? = null,
        block: suspend () -> T,
    ): T = coroutineScope {
        val watchers = launchDiscoveryRecoveryWatchers(kit, wakeup)
        try {
            block()
        } finally {
            watchers.forEach(Job::cancel)
        }
    }

    private fun CoroutineScope.launchDiscoveryRecoveryWatchers(
        kit: P2pKit,
        wakeup: Channel<Unit>? = null,
    ): List<Job> = listOf(
        launch {
            kit.networkPathStatus.drop(1).collect { status ->
                if (status == NetworkPathStatus.Satisfied) {
                    attemptCleanup(diagnostics, P2pDiagnosticRole.PEER) { kit.stopDiscovery() }
                    attemptCleanup(diagnostics, P2pDiagnosticRole.PEER) { kit.startDiscovery() }
                    wakeup?.trySend(Unit)
                }
            }
        },
        launch {
            kit.discoveryState.drop(1).collect { state ->
                if (state is FeatureState.Failed || state is FeatureState.Idle) {
                    attemptCleanup(diagnostics, P2pDiagnosticRole.PEER) { kit.startDiscovery() }
                    wakeup?.trySend(Unit)
                }
            }
        },
    )

    private suspend fun runResumeDiscoveryLoop(
        kit: P2pKit,
        credential: ResumableSessionCredential,
        expectedFingerprint: PeerFingerprint,
        discoveryStartedAtEpochMillis: Long,
        wakeup: Channel<Unit>,
    ): Result<ResumedPeerConnection, ResumeConnectionFailure> {
        var retryBackoffMs = ADMISSION_RETRY_MS
        while (true) {
            // P2pKit updates lastSeen on heartbeats without emitting an unchanged peers list.
            val hostPeer = withTimeoutOrNull(RESUME_HEARTBEAT_RECHECK_MS) {
                kit.peers.mapNotNull { peers ->
                    peers.firstOrNull { peer ->
                        peer.id.value == credential.hostPeerId &&
                            peer.matchesResumeAdvertisement(
                                kit,
                                discoveryStartedAtEpochMillis,
                                credential.partyId,
                            )
                    }
                }.first()
            } ?: continue
            val attempt = attemptSingleResume(kit, hostPeer, expectedFingerprint, credential)
            if (attempt != null) return attempt
            if (withTimeoutOrNull(retryBackoffMs) { wakeup.receiveCatching().isClosed } == true) {
                return Result.Failure(ResumeConnectionFailure(NetError.Timeout))
            }
            retryBackoffMs = (retryBackoffMs * 2L).coerceAtMost(MAX_RESUME_BACKOFF_MS)
        }
    }

    private suspend fun attemptSingleResume(
        kit: P2pKit,
        hostPeer: Peer,
        expectedFingerprint: PeerFingerprint,
        credential: ResumableSessionCredential,
    ): Result<ResumedPeerConnection, ResumeConnectionFailure>? {
        val session = try {
            diagnostics.event(P2pDiagnosticEventName.DISCOVERY_ATTEMPTED, P2pDiagnosticRole.PEER)
            withTimeoutOrNull(DIAL_AND_HANDSHAKE_TIMEOUT_MS) {
                kit.connect(hostPeer, expectedFingerprint)
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            null
        } ?: return null
        _localNetworkAccess.value = LocalNetworkAccess.Operational
        val identityMatches = session.peer.id == hostPeer.id &&
            session.peerIdentity.peerId == hostPeer.id &&
            session.peerIdentity.fingerprint == expectedFingerprint
        if (!identityMatches) {
            attemptCleanup(diagnostics, P2pDiagnosticRole.PEER) { session.close() }
            return Result.Failure(ResumeConnectionFailure(NetError.Unauthorized))
        }
        diagnostics.event(
            P2pDiagnosticEventName.CONNECTION_SECURE,
            P2pDiagnosticRole.PEER,
            P2pDiagnosticResult.SUCCESS,
        )
        val resumed = try {
            awaitResume(session, hostPeer, credential)
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            Result.Failure(NetError.TransportFailure("resume handshake failed"))
        }
        if (resumed is Result.Success) return resumed
        attemptCleanup(diagnostics, P2pDiagnosticRole.PEER) { session.close() }
        val error = (resumed as Result.Failure).error
        val isTerminal = error == NetError.Unauthorized ||
            error == NetError.RejoinExpired ||
            error == NetError.IncompatibleProtocol ||
            error == NetError.AlreadyConnected
        return if (isTerminal) {
            Result.Failure(
                ResumeConnectionFailure(
                    error = error,
                    invalidatesCredential = error == NetError.Unauthorized || error == NetError.RejoinExpired,
                ),
            )
        } else {
            null
        }
    }

    @Suppress("LongMethod") // Ordered credential rotation handshake with rollback at each boundary.
    private suspend fun awaitResume(
        session: P2pSession,
        hostPeer: Peer,
        credential: ResumableSessionCredential,
    ): Result<ResumedPeerConnection, NetError> = coroutineScope {
        val responses = Channel<HostMessage>(capacity = 8)
        val collector = launchHandshakeCollector(session, responses, ::isResumeHandshakeMessage)
        val stateWatcher = launchTerminalStateWatcher(session, responses)
        var stagedOfferId: String? = null
        var committedCredential = false
        try {
            val first = sendUntilResponse(
                session = session,
                responses = responses,
                message = credential.toResumeRequest(),
                timeoutMs = FIRST_ADMISSION_RESPONSE_TIMEOUT_MS,
                accepts = { response ->
                    when (response) {
                        is HostMessage.ResumeOffered ->
                            response.offer.playerId.raw == credential.playerId
                        is HostMessage.AdmissionRejected -> true
                        else -> false
                    }
                },
            ) ?: return@coroutineScope Result.Failure(NetError.Timeout)
            if (first is HostMessage.AdmissionRejected) {
                return@coroutineScope Result.Failure(first.reason.toNetError())
            }
            val resumeOffer = first as? HostMessage.ResumeOffered
                ?: return@coroutineScope Result.Failure(NetError.Unauthorized)
            val hostDisplayName = resumeOffer.hostDisplayName
            if (!hostDisplayName.isCanonicalDisplayName()) {
                return@coroutineScope Result.Failure(NetError.Unauthorized)
            }
            val offer = resumeOffer.offer
            val rotated = offer.toRotatedCredentialOrNull(session, hostPeer, credential)
                ?: return@coroutineScope Result.Failure(NetError.Unauthorized)
            stagedOfferId = rotated.offerId
            if (credentialStore.stage(rotated) is Result.Failure) {
                return@coroutineScope Result.Failure(NetError.SecureStorageUnavailable)
            }
            val committed = sendUntilResponse(
                session = session,
                responses = responses,
                message = PeerMessage.ResumeConfirmed(
                    actor = PlayerId(rotated.playerId),
                    offerId = rotated.offerId,
                    generation = rotated.generation,
                ),
                timeoutMs = ADMISSION_CONFIRM_TIMEOUT_MS,
                accepts = { response ->
                    when (response) {
                        is HostMessage.ResumeCommitted ->
                            response.playerId.raw == rotated.playerId &&
                                response.offerId == rotated.offerId &&
                                response.generation == rotated.generation
                        is HostMessage.AdmissionRejected -> true
                        else -> false
                    }
                },
            ) ?: run {
                credentialStore.discardPending(rotated.offerId)
                return@coroutineScope Result.Failure(NetError.Timeout)
            }
            when (committed) {
                is HostMessage.AdmissionRejected -> {
                    credentialStore.discardPending(rotated.offerId)
                    Result.Failure(committed.reason.toNetError())
                }
                is HostMessage.ResumeCommitted -> {
                    if (
                        committed.playerId.raw != rotated.playerId ||
                        committed.offerId != rotated.offerId ||
                        committed.generation != rotated.generation
                    ) {
                        credentialStore.discardPending(rotated.offerId)
                        Result.Failure(NetError.Unauthorized)
                    } else if (
                        credentialStore.commit(rotated.offerId, rotated.generation) is Result.Failure
                    ) {
                        Result.Failure(NetError.SecureStorageUnavailable)
                    } else {
                        committedCredential = true
                        Result.Success(
                            ResumedPeerConnection(
                                session,
                                hostPeer,
                                rotated,
                                hostDisplayName,
                            ),
                        )
                    }
                }
                else -> Result.Failure(NetError.Unauthorized)
            }
        } finally {
            withContext(NonCancellable) {
                stateWatcher.cancel()
                attemptCleanup(
                    diagnostics,
                    P2pDiagnosticRole.PEER,
                    preserveCancellation = false,
                ) { collector.cancelAndJoin() }
                responses.close()
                val pending = stagedOfferId
                if (pending != null && !committedCredential) {
                    // On an interrupted handshake retain the last committed
                    // generation and remove only this staged rotation.
                    attemptCleanup(
                        diagnostics,
                        P2pDiagnosticRole.PEER,
                        preserveCancellation = false,
                    ) { credentialStore.discardPending(pending) }
                }
            }
        }
    }

    private fun ResumableCredentialOffer.toStoredCredentialOrNull(
        session: P2pSession,
        hostPeer: Peer,
        roomCode: String,
        displayName: String,
        selfPlayerId: PlayerId,
    ): ResumableSessionCredential? {
        val authenticatedFingerprint = session.peerIdentity.fingerprint?.value ?: return null
        val gameFieldsMatch = (gameId == null) == (gameVersion == null)
        val playerMatches = playerId == selfPlayerId
        val authenticatedHostMatches = hostPeer.id == session.peer.id &&
            hostPeer.id.value == hostPeerId &&
            authenticatedFingerprint == hostFingerprint
        val offerShapeMatches = generation == INITIAL_CREDENTIAL_GENERATION && gameFieldsMatch
        if (!playerMatches || !authenticatedHostMatches || !offerShapeMatches) {
            return null
        }
        return try {
            ResumableSessionCredential(
                offerId = offerId,
                roomCode = roomCode,
                displayName = displayName,
                playerId = selfPlayerId.raw,
                hostPeerId = hostPeerId,
                hostFingerprint = hostFingerprint,
                secret = secret,
                generation = generation,
                issuedAtEpochMillis = issuedAtEpochMillis,
                expiresAtEpochMillis = expiresAtEpochMillis,
                gameId = gameId,
                gameVersion = gameVersion,
                roomId = roomId,
                partyId = partyId,
            ).requireValid()
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun ResumableCredentialOffer.toRotatedCredentialOrNull(
        session: P2pSession,
        hostPeer: Peer,
        current: ResumableSessionCredential,
    ): ResumableSessionCredential? {
        val authenticatedFingerprint = session.peerIdentity.fingerprint?.value ?: return null
        val playerMatches = playerId.raw == current.playerId
        val authenticatedHostMatches = hostPeer.id == session.peer.id &&
            hostPeer.id.value == current.hostPeerId &&
            authenticatedFingerprint == current.hostFingerprint
        val offeredHostMatches = hostPeerId == current.hostPeerId &&
            hostFingerprint == current.hostFingerprint
        val rotationMatches = generation > current.generation &&
            gameId == current.gameId &&
            gameVersion == current.gameVersion && roomId == current.roomId && partyId == current.partyId
        if (!playerMatches || !authenticatedHostMatches || !offeredHostMatches || !rotationMatches) {
            return null
        }
        return try {
            current.copy(
                offerId = offerId,
                secret = secret,
                generation = generation,
                issuedAtEpochMillis = issuedAtEpochMillis,
                expiresAtEpochMillis = expiresAtEpochMillis,
            ).requireValid()
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun Peer.matchesResumeAdvertisement(
        kit: P2pKit,
        discoveryStartedAtEpochMillis: Long,
        partyId: PartyId?,
    ): Boolean {
        val entry = LobbyAdvertisement.parse(name)
        val scopeMatches = if (partyId != null) {
            entry is LobbyAdvertisement.Entry.PartyRoom && entry.protocol == PARTY_WIRE_VERSION
        } else {
            entry is LobbyAdvertisement.Entry.GameRoom || entry == LobbyAdvertisement.Entry.Legacy
        }
        return scopeMatches && hasFreshAdvertisement(kit, discoveryStartedAtEpochMillis)
    }

    private fun JoinInvitation.matches(config: JoinConfig, normalizedCode: String): Boolean =
        config.discoveredRoom == null && code == normalizedCode && game == config.expectedGameProtocol &&
            (config.expectedRoomId == null || config.expectedRoomId == roomId)

    private fun PartyJoinInvitation.matches(config: JoinConfig, normalizedCode: String): Boolean =
        matchesParty(config) && code == normalizedCode &&
            (config.expectedRoomId == null || config.expectedRoomId == roomId)

    private fun PartyJoinInvitation.matchesParty(config: JoinConfig): Boolean {
        val target = config.party ?: return false
        return target.expectedPartyId == null || target.expectedPartyId == partyId
    }

    private fun P2pSession.matchesPinnedHost(host: Peer, fingerprint: PeerFingerprint): Boolean =
        peer.id == host.id && peerIdentity.peerId == host.id && peerIdentity.fingerprint == fingerprint

    private fun Peer.compatibleGameAdvertisement(game: HostedGameProtocol): LobbyAdvertisement.Entry.GameRoom? =
        (LobbyAdvertisement.parse(name) as? LobbyAdvertisement.Entry.GameRoom)
            ?.takeIf { it.game == game && it.protocol == ProtocolVersion() }

    private fun Peer.matchesJoinAdvertisement(config: JoinConfig): Boolean {
        val game = config.expectedGameProtocol
        val entry = LobbyAdvertisement.parse(name)
        return when {
            config.party != null -> entry is LobbyAdvertisement.Entry.PartyRoom && entry.protocol == PARTY_WIRE_VERSION
            game != null -> entry is LobbyAdvertisement.Entry.GameRoom && entry.game == game && entry.protocol == ProtocolVersion()
            else -> entry == LobbyAdvertisement.Entry.Legacy
        }
    }

    private fun JoinConfig.hasValidTarget(): Boolean {
        val target = party
        return if (target == null) {
            partyInvitation == null && (expectedRoomId == null || expectedGameProtocol != null)
        } else {
            target.isValid() &&
                expectedGameProtocol == null &&
                invitation == null &&
                (partyInvitation == null || discoveredRoom == null)
        }
    }

    private data class NearbyLobbySelection(
        val owner: P2pKitRoomTransport,
        val game: HostedGameProtocol,
        val peerId: PeerId,
        val endpoint: String,
    ) : DiscoveredRoomSelection {
        override fun toString(): String = "NearbyLobbySelection(redacted)"
    }

    private data class NearbyPartySelection(
        val owner: P2pKitRoomTransport,
        val peerId: PeerId,
        val endpoint: String,
    ) : DiscoveredRoomSelection {
        override fun toString(): String = "NearbyPartySelection(redacted)"
    }

    private fun NearbyLobbySelection.matches(peer: Peer): Boolean =
        peer.id == peerId && peer.endpointVersion() == endpoint

    private fun NearbyPartySelection.matches(peer: Peer): Boolean =
        peer.id == peerId && peer.endpointVersion() == endpoint

    private fun Peer.hasFreshAdvertisement(kit: P2pKit, discoveryStartedAtEpochMillis: Long): Boolean {
        // The caller always reads kit.peers, so native Lost still removes a
        // candidate immediately. Reject observations already stale at this
        // operation's start, not a current observation merely growing older.
        val seenAt = kit.lastSeen(id)
        if (seenAt == null) {
            return true
        }
        val ageMs = discoveryStartedAtEpochMillis - seenAt
        return ageMs <= peerFreshnessWindowMs
    }

    private fun Peer.endpointVersion(): String = buildString {
        append(name)
        append('|')
        append(platform.name)
        append('|')
        supportedTransports.map { it.name }.sorted().joinTo(this, separator = ",")
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun nowMillis(): Long =
        kotlin.time.Clock.System.now().toEpochMilliseconds()

    private fun hostAdvertisement(game: HostedGameProtocol?, party: HostedPartyProtocol?, restoredTag: String?): String? {
        if (game == null && party == null) return "$P2P_ROOM_PREFIX$deviceName"
        val roomTag = restoredTag ?: SecureIds.randomCharacters(
            length = LobbyAdvertisement.ROOM_TAG_LENGTH,
            alphabet = RoomInputPolicy.ROOM_CODE_ALPHABET,
        )
        return if (party == null) {
            LobbyAdvertisement.encodeGame(checkNotNull(game), roomTag)
        } else {
            LobbyAdvertisement.encodeParty(roomTag, PARTY_WIRE_VERSION)
        }
    }

    private fun advertisedRoomTag(name: String): String? = when (val entry = LobbyAdvertisement.parse(name)) {
        is LobbyAdvertisement.Entry.GameRoom -> entry.roomTag
        is LobbyAdvertisement.Entry.PartyRoom -> entry.roomTag
        else -> null
    }

    private fun generateRoomCode(): String = SecureIds.randomCharacters(
        length = RoomInputPolicy.ROOM_CODE_LENGTH,
        alphabet = RoomInputPolicy.ROOM_CODE_ALPHABET,
    )

    companion object {
        const val P2P_ROOM_PREFIX = LobbyAdvertisement.LEGACY_PREFIX
        private const val MAX_BROWSER_ROOMS = 32
        private const val BROWSER_DEVICE_NAME = "parlor-browser"
        /** Discovery, dial, secure handshake and first admission-state response budget. */
        internal const val DEFAULT_JOIN_TIMEOUT_MS: Long = 30_000L
        internal const val DIAL_AND_HANDSHAKE_TIMEOUT_MS: Long = 5_000L
        internal const val FIRST_ADMISSION_RESPONSE_TIMEOUT_MS: Long = 5_000L
        /** Authenticated sessions must begin admission before consuming a host slot indefinitely. */
        internal const val FIRST_APPLICATION_MESSAGE_TIMEOUT_MS: Long = 5_000L
        /** Starts only after a valid request receives AdmissionPending. */
        internal const val HOST_APPROVAL_TIMEOUT_MS: Long = 60_000L
        internal const val DISCOVERY_REFRESH_POLL_MS: Long = 1_000L
        internal const val ADMISSION_RETRY_MS: Long = 400L
        private const val RESUME_HEARTBEAT_RECHECK_MS: Long = 1_000L
        internal const val ADMISSION_REJECTION_FLUSH_MS: Long = 100L
        internal const val REJOIN_GRACE_MS: Long = 120_000L
        internal const val ADMISSION_CONFIRM_TIMEOUT_MS: Long = 60_000L
        internal const val CREDENTIAL_MAX_AGE_MS: Long = 24L * 60L * 60L * 1_000L
        internal const val INITIAL_CREDENTIAL_GENERATION: Long = 1L
        // Initial cached-observation tolerance only. Native Bonjour manages
        // lifetime; a live observation need not emit timestamp heartbeats.
        internal const val DEFAULT_PEER_FRESHNESS_WINDOW_MS: Long = 5_000L
        // After stopAdvertising() the underlying Bonjour stack still has
        // to push the "service-removed" announcement on the wire; without
        // a tiny pause peers can keep showing the now-dead room for the
        // next service-eviction interval (5–30s on iOS in practice).
        internal const val BONJOUR_GOODBYE_FLUSH_MS: Long = 150L
        // After a peer sends LeaveNotice we briefly hold the session open
        // so the bytes actually flush over TCP before close() yanks the
        // socket. Without this, the notice can be lost in transit and the
        // host falls back to the slower TCP-teardown path.
        internal const val LEAVE_NOTICE_FLUSH_MS: Long = 100L
        // Application messages are intentionally much smaller than P2pKit's
        // general 4 MiB transfer ceiling.
        internal const val MAX_ROOM_FRAME_BYTES: Int =
            com.parlor.networking.protocol.MAX_ROOM_FRAME_BYTES
        internal const val APP_RESUME_GRACE_MS: Long = 120_000L
        private const val APP_LIFECYCLE_EVENT_CAPACITY: Int = 8
    }
}

/** Source-compatible default that fails closed; production DI always supplies a device-bound store. */
private data object UnavailableSecureStorage : SecureStorage {
    override suspend fun put(key: String, value: ByteArray): EmptyResult<DataError> =
        Result.Failure(DataError.PermissionDenied)

    override suspend fun get(key: String): Result<ByteArray?, DataError> =
        Result.Failure(DataError.PermissionDenied)

    override suspend fun remove(key: String): EmptyResult<DataError> =
        Result.Failure(DataError.PermissionDenied)
}

private fun Throwable.rethrowIfCancellation() {
    if (this is CancellationException) throw this
}

private fun String.isCanonicalDisplayName(): Boolean =
    this == RoomInputPolicy.normalizeDisplayName(this) &&
        RoomInputPolicy.isValidDisplayName(this)

private fun HostMessage.AdmissionCommitted.matches(
    playerId: PlayerId,
    credential: ResumableSessionCredential,
): Boolean =
    this.playerId == playerId &&
        offerId == credential.offerId &&
        generation == credential.generation

private fun P2pDiagnostics.event(
    name: P2pDiagnosticEventName,
    role: P2pDiagnosticRole = P2pDiagnosticRole.NONE,
    result: P2pDiagnosticResult = P2pDiagnosticResult.NONE,
    reason: P2pDiagnosticReason = P2pDiagnosticReason.NONE,
    count: P2pDiagnosticCountBucket = P2pDiagnosticCountBucket.NONE,
) {
    record(P2pDiagnosticEvent(name, role, result, reason, count))
}

private fun Throwable.toDiagnosticReason(): P2pDiagnosticReason =
    if (generateSequence(this as Throwable?) { it.cause }.any { it is P2pError.PermissionMissing }) {
        P2pDiagnosticReason.PERMISSION
    } else {
        P2pDiagnosticReason.TRANSPORT
    }

private fun NetError.toDiagnosticResult(): P2pDiagnosticResult = when (this) {
    NetError.Timeout -> P2pDiagnosticResult.TIMEOUT
    else -> P2pDiagnosticResult.FAILURE
}

private fun NetError.toDiagnosticReason(): P2pDiagnosticReason = when (this) {
    NetError.WrongCode -> P2pDiagnosticReason.WRONG_ROOM
    NetError.WrongGame -> P2pDiagnosticReason.WRONG_GAME
    NetError.ApprovalExpired -> P2pDiagnosticReason.APPROVAL_EXPIRED
    NetError.StaleRoom -> P2pDiagnosticReason.STALE_ROOM
    NetError.RoomFull -> P2pDiagnosticReason.ROOM_FULL
    NetError.SessionStarted -> P2pDiagnosticReason.SESSION_STARTED
    NetError.IncompatibleProtocol -> P2pDiagnosticReason.INCOMPATIBLE_PROTOCOL
    NetError.Unauthorized -> P2pDiagnosticReason.UNAUTHORIZED
    NetError.InvalidInput -> P2pDiagnosticReason.UNAUTHORIZED
    NetError.RateLimited -> P2pDiagnosticReason.RATE_LIMIT
    NetError.PayloadTooLarge -> P2pDiagnosticReason.PAYLOAD_LIMIT
    NetError.DisplayNameInUse -> P2pDiagnosticReason.NAME_IN_USE
    NetError.NotConnected,
    NetError.Timeout,
    NetError.HostDeclined,
    NetError.RejoinExpired,
    NetError.AlreadyConnected,
    NetError.SecureStorageUnavailable,
    NetError.CommandInFlight,
    NetError.SessionSuspended,
    is NetError.TransportFailure -> P2pDiagnosticReason.TRANSPORT
}

private fun AdmissionRejection.toDiagnosticReason(): P2pDiagnosticReason = when (this) {
    AdmissionRejection.WrongCode -> P2pDiagnosticReason.WRONG_ROOM
    AdmissionRejection.WrongGame -> P2pDiagnosticReason.WRONG_GAME
    AdmissionRejection.ApprovalExpired -> P2pDiagnosticReason.APPROVAL_EXPIRED
    AdmissionRejection.StaleRoom -> P2pDiagnosticReason.STALE_ROOM
    AdmissionRejection.RoomFull -> P2pDiagnosticReason.ROOM_FULL
    AdmissionRejection.SessionStarted -> P2pDiagnosticReason.SESSION_STARTED
    AdmissionRejection.IncompatibleProtocol -> P2pDiagnosticReason.INCOMPATIBLE_PROTOCOL
    AdmissionRejection.RateLimited -> P2pDiagnosticReason.RATE_LIMIT
    AdmissionRejection.DisplayNameInUse -> P2pDiagnosticReason.NAME_IN_USE
    AdmissionRejection.HostDeclined,
    AdmissionRejection.InvalidRequest,
    AdmissionRejection.InvalidCredential,
    AdmissionRejection.ExpiredCredential,
    AdmissionRejection.AlreadyConnected -> P2pDiagnosticReason.UNAUTHORIZED
}

private fun CommandStatus.toDiagnosticReason(): P2pDiagnosticReason = when (this) {
    CommandStatus.Applied,
    CommandStatus.Duplicate -> P2pDiagnosticReason.NONE
    CommandStatus.InvalidAction -> P2pDiagnosticReason.INVALID_ACTION
    CommandStatus.Unauthorized -> P2pDiagnosticReason.UNAUTHORIZED
    CommandStatus.StaleRevision -> P2pDiagnosticReason.STALE_REVISION
    CommandStatus.SequenceGap -> P2pDiagnosticReason.SEQUENCE_GAP
    CommandStatus.IncompatibleVersion -> P2pDiagnosticReason.INCOMPATIBLE_PROTOCOL
    CommandStatus.PayloadTooLarge -> P2pDiagnosticReason.PAYLOAD_LIMIT
    CommandStatus.SessionEnded -> P2pDiagnosticReason.SESSION_ENDED
    CommandStatus.UnknownCommand -> P2pDiagnosticReason.UNKNOWN_COMMAND
    CommandStatus.SessionSuspended -> P2pDiagnosticReason.LIFECYCLE
}

private fun P2pDiagnostics.recordCommandResult(
    status: CommandStatus,
    role: P2pDiagnosticRole,
) {
    val (eventName, result) = when (status) {
        CommandStatus.Applied ->
            P2pDiagnosticEventName.COMMAND_ACCEPTED to P2pDiagnosticResult.SUCCESS
        CommandStatus.Duplicate ->
            P2pDiagnosticEventName.COMMAND_DUPLICATE to P2pDiagnosticResult.DUPLICATE
        else -> P2pDiagnosticEventName.COMMAND_REJECTED to P2pDiagnosticResult.REJECTED
    }
    event(eventName, role, result, status.toDiagnosticReason())
}

private fun PeerMessage.hasValidPeerPayloadBounds(partyId: PartyId?): Boolean = when (this) {
    is PeerMessage.ClientCommand -> payload.size <= MAX_COMMAND_PAYLOAD_BYTES
    is PeerMessage.PartySetReady -> header.partyId == partyId && header.protocol == PARTY_WIRE_VERSION
    else -> true
}

/**
 * Until handoff and lifecycle registration return, creation owns the peer's
 * process-scoped collectors and expiry/resume jobs as well as its physical kit.
 * An interrupted opening is not an explicit Leave: retain its committed
 * credential and never notify the host to revoke the membership.
 */
private suspend fun P2pKit.closeUnreturnedPeerRoom(
    room: PeerP2pRoom?,
    diagnostics: P2pDiagnostics,
) {
    withContext(NonCancellable) {
        if (room == null) {
            stopAfterFailure(diagnostics)
        } else {
            // Room cleanup already stops the terminal kit; do not stop it twice.
            attemptCleanup(
                diagnostics,
                P2pDiagnosticRole.PEER,
                preserveCancellation = false,
            ) { room.abandonFailedResume() }
        }
    }
}

/** Ensure a partially-started kit is released even when its owner is cancelled. */
private suspend fun P2pKit.stopAfterFailure(diagnostics: P2pDiagnostics) {
    diagnostics.event(P2pDiagnosticEventName.CLEANUP_STARTED)
    withContext(NonCancellable) {
        try {
            stop()
            diagnostics.event(
                P2pDiagnosticEventName.CLEANUP_COMPLETED,
                result = P2pDiagnosticResult.SUCCESS,
            )
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            diagnostics.event(
                P2pDiagnosticEventName.CLEANUP_FAILED,
                result = P2pDiagnosticResult.FAILURE,
                reason = failure.toDiagnosticReason(),
            )
        }
    }
}

/**
 * Runs one best-effort cleanup step without ever converting a VM/runtime
 * [Error] into an ordinary transport outcome.
 *
 * Outside a [NonCancellable] owner cleanup, cancellation remains structural
 * and is rethrown. Terminal owner cleanup may set [preserveCancellation] to
 * false because it records the failure and must finish releasing the rest of
 * the room before returning to its already-cancelled caller.
 */
private suspend inline fun attemptCleanup(
    diagnostics: P2pDiagnostics,
    role: P2pDiagnosticRole,
    preserveCancellation: Boolean = true,
    block: suspend () -> Unit,
) {
    try {
        block()
    } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
        if (preserveCancellation) failure.rethrowIfCancellation()
        diagnostics.event(
            P2pDiagnosticEventName.CLEANUP_FAILED,
            role,
            P2pDiagnosticResult.FAILURE,
            failure.toDiagnosticReason(),
        )
    }
}

private fun ResumableSessionCredential.matchesResumeTarget(
    game: HostedGameProtocol?,
    party: PartyId?,
): Boolean {
    if (partyId != party) return false
    return game == null || (gameId == game.gameId.raw && gameVersion == game.gameVersion)
}

private fun ResumableSessionCredential.toResumeRequest(): PeerMessage.ResumeRequested =
    PeerMessage.ResumeRequested(
        protocol = if (partyId == null) ProtocolVersion() else PARTY_WIRE_VERSION,
        actor = PlayerId(playerId),
        roomCode = roomCode,
        displayName = displayName,
        secret = secret,
        generation = generation,
        roomId = roomId,
        partyId = partyId,
        game = gameId?.let { GameProtocolRef(GameId(it), checkNotNull(gameVersion)) },
    )

private fun HostMessage.AdmissionPending.validateLobby(
    expectedGame: HostedGameProtocol?,
    expectedRoom: RoomId?,
    expectedParty: PartyAdmissionContext?,
): NetError? {
    val window = approvalWindowMillis ?: P2pKitRoomTransport.HOST_APPROVAL_TIMEOUT_MS
    if (window <= 0L) return NetError.Unauthorized
    val identity = lobby ?: return if (expectedGame == null && expectedParty == null) null else NetError.IncompatibleProtocol
    if (!identity.hostDisplayName.isCanonicalDisplayName() || !identity.hasValidCapacity()) return NetError.Unauthorized
    if (expectedRoom != null && identity.roomId != expectedRoom) return NetError.StaleRoom
    if (expectedParty != null) {
        return when {
            identity.partyId == null -> NetError.IncompatibleProtocol
            expectedParty.expectedPartyId?.let { it != identity.partyId } == true -> NetError.StaleRoom
            identity.game !in expectedParty.supportedGames -> NetError.WrongGame
            else -> null
        }
    }
    return if (identity.partyId == null && identity.game == expectedGame?.toGameProtocolRef()) null else NetError.WrongGame
}

private fun HostMessage.AdmissionOffered.validateOfferedLobby(
    shownLobby: AdmissionLobbyInfo?,
    expectedGame: HostedGameProtocol?,
    expectedRoom: RoomId?,
    expectedParty: PartyAdmissionContext?,
): NetError? {
    if (shownLobby != null && hostDisplayName != shownLobby.hostDisplayName) return NetError.Unauthorized
    val room = expectedRoom ?: shownLobby?.roomId
    val party = expectedParty?.copy(expectedPartyId = expectedParty.expectedPartyId ?: shownLobby?.partyId)
    return offer.validateAdmissionTarget(expectedGame, room, party)
}

private fun AdmissionLobbyInfo.hasValidCapacity(): Boolean =
    seatLimit in 2..MAX_ROOM_SEATS && seatsTaken in 1..seatLimit

private const val MAX_ROOM_SEATS = 18

private fun ResumableCredentialOffer.validateAdmissionTarget(
    expectedGame: HostedGameProtocol?,
    expectedRoom: RoomId?,
    expectedParty: PartyAdmissionContext?,
): NetError? = when {
    (expectedParty == null) != (partyId == null) -> NetError.IncompatibleProtocol
    expectedParty != null && roomId == null -> NetError.StaleRoom
    expectedParty?.expectedPartyId?.let { it != partyId } == true -> NetError.StaleRoom
    expectedRoom != null && roomId != expectedRoom -> NetError.StaleRoom
    expectedGame != null && (gameId != expectedGame.gameId.raw || gameVersion != expectedGame.gameVersion) ->
        NetError.IncompatibleProtocol
    expectedGame != null && roomId == null -> NetError.StaleRoom
    else -> null
}

private fun HostedGameProtocol.toGameProtocolRef() = GameProtocolRef(gameId, gameVersion)

private fun AdmissionRejection.toNetError(): NetError = when (this) {
    AdmissionRejection.WrongCode -> NetError.WrongCode
    AdmissionRejection.WrongGame -> NetError.WrongGame
    AdmissionRejection.ApprovalExpired -> NetError.ApprovalExpired
    AdmissionRejection.StaleRoom -> NetError.StaleRoom
    AdmissionRejection.HostDeclined -> NetError.HostDeclined
    AdmissionRejection.RoomFull -> NetError.RoomFull
    AdmissionRejection.SessionStarted -> NetError.SessionStarted
    AdmissionRejection.IncompatibleProtocol -> NetError.IncompatibleProtocol
    AdmissionRejection.InvalidRequest -> NetError.Unauthorized
    AdmissionRejection.RateLimited -> NetError.RateLimited
    AdmissionRejection.InvalidCredential -> NetError.Unauthorized
    AdmissionRejection.ExpiredCredential -> NetError.RejoinExpired
    AdmissionRejection.AlreadyConnected -> NetError.AlreadyConnected
    AdmissionRejection.DisplayNameInUse -> NetError.DisplayNameInUse
}

private fun DiscoveryFinalError.toNetError(): NetError = when (this) {
    DiscoveryFinalError.IncompatibleProtocol -> NetError.IncompatibleProtocol
    DiscoveryFinalError.WrongCode -> NetError.WrongCode
    DiscoveryFinalError.Timeout -> NetError.Timeout
}

// ============================================================================ Host room ==

@Suppress("LargeClass") // Single mutex owner for host membership/admission/resume transaction state.
internal class HostP2pRoom(
    private val kit: P2pKit,
    private val roomCode: String,
    private val hostDisplayName: String,
    private val hostPlayerId: PlayerId,
    private val maxRemotePlayers: Int,
    private val gameProtocol: HostedGameProtocol? = null,
    private val scope: CoroutineScope,
    private val codec: RoomMessageCodec,
    private val diagnostics: P2pDiagnostics = NoOpP2pDiagnostics,
    private val onClosed: suspend () -> Unit = {},
    private val appResumeGraceMs: Long = P2pKitRoomTransport.APP_RESUME_GRACE_MS,
    private val firstApplicationMessageTimeoutMs: Long =
        P2pKitRoomTransport.FIRST_APPLICATION_MESSAGE_TIMEOUT_MS,
    private val currentTimeMillis: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
    private val recoveryElapsedMillis: () -> Long = ::platformRecoveryElapsedMillis,
    private val admissionTimeSource: TimeSource = TimeSource.Monotonic,
    private val roomId: RoomId = RoomId(SecureIds.id128()),
    roomTag: String? = null,
    private val partyProtocol: HostedPartyProtocol? = null,
    private val hostedPartyStore: HostedPartyStore? = null,
    restoredParty: StoredHostedParty? = null,
) : LocalRoom, AppLifecycleAwareRoom {

    init {
        require(firstApplicationMessageTimeoutMs > 0L) {
            "firstApplicationMessageTimeoutMs must be positive"
        }
    }

    override val selfPlayerId: PlayerId = hostPlayerId

    private val _info = MutableStateFlow(
        RoomInfo(
            code = roomCode,
            hostDisplayName = hostDisplayName,
            hostPlayerId = hostPlayerId,
            status = RoomInfo.Status.Hosting,
            roomId = roomId,
            roomTag = roomTag,
            partyId = partyProtocol?.id,
        ),
    )
    private val _members = MutableStateFlow<List<RoomMember>>(emptyList())
    private val _pendingAdmissions = MutableStateFlow<List<PendingAdmission>>(emptyList())
    private val _peerEvents = MutableSharedFlow<PeerEvent>(extraBufferCapacity = 64)
    private val _lifecycle = MutableStateFlow<RoomLifecycleState>(RoomLifecycleState.Active)
    private val connectionRetention = BackgroundConnectionRetention(currentTimeMillis, recoveryElapsedMillis)

    override val info = _info.asStateFlow()
    override val members = _members.asStateFlow()
    override val isHost: Boolean = true
    private val partyId: PartyId? get() = partyProtocol?.id

    override val partyMatches: PartyMatchAdmission? = partyId?.let { identity ->
        object : PartyMatchAdmission {
            override val partyId: PartyId = identity
            override val restoredCheckpoint: HostedPartyCheckpoint? = restoredParty?.checkpoint

            override suspend fun saveCheckpoint(checkpoint: HostedPartyCheckpoint): Result<Unit, NetError> =
                stateMutex.withLock {
                    if (left) return@withLock Result.Failure(NetError.NotConnected)
                    persistHostedParty(checkpoint)
                }

            override suspend fun activateRestoredHost(): Result<Unit, NetError> = activateRecovery()

            override suspend fun discardCheckpoint(): Result<Unit, NetError> = stateMutex.withLock {
                val result = hostedPartyStore?.discard(identity) ?: Result.Success(Unit)
                if (result is Result.Success) durableLobby = null
                result
            }

            override suspend fun selectGame(
                expected: GameProtocolRef,
                next: GameProtocolRef,
                seatLimit: Int,
                expectedMembers: Set<PlayerId>,
            ) = selectPartyGame(expected, next, seatLimit, expectedMembers)

            override suspend fun selectGame(
                expected: GameProtocolRef,
                next: GameProtocolRef,
                seatLimit: Int,
                expectedMembers: Set<PlayerId>,
                checkpoint: HostedPartyCheckpoint,
            ) = selectPartyGame(expected, next, seatLimit, expectedMembers, checkpoint)

            override suspend fun freezeMatch(id: SessionId, expectedPeers: Set<PlayerId>) =
                freezePartyMatch(id, expectedPeers)

            override suspend fun freezeMatch(id: SessionId, expectedPeers: Set<PlayerId>, checkpoint: HostedPartyCheckpoint) =
                freezePartyMatch(id, expectedPeers, checkpoint)

            override suspend fun reopenMatch(id: SessionId) = reopenAfterPartyMatch(id)

            override suspend fun reopenMatch(id: SessionId, checkpoint: HostedPartyCheckpoint) = reopenAfterPartyMatch(id, checkpoint)
        }
    }

    override suspend fun createJoinLink(): String? = stateMutex.withLock {
        if (left || admissionsClosed || _lifecycle.value != RoomLifecycleState.Active) return@withLock null
        val tag = _info.value.roomTag ?: return@withLock null
        val fingerprint = kit.localFingerprint ?: return@withLock null
        partyId?.let { return@withLock JoinLinkCodec.encodeParty(it, roomId, tag, roomCode, fingerprint.value) }
        val game = gameProtocol ?: return@withLock null
        JoinLinkCodec.encode(game, roomId, tag, roomCode, fingerprint.value)
    }
    override val peerEvents: SharedFlow<PeerEvent> = _peerEvents.asSharedFlow()
    override val pendingAdmissions = _pendingAdmissions.asStateFlow()
    override val lifecycle = _lifecycle.asStateFlow()
    override val foregroundReady = connectionRetention.foregroundReady
    override val acceptsLocalGameCommands: Boolean
        get() = lifecycle.value == RoomLifecycleState.Active && connectionRetention.acceptsLocalCommands
    override val acceptsRemoteGameCommands: Boolean
        get() = lifecycle.value == RoomLifecycleState.Active && connectionRetention.acceptsRemoteCommands

    override fun registerForegroundValidator(validator: ForegroundConnectionValidator): () -> Unit =
        connectionRetention.register(validator)

    // A room has exactly one protocol owner. A channel buffers startup frames
    // until that owner subscribes; replay-zero SharedFlow previously dropped
    // SessionStarting/snapshots during content loading.
    private val incomingPeerMessages = Channel<RoomMessage>(
        capacity = P2pTrafficLimits.HOST_APPLICATION_QUEUE_CAPACITY,
    )
    override val incoming: Flow<RoomMessage> = incomingPeerMessages.receiveAsFlow()

    // Authoritative per-player membership. Survives transient session drops so
    // a returning peer is recognised as a reconnect (same playerId) rather
    // than a brand-new join. Every access is serialized by [stateMutex].
    private val membersByPlayer: MutableMap<PlayerId, RoomMember> = mutableMapOf()
    private val sessionsByPlayer: MutableMap<PlayerId, P2pSession> = mutableMapOf()
    @Volatile
    private var sessionsSnapshot: Map<PlayerId, P2pSession> = emptyMap()
    private val rejectionPermits = Semaphore(MAX_CONCURRENT_REJECTIONS)
    private var advertisingRetryJob: Job? = null
    private val advertisingWakeup = Channel<Unit>(Channel.CONFLATED)
    private data class PendingConnection(
        val session: P2pSession,
        val displayName: String,
        val isRejoin: Boolean,
        val peerFingerprint: String,
        var transaction: AdmissionOfferTransaction? = null,
        val approvalDeadline: TimeMark? = null,
        val partySupportedGames: List<GameProtocolRef> = emptyList(),
    )
    private data class AdmissionOfferTransaction(
        val offer: ResumableCredentialOffer,
        val confirmation: CompletableDeferred<Unit>,
        val kind: CredentialTransactionKind,
    )
    private data class ResumeReadyBarrier(
        val session: P2pSession,
        val offerId: String,
        val generation: Long,
        val signal: CompletableDeferred<Unit> = CompletableDeferred(),
        var ready: Boolean = false,
    ) {
        override fun toString(): String = "ResumeReadyBarrier(redacted)"
    }
    private data class AdmissionReadyBarrier(
        val session: P2pSession,
        val offerId: String,
        val generation: Long,
        val signal: CompletableDeferred<Unit> = CompletableDeferred(),
        var ready: Boolean = false,
    ) {
        override fun toString(): String = "AdmissionReadyBarrier(redacted)"
    }
    private enum class CredentialTransactionKind { Admission, Resume }
    private data class HostCredential(
        val digest: ByteArray,
        val generation: Long,
        val peerFingerprint: String,
        val offerId: String,
        val expiresAtEpochMillis: Long,
        var previousDigest: ByteArray? = null,
        var previousGeneration: Long? = null,
    ) {
        override fun toString(): String = "HostCredential(redacted)"

        fun wipe() {
            digest.fill(0)
            previousDigest?.fill(0)
        }
    }
    private data class RetiredMemberResources(
        val sessions: Set<P2pSession>,
        val credential: HostCredential?,
    )
    private val pendingByPlayer: MutableMap<PlayerId, PendingConnection> = mutableMapOf()
    private val pendingApprovalChanged = Channel<Unit>(Channel.CONFLATED)
    /** Prevent a stale retransmission from reopening an expired physical connection. */
    private val expiredApprovalSessions = mutableSetOf<P2pSession>()
    /** Seats approved by the host but not yet committed after acceptance delivery. */
    private val admissionReservations: MutableSet<PlayerId> = mutableSetOf()
    private val credentialsByPlayer: MutableMap<PlayerId, HostCredential> = mutableMapOf()
    private val rejoinDeadlineByPlayer: MutableMap<PlayerId, Long> = mutableMapOf()
    private val resumeReadyByPlayer: MutableMap<PlayerId, ResumeReadyBarrier> = mutableMapOf()
    private val admissionReadyByPlayer: MutableMap<PlayerId, AdmissionReadyBarrier> = mutableMapOf()
    private var admissionsClosed: Boolean = false
    // Both fields are owned by stateMutex, along with pending and admitted participants.
    private var partyGame = partyProtocol?.initialGame?.toGameProtocolRef()
    private var remoteSeatLimit = (partyProtocol?.initialSeatLimit ?: (maxRemotePlayers + 1)) - 1
    private var matchAdmission: FrozenPartyMatch? = null
    private var lastReopenedMatch: SessionId? = null

    private data class FrozenPartyMatch(val id: SessionId, val members: List<RoomMember>)
    // Tracks every PlayerId we have ever accepted a session from in this
    // room's lifetime. A peer that fully disconnects (PeerLeft fired) and
    // then reconnects with the same PlayerId is a *reconnect*, not a new
    // join: both game-side host bridges (Mafia + Whodunit) no-op on
    // PeerJoined and only re-ship the snapshot on PeerReconnected, so
    // emitting the wrong event would strand the recovered peer in a
    // disconnected state forever.
    private val previouslySeenPlayerIds: MutableSet<PlayerId> = mutableSetOf()
    private val trackedSessions: MutableSet<P2pSession> = mutableSetOf()
    /** Sessions explicitly retired by the close-on-background product policy. */
    private val lifecycleRetiredSessions: MutableSet<P2pSession> = mutableSetOf()
    private val trafficOrigin = TimeSource.Monotonic.markNow()
    private val admissionAttemptLimiter = AdmissionAttemptLimiter(trafficNowMillis())

    /** Session collectors/transactions are children of this room, not the app scope. */
    private val sessionSupervisor = SupervisorJob(scope.coroutineContext[Job])
    private val sessionScope = CoroutineScope(scope.coroutineContext + sessionSupervisor)

    // p2p-001: serialize every access to the membership maps above. `scope` is
    // Dispatchers.Default (multi-threaded) and the accept loop, each per-session
    // collector, and send() all touch these maps concurrently — the old
    // "all callbacks run on scope so mutex-free is safe" assumption was false
    // (genuine data race + ConcurrentModificationException while send() iterates).
    // A Mutex (rather than a confined dispatcher) keeps the coroutines on their
    // original dispatcher, preserving deterministic test scheduling. publishMembers()
    // is only ever called while this lock is held and never re-locks.
    // See PROBLEMS_PARLOR.md → p2p-001.
    private val stateMutex = Mutex()
    /** Orders off-lock advertiser work with terminal Leave cleanup. */
    private val advertisingMutex = Mutex()
    private var lifecycleExpiryJob: Job? = null
    private val lifecycleExpiryBudget = RecoveryWindowBudget(recoveryElapsedMillis)

    // p2p-016: leave() runs from a "Leave" tap AND from DisposableEffect.onDispose,
    // so a real double-call is expected. rc3's kit.stop() is idempotent, but the
    // room's own notifications/cleanup must also run only once. Every access
    // is serialized by stateMutex, so no cross-platform @Volatile is needed.
    private var left = false
    private var recoveryPending = restoredParty != null
    private var durableLobby = restoredParty?.checkpoint

    init {
        restoredParty?.memberships?.forEach { saved ->
            val player = saved.player
            membersByPlayer[player] = RoomMember(player, saved.displayName, connected = false, partySupportedGames = saved.games)
            credentialsByPlayer[player] = HostCredential(
                saved.digest.hexToByteArray(), saved.generation, saved.fingerprint, saved.offerId, saved.expiresAtEpochMillis,
                saved.previousDigest?.hexToByteArray(), saved.previousGeneration,
            )
            previouslySeenPlayerIds += player
            rejoinDeadlineByPlayer[player] = minOf(saved.expiresAtEpochMillis,
                saved.disconnectedUntil ?: (nowMillis() + P2pKitRoomTransport.REJOIN_GRACE_MS))
        }
        publishMembers()
        sessionScope.launch { reapExpiredApprovals() }
        sessionScope.launch {
            kit.networkPathStatus.drop(1).collect { status ->
                if (status == NetworkPathStatus.Satisfied) {
                    val mayRestart = stateMutex.withLock { canAdvertiseLocked() }
                    if (mayRestart) {
                        attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { stopRoomAdvertising() }
                        advertisingWakeup.trySend(Unit)
                        scheduleAdvertisingRecoveryIfNeeded()
                    }
                }
            }
        }
        sessionScope.launch {
            kit.advertisingState.drop(1).collect { state ->
                if (state is FeatureState.Failed || state is FeatureState.Idle) {
                    advertisingWakeup.trySend(Unit)
                    scheduleAdvertisingRecoveryIfNeeded()
                }
            }
        }
        sessionScope.launch(start = CoroutineStart.UNDISPATCHED) {
            kit.incomingSessions.collect { session ->
                handleIncomingSession(session)
            }
        }
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod") // Security handshake validates and dispatches every allowed first frame.
    private suspend fun handleIncomingSession(session: P2pSession) {
        val playerId = PlayerId(session.peer.id.value)
        val displayName = session.peer.name
        val peerFingerprint = session.peerIdentity.fingerprint?.value
        if (
            peerFingerprint == null ||
            session.peerIdentity.peerId != session.peer.id
        ) {
            launchBoundedRejection(session, AdmissionRejection.InvalidCredential)
            return
        }

        val trackingDecision = stateMutex.withLock {
            when {
                session in trackedSessions -> null
                left || recoveryPending || connectionRetention.isBackgrounded ||
                    when (_lifecycle.value) {
                        RoomLifecycleState.Active,
                        is RoomLifecycleState.Resuming -> false
                        is RoomLifecycleState.Suspended,
                        RoomLifecycleState.Expired,
                        RoomLifecycleState.Closed -> true
                    } ||
                    trackedSessions.size >= trackedSessionLimit() -> false
                else -> true.also { trackedSessions += session }
            }
        }
        if (trackingDecision == null) return
        if (!trackingDecision) {
            launchBoundedRejection(session, AdmissionRejection.RateLimited)
            return
        }

        val trafficGuard = InboundTrafficGuard(
            maxFrameBytes = P2pTrafficLimits.MAX_PEER_TO_HOST_FRAME_BYTES,
            nowMillis = trafficNowMillis(),
        )
        val admissionHandshakeStarted = CompletableDeferred<Unit>()
        val firstApplicationMessageDeadlineJob = sessionScope.launch {
            val started = withTimeoutOrNull(firstApplicationMessageTimeoutMs) {
                admissionHandshakeStarted.await()
                true
            } ?: false
            if (started) return@launch

            val stillWaiting = stateMutex.withLock {
                session in trackedSessions &&
                    sessionsByPlayer[playerId] !== session &&
                    pendingByPlayer[playerId]?.session !== session
            }
            if (!stillWaiting) return@launch

            diagnostics.event(
                P2pDiagnosticEventName.ADMISSION_REJECTED,
                P2pDiagnosticRole.HOST,
                P2pDiagnosticResult.TIMEOUT,
                P2pDiagnosticReason.RATE_LIMIT,
            )
            try {
                session.close()
            } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                failure.rethrowIfCancellation()
            }
        }

        val incomingJob = sessionScope.launch(start = CoroutineStart.UNDISPATCHED) {
            session.incoming.collect { msg ->
                if (msg !is P2pMessage.Binary) {
                    enforceTrafficDecision(
                        trafficGuard.malformedFrame(trafficNowMillis()),
                        session,
                        P2pDiagnosticReason.MALFORMED,
                    )
                    return@collect
                }
                if (
                    !enforceTrafficDecision(
                        trafficGuard.inspectFrame(msg.bytes.size, trafficNowMillis()),
                        session,
                        P2pDiagnosticReason.RATE_LIMIT,
                    )
                ) {
                    return@collect
                }
                // p2p-002: never let a malformed/oversized/version-skewed frame
                // throw out of this collect — that would cancel the coroutine and
                // permanently kill THIS session's inbound stream. Skip + log.
                val rawDecoded = try {
                    codec.decode(msg.bytes)
                } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                    failure.rethrowIfCancellation()
                    enforceTrafficDecision(
                        trafficGuard.malformedFrame(trafficNowMillis()),
                        session,
                        P2pDiagnosticReason.MALFORMED,
                    )
                    return@collect
                }
                if (rawDecoded !is PeerMessage || !rawDecoded.hasValidPeerPayloadBounds(partyId)) {
                    enforceTrafficDecision(
                        trafficGuard.malformedFrame(trafficNowMillis()),
                        session,
                        P2pDiagnosticReason.WRONG_DIRECTION,
                    )
                    return@collect
                }
                // The actor identity is the AUTHENTICATED session peer id,
                // never a peer-authored actor field.
                // Overwrite the body field so the authority gate downstream can
                // only ever see who actually owns this connection — a peer can no
                // longer forge another player's vote/action by lying in the body.
                val decoded = when (rawDecoded) {
                    is PeerMessage.AdmissionRequest -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.AdmissionConfirmed -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.AdmissionCommitAck -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.AdmissionReady -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.ResumeRequested -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.ResumeConfirmed -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.ResumeCommitAck -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.ResumeReady -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.PartySetReady -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.ClientCommand -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.SnapshotRequest -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.SessionHeartbeat -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.CommandOutcomeRequest -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.SessionStartReady -> rawDecoded.copy(actor = playerId)
                    is PeerMessage.SessionStartCommitAck -> rawDecoded.copy(actor = playerId)
                    else -> rawDecoded
                }
                val admitted = sessionsSnapshot[playerId] === session
                if (admitted) {
                    when (decoded) {
                        is PeerMessage.AdmissionRequest,
                        is PeerMessage.AdmissionConfirmed -> {
                            val credential = stateMutex.withLock {
                                credentialsByPlayer[playerId]
                            }
                            if (credential != null) {
                                sendRaw(
                                    session,
                                    HostMessage.AdmissionCommitted(
                                        playerId = playerId,
                                        offerId = credential.offerId,
                                        generation = credential.generation,
                                    ),
                                )
                            }
                            return@collect
                        }
                        is PeerMessage.AdmissionCommitAck -> return@collect
                        is PeerMessage.AdmissionReady -> {
                            handleAdmissionReady(playerId, session, decoded)
                            return@collect
                        }
                        is PeerMessage.ResumeCommitAck -> {
                            acknowledgeResumeCommit(playerId, decoded)
                            return@collect
                        }
                        is PeerMessage.ResumeReady -> {
                            handleResumeReady(playerId, session, decoded)
                            return@collect
                        }
                        is PeerMessage.ResumeConfirmed -> {
                            val credential = stateMutex.withLock {
                                credentialsByPlayer[playerId]
                            }
                            if (
                                credential != null &&
                                credential.offerId == decoded.offerId &&
                                credential.generation == decoded.generation
                            ) {
                                sendRaw(
                                    session,
                                    HostMessage.ResumeCommitted(
                                        playerId,
                                        credential.offerId,
                                        credential.generation,
                                    ),
                                )
                            } else {
                                rejectSession(session, AdmissionRejection.InvalidCredential)
                            }
                            return@collect
                        }
                        is PeerMessage.ResumeRequested -> {
                            rejectSession(session, AdmissionRejection.AlreadyConnected)
                            return@collect
                        }
                        else -> Unit
                    }
                }
                if (!admitted) {
                    when (decoded) {
                        is PeerMessage.AdmissionRequest -> {
                            admissionHandshakeStarted.complete(Unit)
                            handleAdmissionRequest(
                                playerId,
                                displayName,
                                peerFingerprint,
                                session,
                                decoded,
                            )
                        }
                        is PeerMessage.AdmissionConfirmed -> handleCredentialConfirmation(
                            playerId,
                            session,
                            decoded.offerId,
                            decoded.generation,
                            CredentialTransactionKind.Admission,
                        )
                        is PeerMessage.ResumeRequested -> {
                            admissionHandshakeStarted.complete(Unit)
                            handleResumeRequest(
                                playerId,
                                displayName,
                                peerFingerprint,
                                session,
                                decoded,
                            )
                        }
                        is PeerMessage.ResumeConfirmed -> handleCredentialConfirmation(
                            playerId,
                            session,
                            decoded.offerId,
                            decoded.generation,
                            CredentialTransactionKind.Resume,
                        )
                        is PeerMessage.ResumeReady ->
                            rejectSession(session, AdmissionRejection.InvalidCredential)
                        is PeerMessage.AdmissionReady ->
                            rejectSession(session, AdmissionRejection.InvalidCredential)
                        is PeerMessage.ResumeCommitAck,
                        is PeerMessage.AdmissionCommitAck ->
                            rejectSession(session, AdmissionRejection.InvalidCredential)
                        else -> rejectSession(session, AdmissionRejection.InvalidRequest)
                    }
                    // No gameplay or lifecycle frame is accepted before the
                    // encrypted room-code + host-approval handshake.
                    return@collect
                }
                if (decoded is PeerMessage.LeaveNotice) {
                    // Application-level "I'm leaving" — process it
                    // immediately so the lobby reflects the departure
                    // without waiting for TCP teardown (which can lag
                    // by seconds on flaky LANs). LeaveNotice is
                    // transport plumbing; do NOT forward it to game
                    // modules via incomingPeerMessages.
                    handleExplicitLeave(playerId, displayName, session)
                    return@collect
                }
                if (decoded is PeerMessage.ClientCommand) {
                    diagnostics.event(
                        P2pDiagnosticEventName.COMMAND_RECEIVED,
                        P2pDiagnosticRole.HOST,
                    )
                }
                incomingPeerMessages.send(decoded)
            }
        }

        sessionScope.launch {
            // Tracks whether THIS session has previously dropped into a
            // soft-disconnect (Reconnecting) state, so the Connected
            // transition out of it can emit PeerReconnected without
            // spuriously emitting it on the very first Connected.
            var wasReconnecting = false
            session.state.first { state ->
                when (state) {
                    ConnectionState.Reconnecting -> {
                        wasReconnecting = true
                        stateMutex.withLock {
                            if (sessionsByPlayer[playerId] !== session || session in lifecycleRetiredSessions) {
                                return@withLock
                            }
                            connectionRetention.connectionLost()
                            val current = membersByPlayer[playerId]
                            if (current != null && current.connected) {
                                membersByPlayer[playerId] = current.copy(connected = false)
                                rejoinDeadlineByPlayer.getOrPut(playerId) {
                                    nowMillis() + P2pKitRoomTransport.REJOIN_GRACE_MS
                                }
                                publishMembers()
                            }
                        }
                    }
                    ConnectionState.Connected -> {
                        if (wasReconnecting) {
                            wasReconnecting = false
                            val restored = stateMutex.withLock {
                                val current = membersByPlayer[playerId]
                                if (
                                    sessionsByPlayer[playerId] === session &&
                                    session !in lifecycleRetiredSessions &&
                                    !connectionRetention.isBackgrounded &&
                                    current != null &&
                                    !current.connected
                                ) {
                                    membersByPlayer[playerId] = current.copy(connected = true)
                                    rejoinDeadlineByPlayer.remove(playerId)
                                    publishMembers()
                                    true
                                } else {
                                    false
                                }
                            }
                            if (restored) {
                                // Foregrounding marks every seat disconnected
                                // before P2pKit performs its physical reconnects.
                                // The initial foreground check therefore cannot
                                // activate a non-empty room. Re-evaluate after
                                // each existing session reaches Connected so the
                                // last restored seat releases the room barrier.
                                markActiveIfRestored()
                                _peerEvents.emit(PeerEvent.PeerReconnected(playerId, displayName))
                            }
                        }
                    }
                    ConnectionState.Closed, ConnectionState.Failed -> {
                        incomingJob.cancel()
                        admissionHandshakeStarted.complete(Unit)
                        firstApplicationMessageDeadlineJob.cancel()
                        // Only act if this is still the registered session
                        // for this playerId — a newer session may have
                        // superseded it via handleIncomingSession.
                        val removed = stateMutex.withLock {
                            admissionReadyByPlayer[playerId]
                                ?.takeIf { it.session === session }
                                ?.let { barrier ->
                                    admissionReadyByPlayer.remove(playerId)
                                    barrier.signal.complete(Unit)
                                }
                            resumeReadyByPlayer[playerId]
                                ?.takeIf { it.session === session }
                                ?.let { barrier ->
                                    resumeReadyByPlayer.remove(playerId)
                                    barrier.signal.complete(Unit)
                                }
                            if (pendingByPlayer[playerId]?.session === session) {
                                pendingByPlayer.remove(playerId)
                                    ?.transaction
                                    ?.confirmation
                                    ?.complete(Unit)
                                admissionReservations.remove(playerId)
                                publishPendingAdmissions()
                            }
                            trackedSessions.remove(session)
                            lifecycleRetiredSessions.remove(session)
                            expiredApprovalSessions.remove(session)
                            if (sessionsByPlayer[playerId] === session) {
                                connectionRetention.connectionLost()
                                sessionsByPlayer.remove(playerId)
                                publishSessionsSnapshot()
                                membersByPlayer[playerId]?.let { current ->
                                    membersByPlayer[playerId] = current.copy(connected = false)
                                }
                                rejoinDeadlineByPlayer.getOrPut(playerId) {
                                    nowMillis() + P2pKitRoomTransport.REJOIN_GRACE_MS
                                }
                                persistHostMembership()
                                publishMembers()
                                true
                            } else {
                                false
                            }
                        }
                        if (removed) {
                            _peerEvents.emit(PeerEvent.PeerLeft(playerId, displayName))
                        }
                    }
                    ConnectionState.Closing -> {
                        stateMutex.withLock {
                            if (sessionsByPlayer[playerId] === session) {
                                rejoinDeadlineByPlayer.getOrPut(playerId) {
                                    nowMillis() + P2pKitRoomTransport.REJOIN_GRACE_MS
                                }
                            }
                        }
                    }
                    ConnectionState.Idle,
                    ConnectionState.Connecting,
                    ConnectionState.Handshaking -> Unit
                }
                // StateFlow is terminal-by-value rather than terminal-by-
                // completion. Returning true here releases this per-session
                // collector after its one terminal cleanup transaction; a
                // long-lived host must not retain one suspended job for every
                // session that has ever connected.
                state == ConnectionState.Closed || state == ConnectionState.Failed
            }
        }
    }

    private suspend fun handleAdmissionRequest(
        playerId: PlayerId,
        transportDisplayName: String,
        peerFingerprint: String,
        session: P2pSession,
        request: PeerMessage.AdmissionRequest,
    ) {
        val attemptAllowed = stateMutex.withLock {
            pendingByPlayer[playerId]?.session === session ||
                admissionAttemptLimiter.tryAcquire(playerId.raw, trafficNowMillis())
        }
        if (!attemptAllowed) {
            rejectSession(session, AdmissionRejection.RateLimited)
            return
        }
        val rejection = validateAdmissionScope(request)
        if (rejection != null) {
            rejectSession(session, rejection)
            return
        }
        if (request.rejoinToken != null) {
            rejectSession(session, AdmissionRejection.InvalidCredential)
            return
        }
        val displayName = transportDisplayName.trim()
        if (
            !RoomInputPolicy.isValidDisplayName(displayName) ||
            request.displayName.trim() != displayName
        ) {
            rejectSession(session, AdmissionRejection.InvalidRequest)
            return
        }

        val requestEvent = stateMutex.withLock {
            val existing = pendingByPlayer[playerId]
            val isKnownPlayer = playerId in previouslySeenPlayerIds
            when {
                sessionsByPlayer[playerId]?.let { active ->
                    active !== session && active.state.value == ConnectionState.Connected
                } == true -> AdmissionRequestResult.Rejected(AdmissionRejection.AlreadyConnected)
                partyGame?.let { it !in request.party?.supportedGames.orEmpty() } == true ->
                    AdmissionRequestResult.Rejected(AdmissionRejection.WrongGame)
                session in expiredApprovalSessions -> AdmissionRequestResult.Rejected(AdmissionRejection.ApprovalExpired)
                admissionsClosed -> AdmissionRequestResult.Rejected(
                    AdmissionRejection.SessionStarted,
                )
                existing?.session === session -> AdmissionRequestResult.Accepted(
                    PendingAdmission(playerId, displayName, isRejoin = isKnownPlayer),
                    emitEvent = false,
                    lobby = admissionLobbyInfo(),
                )
                isDisplayNameReservedByAnotherSeat(playerId, displayName) ->
                    AdmissionRequestResult.Rejected(AdmissionRejection.DisplayNameInUse)
                existing != null || pendingByPlayer.size >= pendingAdmissionLimit() ->
                    AdmissionRequestResult.Rejected(AdmissionRejection.RateLimited)
                else -> {
                    pendingByPlayer[playerId] = PendingConnection(
                        session = session,
                        displayName = displayName,
                        isRejoin = isKnownPlayer,
                        peerFingerprint = peerFingerprint,
                        approvalDeadline = admissionTimeSource.markNow() +
                            P2pKitRoomTransport.HOST_APPROVAL_TIMEOUT_MS.milliseconds,
                        partySupportedGames = request.party?.supportedGames.orEmpty().toList(),
                    )
                    publishPendingAdmissions()
                    AdmissionRequestResult.Accepted(
                        PendingAdmission(playerId, displayName, isRejoin = isKnownPlayer),
                        emitEvent = true,
                        lobby = admissionLobbyInfo(),
                    )
                }
            }
        }
        when (requestEvent) {
            is AdmissionRequestResult.Rejected -> rejectSession(session, requestEvent.reason)
            is AdmissionRequestResult.Accepted -> {
                try {
                    sendRaw(
                        session,
                        HostMessage.AdmissionPending(
                            playerId = requestEvent.admission.playerId,
                            lobby = requestEvent.lobby,
                            approvalWindowMillis = P2pKitRoomTransport.HOST_APPROVAL_TIMEOUT_MS,
                        ),
                    )
                } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                    failure.rethrowIfCancellation()
                    attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { session.close() }
                    return
                }
                if (requestEvent.emitEvent) {
                    diagnostics.event(
                        P2pDiagnosticEventName.ADMISSION_REQUESTED,
                        P2pDiagnosticRole.HOST,
                    )
                    _peerEvents.emit(
                        PeerEvent.AdmissionRequested(
                            playerId = requestEvent.admission.playerId,
                            displayName = requestEvent.admission.displayName,
                            isRejoin = requestEvent.admission.isRejoin,
                        ),
                    )
                }
            }
        }
    }

    /** Must be called while [stateMutex] is held. */
    private fun isDisplayNameReservedByAnotherSeat(
        playerId: PlayerId,
        displayName: String,
    ): Boolean =
        displayName == hostDisplayName ||
            membersByPlayer.any { (memberId, member) ->
                memberId != playerId && member.displayName == displayName
            } ||
            pendingByPlayer.any { (pendingId, pending) ->
                pendingId != playerId && pending.displayName == displayName
            }

    private suspend fun handleCredentialConfirmation(
        playerId: PlayerId,
        session: P2pSession,
        offerId: String,
        generation: Long,
        kind: CredentialTransactionKind,
    ) {
        val matched = stateMutex.withLock {
            val pending = pendingByPlayer[playerId]
            val transaction = pending?.transaction
            if (
                pending?.session === session &&
                transaction != null &&
                transaction.offer.offerId == offerId &&
                transaction.offer.generation == generation &&
                transaction.kind == kind
            ) {
                transaction.confirmation.complete(Unit)
                true
            } else {
                false
            }
        }
        if (!matched) {
            rejectSession(session, AdmissionRejection.InvalidCredential)
        }
    }

    private fun validateAdmissionScope(request: PeerMessage.AdmissionRequest): AdmissionRejection? {
        val party = partyProtocol
        val protocol = if (party == null) ProtocolVersion() else PARTY_WIRE_VERSION
        if (!request.protocol.isCompatibleWith(protocol)) return AdmissionRejection.IncompatibleProtocol
        val target = request.party
        if (party != null && request.expectedGame != null) return AdmissionRejection.InvalidRequest
        if ((party == null) != (target == null)) return AdmissionRejection.InvalidRequest
        if (request.expectedGame?.isValid() == false || target?.isValid() == false) return AdmissionRejection.InvalidRequest
        if (gameProtocol != null && request.expectedGame == null) return AdmissionRejection.InvalidRequest
        if (request.expectedRoomId != null && request.expectedRoomId != roomId) return AdmissionRejection.StaleRoom
        if (target?.expectedPartyId?.let { it != party?.id } == true) return AdmissionRejection.StaleRoom
        if (request.roomCode != roomCode) return AdmissionRejection.WrongCode
        return if (request.expectedGame != gameProtocol?.toGameProtocolRef()) AdmissionRejection.WrongGame else null
    }

    /** Called under the admission mutex and only after the requester proves the code. */
    private fun admissionLobbyInfo(): AdmissionLobbyInfo? {
        val game = partyGame ?: gameProtocol?.toGameProtocolRef() ?: return null
        val taken = membersByPlayer.size + admissionReservations.count { it !in membersByPlayer } + 1
        return AdmissionLobbyInfo(roomId, game, _info.value.hostDisplayName, taken, remoteSeatLimit + 1, partyId)
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod") // Authenticated resume preparation is one fail-closed transaction.
    private suspend fun handleResumeRequest(
        playerId: PlayerId,
        transportDisplayName: String,
        peerFingerprint: String,
        session: P2pSession,
        request: PeerMessage.ResumeRequested,
    ) {
        val repeatedPendingRequest = stateMutex.withLock {
            pendingByPlayer[playerId]?.let { pending ->
                pending.session === session &&
                    pending.transaction?.kind == CredentialTransactionKind.Resume
            } == true
        }
        if (repeatedPendingRequest) return
        if (
            !stateMutex.withLock {
                admissionAttemptLimiter.tryAcquire(playerId.raw, trafficNowMillis())
            }
        ) {
            rejectSession(session, AdmissionRejection.RateLimited)
            return
        }
        val displayName = transportDisplayName.trim()
        val appProtocol = if (partyId == null) ProtocolVersion() else PARTY_WIRE_VERSION
        val protocolMatches = request.protocol.isCompatibleWith(appProtocol)
        val roomMatches = request.roomCode == roomCode && request.partyId == partyId &&
            ((gameProtocol == null && partyId == null && request.roomId == null) || request.roomId == roomId) &&
            request.game == gameProtocol?.toGameProtocolRef()
        val displayNameMatches = RoomInputPolicy.isValidDisplayName(displayName) &&
            request.displayName.trim() == displayName
        val secretShapeMatches = request.secret.length == REJOIN_SECRET_HEX_LENGTH &&
            request.secret.none { it !in '0'..'9' && it !in 'a'..'f' }
        if (!protocolMatches || !roomMatches || !displayNameMatches || !secretShapeMatches) {
            rejectSession(session, AdmissionRejection.InvalidCredential)
            return
        }

        val now = nowMillis()
        val providedDigest = SecureHashes.sha256Utf8(request.secret)
        val prepared = try {
            stateMutex.withLock {
                val credential = credentialsByPlayer[playerId]
                    ?: return@withLock ResumePreparation.Rejected(
                        AdmissionRejection.InvalidCredential,
                    )
                val member = membersByPlayer[playerId]
                    ?: return@withLock ResumePreparation.Rejected(
                        AdmissionRejection.InvalidCredential,
                    )
                val currentSession = sessionsByPlayer[playerId]
                val halfOpenReplacement = isHalfOpenReplacementLocked(currentSession, session, playerId)
                val deadline = rejoinDeadlineByPlayer[playerId] ?: Long.MIN_VALUE
                when {
                    currentSession === session ->
                        ResumePreparation.Rejected(AdmissionRejection.AlreadyConnected)
                    playerId in admissionReservations || playerId in pendingByPlayer ||
                        pendingByPlayer.size >= pendingAdmissionLimit() ->
                        ResumePreparation.Rejected(AdmissionRejection.RateLimited)
                    (!halfOpenReplacement && now > deadline) || now > credential.expiresAtEpochMillis ->
                        ResumePreparation.Rejected(AdmissionRejection.ExpiredCredential)
                    member.displayName != displayName ||
                        credential.peerFingerprint != peerFingerprint ->
                        ResumePreparation.Rejected(AdmissionRejection.InvalidCredential)
                    else -> {
                        val previousGeneration = credential.previousGeneration
                        val previousDigest = credential.previousDigest
                        val matchedGeneration = when {
                            request.generation == credential.generation &&
                                SecureHashes.constantTimeEquals(
                                    providedDigest,
                                    credential.digest,
                                ) -> credential.generation
                            previousGeneration != null &&
                                previousDigest != null &&
                                request.generation == previousGeneration &&
                                SecureHashes.constantTimeEquals(
                                    providedDigest,
                                    previousDigest,
                                ) -> previousGeneration
                            else -> null
                        } ?: return@withLock ResumePreparation.Rejected(
                            AdmissionRejection.InvalidCredential,
                        )
                        if (credential.generation == Long.MAX_VALUE) {
                            return@withLock ResumePreparation.Rejected(
                                AdmissionRejection.InvalidCredential,
                            )
                        }
                        val offer = ResumableCredentialOffer(
                            offerId = SecureIds.id128(),
                            playerId = playerId,
                            hostPeerId = kit.localPeerId.value,
                            hostFingerprint = checkNotNull(kit.localFingerprint).value,
                            secret = SecureIds.rejoinToken256(),
                            generation = credential.generation + 1L,
                            issuedAtEpochMillis = now,
                            expiresAtEpochMillis = now + P2pKitRoomTransport.CREDENTIAL_MAX_AGE_MS,
                            gameId = gameProtocol?.gameId?.raw,
                            gameVersion = gameProtocol?.gameVersion,
                            roomId = roomId,
                            partyId = partyId,
                        )
                        val transaction = AdmissionOfferTransaction(
                            offer = offer,
                            confirmation = CompletableDeferred(),
                            kind = CredentialTransactionKind.Resume,
                        )
                        pendingByPlayer[playerId] = PendingConnection(
                            session = session,
                            displayName = displayName,
                            isRejoin = true,
                            peerFingerprint = peerFingerprint,
                            transaction = transaction,
                        )
                        admissionReservations += playerId
                        publishPendingAdmissions()
                        val matchedDigest = if (matchedGeneration == credential.generation) {
                            credential.digest.copyOf()
                        } else {
                            checkNotNull(credential.previousDigest).copyOf()
                        }
                        ResumePreparation.Ready(transaction, matchedGeneration, matchedDigest)
                    }
                }
            }
        } finally {
            providedDigest.fill(0)
        }

        when (prepared) {
            is ResumePreparation.Rejected -> rejectSession(session, prepared.reason)
            is ResumePreparation.Ready -> {
                val job = sessionScope.launch(start = CoroutineStart.LAZY) {
                    completeResume(playerId, session, displayName, prepared)
                }
                job.start()
            }
        }
    }

    @Suppress("LongMethod") // Resume commit and rollback must remain one transaction owner.
    private suspend fun completeResume(
        playerId: PlayerId,
        session: P2pSession,
        displayName: String,
        prepared: ResumePreparation.Ready,
    ) {
        val transaction = prepared.transaction
        try {
            sendRaw(
                session,
                HostMessage.ResumeOffered(transaction.offer, hostDisplayName),
            )
            val confirmed = withTimeoutOrNull(P2pKitRoomTransport.ADMISSION_CONFIRM_TIMEOUT_MS) {
                transaction.confirmation.await()
                true
            } ?: false
            if (!confirmed) {
                prepared.matchedDigest.fill(0)
                rollbackAdmission(playerId, session)
                attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { session.close() }
                return
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            withContext(NonCancellable) {
                rollbackAdmission(playerId, session)
                attemptCleanup(
                    diagnostics,
                    P2pDiagnosticRole.HOST,
                    preserveCancellation = false,
                ) { session.close() }
            }
            prepared.matchedDigest.fill(0)
            failure.rethrowIfCancellation()
            return
        }

        val commit = withContext(NonCancellable) { stateMutex.withLock {
            val pending = pendingByPlayer[playerId]
            val previousCredential = credentialsByPlayer[playerId]
            val previousMember = membersByPlayer[playerId] ?: return@withLock null
            if (
                playerId !in admissionReservations ||
                pending?.session !== session ||
                pending.transaction !== transaction ||
                previousCredential == null ||
                session.state.value != ConnectionState.Connected
            ) {
                null
            } else {
                val resumedMember = previousMember.copy(connected = true)
                val resumedCredential = HostCredential(
                    digest = SecureHashes.sha256Utf8(transaction.offer.secret),
                    generation = transaction.offer.generation,
                    peerFingerprint = pending.peerFingerprint,
                    offerId = transaction.offer.offerId,
                    expiresAtEpochMillis = transaction.offer.expiresAtEpochMillis,
                    previousDigest = prepared.matchedDigest.copyOf(),
                    previousGeneration = prepared.matchedGeneration,
                )
                if (!persistHostMembership(resumedMember, resumedCredential)) {
                    resumedCredential.wipe()
                    return@withLock null
                }
                admissionReservations.remove(playerId)
                pendingByPlayer.remove(playerId)
                publishPendingAdmissions()
                val oldSession = sessionsByPlayer[playerId]?.takeIf { it !== session }
                sessionsByPlayer[playerId] = session
                publishSessionsSnapshot()
                membersByPlayer[playerId] = resumedMember
                rejoinDeadlineByPlayer.remove(playerId)
                credentialsByPlayer[playerId] = resumedCredential
                val readyBarrier = ResumeReadyBarrier(
                    session = session,
                    offerId = transaction.offer.offerId,
                    generation = transaction.offer.generation,
                )
                resumeReadyByPlayer[playerId] = readyBarrier
                publishMembers()
                AdmissionCommit(oldSession, previousCredential, readyBarrier)
            }
        } } ?: run {
            prepared.matchedDigest.fill(0)
            rollbackAdmission(playerId, session)
            attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { session.close() }
            return
        }
        prepared.matchedDigest.fill(0)
        commit.previousSession?.let { previous ->
            attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { previous.close() }
        }
        commit.previousCredential?.wipe()
        try {
            sendRaw(
                session,
                HostMessage.ResumeCommitted(
                    playerId = playerId,
                    offerId = transaction.offer.offerId,
                    generation = transaction.offer.generation,
                ),
            )
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            withContext(NonCancellable) {
                attemptCleanup(
                    diagnostics,
                    P2pDiagnosticRole.HOST,
                    preserveCancellation = false,
                ) { session.close() }
            }
            failure.rethrowIfCancellation()
            return
        }
        val expectedBarrier = checkNotNull(commit.readyBarrier)
        val ready = withTimeoutOrNull(P2pKitRoomTransport.ADMISSION_CONFIRM_TIMEOUT_MS) {
            expectedBarrier.signal.await()
            stateMutex.withLock {
                val barrier = resumeReadyByPlayer[playerId]
                if (
                    barrier === expectedBarrier &&
                    barrier.ready &&
                    barrier.session === session &&
                    sessionsByPlayer[playerId] === session &&
                    session.state.value == ConnectionState.Connected
                ) {
                    resumeReadyByPlayer.remove(playerId)
                    true
                } else {
                    false
                }
            }
        } ?: false
        if (!ready) {
            stateMutex.withLock {
                if (resumeReadyByPlayer[playerId] === expectedBarrier) {
                    resumeReadyByPlayer.remove(playerId)
                }
            }
            attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { session.close() }
            return
        }
        _peerEvents.emit(PeerEvent.PeerReconnected(playerId, displayName))
        markActiveIfRestored()
    }

    private suspend fun handleAdmissionReady(
        playerId: PlayerId,
        session: P2pSession,
        ready: PeerMessage.AdmissionReady,
    ) {
        val matched = stateMutex.withLock {
            val barrier = admissionReadyByPlayer[playerId]
            if (
                barrier != null &&
                barrier.session === session &&
                barrier.offerId == ready.offerId &&
                barrier.generation == ready.generation
            ) {
                barrier.ready = true
                barrier.signal.complete(Unit)
                true
            } else {
                val credential = credentialsByPlayer[playerId]
                credential?.offerId == ready.offerId &&
                    credential.generation == ready.generation &&
                    sessionsByPlayer[playerId] === session
            }
        }
        if (!matched) rejectSession(session, AdmissionRejection.InvalidCredential)
    }

    private suspend fun handleResumeReady(
        playerId: PlayerId,
        session: P2pSession,
        ready: PeerMessage.ResumeReady,
    ) {
        val matched = stateMutex.withLock {
            val barrier = resumeReadyByPlayer[playerId]
            if (
                barrier != null &&
                barrier.session === session &&
                barrier.offerId == ready.offerId &&
                barrier.generation == ready.generation
            ) {
                barrier.ready = true
                barrier.signal.complete(Unit)
                true
            } else {
                val credential = credentialsByPlayer[playerId]
                credential?.offerId == ready.offerId &&
                    credential.generation == ready.generation &&
                    sessionsByPlayer[playerId] === session
            }
        }
        if (!matched) rejectSession(session, AdmissionRejection.InvalidCredential)
    }

    private suspend fun acknowledgeResumeCommit(
        playerId: PlayerId,
        acknowledgement: PeerMessage.ResumeCommitAck,
    ) {
        val obsolete = stateMutex.withLock {
            credentialsByPlayer[playerId]?.takeIf {
                it.offerId == acknowledgement.offerId &&
                    it.generation == acknowledgement.generation && it.previousDigest != null
            }?.let { credential ->
                val member = checkNotNull(membersByPlayer[playerId])
                if (!persistHostMembership(member, credential.copy(previousDigest = null, previousGeneration = null))) {
                    return@withLock null
                }
                credential.previousDigest.also {
                    credential.previousDigest = null
                    credential.previousGeneration = null
                }
            }
        }
        obsolete?.fill(0)
    }

    private sealed interface ResumePreparation {
        data class Rejected(val reason: AdmissionRejection) : ResumePreparation
        data class Ready(
            val transaction: AdmissionOfferTransaction,
            val matchedGeneration: Long,
            val matchedDigest: ByteArray,
        ) : ResumePreparation {
            override fun toString(): String = "ResumePreparation.Ready(redacted)"
        }
    }

    override suspend fun approveAdmission(playerId: PlayerId): Result<Unit, NetError> {
        if (!acceptsLocalGameCommands) return Result.Failure(NetError.SessionSuspended)
        val pending = stateMutex.withLock { pendingByPlayer[playerId] }
            ?: return Result.Failure(NetError.NotConnected)
        return admit(playerId, pending.session, pending.displayName, pending.isRejoin)
    }

    override suspend fun rejectAdmission(playerId: PlayerId): Result<Unit, NetError> {
        val pending = stateMutex.withLock {
            if (playerId in admissionReservations) {
                AdmissionRejectionResult.InFlight
            } else {
                pendingByPlayer.remove(playerId)?.let(AdmissionRejectionResult::Ready)
                    ?: AdmissionRejectionResult.Missing
            }.also { publishPendingAdmissions() }
        }
        when (pending) {
            AdmissionRejectionResult.InFlight -> return Result.Failure(NetError.CommandInFlight)
            AdmissionRejectionResult.Missing -> return Result.Failure(NetError.NotConnected)
            is AdmissionRejectionResult.Ready -> Unit
        }
        rejectSession(pending.connection.session, AdmissionRejection.HostDeclined)
        return Result.Success(Unit)
    }

    private suspend fun selectPartyGame(
        expected: GameProtocolRef,
        next: GameProtocolRef,
        seatLimit: Int,
        expectedMembers: Set<PlayerId>,
        checkpoint: HostedPartyCheckpoint? = null,
    ): Result<Unit, NetError> = stateMutex.withLock {
        if (partyId == null || !next.isValid() || seatLimit !in 2..(maxRemotePlayers + 1)) {
            return@withLock Result.Failure(NetError.InvalidInput)
        }
        if (left || !acceptsLocalGameCommands) return@withLock Result.Failure(NetError.SessionSuspended)
        if (admissionsClosed || pendingByPlayer.isNotEmpty() || admissionReadyByPlayer.isNotEmpty() ||
            resumeReadyByPlayer.isNotEmpty() || admissionReservations.isNotEmpty()
        ) {
            return@withLock Result.Failure(NetError.CommandInFlight)
        }
        if (partyGame != expected) return@withLock Result.Failure(NetError.StaleRoom)
        if (membersByPlayer.keys != expectedMembers) return@withLock Result.Failure(NetError.NotConnected)
        if (membersByPlayer.size >= seatLimit) return@withLock Result.Failure(NetError.RoomFull)
        if (checkpoint != null && persistHostedParty(checkpoint) is Result.Failure) {
            return@withLock Result.Failure(NetError.SecureStorageUnavailable)
        }
        partyGame = next
        remoteSeatLimit = seatLimit - 1
        Result.Success(Unit)
    }

    /**
     * Freeze this match's exact connected roster while keeping party membership
     * and rejoin credentials intact. The caller uses the roster from the
     * authority's current start attempt and aborts it if presence races Start.
     */
    internal suspend fun freezePartyMatch(
        id: SessionId,
        expectedRemotePlayers: Set<PlayerId>,
        checkpoint: HostedPartyCheckpoint? = null,
    ): Result<List<RoomMember>, NetError> {
        if (partyId == null) return Result.Failure(NetError.Unauthorized)
        val (members, pending) = stateMutex.withLock {
            if (left || !acceptsLocalGameCommands) return Result.Failure(NetError.SessionSuspended)
            if (lastReopenedMatch == id) return Result.Failure(NetError.CommandInFlight)
            matchAdmission?.let { active ->
                return if (active.id == id && active.members.map(RoomMember::playerId).toSet() == expectedRemotePlayers) {
                    Result.Success(active.members)
                } else {
                    Result.Failure(NetError.CommandInFlight)
                }
            }
            if (admissionReservations.isNotEmpty() || admissionReadyByPlayer.isNotEmpty() ||
                resumeReadyByPlayer.isNotEmpty()
            ) {
                return Result.Failure(NetError.CommandInFlight)
            }
            val connected = membersByPlayer.values.filter(RoomMember::connected)
            if (connected.map(RoomMember::playerId).toSet() != expectedRemotePlayers) {
                return Result.Failure(NetError.NotConnected)
            }
            if (checkpoint != null && persistHostedParty(checkpoint) is Result.Failure) {
                return Result.Failure(NetError.SecureStorageUnavailable)
            }
            matchAdmission = FrozenPartyMatch(id, connected)
            admissionsClosed = true
            val pending = pendingByPlayer.values.toList()
            pendingByPlayer.clear()
            publishPendingAdmissions()
            connected to pending
        }
        pending.forEach { rejectSession(it.session, AdmissionRejection.SessionStarted) }
        return Result.Success(members)
    }

    internal suspend fun reopenAfterPartyMatch(
        id: SessionId,
        checkpoint: HostedPartyCheckpoint? = null,
    ): Result<Unit, NetError> = stateMutex.withLock {
        if (partyId == null) return@withLock Result.Failure(NetError.Unauthorized)
        if (left || !acceptsLocalGameCommands) return@withLock Result.Failure(NetError.SessionSuspended)
        when (matchAdmission?.id) {
            id -> {
                if (checkpoint != null && persistHostedParty(checkpoint) is Result.Failure) {
                    return@withLock Result.Failure(NetError.SecureStorageUnavailable)
                }
                matchAdmission = null
                lastReopenedMatch = id
                admissionsClosed = false
                Result.Success(Unit)
            }
            null -> if (lastReopenedMatch == id) Result.Success(Unit) else Result.Failure(NetError.CommandInFlight)
            else -> Result.Failure(NetError.CommandInFlight)
        }
    }

    override suspend fun closeAdmissions(): Result<List<RoomMember>, NetError> {
        if (partyId != null) return Result.Failure(NetError.Unauthorized)
        if (!acceptsLocalGameCommands) return Result.Failure(NetError.SessionSuspended)
        data class FrozenRoster(
            val members: List<RoomMember>,
            val pending: List<PendingConnection>,
            val disconnectedSessions: List<P2pSession>,
            val discardedCredentials: List<HostCredential>,
        )

        val frozen = stateMutex.withLock {
            // An offered/committed credential is a transaction, not a lobby
            // seat. Starting through that transaction would either omit a
            // peer that was approved or include one that cannot yet receive
            // the first snapshot. Keep admissions open and make the caller
            // retry after the deterministic ready/rollback result.
            if (
                admissionReservations.isNotEmpty() ||
                admissionReadyByPlayer.isNotEmpty() ||
                resumeReadyByPlayer.isNotEmpty()
            ) {
                return@withLock null
            }

            admissionsClosed = true
            val pending = pendingByPlayer.values.toList()
            pendingByPlayer.clear()

            // A disconnected lobby member is not part of the frozen game
            // roster. Invalidate its capability atomically so it cannot rejoin
            // after gameplay starts as a seat the game never created.
            val disconnectedIds = membersByPlayer
                .filterValues { !it.connected }
                .keys
                .toList()
            val disconnectedSessions = disconnectedIds.mapNotNull(sessionsByPlayer::remove)
            if (disconnectedSessions.isNotEmpty()) publishSessionsSnapshot()
            val discardedCredentials = disconnectedIds.mapNotNull(credentialsByPlayer::remove)
            disconnectedIds.forEach { playerId ->
                membersByPlayer.remove(playerId)
                rejoinDeadlineByPlayer.remove(playerId)
            }

            publishPendingAdmissions()
            publishMembers()
            FrozenRoster(
                members = membersByPlayer.values.filter(RoomMember::connected),
                pending = pending,
                disconnectedSessions = disconnectedSessions,
                discardedCredentials = discardedCredentials,
            )
        } ?: return Result.Failure(NetError.CommandInFlight)

        frozen.discardedCredentials.forEach(HostCredential::wipe)
        frozen.pending.forEach { pending ->
            rejectSession(pending.session, AdmissionRejection.SessionStarted)
        }
        frozen.disconnectedSessions.forEach { session ->
            attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { session.close() }
        }
        return Result.Success(frozen.members)
    }

    /**
     * Revokes a frozen game seat as one host-owned transaction. Removing every
     * map entry under [stateMutex] makes a concurrent resume/admission commit
     * fail its identity checks; socket cleanup happens only after that
     * authoritative revocation is visible.
     */
    override suspend fun retireDisconnectedMember(
        playerId: PlayerId,
    ): Result<Unit, NetError> {
        if (playerId == hostPlayerId) return Result.Failure(NetError.Unauthorized)

        var failure: NetError? = null
        val retired = stateMutex.withLock {
            when {
                left -> {
                    failure = NetError.NotConnected
                    null
                }
                !admissionsClosed -> {
                    // Seat retirement is a gameplay operation. Lobby removal
                    // continues to use rejectAdmission/explicit peer Leave.
                    failure = NetError.InvalidInput
                    null
                }
                playerId !in previouslySeenPlayerIds -> {
                    failure = NetError.NotConnected
                    null
                }
                membersByPlayer[playerId]?.connected == true -> {
                    failure = NetError.AlreadyConnected
                    null
                }
                !persistHostMembership(removing = playerId) -> {
                    failure = NetError.SecureStorageUnavailable
                    null
                }
                else -> {
                    val sessions = linkedSetOf<P2pSession>()
                    sessionsByPlayer.remove(playerId)?.let(sessions::add)
                    publishSessionsSnapshot()
                    pendingByPlayer.remove(playerId)?.let { pending ->
                        sessions += pending.session
                        pending.transaction?.confirmation?.complete(Unit)
                    }
                    admissionReadyByPlayer.remove(playerId)?.let { barrier ->
                        sessions += barrier.session
                        barrier.signal.complete(Unit)
                    }
                    resumeReadyByPlayer.remove(playerId)?.let { barrier ->
                        sessions += barrier.session
                        barrier.signal.complete(Unit)
                    }
                    // Include a just-accepted physical session that has not yet
                    // reached one of the indexed transaction maps.
                    trackedSessions
                        .filterTo(sessions) { session ->
                            PlayerId(session.peer.id.value) == playerId
                        }
                    trackedSessions.removeAll(sessions)
                    admissionReservations.remove(playerId)
                    membersByPlayer.remove(playerId)
                    rejoinDeadlineByPlayer.remove(playerId)
                    val credential = credentialsByPlayer.remove(playerId)
                    publishMembers()
                    publishPendingAdmissions()
                    RetiredMemberResources(sessions, credential)
                }
            }
        }
        failure?.let { return Result.Failure(it) }

        // Once the mutex transition has committed, cancellation must not leave
        // a revoked credential resident in memory or an adopted socket alive.
        val resources = checkNotNull(retired)
        resources.credential?.wipe()
        withContext(NonCancellable) {
            resources.sessions.forEach { session ->
                attemptCleanup(
                    diagnostics,
                    P2pDiagnosticRole.HOST,
                    preserveCancellation = false,
                ) { session.close() }
            }
        }
        markActiveIfRestored()
        return Result.Success(Unit)
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod") // Admission reservation, commit, and ready barrier are one transaction.
    private suspend fun admit(
        playerId: PlayerId,
        session: P2pSession,
        displayName: String,
        isRejoin: Boolean,
    ): Result<Unit, NetError> {
        val transaction = when (val prepared = stateMutex.withLock {
            val pending = pendingByPlayer[playerId]
            when {
                pending?.session !== session -> null
                connectionRetention.isBackgrounded -> null
                playerId in admissionReservations -> AdmissionPreparation.InFlight
                pending.approvalDeadline?.hasPassedNow() == true -> {
                    pendingByPlayer.remove(playerId)
                    expiredApprovalSessions += session
                    publishPendingAdmissions()
                    AdmissionPreparation.Rejected(NetError.ApprovalExpired, AdmissionRejection.ApprovalExpired)
                }
                admissionsClosed -> {
                    pendingByPlayer.remove(playerId)
                    publishPendingAdmissions()
                    AdmissionPreparation.Rejected(
                        error = NetError.SessionStarted,
                        reason = AdmissionRejection.SessionStarted,
                    )
                }
                session.state.value != ConnectionState.Connected -> {
                    pendingByPlayer.remove(playerId)
                    publishPendingAdmissions()
                    null
                }
                playerId !in membersByPlayer &&
                    membersByPlayer.size + admissionReservations.count { it !in membersByPlayer } >=
                    remoteSeatLimit -> {
                    pendingByPlayer.remove(playerId)
                    publishPendingAdmissions()
                    AdmissionPreparation.Rejected(
                        error = NetError.RoomFull,
                        reason = AdmissionRejection.RoomFull,
                    )
                }
                else -> {
                    val now = nowMillis()
                    val offer = ResumableCredentialOffer(
                        offerId = SecureIds.id128(),
                        playerId = playerId,
                        hostPeerId = kit.localPeerId.value,
                        hostFingerprint = checkNotNull(kit.localFingerprint).value,
                        secret = SecureIds.rejoinToken256(),
                        generation = P2pKitRoomTransport.INITIAL_CREDENTIAL_GENERATION,
                        issuedAtEpochMillis = now,
                        expiresAtEpochMillis = now + P2pKitRoomTransport.CREDENTIAL_MAX_AGE_MS,
                        gameId = gameProtocol?.gameId?.raw,
                        gameVersion = gameProtocol?.gameVersion,
                        roomId = roomId,
                        partyId = partyId,
                    )
                    val transaction = AdmissionOfferTransaction(
                        offer = offer,
                        confirmation = CompletableDeferred(),
                        kind = CredentialTransactionKind.Admission,
                    )
                    admissionReservations += playerId
                    pending.transaction = transaction
                    AdmissionPreparation.Ready(transaction)
                }
            }
        }) {
            null -> return Result.Failure(NetError.NotConnected)
            is AdmissionPreparation.Rejected -> {
                rejectSession(session, prepared.reason)
                return Result.Failure(prepared.error)
            }
            AdmissionPreparation.InFlight -> return Result.Failure(NetError.CommandInFlight)
            is AdmissionPreparation.Ready -> prepared.transaction
        }
        diagnostics.event(
            P2pDiagnosticEventName.ADMISSION_RESERVED,
            P2pDiagnosticRole.HOST,
        )

        try {
            sendRaw(
                session,
                HostMessage.AdmissionOffered(transaction.offer, hostDisplayName),
            )
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            withContext(NonCancellable) {
                rollbackAdmission(playerId, session)
                attemptCleanup(
                    diagnostics,
                    P2pDiagnosticRole.HOST,
                    preserveCancellation = false,
                ) { session.close() }
            }
            failure.rethrowIfCancellation()
            return Result.Failure(NetError.TransportFailure("admission offer failed"))
        }

        val confirmed = try {
            withTimeoutOrNull(P2pKitRoomTransport.ADMISSION_CONFIRM_TIMEOUT_MS) {
                transaction.confirmation.await()
                true
            } ?: false
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            withContext(NonCancellable) {
                rollbackAdmission(playerId, session)
                attemptCleanup(
                    diagnostics,
                    P2pDiagnosticRole.HOST,
                    preserveCancellation = false,
                ) { session.close() }
            }
            failure.rethrowIfCancellation()
            return Result.Failure(NetError.TransportFailure("admission confirmation failed"))
        }
        if (!confirmed) {
            rollbackAdmission(playerId, session)
            attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { session.close() }
            return Result.Failure(NetError.Timeout)
        }

        val commit = withContext(NonCancellable) { stateMutex.withLock {
            val pending = pendingByPlayer[playerId]
            if (
                playerId !in admissionReservations ||
                pending?.session !== session ||
                pending.transaction !== transaction ||
                session.state.value != ConnectionState.Connected
            ) {
                null
            } else {
                val member = RoomMember(
                    playerId, displayName, connected = true, partySupportedGames = pending.partySupportedGames,
                )
                val credential = HostCredential(
                    digest = SecureHashes.sha256Utf8(transaction.offer.secret),
                    generation = transaction.offer.generation,
                    peerFingerprint = pending.peerFingerprint,
                    offerId = transaction.offer.offerId,
                    expiresAtEpochMillis = transaction.offer.expiresAtEpochMillis,
                )
                if (!persistHostMembership(member, credential)) {
                    credential.wipe()
                    return@withLock null
                }
                admissionReservations.remove(playerId)
                pendingByPlayer.remove(playerId)
                publishPendingAdmissions()
                val old = sessionsByPlayer[playerId]?.takeIf { it !== session }
                sessionsByPlayer[playerId] = session
                publishSessionsSnapshot()
                membersByPlayer[playerId] = member
                previouslySeenPlayerIds += playerId
                rejoinDeadlineByPlayer.remove(playerId)
                val oldCredential = credentialsByPlayer.put(playerId, credential)
                val readyBarrier = AdmissionReadyBarrier(
                    session = session,
                    offerId = transaction.offer.offerId,
                    generation = transaction.offer.generation,
                )
                admissionReadyByPlayer[playerId] = readyBarrier
                publishMembers()
                AdmissionCommit(
                    previousSession = old,
                    previousCredential = oldCredential,
                    admissionReadyBarrier = readyBarrier,
                )
            }
        } } ?: run {
            rollbackAdmission(playerId, session)
            attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { session.close() }
            return Result.Failure(NetError.NotConnected)
        }
        diagnostics.event(
            P2pDiagnosticEventName.ADMISSION_COMMITTED,
            P2pDiagnosticRole.HOST,
            P2pDiagnosticResult.SUCCESS,
        )
        commit.previousSession?.let { previous ->
            attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { previous.close() }
        }
        commit.previousCredential?.wipe()
        try {
            sendRaw(
                session,
                HostMessage.AdmissionCommitted(
                    playerId = playerId,
                    offerId = transaction.offer.offerId,
                    generation = transaction.offer.generation,
                ),
            )
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            withContext(NonCancellable) {
                attemptCleanup(
                    diagnostics,
                    P2pDiagnosticRole.HOST,
                    preserveCancellation = false,
                ) { session.close() }
            }
            failure.rethrowIfCancellation()
            // Confirmation proves that the peer durably owns this committed
            // capability. A lost commit frame is recovered through resume;
            // rolling back here would create a split-brain credential.
        }
        val expectedBarrier = checkNotNull(commit.admissionReadyBarrier)
        val ready = withTimeoutOrNull(P2pKitRoomTransport.ADMISSION_CONFIRM_TIMEOUT_MS) {
            expectedBarrier.signal.await()
            stateMutex.withLock {
                val barrier = admissionReadyByPlayer[playerId]
                if (
                    barrier === expectedBarrier &&
                    barrier.ready &&
                    barrier.session === session &&
                    sessionsByPlayer[playerId] === session &&
                    session.state.value == ConnectionState.Connected
                ) {
                    admissionReadyByPlayer.remove(playerId)
                    true
                } else {
                    false
                }
            }
        } ?: false
        if (!ready) {
            stateMutex.withLock {
                if (admissionReadyByPlayer[playerId] === expectedBarrier) {
                    admissionReadyByPlayer.remove(playerId)
                }
            }
            attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { session.close() }
            return Result.Failure(NetError.Timeout)
        }
        if (isRejoin) {
            _peerEvents.emit(PeerEvent.PeerReconnected(playerId, displayName))
        } else {
            _peerEvents.emit(PeerEvent.PeerJoined(playerId, displayName))
        }
        markActiveIfRestored()
        return Result.Success(Unit)
    }

    private suspend fun rollbackAdmission(playerId: PlayerId, session: P2pSession) {
        stateMutex.withLock {
            admissionReservations.remove(playerId)
            if (pendingByPlayer[playerId]?.session === session) {
                pendingByPlayer.remove(playerId)
                publishPendingAdmissions()
            }
        }
        diagnostics.event(
            P2pDiagnosticEventName.ADMISSION_ROLLED_BACK,
            P2pDiagnosticRole.HOST,
        )
    }

    private sealed interface AdmissionPreparation {
        data object InFlight : AdmissionPreparation
        data class Ready(val transaction: AdmissionOfferTransaction) : AdmissionPreparation
        data class Rejected(
            val error: NetError,
            val reason: AdmissionRejection,
        ) : AdmissionPreparation
    }

    private sealed interface AdmissionRequestResult {
        data class Accepted(
            val admission: PendingAdmission,
            val emitEvent: Boolean,
            val lobby: AdmissionLobbyInfo?,
        ) : AdmissionRequestResult

        data class Rejected(val reason: AdmissionRejection) : AdmissionRequestResult
    }

    private sealed interface AdmissionRejectionResult {
        data object InFlight : AdmissionRejectionResult
        data object Missing : AdmissionRejectionResult
        data class Ready(val connection: PendingConnection) : AdmissionRejectionResult
    }

    private data class AdmissionCommit(
        val previousSession: P2pSession?,
        val previousCredential: HostCredential?,
        val readyBarrier: ResumeReadyBarrier? = null,
        val admissionReadyBarrier: AdmissionReadyBarrier? = null,
    )

    private fun pendingAdmissionLimit(): Int =
        (remoteSeatLimit + P2pTrafficLimits.SESSION_ADMISSION_HEADROOM)
            .coerceAtMost(P2pTrafficLimits.MAX_PENDING_ADMISSION_REQUESTS)

    private fun trackedSessionLimit(): Int =
        (remoteSeatLimit + P2pTrafficLimits.SESSION_ADMISSION_HEADROOM)
            .coerceAtMost(P2pTrafficLimits.MAX_TRACKED_SESSIONS)

    private suspend fun enforceTrafficDecision(
        decision: InboundTrafficDecision,
        session: P2pSession,
        reason: P2pDiagnosticReason,
    ): Boolean = when (decision) {
        InboundTrafficDecision.Accept -> true
        InboundTrafficDecision.Drop -> {
            diagnostics.event(
                P2pDiagnosticEventName.FRAME_DROPPED,
                P2pDiagnosticRole.HOST,
                P2pDiagnosticResult.REJECTED,
                reason,
            )
            false
        }
        InboundTrafficDecision.Disconnect -> {
            diagnostics.event(
                P2pDiagnosticEventName.PEER_RATE_LIMITED,
                P2pDiagnosticRole.HOST,
                P2pDiagnosticResult.REJECTED,
                reason,
            )
            try {
                session.close()
            } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                failure.rethrowIfCancellation()
            }
            false
        }
    }

    private fun nowMillis(): Long = currentTimeMillis()

    private suspend fun rejectSession(
        session: P2pSession,
        reason: AdmissionRejection,
    ) {
        diagnostics.event(
            if (reason == AdmissionRejection.IncompatibleProtocol) {
                P2pDiagnosticEventName.PROTOCOL_REJECTED
            } else {
                P2pDiagnosticEventName.ADMISSION_REJECTED
            },
            P2pDiagnosticRole.HOST,
            P2pDiagnosticResult.REJECTED,
            reason.toDiagnosticReason(),
        )
        attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) {
            sendRaw(session, HostMessage.AdmissionRejected(reason))
        }
        delay(P2pKitRoomTransport.ADMISSION_REJECTION_FLUSH_MS)
        attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { session.close() }
    }

    private suspend fun sendRaw(session: P2pSession, message: HostMessage) {
        val bytes = codec.encode(message)
        check(bytes.size <= P2pKitRoomTransport.MAX_ROOM_FRAME_BYTES)
        session.send(P2pMessage.Binary(bytes))
    }

    private fun publishMembers() {
        _members.value = membersByPlayer.values.toList()
    }

    private suspend fun activateRecovery(): Result<Unit, NetError> {
        val activate = stateMutex.withLock {
            if (left) return Result.Failure(NetError.NotConnected)
            recoveryPending.also { recoveryPending = false }
        }
        if (!activate) return Result.Success(Unit)
        return try {
            startRoomAdvertising()
            Result.Success(Unit)
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            Result.Failure(NetError.TransportFailure("Party advertising failed"))
        }
    }

    /** stateMutex owns both the lobby checkpoint and the membership used to seal it. */
    private suspend fun persistHostedParty(
        checkpoint: HostedPartyCheckpoint,
        changed: RoomMember? = null,
        credential: HostCredential? = null,
        removing: PlayerId? = null,
    ): Result<Unit, NetError> {
        val store = hostedPartyStore ?: return Result.Success(Unit)
        val identity = checkNotNull(partyId)
        val prior = durableLobby
        if (prior != null && checkpoint.revision < prior.revision) return Result.Failure(NetError.StaleRoom)
        val roster = membersByPlayer.toMutableMap()
        if (removing != null) roster.remove(removing)
        if (changed != null) roster[changed.playerId] = changed
        val credentials = roster.values.map { member ->
            val current = if (member.playerId == changed?.playerId) checkNotNull(credential)
                else credentialsByPlayer.getValue(member.playerId)
            StoredHostedPartyMember(
                member.playerId, member.displayName, member.partySupportedGames, current.peerFingerprint,
                current.offerId, current.generation, current.digest.toHexString(), current.expiresAtEpochMillis,
                current.previousGeneration, current.previousDigest?.toHexString(),
                rejoinDeadlineByPlayer[member.playerId].takeUnless { member.connected },
            )
        }
        val persisted = checkpoint.copy(
            lobby = checkpoint.lobby.copy(members = listOf(PublicPartySeat(hostPlayerId, hostDisplayName,
                connected = true, ready = false, inActiveMatch = false)) + roster.values.map { member ->
                PublicPartySeat(member.playerId, member.displayName, connected = false, ready = false, inActiveMatch = false)
            }),
            cursors = checkpoint.cursors.filter { it.player in roster },
        )
        val record = StoredHostedParty(
            identity, roomId, roomCode, checkNotNull(_info.value.roomTag), hostPlayerId,
            checkNotNull(kit.localFingerprint).value, maxRemotePlayers, persisted, credentials, nowMillis(),
        )
        return store.save(record).also { if (it is Result.Success) durableLobby = persisted }
    }

    private suspend fun persistHostMembership(
        member: RoomMember? = null,
        credential: HostCredential? = null,
        removing: PlayerId? = null,
    ): Boolean {
        if (hostedPartyStore == null) return true
        val checkpoint = durableLobby ?: return false
        return persistHostedParty(checkpoint, member, credential, removing) is Result.Success
    }

    private suspend fun reapExpiredApprovals() {
        while (true) {
            val (expired, nextDelayMs) = stateMutex.withLock {
                val waiting = pendingByPlayer.filterValues { it.transaction == null }
                val due = waiting.filterValues { it.approvalDeadline?.hasPassedNow() == true }
                if (due.isNotEmpty()) {
                    due.forEach { (id, pending) ->
                        pendingByPlayer.remove(id)
                        expiredApprovalSessions += pending.session
                    }
                    publishPendingAdmissions(notifyReaper = false)
                }
                val waitMs = (waiting - due.keys).values.mapNotNull { it.approvalDeadline }
                    .minOfOrNull { -it.elapsedNow().inWholeMilliseconds }
                due.values to waitMs
            }
            // Closing one physical connection must not delay other deadlines.
            expired.forEach { pending ->
                sessionScope.launch {
                    rejectSession(pending.session, AdmissionRejection.ApprovalExpired)
                }
            }
            if (nextDelayMs == null) {
                pendingApprovalChanged.receive()
            } else {
                withTimeoutOrNull(nextDelayMs.coerceAtLeast(1L)) { pendingApprovalChanged.receive() }
            }
        }
    }

    private fun publishPendingAdmissions(notifyReaper: Boolean = true) {
        if (notifyReaper) pendingApprovalChanged.trySend(Unit)
        _pendingAdmissions.value = pendingByPlayer.map { (playerId, pending) ->
            PendingAdmission(
                playerId, pending.displayName, pending.isRejoin, pending.partySupportedGames,
                approvalDeadline = pending.approvalDeadline.takeIf { pending.transaction == null },
            )
        }
    }

    /** Caller holds [stateMutex]. Publishes an immutable map for lock-free hot-path dispatch. */
    private fun publishSessionsSnapshot() {
        sessionsSnapshot = LinkedHashMap(sessionsByPlayer)
    }

    private fun trafficNowMillis(): Long = trafficOrigin.elapsedNow().inWholeMilliseconds

    private fun canAdvertiseLocked(): Boolean =
        !left && !recoveryPending && !connectionRetention.isBackgrounded &&
            (_lifecycle.value == RoomLifecycleState.Active || _lifecycle.value is RoomLifecycleState.Resuming)

    private fun isHalfOpenReplacementLocked(
        currentSession: P2pSession?,
        incomingSession: P2pSession,
        playerId: PlayerId,
    ): Boolean {
        if (currentSession == null || currentSession === incomingSession) return false
        if (playerId !in rejoinDeadlineByPlayer) return true
        val state = currentSession.state.value
        val activeOrClosing = state == ConnectionState.Connected || state == ConnectionState.Closing
        return activeOrClosing && currentSession !in lifecycleRetiredSessions
    }

    private suspend fun startRoomAdvertising() = advertisingMutex.withLock {
        val mayStart = stateMutex.withLock {
            !left && !recoveryPending &&
                (_lifecycle.value == RoomLifecycleState.Active || _lifecycle.value is RoomLifecycleState.Resuming)
        }
        if (mayStart) kit.startAdvertising()
    }

    private suspend fun stopRoomAdvertising() = advertisingMutex.withLock { kit.stopAdvertising() }

    private fun launchBoundedRejection(session: P2pSession, reason: AdmissionRejection) {
        if (!rejectionPermits.tryAcquire()) {
            sessionScope.launch {
                attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { session.close() }
            }
            return
        }
        sessionScope.launch {
            try {
                rejectSession(session, reason)
            } finally {
                rejectionPermits.release()
            }
        }
    }

    private suspend fun ensureAdvertisingActive() {
        try {
            startRoomAdvertising()
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            diagnostics.event(
                P2pDiagnosticEventName.CLEANUP_FAILED,
                P2pDiagnosticRole.HOST,
                P2pDiagnosticResult.FAILURE,
                P2pDiagnosticReason.LIFECYCLE,
            )
            scheduleAdvertisingRecoveryIfNeeded()
        }
    }

    private suspend fun scheduleAdvertisingRecoveryIfNeeded() {
        val shouldRetry = stateMutex.withLock {
            !left && !recoveryPending && !connectionRetention.isBackgrounded &&
                (_lifecycle.value == RoomLifecycleState.Active || _lifecycle.value is RoomLifecycleState.Resuming) &&
                advertisingRetryJob?.isActive != true
        }
        if (!shouldRetry) return
        val job = sessionScope.launch(start = CoroutineStart.LAZY) {
            var delayMs = ADVERTISING_RETRY_INITIAL_MS
            while (true) {
                val active = stateMutex.withLock {
                    !left && !recoveryPending && !connectionRetention.isBackgrounded &&
                        (_lifecycle.value == RoomLifecycleState.Active ||
                            _lifecycle.value is RoomLifecycleState.Resuming)
                }
                if (!active) return@launch
                val started = try {
                    startRoomAdvertising()
                    true
                } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                    failure.rethrowIfCancellation()
                    false
                }
                if (started) return@launch
                if (withTimeoutOrNull(delayMs) { advertisingWakeup.receiveCatching().isClosed } == true) {
                    return@launch
                }
                delayMs = (delayMs * 2L).coerceAtMost(ADVERTISING_RETRY_MAX_MS)
            }
        }
        val accepted = stateMutex.withLock {
            if (left || advertisingRetryJob?.isActive == true) {
                false
            } else {
                advertisingRetryJob = job
                true
            }
        }
        if (accepted) job.start() else job.cancel()
    }

    override suspend fun retainInBackground(
        atEpochMillis: Long,
        deadlineEpochMillis: Long,
    ): RetainedRoomConnection? = retainInBackground(
        atEpochMillis = atEpochMillis,
        deadlineEpochMillis = deadlineEpochMillis,
        budget = ConnectionGraceBudget(atEpochMillis, deadlineEpochMillis, nowMillis(), recoveryElapsedMillis),
    )

    override suspend fun retainInBackground(
        atEpochMillis: Long,
        deadlineEpochMillis: Long,
        budget: ConnectionGraceBudget,
    ): RetainedRoomConnection? {
        val retained = stateMutex.withLock {
            val healthy = !left && _lifecycle.value == RoomLifecycleState.Active && admissionsClosed &&
                pendingByPlayer.isEmpty() && admissionReservations.isEmpty() &&
                admissionReadyByPlayer.isEmpty() && resumeReadyByPlayer.isEmpty() &&
                trackedSessions.size == sessionsByPlayer.size &&
                membersByPlayer.size == sessionsByPlayer.size &&
                membersByPlayer.values.all(RoomMember::connected) &&
                sessionsByPlayer.values.none { it in lifecycleRetiredSessions }
            if (healthy) {
                connectionRetention.retain(
                    atEpochMillis,
                    deadlineEpochMillis,
                    sessionsByPlayer.values.toList(),
                    budget = budget,
                )
            } else {
                connectionRetention.suspendNow()
                null
            }
        } ?: return null
        // Existing authenticated sockets may remain usable; new admissions may not.
        stopRoomAdvertising()
        return retained
    }

    override suspend fun resumeRetainedConnection(atEpochMillis: Long): Boolean {
        var restored = false
        try {
            restored = connectionRetention.resume(atEpochMillis) { startRoomAdvertising() }
            return restored
        } finally {
            // Leave, replacement, timeout, or loss can win while advertising
            // starts off-lock. Never leave a late advertisement for that room.
            if (!restored) withContext(NonCancellable) {
                withTimeoutOrNull(RETAINED_ADVERTISING_CLEANUP_TIMEOUT_MS) {
                    attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { stopRoomAdvertising() }
                }
            }
        }
    }

    override suspend fun appBackgrounded(atEpochMillis: Long) = appBackgrounded(atEpochMillis, atEpochMillis)

    override suspend fun appBackgrounded(atEpochMillis: Long, observedAtEpochMillis: Long) {
        data class BackgroundTransition(
            val deadline: Long,
            val delayMs: Long,
            val sessions: List<P2pSession>,
        )

        val transition = stateMutex.withLock {
            connectionRetention.suspendNow()
            advertisingRetryJob?.cancel()
            advertisingRetryJob = null
            if (left) return@withLock null
            when (val current = _lifecycle.value) {
                RoomLifecycleState.Active -> {
                    val deadline = atEpochMillis + appResumeGraceMs
                    val rejoinDeadline = minOf(deadline, observedAtEpochMillis + P2pKitRoomTransport.REJOIN_GRACE_MS)
                    _lifecycle.value = RoomLifecycleState.Suspended(
                        deadline,
                    )
                    membersByPlayer.keys.toList().forEach { playerId ->
                        membersByPlayer[playerId] =
                            checkNotNull(membersByPlayer[playerId]).copy(connected = false)
                        rejoinDeadlineByPlayer.getOrPut(playerId) { rejoinDeadline }
                    }
                    lifecycleRetiredSessions += trackedSessions
                    publishMembers()
                    BackgroundTransition(
                        deadline,
                        (deadline - observedAtEpochMillis).coerceIn(0L, appResumeGraceMs),
                        trackedSessions.toList(),
                    )
                }
                is RoomLifecycleState.Resuming -> {
                    val rejoinDeadline = minOf(
                        current.resumeDeadlineEpochMillis,
                        observedAtEpochMillis + P2pKitRoomTransport.REJOIN_GRACE_MS,
                    )
                    _lifecycle.value = RoomLifecycleState.Suspended(
                        current.resumeDeadlineEpochMillis,
                    )
                    membersByPlayer.keys.toList().forEach { playerId ->
                        membersByPlayer[playerId] =
                            checkNotNull(membersByPlayer[playerId]).copy(connected = false)
                        rejoinDeadlineByPlayer.getOrPut(playerId) { rejoinDeadline }
                    }
                    lifecycleRetiredSessions += trackedSessions
                    publishMembers()
                    BackgroundTransition(
                        current.resumeDeadlineEpochMillis,
                        (current.resumeDeadlineEpochMillis - observedAtEpochMillis).coerceIn(0L, appResumeGraceMs),
                        trackedSessions.toList(),
                    )
                }
                is RoomLifecycleState.Suspended,
                RoomLifecycleState.Expired,
                RoomLifecycleState.Closed -> null
            }
        }
        if (transition == null) return
        diagnostics.event(
            P2pDiagnosticEventName.LIFECYCLE_SUSPENDED,
            P2pDiagnosticRole.HOST,
        )
        if (transition.delayMs == 0L ||
            !scheduleLifecycleExpiry(transition.deadline, transition.delayMs, launchOnZeroRemaining = false)
        ) {
            expireLifecycle(transition.deadline)
            return
        }
        kit.notifyAppBackgrounded()
        try {
            // P2pKit's notification starts cleanup asynchronously. Await the
            // host feature here so a rapid foreground cannot race an old stop.
            withTimeoutOrNull(BACKGROUND_TEARDOWN_TIMEOUT_MS) { stopRoomAdvertising() }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            diagnostics.event(
                P2pDiagnosticEventName.CLEANUP_FAILED,
                P2pDiagnosticRole.HOST,
                P2pDiagnosticResult.FAILURE,
                P2pDiagnosticReason.LIFECYCLE,
            )
        }
        // P2pKit's CloseActiveSessions policy launches cleanup asynchronously.
        // Await an idempotent close for every room-owned session so a rapid
        // foreground cannot reactivate a socket whose background close is
        // still queued inside the kit.
        closeSessionsConcurrently(transition.sessions, preserveCancellation = true)
    }

    override suspend fun appForegrounded(atEpochMillis: Long) {
        val deadline = stateMutex.withLock {
            if (left) return@withLock null
            when (val current = _lifecycle.value) {
                is RoomLifecycleState.Suspended -> current.resumeDeadlineEpochMillis
                is RoomLifecycleState.Resuming -> current.resumeDeadlineEpochMillis
                RoomLifecycleState.Active,
                RoomLifecycleState.Expired,
                RoomLifecycleState.Closed -> null
            }
        } ?: return
        if (atEpochMillis >= deadline) {
            expireLifecycle(deadline)
            return
        }
        stateMutex.withLock {
            if (left || !hasLifecycleDeadline(deadline)) return
            _lifecycle.value = RoomLifecycleState.Resuming(deadline)
            connectionRetention.foregrounded()
        }
        diagnostics.event(
            P2pDiagnosticEventName.LIFECYCLE_RESUME_STARTED,
            P2pDiagnosticRole.HOST,
        )
        if (!scheduleLifecycleExpiry(deadline, deadline - atEpochMillis)) return
        kit.notifyAppForegrounded()
        ensureAdvertisingActive()
        markActiveIfRestored()
    }

    private suspend fun markActiveIfRestored() {
        val expiryJob = stateMutex.withLock {
            if (
                !left && _lifecycle.value is RoomLifecycleState.Resuming &&
                membersByPlayer.values.all(RoomMember::connected)
            ) {
                _lifecycle.value = RoomLifecycleState.Active
                lifecycleExpiryJob.also { lifecycleExpiryJob = null }
            } else {
                null
            }
        }
        expiryJob?.cancel()
        if (expiryJob != null) {
            diagnostics.event(
                P2pDiagnosticEventName.LIFECYCLE_RESUMED,
                P2pDiagnosticRole.HOST,
                P2pDiagnosticResult.SUCCESS,
            )
        }
    }

    private suspend fun scheduleLifecycleExpiry(
        deadline: Long,
        delayMs: Long,
        launchOnZeroRemaining: Boolean = true,
    ): Boolean =
        stateMutex.withLock {
            if (left || !hasLifecycleDeadline(deadline)) return@withLock false
            val remaining = lifecycleExpiryBudget.remaining(
                deadline = deadline,
                requestedDelay = delayMs.coerceAtMost(appResumeGraceMs).coerceAtLeast(0L),
                newWindow = lifecycleExpiryJob == null,
            )
            lifecycleExpiryJob?.cancel()
            if (remaining == 0L && !launchOnZeroRemaining) {
                lifecycleExpiryJob = null
                return@withLock false
            }
            lifecycleExpiryJob = scope.launch {
                delay(remaining)
                expireLifecycle(deadline)
            }
            // Timer cleanup stays off the caller; expired foreground must not start native work.
            remaining > 0L
        }

    /** Caller holds stateMutex; a stale foreground may never replace terminal state. */
    private fun hasLifecycleDeadline(deadline: Long): Boolean = when (val current = _lifecycle.value) {
        is RoomLifecycleState.Suspended -> current.resumeDeadlineEpochMillis == deadline
        is RoomLifecycleState.Resuming -> current.resumeDeadlineEpochMillis == deadline
        else -> false
    }

    private suspend fun expireLifecycle(deadline: Long) {
        val shouldLeave = stateMutex.withLock {
            val currentDeadline = when (val current = _lifecycle.value) {
                is RoomLifecycleState.Suspended -> current.resumeDeadlineEpochMillis
                is RoomLifecycleState.Resuming -> current.resumeDeadlineEpochMillis
                RoomLifecycleState.Active,
                RoomLifecycleState.Expired,
                RoomLifecycleState.Closed -> null
            }
            if (currentDeadline == deadline) {
                lifecycleExpiryJob = null
                _lifecycle.value = RoomLifecycleState.Expired
                true
            } else {
                false
            }
        }
        if (shouldLeave) {
            diagnostics.event(
                P2pDiagnosticEventName.LIFECYCLE_EXPIRED,
                P2pDiagnosticRole.HOST,
                P2pDiagnosticResult.TIMEOUT,
                P2pDiagnosticReason.LIFECYCLE,
            )
            leave()
        }
    }

    /**
     * Removes [playerId] from the lobby in response to an explicit
     * [PeerMessage.LeaveNotice], and closes the underlying session so the
     * per-session collectors finish naturally. The state-watch job will
     * later see [ConnectionState.Closed] but will skip its own cleanup
     * because we already cleared `sessionsByPlayer[playerId]` here.
     *
     * Guards against a stale-session race: a returning peer (same
     * `PlayerId`) can land a new incoming session in `handleIncomingSession`
     * before this LeaveNotice handler runs — in which case the registered
     * session no longer `===` ours, and we must NOT remove the new member.
     */
    private suspend fun handleExplicitLeave(
        playerId: PlayerId,
        displayName: String,
        session: P2pSession,
    ) {
        val (removed, persistFailed) = stateMutex.withLock {
            if (sessionsByPlayer[playerId] !== session) {
                false to false
            } else {
                val persisted = persistHostMembership(removing = playerId)
                sessionsByPlayer.remove(playerId)
                publishSessionsSnapshot()
                membersByPlayer.remove(playerId)
                credentialsByPlayer.remove(playerId)?.wipe()
                rejoinDeadlineByPlayer.remove(playerId)
                admissionReadyByPlayer.remove(playerId)?.signal?.complete(Unit)
                resumeReadyByPlayer.remove(playerId)?.signal?.complete(Unit)
                publishMembers()
                true to !persisted
            }
        }
        if (!removed) {
            return
        }
        if (persistFailed) {
            diagnostics.event(
                P2pDiagnosticEventName.CLEANUP_FAILED,
                P2pDiagnosticRole.HOST,
                P2pDiagnosticResult.FAILURE,
                P2pDiagnosticReason.LIFECYCLE,
            )
        }
        diagnostics.event(
            P2pDiagnosticEventName.CONNECTION_CLOSED,
            P2pDiagnosticRole.HOST,
            reason = P2pDiagnosticReason.DISCONNECTED,
        )
        _peerEvents.emit(PeerEvent.PeerLeft(playerId, displayName))
        markActiveIfRestored()
        // Best-effort cooperative close so the per-session collectors
        // complete. We deliberately don't await it (close is suspending);
        // launching keeps this helper synchronous for the collect lambda.
        attemptCleanup(diagnostics, P2pDiagnosticRole.HOST) { session.close() }
    }

    override suspend fun send(target: SendTarget, message: HostMessage): Result<Unit, NetError> {
        if (target == SendTarget.Broadcast && message is HostMessage.PlayerSnapshot) {
            return Result.Failure(NetError.Unauthorized)
        }
        val partyHeader = when (message) {
            is HostMessage.PartySnapshot -> message.header
            is HostMessage.PartyCommandResult -> message.header
            else -> null
        }
        if (partyHeader != null && (partyHeader.partyId != partyId || partyHeader.protocol != PARTY_WIRE_VERSION)) {
            return Result.Failure(NetError.Unauthorized)
        }
        val directSession: P2pSession?
        val broadcastTargets: List<P2pSession>?
        when (target) {
            SendTarget.Broadcast -> {
                val connected = sessionsSnapshot.values.filter { it.state.value == ConnectionState.Connected }
                if (connected.isEmpty()) return Result.Failure(NetError.NotConnected)
                directSession = null
                broadcastTargets = connected
            }
            is SendTarget.Direct -> {
                val session = sessionsSnapshot[target.playerId]
                    ?: return Result.Failure(NetError.NotConnected)
                if (session.state.value != ConnectionState.Connected) {
                    return Result.Failure(NetError.NotConnected)
                }
                directSession = session
                broadcastTargets = null
            }
        }
        val bytes = try {
            codec.encode(message)
        } catch (_: IllegalArgumentException) {
            return Result.Failure(NetError.PayloadTooLarge)
        }
        val payload = P2pMessage.Binary(bytes)
        val result = try {
            if (directSession != null) {
                directSession.send(payload)
                Result.Success(Unit)
            } else {
                broadcast(checkNotNull(broadcastTargets), payload)
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            Result.Failure(NetError.TransportFailure("send failed"))
        }
        if (result is Result.Success) {
            when (message) {
                is HostMessage.CommandResult ->
                    diagnostics.recordCommandResult(message.status, P2pDiagnosticRole.HOST)
                is HostMessage.PlayerSnapshot -> diagnostics.event(
                    P2pDiagnosticEventName.SNAPSHOT_SENT,
                    P2pDiagnosticRole.HOST,
                    P2pDiagnosticResult.SUCCESS,
                )
                else -> Unit
            }
        }
        return result
    }

    private suspend fun broadcast(
        targets: List<P2pSession>,
        payload: P2pMessage.Binary,
    ): Result<Unit, NetError> {
        if (targets.isEmpty()) return Result.Failure(NetError.NotConnected)
        if (targets.size == 1) {
            return try {
                targets.first().send(payload)
                Result.Success(Unit)
            } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                failure.rethrowIfCancellation()
                Result.Failure(NetError.TransportFailure("send failed"))
            }
        }
        val outcomes = coroutineScope {
            targets.map { session ->
                async { sendBroadcastTarget(session, payload) }
            }.awaitAll()
        }
        // A broadcast that fails on any connected peer reports delivery failure;
        // callers must not treat a partially-delivered snapshot as synchronized.
        return if (outcomes.any { !it }) {
            Result.Failure(NetError.TransportFailure("send failed"))
        } else {
            Result.Success(Unit)
        }
    }

    private suspend fun sendBroadcastTarget(
        session: P2pSession,
        payload: P2pMessage.Binary,
    ): Boolean = try {
        session.send(payload)
        true
    } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
        failure.rethrowIfCancellation()
        false
    }

    private suspend fun closeSessionsConcurrently(
        sessions: List<P2pSession>,
        preserveCancellation: Boolean,
    ) {
        if (sessions.isEmpty()) return
        coroutineScope {
            sessions.map { session ->
                async { closeSessionWithTimeout(session, preserveCancellation) }
            }.awaitAll()
        }
    }

    private suspend fun closeSessionWithTimeout(
        session: P2pSession,
        preserveCancellation: Boolean,
    ) {
        attemptCleanup(
            diagnostics,
            P2pDiagnosticRole.HOST,
            preserveCancellation = preserveCancellation,
        ) {
            withTimeoutOrNull(BACKGROUND_TEARDOWN_TIMEOUT_MS) { session.close() }
        }
    }

    /** A host cannot author a [PeerMessage]; calling this is a contract violation. */
    override suspend fun sendToHost(message: PeerMessage): Result<Unit, NetError> =
        Result.Failure(NetError.Unauthorized)

    override suspend fun leave() {
        val (shouldLeave, expiryJob, retryJob) = stateMutex.withLock {
            if (left) Triple(false, null, null) else {
                left = true
                connectionRetention.suspendNow()
                Triple(
                    true,
                    lifecycleExpiryJob.also { lifecycleExpiryJob = null },
                    advertisingRetryJob.also { advertisingRetryJob = null },
                )
            }
        }
        if (!shouldLeave) {
            return
        }
        // The first caller has set the terminal `left` guard, so it must finish
        // cleanup even if the owning UI/lifecycle coroutine is cancelled.
        withContext(NonCancellable) {
            expiryJob?.cancel()
            retryJob?.cancel()
            advertisingWakeup.close()
            diagnostics.event(
                P2pDiagnosticEventName.CLEANUP_STARTED,
                P2pDiagnosticRole.HOST,
                count = diagnosticCount(stateMutex.withLock { trackedSessions.size }),
            )
            // Stop advertising FIRST and give Bonjour a beat to actually push
            // the "service-removed" packet before the kit goes down. Skipping
            // this is the root cause of dead rooms lingering in remote join
            // lobbies for the entire Bonjour eviction window (5–30s on iOS).
            attemptCleanup(
                diagnostics,
                P2pDiagnosticRole.HOST,
                preserveCancellation = false,
            ) { stopRoomAdvertising() }
            delay(P2pKitRoomTransport.BONJOUR_GOODBYE_FLUSH_MS)
            sessionSupervisor.cancelAndJoin()
            val toClose = stateMutex.withLock {
                val sessions = trackedSessions.toList()
                sessionsByPlayer.clear()
                publishSessionsSnapshot()
                pendingByPlayer.clear()
                trackedSessions.clear()
                lifecycleRetiredSessions.clear()
                expiredApprovalSessions.clear()
                admissionReservations.clear()
                membersByPlayer.clear()
                previouslySeenPlayerIds.clear()
                credentialsByPlayer.values.forEach(HostCredential::wipe)
                credentialsByPlayer.clear()
                rejoinDeadlineByPlayer.clear()
                admissionReadyByPlayer.values.forEach { it.signal.complete(Unit) }
                admissionReadyByPlayer.clear()
                resumeReadyByPlayer.values.forEach { it.signal.complete(Unit) }
                resumeReadyByPlayer.clear()
                publishMembers()
                publishPendingAdmissions()
                sessions
            }
            closeSessionsConcurrently(toClose, preserveCancellation = false)
            // The room ownership guard keeps teardown and diagnostics single-shot;
            // rc3's underlying terminal kit.stop() is itself idempotent.
            attemptCleanup(
                diagnostics,
                P2pDiagnosticRole.HOST,
                preserveCancellation = false,
            ) { kit.stop() }
            if (_lifecycle.value != RoomLifecycleState.Expired) {
                _lifecycle.value = RoomLifecycleState.Closed
            }
            incomingPeerMessages.close()
            onClosed()
            diagnostics.event(
                P2pDiagnosticEventName.CLEANUP_COMPLETED,
                P2pDiagnosticRole.HOST,
                P2pDiagnosticResult.SUCCESS,
            )
        }
    }
}

internal data class ResumedPeerConnection(
    val session: P2pSession,
    val hostPeer: Peer,
    val credential: ResumableSessionCredential,
    val hostDisplayName: String,
)

internal data class ResumeConnectionFailure(
    val error: NetError,
    /** True only for local expiry/corruption or an authenticated host rejection. */
    val invalidatesCredential: Boolean = false,
)

private enum class SessionReplacementOutcome {
    Ready,
    AdoptedHandoffFailed,
    NotAdopted,
}

private enum class CredentialInvalidationScope {
    ExactGeneration,
    LogicalMembership,
}

internal enum class ResumeAdoptionOutcome {
    Ready,
    Retry,
    Terminal,
}

/** Ownership captured before one potentially slow credential-resume attempt. */
private data class ResumeAttemptOwnership(
    val deadline: Long,
    val expectedSession: P2pSession,
)

private data class StagedTerminalFrame(
    val message: HostMessage.SessionEnded,
    val session: P2pSession,
    val credentialBinding: ResumableSessionCredential?,
)

// ============================================================================ Peer room ==

@Suppress("LargeClass") // Single lifecycle/session mutex owner for peer connection, resume, and retention state.
internal class PeerP2pRoom(
    private val kit: P2pKit,
    session: P2pSession,
    hostPeer: Peer,
    private val roomCode: String,
    private val scope: CoroutineScope,
    private val codec: RoomMessageCodec,
    private val diagnostics: P2pDiagnostics = NoOpP2pDiagnostics,
    initialCredential: ResumableSessionCredential? = null,
    private val credentialStore: ResumableCredentialStore? = null,
    private val resumeConnector: (
        suspend (ResumableSessionCredential) ->
            Result<ResumedPeerConnection, ResumeConnectionFailure>
    )? = null,
    private val onClosed: suspend () -> Unit = {},
    private val appResumeGraceMs: Long = P2pKitRoomTransport.APP_RESUME_GRACE_MS,
    hostDisplayName: String,
    private val currentTimeMillis: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
    private val recoveryElapsedMillis: () -> Long = ::platformRecoveryElapsedMillis,
) : LocalRoom, AppLifecycleAwareRoom {

    override val selfPlayerId: PlayerId = PlayerId(kit.localPeerId.value)

    private val _info = MutableStateFlow(
        RoomInfo(
            code = roomCode,
            hostDisplayName = hostDisplayName,
            hostPlayerId = PlayerId(hostPeer.id.value),
            status = RoomInfo.Status.Joined,
            roomId = initialCredential?.roomId,
            partyId = initialCredential?.partyId,
        ),
    )
    private val _members = MutableStateFlow<List<RoomMember>>(
        listOf(
            RoomMember(
                playerId = PlayerId(hostPeer.id.value),
                displayName = hostDisplayName,
                connected = true,
            ),
        ),
    )
    private val _peerEvents = MutableSharedFlow<PeerEvent>(extraBufferCapacity = 64)
    private val _lifecycle = MutableStateFlow<RoomLifecycleState>(RoomLifecycleState.Active)
    private val connectionRetention = BackgroundConnectionRetention(currentTimeMillis, recoveryElapsedMillis)

    override val info = _info.asStateFlow()
    override val members = _members.asStateFlow()
    override val isHost: Boolean = false
    override val peerEvents: SharedFlow<PeerEvent> = _peerEvents.asSharedFlow()
    override val lifecycle = _lifecycle.asStateFlow()
    override val foregroundReady = connectionRetention.foregroundReady
    override val acceptsLocalGameCommands: Boolean
        get() = lifecycle.value == RoomLifecycleState.Active && connectionRetention.acceptsLocalCommands

    override fun registerForegroundValidator(validator: ForegroundConnectionValidator): () -> Unit =
        connectionRetention.register(validator)

    private val incomingHostMessages = Channel<RoomMessage>(
        capacity = P2pTrafficLimits.PEER_APPLICATION_QUEUE_CAPACITY,
    )
    override val incoming: Flow<RoomMessage> = incomingHostMessages.receiveAsFlow()

    private val hostPlayerId: PlayerId = PlayerId(hostPeer.id.value)
    private val activeCredential = MutableStateFlow(initialCredential)
    override val rejoinToken: String?
        get() = null

    // p2p-016 (peer side): leave() runs from both a "Leave" tap and onDispose,
    // and kit.stop() is terminal — guard so the duplicate call is a no-op.
    private var left = false
    /** Room-owned child scope ensures session collectors/timers never leak on the process scope. */
    private val roomSupervisor = SupervisorJob(scope.coroutineContext[Job])
    private val roomScope = CoroutineScope(scope.coroutineContext + roomSupervisor)
    private val trafficOrigin = TimeSource.Monotonic.markNow()
    private val lifecycleMutex = Mutex()
    private val sessionMutex = Mutex()
    private val terminalCommitMutex = Mutex()
    private var lifecycleExpiryJob: Job? = null
    private val lifecycleExpiryBudget = RecoveryWindowBudget(recoveryElapsedMillis)
    private var resumeJob: Job? = null
    private val resumeWakeup = Channel<Unit>(Channel.CONFLATED)
    /** A session-validated authenticated terminal frame permanently disables resume. */
    private var terminalByHost = false
    /** Authenticated provenance retained until the session layer validates the frame. */
    private val stagedTerminalFrames = ArrayDeque<StagedTerminalFrame>()
    /** Blocks resume/adoption while validated terminal revocation is committing. */
    private var terminalCommitInFlight: StagedTerminalFrame? = null
    /** A backgrounded or superseded physical socket can never reactivate this logical room. */
    private var lifecycleRetiredSession: P2pSession? = null
    private var activeSession: P2pSession = session
    private var collectorJob: Job = launchIncomingCollector(session, initialCredential)
    private var stateJob: Job = launchSessionStateCollector(session)
    private val networkPathJob: Job = roomScope.launch {
        kit.networkPathStatus.drop(1).collect { status ->
            when (status) {
                NetworkPathStatus.Unsatisfied -> _peerEvents.emit(PeerEvent.SelfOffline)
                NetworkPathStatus.Satisfied -> {
                    _peerEvents.emit(PeerEvent.SelfOnline)
                    resumeWakeup.trySend(Unit)
                }
                NetworkPathStatus.Unknown -> Unit
            }
        }
    }

    override suspend fun retainInBackground(
        atEpochMillis: Long,
        deadlineEpochMillis: Long,
    ): RetainedRoomConnection? = retainInBackground(
        atEpochMillis = atEpochMillis,
        deadlineEpochMillis = deadlineEpochMillis,
        budget = ConnectionGraceBudget(atEpochMillis, deadlineEpochMillis, nowMillis(), recoveryElapsedMillis),
    )

    override suspend fun retainInBackground(
        atEpochMillis: Long,
        deadlineEpochMillis: Long,
        budget: ConnectionGraceBudget,
    ): RetainedRoomConnection? = lifecycleMutex.withLock {
        sessionMutex.withLock {
            val healthy = !left && !terminalByHost && terminalCommitInFlight == null &&
                _lifecycle.value == RoomLifecycleState.Active && resumeJob?.isCompleted != false &&
                activeSession !== lifecycleRetiredSession && members.value.all(RoomMember::connected)
            if (healthy) {
                connectionRetention.retain(
                    atEpochMillis,
                    deadlineEpochMillis,
                    listOf(activeSession),
                    budget = budget,
                )
            } else {
                connectionRetention.suspendNow()
                null
            }
        }
    }

    override suspend fun resumeRetainedConnection(atEpochMillis: Long): Boolean =
        connectionRetention.resume(atEpochMillis)

    override suspend fun appBackgrounded(atEpochMillis: Long) = appBackgrounded(atEpochMillis, atEpochMillis)

    override suspend fun appBackgrounded(atEpochMillis: Long, observedAtEpochMillis: Long) {
        data class BackgroundTransition(
            val deadline: Long,
            val delayMs: Long,
            val session: P2pSession,
        )

        val transition = lifecycleMutex.withLock {
            connectionRetention.suspendNow()
            if (left || terminalByHost || terminalCommitInFlight != null) {
                return@withLock null
            }
            when (val current = _lifecycle.value) {
                RoomLifecycleState.Active -> {
                    val deadline = atEpochMillis + appResumeGraceMs
                    _lifecycle.value = RoomLifecycleState.Suspended(
                        deadline,
                    )
                    sessionMutex.withLock {
                        lifecycleRetiredSession = activeSession
                        BackgroundTransition(
                            deadline,
                            (deadline - observedAtEpochMillis).coerceIn(0L, appResumeGraceMs),
                            activeSession,
                        )
                    }
                }
                is RoomLifecycleState.Resuming -> {
                    _lifecycle.value = RoomLifecycleState.Suspended(
                        current.resumeDeadlineEpochMillis,
                    )
                    sessionMutex.withLock {
                        lifecycleRetiredSession = activeSession
                        BackgroundTransition(
                            current.resumeDeadlineEpochMillis,
                            (current.resumeDeadlineEpochMillis - observedAtEpochMillis).coerceIn(0L, appResumeGraceMs),
                            activeSession,
                        )
                    }
                }
                is RoomLifecycleState.Suspended,
                RoomLifecycleState.Expired,
                RoomLifecycleState.Closed -> null
            }
        }
        if (transition != null) {
            diagnostics.event(
                P2pDiagnosticEventName.LIFECYCLE_SUSPENDED,
                P2pDiagnosticRole.PEER,
            )
            val interruptedResume = lifecycleMutex.withLock {
                resumeJob.also { resumeJob = null }
            }
            interruptedResume?.cancelAndJoin()
            if (transition.delayMs == 0L ||
                !scheduleLifecycleExpiry(transition.deadline, transition.delayMs, launchOnZeroRemaining = false)
            ) {
                expireLifecycle(transition.deadline)
                return
            }
            kit.notifyAppBackgrounded()
            // The kit's default policy closes sessions in a launched child.
            // Complete the same idempotent close here before a foreground event
            // is allowed to start logical recovery.
            withTimeoutOrNull(BACKGROUND_TEARDOWN_TIMEOUT_MS) { closeSessionSafely(transition.session) }
            markHostConnected(false)
            _info.value = _info.value.copy(status = RoomInfo.Status.Lost)
        }
    }

    override suspend fun appForegrounded(atEpochMillis: Long) {
        val deadline = lifecycleMutex.withLock {
            if (left || terminalByHost || terminalCommitInFlight != null) {
                return@withLock null
            }
            when (val current = _lifecycle.value) {
                is RoomLifecycleState.Suspended -> current.resumeDeadlineEpochMillis
                is RoomLifecycleState.Resuming -> current.resumeDeadlineEpochMillis
                RoomLifecycleState.Active,
                RoomLifecycleState.Expired,
                RoomLifecycleState.Closed -> null
            }
        } ?: return
        if (atEpochMillis >= deadline) {
            expireLifecycle(deadline)
            return
        }
        lifecycleMutex.withLock {
            val stillResumable = when (val current = _lifecycle.value) {
                is RoomLifecycleState.Suspended -> current.resumeDeadlineEpochMillis == deadline
                is RoomLifecycleState.Resuming -> current.resumeDeadlineEpochMillis == deadline
                else -> false
            }
            if (left || terminalByHost || terminalCommitInFlight != null || !stillResumable) return
            _lifecycle.value = RoomLifecycleState.Resuming(deadline)
            connectionRetention.foregrounded()
        }
        diagnostics.event(
            P2pDiagnosticEventName.LIFECYCLE_RESUME_STARTED,
            P2pDiagnosticRole.PEER,
        )
        if (!scheduleLifecycleExpiry(deadline, deadline - atEpochMillis)) return
        kit.notifyAppForegrounded()
        resumeWakeup.trySend(Unit)
        resumeAfterForeground(deadline)
    }

    private suspend fun resumeAfterForeground(deadline: Long, retireBeforeResume: P2pSession? = null) {
        val (session, mayReuseSession) = lifecycleMutex.withLock {
            sessionMutex.withLock {
                activeSession to (activeSession !== lifecycleRetiredSession)
            }
        }
        if (mayReuseSession && session.state.value == ConnectionState.Connected) {
            restoreActiveRoom(
                emitEvent = true,
                expectedDeadline = deadline,
                expectedSession = session,
            )
            return
        }
        val connector = resumeConnector ?: return
        val credential = activeCredential.value ?: return
        val job = roomScope.launch(start = CoroutineStart.LAZY) {
                var candidate = credential
                var retryBackoffMs = P2pKitRoomTransport.ADMISSION_RETRY_MS
                while (ownsForegroundResume(deadline)) {
                    val expectedSession = sessionMutex.withLock { activeSession }
                    if (expectedSession === retireBeforeResume) closeSessionSafely(expectedSession)
                    if (!ownsForegroundResume(deadline, expectedSession)) return@launch
                    when (val resumed = connector(candidate)) {
                        is Result.Success -> {
                            candidate = resumed.data.credential
                            retryBackoffMs = P2pKitRoomTransport.ADMISSION_RETRY_MS
                            when (
                                adoptResumedConnection(
                                    resumed = resumed.data,
                                    ownership = ResumeAttemptOwnership(
                                        deadline = deadline,
                                        expectedSession = expectedSession,
                                    ),
                                )
                            ) {
                                ResumeAdoptionOutcome.Ready,
                                ResumeAdoptionOutcome.Terminal -> return@launch
                                ResumeAdoptionOutcome.Retry -> Unit
                            }
                        }
                        is Result.Failure -> {
                            // Only local expiry/corruption or a rejection received
                            // through the pinned authenticated host session is
                            // terminal. A defensive post-connect identity mismatch
                            // is Unauthorized too, but must retain the capability
                            // and retry until the lifecycle deadline.
                            if (resumed.error.invalidatesCredential) {
                                expireLifecycle(deadline)
                                return@launch
                            }
                        }
                    }
                    if (withTimeoutOrNull(retryBackoffMs) { resumeWakeup.receiveCatching().isClosed } == true) {
                        return@launch
                    }
                    retryBackoffMs = (retryBackoffMs * 2L).coerceAtMost(MAX_RESUME_BACKOFF_MS)
                }
        }
        val accepted = lifecycleMutex.withLock {
            if (!canResumeForegroundLocked(deadline) || resumeJob?.isCompleted == false) {
                false
            } else {
                resumeJob = job
                true
            }
        }
        if (!accepted) {
            job.cancel()
            return
        }
        job.invokeOnCompletion {
            roomScope.launch {
                lifecycleMutex.withLock {
                    if (resumeJob === job) resumeJob = null
                }
            }
        }
        job.start()
    }

    private suspend fun ownsForegroundResume(deadline: Long, expectedSession: P2pSession? = null): Boolean =
        lifecycleMutex.withLock {
            canResumeForegroundLocked(deadline) &&
                sessionMutex.withLock { expectedSession == null || activeSession === expectedSession }
        }

    /** Requires lifecycleMutex; checks both native visibility and logical recovery ownership. */
    private fun canResumeForegroundLocked(deadline: Long): Boolean =
        !left && !terminalByHost && terminalCommitInFlight == null && !connectionRetention.isBackgrounded &&
            (_lifecycle.value as? RoomLifecycleState.Resuming)?.resumeDeadlineEpochMillis == deadline

    /**
     * Transfers a successful connector result into this room or closes it when
     * terminal/leave ownership won first. This is the single ownership boundary
     * for every physical resume session returned by [resumeConnector].
     */
    internal suspend fun adoptResumedConnection(
        resumed: ResumedPeerConnection,
    ): ResumeAdoptionOutcome = adoptResumedConnection(resumed, ownership = null)

    private suspend fun adoptResumedConnection(
        resumed: ResumedPeerConnection,
        ownership: ResumeAttemptOwnership?,
    ): ResumeAdoptionOutcome {
        var adopted = false
        return try {
            when (replaceSession(resumed, ownership)) {
                SessionReplacementOutcome.Ready -> {
                    adopted = true
                    restoreActiveRoom(
                        emitEvent = true,
                        expectedDeadline = ownership?.deadline,
                        expectedSession = resumed.session,
                    )
                    ResumeAdoptionOutcome.Ready
                }
                SessionReplacementOutcome.AdoptedHandoffFailed -> {
                    adopted = true
                    ResumeAdoptionOutcome.Retry
                }
                SessionReplacementOutcome.NotAdopted -> ResumeAdoptionOutcome.Terminal
            }
        } finally {
            if (!adopted) {
                withContext(NonCancellable) {
                    closeSessionUnlessActive(resumed.session)
                }
            }
        }
    }

    private suspend fun replaceSession(
        resumed: ResumedPeerConnection,
        ownership: ResumeAttemptOwnership?,
    ): SessionReplacementOutcome {
        val old = lifecycleMutex.withLock {
            if (left || terminalByHost || terminalCommitInFlight != null) {
                return SessionReplacementOutcome.NotAdopted
            }
            sessionMutex.withLock {
                if (
                    ownership != null &&
                    (
                        activeSession !== ownership.expectedSession ||
                            (_lifecycle.value as? RoomLifecycleState.Resuming)
                                ?.resumeDeadlineEpochMillis != ownership.deadline
                    )
                ) {
                    return SessionReplacementOutcome.NotAdopted
                }
                val previous = Triple(activeSession, collectorJob, stateJob)
                activeSession = resumed.session
                if (lifecycleRetiredSession !== resumed.session) {
                    lifecycleRetiredSession = null
                }
                activeCredential.value = resumed.credential
                collectorJob = launchIncomingCollector(
                    resumed.session,
                    resumed.credential,
                )
                stateJob = launchSessionStateCollector(resumed.session)
                previous
            }
        }
        withContext(NonCancellable) {
            old.second.cancel()
            old.third.cancel()
            old.second.join()
            old.third.join()
            if (old.first !== resumed.session) closeSessionSafely(old.first)
        }
        return if (signalResumeReady(resumed)) {
            SessionReplacementOutcome.Ready
        } else {
            SessionReplacementOutcome.AdoptedHandoffFailed
        }
    }

    /** Closes a connector result only when it was never installed as the active session. */
    private suspend fun closeSessionUnlessActive(session: P2pSession) {
        val isActive = lifecycleMutex.withLock {
            sessionMutex.withLock { activeSession === session }
        }
        if (!isActive) closeSessionSafely(session)
    }

    private suspend fun closeSessionSafely(session: P2pSession) {
        if (session.state.value == ConnectionState.Closed) return
        try {
            session.close()
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            diagnostics.event(
                P2pDiagnosticEventName.CLEANUP_FAILED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.FAILURE,
                P2pDiagnosticReason.TRANSPORT,
            )
        }
    }

    internal suspend fun finishInitialResumeHandoff(
        resumed: ResumedPeerConnection,
    ): Boolean = signalResumeReady(resumed)

    internal suspend fun finishInitialAdmissionHandoff(
        credential: ResumableSessionCredential,
    ): Boolean {
        val session = sessionMutex.withLock { activeSession }
        try {
            session.send(
                P2pMessage.Binary(
                    codec.encode(
                        PeerMessage.AdmissionReady(
                            actor = selfPlayerId,
                            offerId = credential.offerId,
                            generation = credential.generation,
                        ),
                    ),
                ),
            )
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                attemptCleanup(
                    diagnostics,
                    P2pDiagnosticRole.PEER,
                    preserveCancellation = false,
                ) { session.close() }
            }
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            closeSessionSafely(session)
            return false
        }
        try {
            session.send(
                P2pMessage.Binary(
                    codec.encode(
                        PeerMessage.AdmissionCommitAck(
                            actor = selfPlayerId,
                            offerId = credential.offerId,
                            generation = credential.generation,
                        ),
                    ),
                ),
            )
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
        }
        return true
    }

    internal suspend fun abandonFailedResume() {
        closeForRetry()
    }

    private suspend fun signalResumeReady(resumed: ResumedPeerConnection): Boolean {
        val credential = resumed.credential
        try {
            val ready = PeerMessage.ResumeReady(
                actor = selfPlayerId,
                offerId = credential.offerId,
                generation = credential.generation,
            )
            resumed.session.send(P2pMessage.Binary(codec.encode(ready)))
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                try {
                    resumed.session.close()
                } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                    // The original handoff cancellation is rethrown below;
                    // this records that its non-cancellable close also failed.
                    diagnostics.event(
                        P2pDiagnosticEventName.CLEANUP_FAILED,
                        P2pDiagnosticRole.PEER,
                        P2pDiagnosticResult.FAILURE,
                        P2pDiagnosticReason.TRANSPORT,
                    )
                }
            }
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            closeSessionSafely(resumed.session)
            return false
        }
        try {
            val acknowledgement = PeerMessage.ResumeCommitAck(
                actor = selfPlayerId,
                offerId = credential.offerId,
                generation = credential.generation,
            )
            resumed.session.send(P2pMessage.Binary(codec.encode(acknowledgement)))
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            // Ready is the ordering barrier. A lost cleanup acknowledgement
            // leaves one prior generation valid until the next successful
            // rotation, but does not make this attached session unsafe.
        }
        return true
    }

    private suspend fun restoreActiveRoom(
        emitEvent: Boolean,
        expectedDeadline: Long? = null,
        expectedSession: P2pSession? = null,
    ): Boolean {
        val restored = lifecycleMutex.withLock lifecycleLock@{
            if (left || terminalByHost || terminalCommitInFlight != null) {
                return@lifecycleLock false
            }
            sessionMutex.withLock sessionLock@{
                if (expectedSession != null && activeSession !== expectedSession) {
                    return@sessionLock false
                }
                if (
                    activeSession === lifecycleRetiredSession || connectionRetention.isBackgrounded ||
                    activeSession.state.value != ConnectionState.Connected
                ) {
                    return@sessionLock false
                }
                val current = _lifecycle.value
                val lifecycleMatches = if (expectedDeadline == null) {
                    current == RoomLifecycleState.Active || current is RoomLifecycleState.Resuming
                } else {
                    (current as? RoomLifecycleState.Resuming)
                        ?.resumeDeadlineEpochMillis == expectedDeadline
                }
                if (!lifecycleMatches) return@sessionLock false
                lifecycleExpiryJob?.cancel()
                lifecycleExpiryJob = null
                _lifecycle.value = RoomLifecycleState.Active
                true
            }
        }
        if (restored) {
            diagnostics.event(
                P2pDiagnosticEventName.LIFECYCLE_RESUMED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.SUCCESS,
            )
            markHostConnected(true)
            _info.value = _info.value.copy(status = RoomInfo.Status.Joined)
            if (emitEvent) _peerEvents.emit(PeerEvent.HostRestored)
        }
        return restored
    }

    private suspend fun scheduleLifecycleExpiry(
        deadline: Long,
        delayMs: Long,
        launchOnZeroRemaining: Boolean = true,
        preserveExistingWindow: Boolean = false,
    ): Boolean =
        lifecycleMutex.withLock {
            if (left || terminalByHost || terminalCommitInFlight != null) return@withLock false
            val currentDeadline = when (val current = _lifecycle.value) {
                is RoomLifecycleState.Suspended -> current.resumeDeadlineEpochMillis
                is RoomLifecycleState.Resuming -> current.resumeDeadlineEpochMillis
                RoomLifecycleState.Active,
                RoomLifecycleState.Expired,
                RoomLifecycleState.Closed -> null
            }
            if (currentDeadline != deadline) return@withLock false
            val remaining = lifecycleExpiryBudget.remaining(
                deadline = deadline,
                requestedDelay = delayMs.coerceAtMost(appResumeGraceMs).coerceAtLeast(0L),
                newWindow = !preserveExistingWindow && lifecycleExpiryJob == null,
            )
            lifecycleExpiryJob?.cancel()
            if (remaining == 0L && !launchOnZeroRemaining) {
                lifecycleExpiryJob = null
                return@withLock false
            }
            lifecycleExpiryJob = roomScope.launch {
                delay(remaining)
                expireLifecycle(deadline)
            }
            // A collector cannot join its own parent during Leave; the sibling owns cleanup.
            remaining > 0L
        }

    private suspend fun expireLifecycle(deadline: Long) {
        val shouldLeave = lifecycleMutex.withLock {
            val currentDeadline = when (val current = _lifecycle.value) {
                is RoomLifecycleState.Suspended -> current.resumeDeadlineEpochMillis
                is RoomLifecycleState.Resuming -> current.resumeDeadlineEpochMillis
                RoomLifecycleState.Active,
                RoomLifecycleState.Expired,
                RoomLifecycleState.Closed -> null
            }
            if (currentDeadline == deadline) {
                lifecycleExpiryJob = null
                _lifecycle.value = RoomLifecycleState.Expired
                true
            } else {
                false
            }
        }
        if (shouldLeave) {
            diagnostics.event(
                P2pDiagnosticEventName.LIFECYCLE_EXPIRED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.TIMEOUT,
                P2pDiagnosticReason.LIFECYCLE,
            )
            leave(
                sendNotice = false,
                invalidationReason = P2pDiagnosticReason.LIFECYCLE,
                invalidationScope = CredentialInvalidationScope.LogicalMembership,
            )
        }
    }

    private fun launchIncomingCollector(
        session: P2pSession,
        credentialBinding: ResumableSessionCredential?,
    ): Job = roomScope.launch(start = CoroutineStart.UNDISPATCHED) {
        val trafficGuard = InboundTrafficGuard(
            maxFrameBytes = P2pTrafficLimits.MAX_HOST_TO_PEER_FRAME_BYTES,
            nowMillis = trafficNowMillis(),
        )
        session.incoming.collect { msg ->
            if (msg !is P2pMessage.Binary) {
                enforceTrafficDecision(
                    trafficGuard.malformedFrame(trafficNowMillis()),
                    session,
                    P2pDiagnosticReason.MALFORMED,
                )
                return@collect
            }
            if (
                !enforceTrafficDecision(
                    trafficGuard.inspectFrame(msg.bytes.size, trafficNowMillis()),
                    session,
                    P2pDiagnosticReason.RATE_LIMIT,
                )
            ) {
                return@collect
            }
            // p2p-002: a malformed host frame must not cancel this collector
            // (which would permanently sever the peer's inbound stream).
            val decoded = try {
                codec.decode(msg.bytes)
            } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                failure.rethrowIfCancellation()
                enforceTrafficDecision(
                    trafficGuard.malformedFrame(trafficNowMillis()),
                    session,
                    P2pDiagnosticReason.MALFORMED,
                )
                return@collect
            }
            if (decoded !is HostMessage) {
                enforceTrafficDecision(
                    trafficGuard.malformedFrame(trafficNowMillis()),
                    session,
                    P2pDiagnosticReason.WRONG_DIRECTION,
                )
                return@collect
            }
            if (decoded is HostMessage.SessionEnded) {
                if (decoded.header.partyId != info.value.partyId ||
                    !stageAuthenticatedTerminal(decoded, session, credentialBinding)
                ) {
                    return@collect
                }
            }
            @Suppress("DEPRECATION")
            if (decoded is HostMessage.AdmissionAccepted) {
                enforceTrafficDecision(
                    trafficGuard.malformedFrame(trafficNowMillis()),
                    session,
                    P2pDiagnosticReason.INCOMPATIBLE_PROTOCOL,
                )
                return@collect
            }
            when (decoded) {
                is HostMessage.AdmissionOffered,
                is HostMessage.AdmissionPending,
                is HostMessage.AdmissionCommitted,
                is HostMessage.ResumeOffered,
                is HostMessage.ResumeCommitted,
                is HostMessage.AdmissionRejected -> Unit
                else -> {
                    when (decoded) {
                        is HostMessage.CommandResult ->
                            diagnostics.recordCommandResult(decoded.status, P2pDiagnosticRole.PEER)
                        is HostMessage.PlayerSnapshot -> diagnostics.event(
                            P2pDiagnosticEventName.SNAPSHOT_RECEIVED,
                            P2pDiagnosticRole.PEER,
                            P2pDiagnosticResult.SUCCESS,
                        )
                        else -> Unit
                    }
                    incomingHostMessages.send(decoded)
                }
            }
        }
    }

    /**
     * Retains authenticated physical provenance without applying any logical
     * terminal effect. The session coordinator must first validate the exact
     * protocol/session/game/version/sequence/revision envelope and then call
     * [commitValidatedSessionEnd].
     */
    private suspend fun stageAuthenticatedTerminal(
        message: HostMessage.SessionEnded,
        session: P2pSession,
        credentialBinding: ResumableSessionCredential?,
    ): Boolean = lifecycleMutex.withLock lifecycleLock@{
        if (left || terminalByHost || terminalCommitInFlight != null) {
            return@lifecycleLock false
        }
        sessionMutex.withLock sessionLock@{
            if (activeSession !== session) return@sessionLock false
            stagedTerminalFrames.addLast(
                StagedTerminalFrame(message, session, credentialBinding),
            )
            while (stagedTerminalFrames.size > MAX_STAGED_TERMINAL_FRAMES) {
                stagedTerminalFrames.removeFirst()
            }
            true
        }
    }

    /**
     * Atomically converts one staged, session-validated terminal frame into a
     * permanent logical end. Credential deletion must succeed before the room
     * is terminal; otherwise the exact frame stays retryable and resume remains
     * possible.
     */
    override suspend fun commitValidatedSessionEnd(
        message: HostMessage.SessionEnded,
    ): Result<SessionEndCommitStatus, NetError> = terminalCommitMutex.withLock {
        val partyId = info.value.partyId
        if (message.header.partyId != partyId) {
            return@withLock Result.Success(SessionEndCommitStatus.NotOwned)
        }
        if (partyId != null) {
            return@withLock Result.Success(commitPartyMatchEnd(message))
        }
        val transaction = beginTerminalCommit(message)
            ?: return@withLock Result.Success(SessionEndCommitStatus.NotOwned)
        var settled = false
        try {
            withContext(NonCancellable) {
                transaction.jobs.forEach { it.cancelAndJoin() }
                when (
                    val invalidated = invalidateCredentialForRoom(
                        transaction.frame.credentialBinding,
                        P2pDiagnosticReason.SESSION_ENDED,
                        CredentialInvalidationScope.LogicalMembership,
                    )
                ) {
                    is Result.Success -> {
                        val status = finishTerminalCommit(transaction.frame)
                        settled = true
                        Result.Success(status)
                    }
                    is Result.Failure -> {
                        rollbackTerminalCommit(transaction.frame)
                        settled = true
                        Result.Failure(invalidated.error)
                    }
                }
            }
        } finally {
            if (!settled) {
                withContext(NonCancellable) {
                    rollbackTerminalCommit(transaction.frame)
                }
            }
        }
    }

    // A game ending in a party consumes the authenticated frame, leaving
    // the physical connection and the party membership credential intact.
    private suspend fun commitPartyMatchEnd(message: HostMessage.SessionEnded): SessionEndCommitStatus =
        lifecycleMutex.withLock lifecycleLock@{
            if (left || terminalByHost || terminalCommitInFlight != null) {
                return@lifecycleLock SessionEndCommitStatus.NotOwned
            }
            sessionMutex.withLock {
                if (takeStagedTerminal(message) == null) {
                    SessionEndCommitStatus.NotOwned
                } else {
                    SessionEndCommitStatus.Committed
                }
            }
        }

    // Caller holds sessionMutex and lifecycleMutex.
    private fun takeStagedTerminal(message: HostMessage.SessionEnded): StagedTerminalFrame? {
        stagedTerminalFrames.removeAll { it.session !== activeSession }
        val index = stagedTerminalFrames.indexOfLast { it.session === activeSession && it.message == message }
        return if (index < 0) null else stagedTerminalFrames.removeAt(index)
    }

    private data class TerminalCommitTransaction(
        val frame: StagedTerminalFrame,
        val jobs: List<Job>,
    )

    private suspend fun beginTerminalCommit(
        message: HostMessage.SessionEnded,
    ): TerminalCommitTransaction? = lifecycleMutex.withLock lifecycleLock@{
        if (left || terminalByHost || terminalCommitInFlight != null) {
            return@lifecycleLock null
        }
        sessionMutex.withLock sessionLock@{
            val frame = takeStagedTerminal(message) ?: return@sessionLock null
            terminalCommitInFlight = frame
            val jobs = listOfNotNull(lifecycleExpiryJob, resumeJob).distinct()
            lifecycleExpiryJob = null
            resumeJob = null
            TerminalCommitTransaction(frame, jobs)
        }
    }

    private suspend fun finishTerminalCommit(
        frame: StagedTerminalFrame,
    ): SessionEndCommitStatus = lifecycleMutex.withLock lifecycleLock@{
        if (terminalCommitInFlight !== frame) {
            return@lifecycleLock SessionEndCommitStatus.NotOwned
        }
        sessionMutex.withLock {
            terminalCommitInFlight = null
            if (left || activeSession !== frame.session) {
                SessionEndCommitStatus.NotOwned
            } else {
                terminalByHost = true
                stagedTerminalFrames.clear()
                SessionEndCommitStatus.Committed
            }
        }
    }

    private suspend fun rollbackTerminalCommit(frame: StagedTerminalFrame) {
        data class Recovery(val deadline: Long, val resume: Boolean)

        val recovery = lifecycleMutex.withLock lifecycleLock@{
            if (terminalCommitInFlight !== frame) return@lifecycleLock null
            sessionMutex.withLock sessionLock@{
                terminalCommitInFlight = null
                if (left || terminalByHost || activeSession !== frame.session) {
                    return@sessionLock null
                }
                stagedTerminalFrames.addFirst(frame)
                while (stagedTerminalFrames.size > MAX_STAGED_TERMINAL_FRAMES) {
                    stagedTerminalFrames.removeLast()
                }
                when (val current = _lifecycle.value) {
                    is RoomLifecycleState.Suspended ->
                        Recovery(current.resumeDeadlineEpochMillis, resume = false)
                    is RoomLifecycleState.Resuming ->
                        Recovery(current.resumeDeadlineEpochMillis, resume = true)
                    RoomLifecycleState.Active,
                    RoomLifecycleState.Expired,
                    RoomLifecycleState.Closed -> null
                }
            }
        }
        recovery ?: return
        val remaining = (recovery.deadline - nowMillis()).coerceAtLeast(0L)
        if (!scheduleLifecycleExpiry(recovery.deadline, remaining, preserveExistingWindow = true)) return
        if (recovery.resume) resumeAfterForeground(recovery.deadline)
    }

    /**
     * Invalidates the ownership scope selected by the lifecycle transaction.
     * Authenticated terminal/final Leave and lifecycle expiry revoke the
     * logical membership, including a just-committed rotation. Only stale
     * non-terminal cleanup retains exact-generation behavior.
     */
    private suspend fun invalidateCredentialForRoom(
        credentialBinding: ResumableSessionCredential?,
        reason: P2pDiagnosticReason,
        scope: CredentialInvalidationScope,
    ): Result<Unit, NetError> {
        credentialBinding ?: return Result.Success(Unit)
        fun ownsCredential(candidate: ResumableSessionCredential?): Boolean = when (scope) {
            CredentialInvalidationScope.ExactGeneration ->
                candidate?.ownsSameGenerationAs(credentialBinding) == true
            CredentialInvalidationScope.LogicalMembership ->
                candidate?.ownsSameMembershipAs(credentialBinding) == true
        }
        val store = credentialStore
        if (store == null) {
            if (ownsCredential(activeCredential.value)) {
                activeCredential.value = null
            }
            return Result.Success(Unit)
        }
        val invalidated = try {
            when (scope) {
                CredentialInvalidationScope.ExactGeneration ->
                    store.invalidateOwned(credentialBinding)
                CredentialInvalidationScope.LogicalMembership ->
                    store.invalidateMembershipOwned(credentialBinding)
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            diagnostics.event(
                P2pDiagnosticEventName.CREDENTIAL_INVALIDATION_FAILED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.FAILURE,
                P2pDiagnosticReason.INTERNAL,
            )
            return Result.Failure(NetError.SecureStorageUnavailable)
        }
        return when (invalidated) {
            is Result.Success -> {
                if (ownsCredential(activeCredential.value)) {
                    activeCredential.value = null
                }
                diagnostics.event(
                    P2pDiagnosticEventName.CREDENTIAL_INVALIDATED,
                    P2pDiagnosticRole.PEER,
                    if (invalidated.data == CredentialInvalidationResult.Invalidated) {
                        P2pDiagnosticResult.SUCCESS
                    } else {
                        P2pDiagnosticResult.DUPLICATE
                    },
                    reason,
                )
                Result.Success(Unit)
            }
            is Result.Failure -> {
                diagnostics.event(
                    P2pDiagnosticEventName.CREDENTIAL_INVALIDATION_FAILED,
                    P2pDiagnosticRole.PEER,
                    P2pDiagnosticResult.FAILURE,
                    P2pDiagnosticReason.INTERNAL,
                )
                Result.Failure(NetError.SecureStorageUnavailable)
            }
        }
    }

    private suspend fun enforceTrafficDecision(
        decision: InboundTrafficDecision,
        session: P2pSession,
        reason: P2pDiagnosticReason,
    ): Boolean = when (decision) {
        InboundTrafficDecision.Accept -> true
        InboundTrafficDecision.Drop -> {
            diagnostics.event(
                P2pDiagnosticEventName.FRAME_DROPPED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.REJECTED,
                reason,
            )
            false
        }
        InboundTrafficDecision.Disconnect -> {
            diagnostics.event(
                P2pDiagnosticEventName.PEER_RATE_LIMITED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.REJECTED,
                reason,
            )
            try {
                session.close()
            } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
                failure.rethrowIfCancellation()
            }
            false
        }
    }

    private fun nowMillis(): Long = currentTimeMillis()

    private fun trafficNowMillis(): Long = trafficOrigin.elapsedNow().inWholeMilliseconds

    private fun launchSessionStateCollector(session: P2pSession): Job = roomScope.launch {
        // The initial state emission for an already-Connected session must
        // not be reported as HostRestored; gate on whether we've previously
        // entered a lost state.
        var hostLostAt: Long? = null
        var reconnectFallback: ForegroundReconnectFallback? = null
        session.state.collect { state ->
            when (state) {
                ConnectionState.Reconnecting -> {
                    if (hostLostAt == null) {
                        val lostAt = nowMillis()
                        if (markHostLostIfActive(session)) {
                            hostLostAt = lostAt
                            reconnectFallback = ForegroundReconnectFallback(this) {
                                beginForegroundResume(session, lostAt, fromSoftLoss = true)
                            }
                        }
                    }
                }
                ConnectionState.Connected -> {
                    reconnectFallback?.cancelIfWaiting()
                    reconnectFallback = null
                    if (hostLostAt != null) {
                        if (
                            restoreActiveRoom(
                                emitEvent = false,
                                expectedSession = session,
                            )
                        ) {
                            hostLostAt = null
                            diagnostics.event(
                                P2pDiagnosticEventName.CONNECTION_SECURE,
                                P2pDiagnosticRole.PEER,
                                P2pDiagnosticResult.SUCCESS,
                            )
                            _peerEvents.emit(PeerEvent.HostRestored)
                        }
                    }
                }
                ConnectionState.Failed,
                ConnectionState.Closed -> {
                    reconnectFallback?.cancelIfWaiting()
                    reconnectFallback = null
                    if (hostLostAt == null) {
                        hostLostAt = nowMillis()
                        markHostLostIfActive(session)
                    }
                    beginForegroundResume(session, checkNotNull(hostLostAt))
                }
                ConnectionState.Idle,
                ConnectionState.Connecting,
                ConnectionState.Handshaking,
                ConnectionState.Closing -> Unit
            }
        }
    }

    private suspend fun markHostLostIfActive(session: P2pSession): Boolean {
        val marked = lifecycleMutex.withLock lifecycleLock@{
            if (left || terminalByHost || terminalCommitInFlight != null) {
                return@lifecycleLock false
            }
            sessionMutex.withLock sessionLock@{
                if (activeSession !== session) return@sessionLock false
                connectionRetention.connectionLost()
                markHostConnected(false)
                _info.value = _info.value.copy(status = RoomInfo.Status.Lost)
                true
            }
        }
        if (marked) {
            diagnostics.event(
                P2pDiagnosticEventName.CONNECTION_CLOSED,
                P2pDiagnosticRole.PEER,
                reason = P2pDiagnosticReason.DISCONNECTED,
            )
            _peerEvents.emit(PeerEvent.HostLost)
        }
        return marked
    }

    /** Retires a terminal or persistently reconnecting socket before secure logical resume. */
    private suspend fun beginForegroundResume(
        expectedSession: P2pSession,
        lostAtEpochMillis: Long,
        fromSoftLoss: Boolean = false,
    ) {
        val now = nowMillis()
        val deadline = lifecycleMutex.withLock lifecycleLock@{
            if (
                left || terminalByHost || terminalCommitInFlight != null || connectionRetention.isBackgrounded ||
                resumeJob?.isCompleted == false
            ) {
                return@lifecycleLock null
            }
            sessionMutex.withLock sessionLock@{
                if (activeSession !== expectedSession) return@sessionLock null
                if (
                    fromSoftLoss &&
                    (expectedSession.state.value == ConnectionState.Connected || resumeConnector == null || activeCredential.value == null)
                ) return@sessionLock null
                val resumeDeadline = when (val current = _lifecycle.value) {
                    RoomLifecycleState.Active -> (lostAtEpochMillis + appResumeGraceMs).also { resumeDeadline ->
                        _lifecycle.value = RoomLifecycleState.Resuming(resumeDeadline)
                    }
                    is RoomLifecycleState.Resuming -> current.resumeDeadlineEpochMillis
                    is RoomLifecycleState.Suspended,
                    RoomLifecycleState.Expired,
                    RoomLifecycleState.Closed -> null
                }
                if (resumeDeadline != null) lifecycleRetiredSession = expectedSession
                resumeDeadline
            }
        } ?: return
        if (!scheduleLifecycleExpiry(deadline, (deadline - now).coerceAtLeast(0L))) return
        // Expiry owns a sibling job: leaving from this session collector (or
        // its fallback child) would otherwise join its own parent during cleanup.
        if (now >= deadline) return
        diagnostics.event(
            P2pDiagnosticEventName.LIFECYCLE_RESUME_STARTED,
            P2pDiagnosticRole.PEER,
        )
        resumeAfterForeground(deadline, retireBeforeResume = expectedSession.takeIf { fromSoftLoss })
    }

    private fun markHostConnected(connected: Boolean) {
        _members.value = _members.value.map { member ->
            if (member.playerId == hostPlayerId) member.copy(connected = connected) else member
        }
    }

    /** A peer cannot author a [HostMessage]. */
    override suspend fun send(target: SendTarget, message: HostMessage): Result<Unit, NetError> =
        Result.Failure(NetError.Unauthorized)

    override suspend fun sendToHost(message: PeerMessage): Result<Unit, NetError> {
        val session = lifecycleMutex.withLock {
            if (message is PeerMessage.ClientCommand && !acceptsLocalGameCommands) {
                return Result.Failure(NetError.SessionSuspended)
            }
            if (left || terminalByHost || terminalCommitInFlight != null) {
                return Result.Failure(NetError.NotConnected)
            }
            sessionMutex.withLock { activeSession }
        }
        if (session.state.value != ConnectionState.Connected) {
            return Result.Failure(NetError.NotConnected)
        }
        val bytes = try {
            codec.encode(message)
        } catch (_: IllegalArgumentException) {
            return Result.Failure(NetError.PayloadTooLarge)
        }
        if (bytes.size > P2pTrafficLimits.MAX_PEER_TO_HOST_FRAME_BYTES) {
            return Result.Failure(NetError.PayloadTooLarge)
        }
        val result = try {
            val payload = P2pMessage.Binary(bytes)
            session.send(payload)
            Result.Success(Unit)
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            failure.rethrowIfCancellation()
            Result.Failure(NetError.TransportFailure("send failed"))
        }
        if (result is Result.Success && message is PeerMessage.ClientCommand) {
            diagnostics.event(
                P2pDiagnosticEventName.COMMAND_SENT,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.SUCCESS,
            )
        }
        return result
    }

    override suspend fun leave() = leave(
        sendNotice = true,
        invalidationScope = CredentialInvalidationScope.LogicalMembership,
    )

    override suspend fun finalLeave(): Result<Unit, NetError> {
        val credentialBinding = activeCredential.value
        // Close transport resources first but retain the credential binding so
        // a failed secure deletion can be retried after this room is closed.
        leave(sendNotice = true, invalidateCredential = false)
        return invalidateCredentialForRoom(
            credentialBinding = credentialBinding,
            reason = P2pDiagnosticReason.LIFECYCLE,
            scope = CredentialInvalidationScope.LogicalMembership,
        )
    }

    /**
     * A failed game-start transaction is not an explicit membership Leave.
     * Close the socket/kit without a LeaveNotice (the host interprets that as
     * permanent revocation) and preserve the secure credential for the next
     * process-level resume attempt.
     */
    override suspend fun closeForRetry(): Result<Unit, NetError> {
        leave(sendNotice = false, invalidateCredential = false)
        return Result.Success(Unit)
    }

    /**
     * Revokes the stable membership retained by [closeForRetry]. This remains
     * callable after physical cleanup made [leave] idempotent, and membership
     * ownership intentionally spans a credential rotation committed by a
     * concurrent resume transaction.
     */
    override suspend fun discardRejoinCapability(): Result<Unit, NetError> =
        invalidateCredentialForRoom(
            credentialBinding = activeCredential.value,
            reason = P2pDiagnosticReason.LIFECYCLE,
            scope = CredentialInvalidationScope.LogicalMembership,
        )

    private suspend fun leave(
        sendNotice: Boolean,
        invalidateCredential: Boolean = true,
        invalidationReason: P2pDiagnosticReason = P2pDiagnosticReason.NONE,
        invalidationScope: CredentialInvalidationScope =
            CredentialInvalidationScope.ExactGeneration,
    ) {
        val (shouldLeave, jobs, credentialAtLeave) = lifecycleMutex.withLock {
            if (left) {
                Triple(false, emptyList(), null)
            } else {
                left = true
                connectionRetention.suspendNow()
                stagedTerminalFrames.clear()
                val toCancel = listOfNotNull(lifecycleExpiryJob, resumeJob, networkPathJob)
                lifecycleExpiryJob = null
                resumeJob = null
                resumeWakeup.close()
                Triple(true, toCancel, activeCredential.value)
            }
        }
        if (!shouldLeave) {
            return
        }
        // Capture the owning job before replacing the context with
        // NonCancellable. Inside that context currentCoroutineContext()[Job]
        // is the non-cancellable cleanup job, not the resume/expiry job that
        // invoked leave(); joining the latter from itself deadlocks cleanup.
        val leavingJob = kotlinx.coroutines.currentCoroutineContext()[Job]
        withContext(NonCancellable) {
            jobs.forEach { job ->
                if (job !== leavingJob) {
                    job.cancelAndJoin()
                }
            }
            val session = sessionMutex.withLock { activeSession }
            diagnostics.event(
                P2pDiagnosticEventName.CLEANUP_STARTED,
                P2pDiagnosticRole.PEER,
                count = P2pDiagnosticCountBucket.ONE,
            )
            // Best-effort: tell the host we're leaving so the lobby updates
            // immediately, instead of waiting for the TCP teardown to surface
            // (Closed/Failed). Guarded by Connected because send() is unsafe
            // otherwise; any send failure is non-fatal — the host's
            // state-watcher will still emit PeerLeft once the socket dies.
            if (sendNotice && session.state.value == ConnectionState.Connected) {
                attemptCleanup(
                    diagnostics,
                    P2pDiagnosticRole.PEER,
                    preserveCancellation = false,
                ) {
                    val notice = P2pMessage.Binary(
                        codec.encode(PeerMessage.LeaveNotice),
                    )
                    session.send(notice)
                    // Tiny window for the bytes to actually flush across the
                    // wire before close() yanks the socket out from under
                    // them. See P2pKitRoomTransport.LEAVE_NOTICE_FLUSH_MS.
                    delay(P2pKitRoomTransport.LEAVE_NOTICE_FLUSH_MS)
                }
            }
            if (collectorJob !== leavingJob) collectorJob.cancelAndJoin()
            if (stateJob !== leavingJob) stateJob.cancelAndJoin()
            val insideRoomScope = roomSupervisor.hasDescendant(leavingJob)
            roomSupervisor.cancel()
            if (!insideRoomScope) {
                roomSupervisor.join()
            }
            var invalidationCancellation: CancellationException? = null
            if (invalidateCredential) {
                try {
                    invalidateCredentialForRoom(
                        credentialAtLeave,
                        invalidationReason,
                        invalidationScope,
                    )
                } catch (cancelled: CancellationException) {
                    // Finish terminal resource cleanup, then preserve structured
                    // cancellation for the caller instead of translating it.
                    invalidationCancellation = cancelled
                }
            }
            attemptCleanup(
                diagnostics,
                P2pDiagnosticRole.PEER,
                preserveCancellation = false,
            ) { session.close() }
            // kit.stop() is terminal — guard against a duplicate/late teardown.
            attemptCleanup(
                diagnostics,
                P2pDiagnosticRole.PEER,
                preserveCancellation = false,
            ) { kit.stop() }
            if (_lifecycle.value != RoomLifecycleState.Expired) {
                _lifecycle.value = RoomLifecycleState.Closed
            }
            incomingHostMessages.close()
            onClosed()
            diagnostics.event(
                P2pDiagnosticEventName.CLEANUP_COMPLETED,
                P2pDiagnosticRole.PEER,
                P2pDiagnosticResult.SUCCESS,
            )
            invalidationCancellation?.let { throw it }
        }
    }
}

private fun Job.hasDescendant(candidate: Job?): Boolean {
    if (candidate == null) return false
    val queue = ArrayDeque<Job>()
    queue.addLast(this)
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        if (current === candidate) return true
        current.children.forEach(queue::addLast)
    }
    return false
}
