package com.parlor.transport.p2p

import com.parlor.core.ids.GameId
import com.parlor.core.ids.PlayerId
import com.parlor.core.result.Result
import com.parlor.networking.protocol.AdmissionRejection
import com.parlor.networking.protocol.HostMessage
import com.parlor.networking.protocol.PeerMessage
import com.parlor.networking.protocol.ProtocolVersion
import com.parlor.networking.protocol.ResumableCredentialOffer
import com.parlor.networking.protocol.RoomMessageCodec
import com.parlor.networking.room.LobbyAdvertisement
import com.parlor.networking.room.NetError
import com.parlor.networking.transport.HostedGameProtocol
import com.parlor.storage.secure.InMemorySecureKeyValueBacking
import com.parlor.storage.secure.PlatformKeyedSecureStorage
import dev.p2pkit.core.AppId
import dev.p2pkit.core.ConnectionState
import dev.p2pkit.core.FeatureState
import dev.p2pkit.core.NetworkPathStatus
import dev.p2pkit.core.P2pError
import dev.p2pkit.core.P2pKit
import dev.p2pkit.core.P2pMessage
import dev.p2pkit.core.P2pSession
import dev.p2pkit.core.P2pState
import dev.p2pkit.core.Peer
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import dev.p2pkit.core.PeerIdentity
import dev.p2pkit.core.Platform
import dev.p2pkit.core.TransportKind
import dev.p2pkit.core.permission.P2pPermission
import dev.p2pkit.core.permission.P2pPermissionManager
import dev.p2pkit.core.provisioning.NetworkProvisioningManager
import dev.p2pkit.core.provisioning.UnsupportedNetworkProvisioningManager
import dev.p2pkit.core.transfer.P2pFileOffer
import dev.p2pkit.core.transfer.P2pFileTransfer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.RawSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

@OptIn(ExperimentalCoroutinesApi::class)
class P2pTransportResilienceRegressionTest {
    private val codec = RoomMessageCodec()

    @Test
    fun host_fast_reconnect_before_rejoin_deadline_is_populated_does_not_reject_as_expired() = runTest {
        val kit = StubP2pKit(PeerId("host-pid"))
        var now = 1_000_000L
        val room = HostP2pRoom(
            kit = kit,
            roomCode = "ABCDEF",
            hostDisplayName = "Host",
            hostPlayerId = PlayerId("host-pid"),
            maxRemotePlayers = 5,
            scope = backgroundScope,
            codec = codec,
            currentTimeMillis = { now },
            recoveryElapsedMillis = { testScheduler.currentTime },
        )
        val alicePeer = stubPeer("alice-pid", "Alice")
        val initialSession = StubP2pSession(alicePeer)
        kit.incomingSessionsFlow.emit(initialSession)
        runCurrent()
        initialSession.incomingFlow.emit(
            P2pMessage.Binary(
                codec.encode(
                    PeerMessage.AdmissionRequest(
                        protocol = ProtocolVersion(),
                        actor = PlayerId("alice-pid"),
                        roomCode = "ABCDEF",
                        displayName = "Alice",
                    ),
                ),
            ),
        )
        runCurrent()
        val approved = async { room.approveAdmission(PlayerId("alice-pid")) }
        runCurrent()
        assertIs<Result.Success<Unit>>(approved.await())
        val offer = initialSession.sentHostMessages(codec)
            .filterIsInstance<HostMessage.AdmissionOffered>()
            .single()
            .offer

        // Simulate a fast disconnect/reconnect race: old session enters Reconnecting
        // (so rejoinDeadlineByPlayer has not been populated) and the peer immediately
        // dials a replacement session with its valid credential.
        initialSession.stateFlow.value = ConnectionState.Reconnecting
        runCurrent()

        val replacement = StubP2pSession(alicePeer)
        kit.incomingSessionsFlow.emit(replacement)
        runCurrent()
        now += 50L
        replacement.incomingFlow.emit(
            P2pMessage.Binary(
                codec.encode(
                    PeerMessage.ResumeRequested(
                        protocol = ProtocolVersion(),
                        actor = PlayerId("alice-pid"),
                        roomCode = "ABCDEF",
                        displayName = "Alice",
                        secret = offer.secret,
                        generation = offer.generation,
                    ),
                ),
            ),
        )
        runCurrent()

        val responses = replacement.sentHostMessages(codec)
        assertTrue(
            responses.none { it is HostMessage.AdmissionRejected },
            "Fast replacement before disconnect grace started must not be rejected: $responses",
        )
        assertTrue(responses.any { it is HostMessage.ResumeOffered })
        assertTrue(responses.any { it is HostMessage.ResumeCommitted })
        assertEquals(ConnectionState.Closed, initialSession.state.value)
        assertTrue(room.members.value.single { it.playerId == PlayerId("alice-pid") }.connected)
        room.leave()
    }

    @Test
    fun host_replaces_closing_session_on_resume_request() = runTest {
        val kit = StubP2pKit(PeerId("host-pid"))
        var now = 2_000_000L
        val room = HostP2pRoom(
            kit = kit,
            roomCode = "ABCDEF",
            hostDisplayName = "Host",
            hostPlayerId = PlayerId("host-pid"),
            maxRemotePlayers = 5,
            scope = backgroundScope,
            codec = codec,
            currentTimeMillis = { now },
            recoveryElapsedMillis = { testScheduler.currentTime },
        )
        val bobPeer = stubPeer("bob-pid", "Bob")
        val initialSession = StubP2pSession(bobPeer)
        kit.incomingSessionsFlow.emit(initialSession)
        runCurrent()
        initialSession.incomingFlow.emit(
            P2pMessage.Binary(
                codec.encode(
                    PeerMessage.AdmissionRequest(
                        protocol = ProtocolVersion(),
                        actor = PlayerId("bob-pid"),
                        roomCode = "ABCDEF",
                        displayName = "Bob",
                    ),
                ),
            ),
        )
        runCurrent()
        val approved = async { room.approveAdmission(PlayerId("bob-pid")) }
        runCurrent()
        assertIs<Result.Success<Unit>>(approved.await())
        val offer = initialSession.sentHostMessages(codec)
            .filterIsInstance<HostMessage.AdmissionOffered>()
            .single()
            .offer

        initialSession.stateFlow.value = ConnectionState.Closing
        runCurrent()

        val replacement = StubP2pSession(bobPeer)
        kit.incomingSessionsFlow.emit(replacement)
        runCurrent()
        now += 100L
        replacement.incomingFlow.emit(
            P2pMessage.Binary(
                codec.encode(
                    PeerMessage.ResumeRequested(
                        protocol = ProtocolVersion(),
                        actor = PlayerId("bob-pid"),
                        roomCode = "ABCDEF",
                        displayName = "Bob",
                        secret = offer.secret,
                        generation = offer.generation,
                    ),
                ),
            ),
        )
        runCurrent()

        val responses = replacement.sentHostMessages(codec)
        assertTrue(responses.none { it is HostMessage.AdmissionRejected })
        assertTrue(responses.any { it is HostMessage.ResumeCommitted })
        assertEquals(ConnectionState.Closed, initialSession.state.value)
        room.leave()
    }

    @Test
    fun await_admission_retains_staged_gen1_credential_on_commit_timeout_after_confirmation_sent() = runTest {
        val storage = PlatformKeyedSecureStorage(InMemorySecureKeyValueBacking())
        val store = ResumableCredentialStore(storage)
        val kit = StubP2pKit(PeerId("peer-pid"))
        val hostPeer = stubPeer("host-pid", "${P2pKitRoomTransport.P2P_ROOM_PREFIX}Host")
        val now = Clock.System.now().toEpochMilliseconds()
        val offer = ResumableCredentialOffer(
            offerId = "offer-gen1-timeout",
            playerId = PlayerId("peer-pid"),
            hostPeerId = hostPeer.id.value,
            hostFingerprint = STUB_FINGERPRINT.value,
            secret = "a".repeat(64),
            generation = 1L,
            issuedAtEpochMillis = now,
            expiresAtEpochMillis = now + 300_000L,
        )
        val confirmedSent = CompletableDeferred<Unit>()
        val session = StubP2pSession(hostPeer, autoConfirmAndReady = false).apply {
            sendHandler = { message ->
                when ((message as? P2pMessage.Binary)?.let { codec.decode(it.bytes) }) {
                    is PeerMessage.AdmissionRequest -> incomingFlow.emit(
                        P2pMessage.Binary(codec.encode(HostMessage.AdmissionOffered(offer, "Host"))),
                    )
                    is PeerMessage.AdmissionConfirmed -> confirmedSent.complete(Unit)
                    else -> Unit
                }
            }
        }
        kit.connectHandler = { session }
        kit.peersFlow.value = listOf(hostPeer)
        val transport = P2pKitRoomTransport(
            appId = AppId("com.parlor.test"),
            deviceName = "Alice",
            scope = backgroundScope,
            kitFactory = object : P2pKitFactory {
                override suspend fun createKit(appId: AppId, deviceName: String): P2pKit = kit
            },
            secureStorage = storage,
            joinTimeoutMs = 5_000L,
        )

        val joining = async { transport.join("ABCDEF", "Alice") }
        runCurrent()
        confirmedSent.await()
        advanceTimeBy(P2pKitRoomTransport.ADMISSION_CONFIRM_TIMEOUT_MS + 1_000L)
        runCurrent()

        assertEquals(Result.Failure(NetError.Timeout), joining.await())
        val retained = assertIs<Result.Success<ResumableSessionCredential?>>(store.loadResumeCandidate()).data
        assertNotNull(retained, "Staged gen-1 credential must survive lost AdmissionCommitted")
        assertEquals(offer.offerId, retained.offerId)
        assertEquals(1L, retained.generation)
    }

    @Test
    fun await_admission_discards_staged_credential_on_explicit_host_rejection() = runTest {
        val storage = PlatformKeyedSecureStorage(InMemorySecureKeyValueBacking())
        val store = ResumableCredentialStore(storage)
        val kit = StubP2pKit(PeerId("peer-pid"))
        val hostPeer = stubPeer("host-pid", "${P2pKitRoomTransport.P2P_ROOM_PREFIX}Host")
        val now = Clock.System.now().toEpochMilliseconds()
        val offer = ResumableCredentialOffer(
            offerId = "offer-gen1-rejected",
            playerId = PlayerId("peer-pid"),
            hostPeerId = hostPeer.id.value,
            hostFingerprint = STUB_FINGERPRINT.value,
            secret = "b".repeat(64),
            generation = 1L,
            issuedAtEpochMillis = now,
            expiresAtEpochMillis = now + 300_000L,
        )
        val session = StubP2pSession(hostPeer, autoConfirmAndReady = false).apply {
            sendHandler = { message ->
                when ((message as? P2pMessage.Binary)?.let { codec.decode(it.bytes) }) {
                    is PeerMessage.AdmissionRequest -> incomingFlow.emit(
                        P2pMessage.Binary(codec.encode(HostMessage.AdmissionOffered(offer, "Host"))),
                    )
                    is PeerMessage.AdmissionConfirmed -> incomingFlow.emit(
                        P2pMessage.Binary(
                            codec.encode(HostMessage.AdmissionRejected(AdmissionRejection.HostDeclined)),
                        ),
                    )
                    else -> Unit
                }
            }
        }
        kit.connectHandler = { session }
        kit.peersFlow.value = listOf(hostPeer)
        val transport = P2pKitRoomTransport(
            appId = AppId("com.parlor.test"),
            deviceName = "Alice",
            scope = backgroundScope,
            kitFactory = object : P2pKitFactory {
                override suspend fun createKit(appId: AppId, deviceName: String): P2pKit = kit
            },
            secureStorage = storage,
            joinTimeoutMs = 5_000L,
        )

        assertEquals(Result.Failure(NetError.HostDeclined), transport.join("ABCDEF", "Alice"))
        val retained = assertIs<Result.Success<ResumableSessionCredential?>>(store.loadResumeCandidate()).data
        assertNull(retained, "Explicit host rejection must discard staged pending credential")
    }

    @Test
    fun discovery_and_host_advertising_recover_on_network_path_satisfied_and_feature_failure() = runTest {
        val game = HostedGameProtocol(GameId("whodunit"), 1)
        val discoveryKit = StubP2pKit(PeerId("browser-pid"))
        val hostAdvName = checkNotNull(LobbyAdvertisement.encodeGame(game, "K7QX"))
        discoveryKit.peersFlow.value = listOf(stubPeer("nearby-host", hostAdvName))
        val transport = P2pKitRoomTransport(
            appId = AppId("com.parlor.test"),
            deviceName = "Browser",
            scope = backgroundScope,
            kitFactory = object : P2pKitFactory {
                override suspend fun createKit(appId: AppId, deviceName: String): P2pKit = discoveryKit
            },
            secureStorage = PlatformKeyedSecureStorage(InMemorySecureKeyValueBacking()),
        )

        val emissions = mutableListOf<Result<List<com.parlor.networking.room.DiscoveredRoom>, NetError>>()
        val collector = launch {
            transport.discoverRooms(game).collect { emissions += it }
        }
        runCurrent()
        assertEquals(1, discoveryKit.startDiscoveryCalls)
        assertEquals(1, assertIs<Result.Success<List<*>>>(emissions.last()).data.size)

        discoveryKit.discoveryStateFlow.value = FeatureState.Failed(
            P2pError.TransportStartFailed(TransportKind.LAN, "simulated", null),
        )
        runCurrent()
        assertEquals(2, discoveryKit.startDiscoveryCalls)

        discoveryKit.networkPathStatusFlow.value = NetworkPathStatus.Unsatisfied
        runCurrent()
        assertEquals(0, assertIs<Result.Success<List<*>>>(emissions.last()).data.size)

        discoveryKit.networkPathStatusFlow.value = NetworkPathStatus.Satisfied
        runCurrent()
        assertTrue(discoveryKit.stopDiscoveryCalls >= 1)
        assertEquals(3, discoveryKit.startDiscoveryCalls)
        assertEquals(1, assertIs<Result.Success<List<*>>>(emissions.last()).data.size)
        collector.cancel()
        runCurrent()

        val hostKit = StubP2pKit(PeerId("host-pid")).apply {
            advertisingStateFlow.value = FeatureState.Active
        }
        val hostRoom = HostP2pRoom(
            kit = hostKit,
            roomCode = "ABCDEF",
            hostDisplayName = "Host",
            hostPlayerId = PlayerId("host-pid"),
            maxRemotePlayers = 5,
            scope = backgroundScope,
            codec = codec,
        )
        runCurrent()
        hostKit.advertisingStateFlow.value = FeatureState.Idle
        runCurrent()
        assertEquals(1, hostKit.startAdvertisingCalls)

        hostKit.networkPathStatusFlow.value = NetworkPathStatus.Satisfied
        runCurrent()
        assertTrue(hostKit.stopAdvertisingCalls >= 1)
        assertEquals(2, hostKit.startAdvertisingCalls)
        hostRoom.leave()
    }
}

private val STUB_FINGERPRINT = PeerFingerprint(
    "p2f1-zlmerarbaugm753v5mvipavkkhwxbvlu3cpx4unzvuvov7zu7dkq",
)

private fun stubPeer(id: String, name: String): Peer = Peer(
    id = PeerId(id),
    name = name,
    platform = Platform.UNKNOWN,
    supportedTransports = setOf(TransportKind.LAN),
)

private class StubP2pKit(
    override val localPeerId: PeerId,
) : P2pKit {
    val incomingSessionsFlow = MutableSharedFlow<P2pSession>(extraBufferCapacity = 16)
    val peersFlow = MutableStateFlow<List<Peer>>(emptyList())
    val networkPathStatusFlow = MutableStateFlow<NetworkPathStatus>(NetworkPathStatus.Unknown)
    val discoveryStateFlow = MutableStateFlow<FeatureState>(FeatureState.Idle)
    val advertisingStateFlow = MutableStateFlow<FeatureState>(FeatureState.Idle)
    var connectHandler: (suspend (Peer) -> P2pSession)? = null
    var startDiscoveryCalls = 0
    var stopDiscoveryCalls = 0
    var startAdvertisingCalls = 0
    var stopAdvertisingCalls = 0

    override val appId: AppId = AppId("com.parlor.test")
    override val localDeviceName: String = "stub-device"
    override val localFingerprint: PeerFingerprint = STUB_FINGERPRINT
    override val localPairingQr: String? = null
    override fun parsePeerPairingQr(value: String): PeerFingerprint? = null
    override val state: StateFlow<P2pState> = MutableStateFlow(P2pState.Running)
    override val advertisingState: StateFlow<FeatureState> = advertisingStateFlow.asStateFlow()
    override val discoveryState: StateFlow<FeatureState> = discoveryStateFlow.asStateFlow()
    override val peers: StateFlow<List<Peer>> = peersFlow.asStateFlow()
    override val incomingSessions: SharedFlow<P2pSession> = incomingSessionsFlow.asSharedFlow()
    override val sessions: StateFlow<List<P2pSession>> = MutableStateFlow(emptyList())
    override val networkPathStatus: StateFlow<NetworkPathStatus> = networkPathStatusFlow.asStateFlow()
    override val permissions: P2pPermissionManager = object : P2pPermissionManager {
        override suspend fun requiredPermissions(): List<P2pPermission> = emptyList()
        override suspend fun missingPermissions(): List<P2pPermission> = emptyList()
        override suspend fun hasRequiredPermissions(): Boolean = true
    }
    override val networkProvisioning: NetworkProvisioningManager =
        UnsupportedNetworkProvisioningManager()

    override suspend fun start() = Unit
    override suspend fun startAdvertising() {
        startAdvertisingCalls += 1
    }
    override suspend fun stopAdvertising() {
        stopAdvertisingCalls += 1
    }
    override suspend fun startDiscovery() {
        startDiscoveryCalls += 1
    }
    override suspend fun stopDiscovery() {
        stopDiscoveryCalls += 1
    }
    override suspend fun connect(peer: Peer): P2pSession =
        connectHandler?.invoke(peer) ?: error("connect() not configured")
    override suspend fun connect(peer: Peer, expectedFingerprint: PeerFingerprint): P2pSession =
        connect(peer)
    override fun lastSeen(peerId: PeerId): Long? = null
    override fun notifyAppBackgrounded() = Unit
    override fun notifyAppForegrounded() = Unit
    override suspend fun stop() = Unit
}

private class StubP2pSession(
    override val peer: Peer,
    private val autoConfirmAndReady: Boolean = true,
) : P2pSession {
    override val id: String = "stub-${peer.id.value}"
    override val peerIdentity: PeerIdentity = PeerIdentity(peer.id, STUB_FINGERPRINT)
    val stateFlow = MutableStateFlow(ConnectionState.Connected)
    val incomingFlow = MutableSharedFlow<P2pMessage>(extraBufferCapacity = 16)
    private val incomingFilesFlow = MutableSharedFlow<P2pFileOffer>()
    val sent = mutableListOf<P2pMessage>()
    var sendHandler: (suspend (P2pMessage) -> Unit)? = null

    override val state: StateFlow<ConnectionState> = stateFlow.asStateFlow()
    override val incoming: SharedFlow<P2pMessage> = incomingFlow.asSharedFlow()
    @Suppress("OVERRIDE_DEPRECATION")
    override val incomingFiles: SharedFlow<P2pFileOffer> = incomingFilesFlow.asSharedFlow()

    override suspend fun send(message: P2pMessage) {
        sent += message
        sendHandler?.invoke(message)
        if (!autoConfirmAndReady) return
        val decoded = (message as? P2pMessage.Binary)
            ?.let { runCatching { RoomMessageCodec().decode(it.bytes) }.getOrNull() }
        val codec = RoomMessageCodec()
        when (decoded) {
            is HostMessage.AdmissionOffered -> incomingFlow.emit(
                P2pMessage.Binary(
                    codec.encode(
                        PeerMessage.AdmissionConfirmed(
                            actor = PlayerId(peer.id.value),
                            offerId = decoded.offer.offerId,
                            generation = decoded.offer.generation,
                        ),
                    ),
                ),
            )
            is HostMessage.ResumeOffered -> incomingFlow.emit(
                P2pMessage.Binary(
                    codec.encode(
                        PeerMessage.ResumeConfirmed(
                            actor = PlayerId(peer.id.value),
                            offerId = decoded.offer.offerId,
                            generation = decoded.offer.generation,
                        ),
                    ),
                ),
            )
            is HostMessage.AdmissionCommitted -> {
                incomingFlow.emit(
                    P2pMessage.Binary(
                        codec.encode(
                            PeerMessage.AdmissionReady(
                                actor = PlayerId(peer.id.value),
                                offerId = decoded.offerId,
                                generation = decoded.generation,
                            ),
                        ),
                    ),
                )
                incomingFlow.emit(
                    P2pMessage.Binary(
                        codec.encode(
                            PeerMessage.AdmissionCommitAck(
                                actor = PlayerId(peer.id.value),
                                offerId = decoded.offerId,
                                generation = decoded.generation,
                            ),
                        ),
                    ),
                )
            }
            is HostMessage.ResumeCommitted -> {
                incomingFlow.emit(
                    P2pMessage.Binary(
                        codec.encode(
                            PeerMessage.ResumeReady(
                                actor = PlayerId(peer.id.value),
                                offerId = decoded.offerId,
                                generation = decoded.generation,
                            ),
                        ),
                    ),
                )
                incomingFlow.emit(
                    P2pMessage.Binary(
                        codec.encode(
                            PeerMessage.ResumeCommitAck(
                                actor = PlayerId(peer.id.value),
                                offerId = decoded.offerId,
                                generation = decoded.generation,
                            ),
                        ),
                    ),
                )
            }
            else -> Unit
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override suspend fun sendFile(
        name: String,
        sizeBytes: Long,
        mimeType: String?,
        source: RawSource,
    ): P2pFileTransfer = error("sendFile not exercised")

    override suspend fun close() {
        stateFlow.value = ConnectionState.Closed
    }

    fun sentHostMessages(codec: RoomMessageCodec): List<HostMessage> =
        sent.filterIsInstance<P2pMessage.Binary>()
            .mapNotNull { runCatching { codec.decode(it.bytes) as? HostMessage }.getOrNull() }
}
