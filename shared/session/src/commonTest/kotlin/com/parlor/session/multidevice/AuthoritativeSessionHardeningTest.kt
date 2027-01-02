package com.parlor.session.multidevice

import com.parlor.core.ids.GameId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.result.Result
import com.parlor.engine.state.Player
import com.parlor.networking.protocol.CommandStatus
import com.parlor.networking.protocol.HostMessage
import com.parlor.networking.protocol.PeerMessage
import com.parlor.networking.protocol.ProtocolVersion
import com.parlor.networking.protocol.RoomMessage
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.protocol.SessionEnvelopeHeader
import com.parlor.networking.protocol.SessionProtocol
import com.parlor.networking.room.ForegroundConnectionValidator
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.NetError
import com.parlor.networking.room.RoomInfo
import com.parlor.networking.room.RoomMember
import com.parlor.networking.room.SendTarget
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AuthoritativeSessionHardeningTest {
    private val hostId = PlayerId("host")
    private val peerOne = PlayerId("peer-one")
    private val peerTwo = PlayerId("peer-two")
    private val protocol = SessionProtocol(
        sessionId = SessionId("session-hardening-0001"),
        gameId = GameId("fixture-game"),
        gameVersion = 1,
    )

    @Test
    fun host_close_under_concurrent_producers_never_throws_closed_send_channel() = runTest {
        val room = HarnessRoom(isHost = true, selfPlayerId = hostId, peers = listOf(peerOne, peerTwo))
        val coordinator = HostAuthoritativeSessionCoordinator(
            room = room,
            protocol = protocol,
            remotePlayers = setOf(peerOne, peerTwo),
            scope = backgroundScope,
            applyCommand = { _, _ -> CommandApplication.Applied },
            snapshotFor = { PlayerSnapshotPayload(byteArrayOf(1), byteArrayOf(2)) },
            heartbeatIntervalMs = 10L,
            requireStartHandshake = true,
        )
        val players = listOf(
            Player(hostId, "Host", 0),
            Player(peerOne, "Peer One", 1),
            Player(peerTwo, "Peer Two", 2),
        )
        val starting = async {
            coordinator.startSession("case-1", "mode-1", players, sessionNonce = 42L)
        }
        val publishing = launch {
            repeat(20) { coordinator.publishState(incrementRevision = false) }
        }
        val validator = assertNotNull(room.validator)
        val validating = async { validator.validate() }
        runCurrent()

        coordinator.close()
        // Calling close a second time and publishState after close must be clean no-ops.
        coordinator.close()
        coordinator.publishState(incrementRevision = true)
        advanceTimeBy(50L)
        runCurrent()

        assertTrue(starting.isCancelled || starting.isCompleted)
        publishing.join()
        assertFalse(validating.await())
        assertEquals(HostSessionStartState.Failed, coordinator.startState.value)
    }

    @Test
    fun host_validates_client_command_before_replying_session_suspended_prior_to_start() = runTest {
        val room = HarnessRoom(isHost = true, selfPlayerId = hostId, peers = listOf(peerOne))
        val coordinator = HostAuthoritativeSessionCoordinator(
            room = room,
            protocol = protocol,
            remotePlayers = setOf(peerOne),
            scope = backgroundScope,
            applyCommand = { _, _ -> CommandApplication.Applied },
            snapshotFor = { PlayerSnapshotPayload(byteArrayOf(1), byteArrayOf(2)) },
            heartbeatIntervalMs = 0L,
            requireStartHandshake = true,
        )
        try {
            val wrongSession = PeerMessage.ClientCommand(
                header = peerHeader("cmd-wrong-session-0001", sessionId = SessionId("other-session-00001")),
                actor = peerOne,
                commandId = "cmd-wrong-session-0001",
                clientSequence = 1L,
                expectedRevision = 0L,
                payload = byteArrayOf(1),
            )
            val validBeforeStart = PeerMessage.ClientCommand(
                header = peerHeader("cmd-valid-before-00001"),
                actor = peerOne,
                commandId = "cmd-valid-before-00001",
                clientSequence = 1L,
                expectedRevision = 0L,
                payload = byteArrayOf(1),
            )
            room.receive(wrongSession)
            room.receive(validBeforeStart)
            runCurrent()

            val statuses = room.sentToPeers
                .map { it.second }
                .filterIsInstance<HostMessage.CommandResult>()
                .map { it.commandId to it.status }
            assertEquals(
                listOf(
                    "cmd-wrong-session-0001" to CommandStatus.IncompatibleVersion,
                    "cmd-valid-before-00001" to CommandStatus.SessionSuspended,
                ),
                statuses,
            )
        } finally {
            coordinator.close()
        }
    }

    @Test
    fun host_shares_once_serialized_public_payload_and_deduplicates_queued_resync_snapshots() = runTest {
        val sendGate = CompletableDeferred<Unit>()
        val room = HarnessRoom(isHost = true, selfPlayerId = hostId, peers = listOf(peerOne, peerTwo)).apply {
            beforeSend = { _, message ->
                if (message is HostMessage.PlayerSnapshot) sendGate.await()
            }
        }
        var publicSerializations = 0
        var privateSerializations = 0
        val coordinator = HostAuthoritativeSessionCoordinator(
            room = room,
            protocol = protocol,
            remotePlayers = setOf(peerOne, peerTwo),
            scope = backgroundScope,
            applyCommand = { _, _ -> CommandApplication.Applied },
            snapshotFor = { error("Split snapshot providers should be used") },
            heartbeatIntervalMs = 0L,
            requireStartHandshake = false,
            publicSnapshotFor = {
                publicSerializations++
                byteArrayOf(7, 8, 9)
            },
            privateSnapshotFor = { playerId ->
                privateSerializations++
                byteArrayOf(if (playerId == peerOne) 11 else 22)
            },
        )
        try {
            coordinator.publishState(incrementRevision = false)
            runCurrent()
            // Public payload serialized ONCE across 2 peers.
            assertEquals(1, publicSerializations)
            assertEquals(2, privateSerializations)

            // Queue a second snapshot while first is in-flight so latestSnapshot is occupied,
            // then burst duplicate SnapshotRequests — outbox deduplication skips re-serialization!
            coordinator.publishState(incrementRevision = true)
            runCurrent()
            assertEquals(2, publicSerializations)
            assertEquals(4, privateSerializations)

            repeat(5) { index ->
                room.receive(
                    PeerMessage.SnapshotRequest(
                        header = peerHeader("resync-burst-0000000$index"),
                        actor = peerOne,
                        lastAppliedRevision = 0L,
                    ),
                )
            }
            runCurrent()
            assertEquals(2, publicSerializations)
            assertEquals(4, privateSerializations)

            sendGate.complete(Unit)
            runCurrent()

            val rev1Snapshots = room.sentToPeers
                .map { it.second }
                .filterIsInstance<HostMessage.PlayerSnapshot>()
                .filter { it.revision == 1L }
            assertEquals(2, rev1Snapshots.size)
            assertSame(rev1Snapshots[0].publicPayload, rev1Snapshots[1].publicPayload)
            assertContentEquals(byteArrayOf(7, 8, 9), rev1Snapshots[0].publicPayload)
        } finally {
            sendGate.complete(Unit)
            coordinator.close()
        }
    }

    @Test
    fun host_handles_incoming_stream_failure_cleanly_by_failing_active_start() = runTest {
        val triggerFailure = CompletableDeferred<Unit>()
        val failingRoom = object : LocalRoom {
            override val isHost = true
            override val selfPlayerId = hostId
            override val info = MutableStateFlow(RoomInfo("ABCDEF", "Host", hostId, RoomInfo.Status.Hosting))
            override val members = MutableStateFlow(listOf(RoomMember(peerOne, "Peer", true)))
            override val incoming: Flow<RoomMessage> = flow {
                triggerFailure.await()
                throw IllegalStateException("Transport stream failed")
            }
            override suspend fun send(target: SendTarget, message: HostMessage): Result<Unit, NetError> =
                Result.Success(Unit)
            override suspend fun sendToHost(message: PeerMessage): Result<Unit, NetError> =
                Result.Failure(NetError.Unauthorized)
            override suspend fun leave() = Unit
        }
        val coordinator = HostAuthoritativeSessionCoordinator(
            room = failingRoom,
            protocol = protocol,
            remotePlayers = setOf(peerOne),
            scope = backgroundScope,
            applyCommand = { _, _ -> CommandApplication.InvalidAction },
            snapshotFor = { PlayerSnapshotPayload(byteArrayOf(), byteArrayOf()) },
            heartbeatIntervalMs = 0L,
            requireStartHandshake = true,
        )
        try {
            val players = listOf(Player(hostId, "Host", 0), Player(peerOne, "Peer", 1))
            val starting = async { coordinator.startSession("case-1", "mode-1", players, sessionNonce = 1L) }
            runCurrent()
            triggerFailure.complete(Unit)
            runCurrent()

            assertEquals(Result.Failure(NetError.NotConnected), starting.await())
            assertEquals(HostSessionStartState.Failed, coordinator.startState.value)
        } finally {
            coordinator.close()
        }
    }

    @Test
    fun peer_foreground_validator_retries_dropped_snapshot_and_wakes_immediately_on_close() = runTest {
        val peerRoom = HarnessRoom(isHost = false, selfPlayerId = peerOne, peers = listOf(hostId))
        val peer = PeerAuthoritativeSessionCoordinator(
            room = peerRoom,
            protocol = protocol,
            selfPlayerId = peerOne,
            scope = backgroundScope,
            onSnapshot = { _, _ -> true },
            initialSnapshotRetryMs = 100L,
            maxInitialSnapshotRetryMs = 200L,
            initialSnapshotDeadlineMs = 1_000L,
        )
        try {
            val validator = assertNotNull(peerRoom.validator)
            val validating = async { validator.validate() }
            runCurrent()

            // Answer foreground probe claiming authoritative revision 2 (peer is at 0).
            val probe = peerRoom.sentToHost.filterIsInstance<PeerMessage.CommandOutcomeRequest>().single()
            peerRoom.receive(
                HostMessage.CommandResult(
                    header = hostHeader("probe-reply-000000001", sequence = 1L),
                    commandId = probe.commandId,
                    status = CommandStatus.UnknownCommand,
                    authoritativeRevision = 2L,
                    nextExpectedClientSequence = 1L,
                ),
            )
            runCurrent()
            assertFalse(validating.isCompleted)
            val requestsAfterFirst = peerRoom.sentToHost.count { it is PeerMessage.SnapshotRequest }
            assertEquals(1, requestsAfterFirst)

            // Dropped first snapshot -> validator periodically retries requestSnapshot().
            advanceTimeBy(150L)
            runCurrent()
            assertTrue(peerRoom.sentToHost.count { it is PeerMessage.SnapshotRequest } >= 2)
            assertFalse(validating.isCompleted)

            // Closing the peer wakes validate() immediately instead of hanging.
            peer.close()
            runCurrent()
            assertFalse(validating.await())
        } finally {
            peer.close()
        }
    }

    @Test
    fun peer_accept_snapshot_rechecks_closed_after_on_snapshot_callback_returns() = runTest {
        val snapshotEntered = CompletableDeferred<Unit>()
        val releaseSnapshot = CompletableDeferred<Unit>()
        val peerRoom = HarnessRoom(isHost = false, selfPlayerId = peerOne, peers = listOf(hostId))
        val peer = PeerAuthoritativeSessionCoordinator(
            room = peerRoom,
            protocol = protocol,
            selfPlayerId = peerOne,
            scope = backgroundScope,
            onSnapshot = { _, _ ->
                snapshotEntered.complete(Unit)
                releaseSnapshot.await()
                true
            },
            acceptedStartId = "start-id-0000000000001",
        )
        try {
            peerRoom.receive(
                HostMessage.PlayerSnapshot(
                    header = hostHeader("snap-close-race-00001", sequence = 1L),
                    revision = 0L,
                    nextExpectedClientSequence = 1L,
                    publicPayload = byteArrayOf(1),
                    privatePayload = byteArrayOf(2),
                ),
            )
            snapshotEntered.await()
            val closing = async { peer.close() }
            runCurrent()
            releaseSnapshot.complete(Unit)
            closing.await()

            assertFalse(peer.hasAuthoritativeSnapshot.value)
            assertEquals(-1L, peer.revision.value)
        } finally {
            releaseSnapshot.complete(Unit)
            peer.close()
        }
    }

    @Test
    fun peer_stalled_outbound_heartbeat_echo_does_not_freeze_inbound_snapshot_or_terminal_processing() = runTest {
        val heartbeatSendStarted = CompletableDeferred<Unit>()
        val releaseHeartbeatSend = CompletableDeferred<Unit>()
        val peerRoom = HarnessRoom(isHost = false, selfPlayerId = peerOne, peers = listOf(hostId)).apply {
            beforeSendToHost = { message ->
                if (message is PeerMessage.SessionHeartbeat) {
                    heartbeatSendStarted.complete(Unit)
                    releaseHeartbeatSend.await()
                }
            }
        }
        var endedReceived: HostMessage.SessionEnded? = null
        val peer = PeerAuthoritativeSessionCoordinator(
            room = peerRoom,
            protocol = protocol,
            selfPlayerId = peerOne,
            scope = backgroundScope,
            onSnapshot = { _, _ -> true },
            onSessionEnded = { endedReceived = it },
        )
        try {
            // Host sends heartbeat; peer echoes asynchronously and stalls on outbound write.
            peerRoom.receive(
                HostMessage.Heartbeat(
                    header = hostHeader("hb-stall-000000000001", sequence = 1L),
                    authoritativeRevision = 1L,
                ),
            )
            heartbeatSendStarted.await()

            // While outbound heartbeat echo is stalled, inbound snapshot & terminal still process immediately!
            peerRoom.receive(
                HostMessage.PlayerSnapshot(
                    header = hostHeader("snap-during-stall-001", sequence = 2L),
                    revision = 1L,
                    nextExpectedClientSequence = 1L,
                    publicPayload = byteArrayOf(5),
                    privatePayload = byteArrayOf(6),
                ),
            )
            runCurrent()
            assertEquals(1L, peer.revision.value)

            val terminal = HostMessage.SessionEnded(
                header = hostHeader("end-during-stall-0001", sequence = 3L),
                reason = SessionEndReason.Completed,
                finalRevision = 1L,
            )
            peerRoom.receive(terminal)
            runCurrent()
            assertEquals(terminal, endedReceived)
        } finally {
            releaseHeartbeatSend.complete(Unit)
            peer.close()
        }
    }

    @Test
    fun player_snapshot_payload_uses_structural_byte_array_equality_and_redacted_to_string() {
        val first = PlayerSnapshotPayload(byteArrayOf(1, 2), byteArrayOf(3, 4))
        val second = PlayerSnapshotPayload(byteArrayOf(1, 2), byteArrayOf(3, 4))
        val different = PlayerSnapshotPayload(byteArrayOf(1, 2), byteArrayOf(3, 5))
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertNotEquals(first, different)
        assertEquals("PlayerSnapshotPayload(redacted)", first.toString())
    }

    private fun peerHeader(
        messageId: String,
        sessionId: SessionId = protocol.sessionId,
    ) = SessionEnvelopeHeader(
        protocol = ProtocolVersion(),
        sessionId = sessionId,
        gameId = protocol.gameId,
        gameVersion = protocol.gameVersion,
        messageId = messageId,
        sequence = 0L,
    )

    private fun hostHeader(messageId: String, sequence: Long) = SessionEnvelopeHeader(
        protocol = ProtocolVersion(),
        sessionId = protocol.sessionId,
        gameId = protocol.gameId,
        gameVersion = protocol.gameVersion,
        messageId = messageId,
        sequence = sequence,
    )

    private class HarnessRoom(
        override val isHost: Boolean,
        override val selfPlayerId: PlayerId,
        peers: List<PlayerId>,
    ) : LocalRoom {
        override val info = MutableStateFlow(
            RoomInfo(
                code = "ABCDEF",
                hostDisplayName = "Host",
                hostPlayerId = if (isHost) selfPlayerId else peers.first(),
                status = if (isHost) RoomInfo.Status.Hosting else RoomInfo.Status.Joined,
            ),
        )
        override val members = MutableStateFlow(peers.map { RoomMember(it, it.raw, connected = true) })
        private val inbox = Channel<RoomMessage>(64)
        override val incoming: Flow<RoomMessage> = inbox.receiveAsFlow()
        val sentToPeers = mutableListOf<Pair<SendTarget, HostMessage>>()
        val sentToHost = mutableListOf<PeerMessage>()
        var validator: ForegroundConnectionValidator? = null
        var beforeSend: suspend (SendTarget, HostMessage) -> Unit = { _, _ -> }
        var beforeSendToHost: suspend (PeerMessage) -> Unit = {}

        override fun registerForegroundValidator(validator: ForegroundConnectionValidator): () -> Unit {
            this.validator = validator
            return { if (this.validator === validator) this.validator = null }
        }

        suspend fun receive(message: RoomMessage) = inbox.send(message)

        override suspend fun send(target: SendTarget, message: HostMessage): Result<Unit, NetError> {
            beforeSend(target, message)
            sentToPeers += target to message
            return Result.Success(Unit)
        }

        override suspend fun sendToHost(message: PeerMessage): Result<Unit, NetError> {
            beforeSendToHost(message)
            sentToHost += message
            return Result.Success(Unit)
        }

        override suspend fun leave() = Unit
    }
}
