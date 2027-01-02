package com.parlor.session.lobby

import com.parlor.core.ids.GameId
import com.parlor.core.ids.PartyId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.result.Result
import com.parlor.networking.protocol.CommandStatus
import com.parlor.networking.protocol.GameProtocolRef
import com.parlor.networking.protocol.HostMessage
import com.parlor.networking.protocol.PARTY_WIRE_VERSION
import com.parlor.networking.protocol.PartyLobbyPhase
import com.parlor.networking.protocol.PartyProtocolHeader
import com.parlor.networking.protocol.PeerMessage
import com.parlor.networking.protocol.PublicPartyMatchScore
import com.parlor.networking.protocol.PublicPartyScoredSeat
import com.parlor.networking.protocol.RoomMessage
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.HostedPartyCheckpoint
import com.parlor.networking.room.NetError
import com.parlor.networking.room.PartyMatchAdmission
import com.parlor.networking.room.PendingAdmission
import com.parlor.networking.room.PeerEvent
import com.parlor.networking.room.RoomInfo
import com.parlor.networking.room.RoomMember
import com.parlor.networking.room.SendTarget
import com.parlor.networking.transport.HostConfig
import com.parlor.networking.transport.RoomTransport
import com.parlor.networking.transport.TransportCapability
import com.parlor.session.multidevice.ProcessMultiplayerSession
import com.parlor.session.multidevice.RetainedMultiplayerRuntime
import com.parlor.session.profile.MatchCompletion
import com.parlor.session.profile.MatchCompletionObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PartyHostRoomBindingTest {
    private val party = PartyId("a".repeat(32))
    private val hostId = PlayerId("host")
    private val playerId = PlayerId("client")
    private val mafia = PartyGame(GameProtocolRef(GameId("mafia"), 2), 2..4)
    private val word = PartyGame(GameProtocolRef(GameId("word-impostor"), 1), 2..4)
    private val games = setOf(mafia.protocol, word.protocol)

    @Test
    fun approval_preserves_version_and_capacity_for_every_remaining_playlist_game() = runTest {
        val room = HostRoom()
        val narrowGame = word.copy(playerCounts = 2..3)
        val host = ProcessPartySession.Host(room, mafia, setOf(mafia, narrowGame), backgroundScope, roomName = null)
        val guest = PlayerId("next-guest")
        val extra = PlayerId("extra-guest")
        try {
            room.members.value = listOf(RoomMember(playerId, "Peer", true, games.toList()))
            assertEquals(Result.Success(Unit), host.configurePlaylist(listOf(mafia, narrowGame)))
            val wrongVersion = narrowGame.protocol.copy(gameVersion = narrowGame.protocol.gameVersion + 1)
            room.pendingAdmissions.value = listOf(PendingAdmission(guest, "Guest", false, listOf(mafia.protocol, wrongVersion)))
            assertEquals(Result.Failure(NetError.IncompatibleProtocol), host.approve(guest))
            assertEquals(listOf(playerId), room.members.value.map { it.playerId })

            room.pendingAdmissions.value = listOf(
                PendingAdmission(guest, "Guest", false, games.toList()),
                PendingAdmission(extra, "Extra", false, games.toList()),
            )
            assertEquals(Result.Success(Unit), host.approve(guest))
            assertEquals(Result.Failure(NetError.RoomFull), host.approve(extra))
            assertEquals(listOf(playerId, guest), room.members.value.map { it.playerId })
        } finally {
            host.leave()
        }
    }

    @Test
    fun cancelled_profile_write_after_lobby_return_still_releases_the_completed_runtime() = runTest {
        val cancellation = CancellationException("Interrupted profile write")
        val observer = object : MatchCompletionObserver() {
            override suspend fun record(match: MatchCompletion) { throw cancellation }
            override suspend fun recordPartyNight(finalMatchId: String) = Unit
        }
        val room = HostRoom()
        val host = ProcessPartySession.Host(room, mafia, setOf(mafia, word), backgroundScope + observer, roomName = null)
        try {
            room.members.value = listOf(RoomMember(playerId, "Peer", true, games.toList()))
            assertEquals(Result.Success(Unit), host.configurePlaylist(listOf(mafia, word)))
            val id = startPlaylistMatch(host, room, sequence = 1, winners = setOf(hostId))
            val session = requireNotNull(host.match.value)
            val runtime = assertIs<CompletionRuntime>(session.runtime.value)

            val thrown = assertFailsWith<CancellationException> { host.returnToLobby(id) }
            assertEquals(cancellation.message, thrown.message)
            assertTrue(runtime.closed)
            assertNull(host.match.value)
            assertEquals(listOf(id), host.playlist?.results?.map(PartyMatchResult::matchId))
            assertEquals(Result.Success(Unit), host.returnToLobby(id))
        } finally {
            host.leave()
        }
    }

    @Test
    fun confirmed_members_ready_once_and_stay_connected_through_an_explicit_game_switch() = runTest {
        val room = HostRoom()
        val host = PartyHostRoomBinding(room, mafia, games, backgroundScope, messageId = { "host-message-0001" })
        try {
            room.members.value = listOf(RoomMember(playerId, "Peer", connected = true))
            runCurrent()
            assertEquals(setOf(hostId), host.state.value.seats.keys)
            room.members.value = listOf(RoomMember(playerId, "Peer", connected = true, partySupportedGames = games.toList()))
            runCurrent()

            assertEquals(Result.Failure(PartyRejection.WaitingForReadiness), host.prepareMatch())
            room.messages.send(ready(1, host.state.value.revision))
            runCurrent()
            assertTrue(host.state.value.seats.getValue(playerId).ready)
            assertEquals(CommandStatus.Applied, room.sent.filterIsInstance<HostMessage.PartyCommandResult>().single().status)

            val first = assertIs<Result.Success<PartyMatchRoom>>(host.prepareMatch()).data
            assertEquals(mafia.protocol.gameId, first.matchProtocol.gameId)
            assertIs<Result.Success<PartyLobby>>(host.commitMatch(first.matchProtocol.sessionId))
            assertIs<Result.Success<PartyLobby>>(host.returnToLobby(first.matchProtocol.sessionId))
            assertNull(room.frozen)
            assertEquals(0, room.leaveCount)
            assertEquals(setOf(hostId, playerId), host.state.value.seats.keys)

            assertIs<Result.Success<PartyLobby>>(host.selectGame(word))
            room.messages.send(ready(2, host.state.value.revision))
            runCurrent()
            val second = assertIs<Result.Success<PartyMatchRoom>>(host.prepareMatch()).data
            assertEquals(word.protocol.gameId, second.matchProtocol.gameId)
            assertNotEquals(first.matchProtocol.sessionId, second.matchProtocol.sessionId)
            assertEquals(Result.Failure(PartyRejection.StaleMatch), host.returnToLobby(first.matchProtocol.sessionId))
            assertEquals(second.matchProtocol.sessionId, room.frozen)
            assertTrue(room.sent.filterIsInstance<HostMessage.PartySnapshot>()
                .any { it.lobby.selectedGame == word.protocol && it.lobby.members.any { seat -> seat.playerId == playerId } })
        } finally {
            assertEquals(Result.Success(Unit), host.leave())
            assertEquals(1, room.leaveCount)
        }
    }

    @Test
    fun match_room_is_not_returned_until_the_starting_roster_has_been_announced() = runTest {
        val room = HostRoom()
        val host = PartyHostRoomBinding(room, mafia, games, backgroundScope)
        val attempted = CompletableDeferred<HostMessage.PartySnapshot>()
        val release = CompletableDeferred<Unit>()
        room.beforeSend = { message ->
            if (message is HostMessage.PartySnapshot && message.lobby.phase == PartyLobbyPhase.MatchStarting) {
                attempted.complete(message)
                release.await()
            }
        }
        try {
            room.members.value = listOf(RoomMember(playerId, "Peer", connected = true, partySupportedGames = games.toList()))
            runCurrent()
            room.messages.send(ready(1, host.state.value.revision))
            runCurrent()

            val start = async { host.prepareMatch() }
            val announcement = attempted.await()
            assertFalse(start.isCompleted)
            release.complete(Unit)
            val matchRoom = assertIs<Result.Success<PartyMatchRoom>>(start.await()).data
            assertEquals(matchRoom.matchProtocol.sessionId, announcement.lobby.activeMatchId)
            assertEquals(mafia.protocol, announcement.lobby.selectedGame)
            assertTrue(announcement.lobby.members.single { it.playerId == playerId }.inActiveMatch)
        } finally {
            release.complete(Unit)
            host.leave()
        }
    }

    @Test
    fun process_owner_opens_exactly_one_party_and_only_the_current_owner_can_close_it() = runTest {
        var openCalls = 0
        var lastRoom: HostRoom? = null
        val transport = object : RoomTransport {
            override val capability = TransportCapability(false, 0, 16_384)
            override suspend fun host(config: HostConfig): Result<LocalRoom, NetError> {
                openCalls++
                val configured = requireNotNull(config.partyProtocol)
                assertNull(config.gameProtocol)
                assertEquals(mafia.protocol.gameId, configured.initialGame.gameId)
                assertEquals(mafia.playerCounts.last, configured.initialSeatLimit)
                return Result.Success(HostRoom(configured.id).also { lastRoom = it })
            }

            override suspend fun join(code: String, displayName: String): Result<LocalRoom, NetError> =
                Result.Failure(NetError.Unauthorized)
        }
        val owner = ProcessPartySessionOwner(transport, backgroundScope)
        val catalog = setOf(mafia, word)
        assertEquals(Result.Failure(NetError.InvalidInput), owner.host("Host", emptySet(), mafia))
        assertEquals(0, openCalls)
        val opened = assertIs<Result.Success<ProcessPartySession>>(owner.host("Host", catalog, mafia)).data
        val host = assertIs<ProcessPartySession.Host>(opened)
        assertEquals(host, owner.session.value)
        assertEquals(Result.Failure(NetError.AlreadyConnected), owner.host("Host", catalog, mafia))
        assertEquals(1, openCalls)
        assertEquals(Result.Failure(PartyRejection.IncompatibleGame), host.selectGame(word.copy(playerCounts = 2..3)))
        assertEquals(Result.Success(Unit), owner.leave(host))
        assertEquals(Result.Failure(NetError.StaleRoom), owner.leave(host))
        assertEquals(1, requireNotNull(lastRoom).leaveCount)
        assertNull(owner.session.value)
    }

    @Test
    fun rematch_label_source_tracks_completed_games_without_reclassifying_a_switch() = runTest {
        val room = HostRoom()
        val host = ProcessPartySession.Host(room, mafia, setOf(mafia, word), backgroundScope, roomName = null)
        try {
            room.members.value = listOf(RoomMember(playerId, "Peer", connected = true, partySupportedGames = games.toList()))
            runCurrent()
            for ((index, reason) in listOf(SessionEndReason.Cancelled, SessionEndReason.Completed).withIndex()) {
                val revision = room.sent.filterIsInstance<HostMessage.PartySnapshot>().last().revision
                room.messages.send(ready(index + 1L, revision))
                runCurrent()

                val session = assertIs<Result.Success<ProcessMultiplayerSession>>(host.start()).data
                assertEquals(host.match.value, session)
                val matchId = checkNotNull(room.frozen)
                assertEquals(Result.Failure(PartyRejection.InvalidPhase), host.returnToLobby(matchId))
                val runtime = CompletionRuntime().apply { isMatchCompleted = true }
                session.getOrCreateRuntime(runtime.runtimeKind) { runtime }
                assertEquals(Result.Failure(PartyRejection.InvalidPhase), host.returnToLobby(matchId))
                assertEquals(Result.Success(Unit), host.confirmStarted(matchId))
                runtime.isMatchCompleted = false
                assertEquals(Result.Failure(PartyRejection.InvalidPhase), host.returnToLobby(matchId))
                assertEquals(session, host.match.value)
                assertEquals(null, runtime.termination)
                assertNull(host.lastCompletedGame.value)

                runtime.isMatchCompleted = reason == SessionEndReason.Completed
                assertEquals(Result.Success(Unit), host.returnToLobby(matchId, reason))
                assertEquals(reason, runtime.termination)
                assertEquals(Result.Failure(PartyRejection.StaleMatch), host.returnToLobby(matchId, reason))
                assertEquals(mafia.protocol.gameId.takeIf { reason == SessionEndReason.Completed }, host.lastCompletedGame.value)
                runCurrent()
            }

            assertEquals(Result.Success(Unit), host.selectGame(word))
            assertEquals(mafia.protocol.gameId, host.lastCompletedGame.value)
        } finally {
            host.leave()
        }
    }

    @Test
    fun host_records_each_played_match_once_and_rejoins_on_the_next_playlist_game() = runTest {
        val room = HostRoom()
        val host = ProcessPartySession.Host(room, mafia, setOf(mafia, word), backgroundScope, roomName = null)
        val peer = RoomMember(playerId, "Peer", connected = true, partySupportedGames = games.toList())
        try {
            room.members.value = listOf(peer)
            runCurrent()
            assertEquals(Result.Success(Unit), host.configurePlaylist(listOf(mafia, word)))
            assertEquals(Result.Failure(PartyRejection.InvalidPhase), host.selectGame(word))
            val first = startPlaylistMatch(host, room, sequence = 1, winners = setOf(hostId))
            room.reopenFailures = 1

            assertEquals(Result.Failure(PartyRejection.WaitingForReadiness), host.returnToLobby(first))
            assertEquals(mafia, host.playlist?.nextGame)
            assertEquals(emptyList(), host.playlist?.results)
            assertEquals(first, room.frozen)

            room.members.value = listOf(peer.copy(connected = false))
            runCurrent()
            // Retrying from the leave path preserves the first accepted completion.
            assertEquals(Result.Success(Unit), host.returnToLobby(first, SessionEndReason.Cancelled))
            val firstScore = PublicPartyMatchScore(
                first, listOf(PublicPartyScoredSeat(hostId, "Host", true), PublicPartyScoredSeat(playerId, "Peer", false)),
            )
            val firstResult = PartyMatchResult(first, mafia.protocol, firstScore)
            assertEquals(listOf(firstResult), host.playlist?.results)
            assertEquals(word, host.playlist?.nextGame)
            assertEquals(Result.Failure(PartyRejection.InvalidPhase), host.start())
            assertEquals(Result.Success(Unit), host.selectGame(word))

            runCurrent()
            room.members.value = listOf(peer)
            runCurrent()
            val priorFrames = room.sent.size
            room.events.emit(PeerEvent.PeerReconnected(playerId, peer.displayName))
            runCurrent()
            val replay = room.sent.drop(priorFrames).filterIsInstance<HostMessage.PartySnapshot>().single()
            assertEquals(word.protocol, replay.lobby.selectedGame)
            assertEquals(listOf(first), replay.lobby.playlist?.completedMatchIds)
            assertEquals(listOf(firstScore), replay.lobby.playlist?.scores)
            assertEquals(word.protocol, replay.lobby.playlist?.nextGame)
            assertTrue(replay.lobby.members.single { it.playerId == playerId }.connected)
            assertFalse(replay.lobby.members.single { it.playerId == playerId }.ready)
            assertEquals(listOf(firstResult), host.playlist?.results)

            val second = startPlaylistMatch(host, room, sequence = 2)
            assertNotEquals(first, second)
            assertEquals(Result.Success(Unit), host.returnToLobby(first))
            assertEquals(second, room.frozen)
            val left = async { host.returnToLobby(second) }
            val right = async { host.returnToLobby(second) }
            assertEquals(Result.Success(Unit), left.await())
            assertEquals(Result.Success(Unit), right.await())
            assertEquals(listOf(firstResult, PartyMatchResult(second, word.protocol)), host.playlist?.results)
            assertNull(host.playlist?.nextGame)
            assertEquals(listOf(first, first, second), room.reopenAttempts)
            assertEquals(0, room.leaveCount)
        } finally {
            host.leave()
        }
    }

    @Test
    fun retrying_a_cancelled_return_cannot_record_a_completed_playlist_match() = runTest {
        val room = HostRoom()
        val host = ProcessPartySession.Host(room, mafia, setOf(mafia, word), backgroundScope, roomName = null)
        try {
            room.members.value = listOf(RoomMember(playerId, "Peer", connected = true, partySupportedGames = games.toList()))
            runCurrent()
            assertEquals(Result.Success(Unit), host.configurePlaylist(listOf(mafia, word)))
            val first = startPlaylistMatch(host, room, sequence = 1)
            room.reopenFailures = 1
            assertEquals(
                Result.Failure(PartyRejection.WaitingForReadiness),
                host.returnToLobby(first, SessionEndReason.Cancelled),
            )
            assertEquals(Result.Success(Unit), host.returnToLobby(first))
            assertEquals(Result.Failure(PartyRejection.StaleMatch), host.returnToLobby(first))
            assertEquals(emptyList(), host.playlist?.results)
            assertEquals(mafia, host.playlist?.nextGame)
            assertNull(host.lastCompletedGame.value)
        } finally {
            host.leave()
        }
    }

    private suspend fun TestScope.startPlaylistMatch(
        host: ProcessPartySession.Host,
        room: HostRoom,
        sequence: Long,
        winners: Set<PlayerId>? = null,
    ): SessionId {
        runCurrent()
        val lastRevision = room.sent.filterIsInstance<HostMessage.PartySnapshot>().last().revision
        room.messages.send(ready(sequence, lastRevision))
        runCurrent()
        val session = assertIs<Result.Success<ProcessMultiplayerSession>>(host.start()).data
        val runtime = CompletionRuntime().apply {
            isMatchCompleted = true
            partyMatchWinners = winners
        }
        session.getOrCreateRuntime(runtime.runtimeKind) { runtime }
        val id = requireNotNull(room.frozen)
        assertEquals(Result.Success(Unit), host.confirmStarted(id))
        return id
    }

    @Test
    fun host_process_loss_fences_the_in_flight_match_and_replays_the_completed_playlist_prefix() = runTest {
        val ghamza = word.copy(protocol = GameProtocolRef(GameId("ghamza"), 1))
        val catalog = setOf(mafia, ghamza)
        val room = HostRoom()
        val remote = RoomMember(playerId, "Peer", connected = true, partySupportedGames = catalog.map(PartyGame::protocol))
        val host = ProcessPartySession.Host(room, mafia, catalog, backgroundScope, roomName = null)
        room.members.value = listOf(remote)
        runCurrent()
        assertEquals(Result.Success(Unit), host.prepareHosting())
        assertEquals(Result.Success(Unit), host.configurePlaylist(listOf(mafia, ghamza)))
        val first = startPlaylistMatch(host, room, sequence = 1, winners = setOf(playerId))
        assertEquals(Result.Success(Unit), host.returnToLobby(first))
        val recorded = requireNotNull(host.playlist).results.single()
        assertEquals(Result.Success(Unit), host.selectGame(ghamza))
        val interrupted = startPlaylistMatch(host, room, sequence = 2)
        val checkpoint = requireNotNull(room.savedCheckpoint)
        assertEquals(PartyLobbyPhase.Lobby, checkpoint.lobby.phase)
        assertNull(checkpoint.lobby.activeMatchId)
        host.closeUninstalled()

        val reopened = HostRoom().apply {
            selected = ghamza.protocol
            savedCheckpoint = checkpoint
            members.value = listOf(remote.copy(connected = false))
        }
        val transport = object : RoomTransport {
            override val capability = TransportCapability(false, 0, 16_384)
            override suspend fun host(config: HostConfig): Result<LocalRoom, NetError> = error("Must not create another party")
            override suspend fun join(code: String, displayName: String): Result<LocalRoom, NetError> = error("Must restore as host")
            override suspend fun restoreHostedParty(expected: PartyId): Result<LocalRoom, NetError> {
                assertEquals(party, expected)
                return Result.Success(reopened)
            }
        }
        val recovering = ProcessPartySessionOwner(transport, backgroundScope)
        val restored = assertIs<ProcessPartySession.Host>(
            assertIs<Result.Success<ProcessPartySession>>(recovering.restoreHostedParty(party, catalog)).data,
        )
        try {
            assertEquals(listOf(recorded), restored.playlist?.results)
            assertEquals(ghamza, restored.playlist?.nextGame)
            assertEquals(Result.Success(Unit), restored.returnToLobby(first))
            assertEquals(Result.Failure(PartyRejection.StaleMatch), restored.returnToLobby(interrupted))
            assertEquals(listOf(recorded), restored.playlist?.results)
            reopened.members.value = listOf(remote)
            runCurrent()
            reopened.events.emit(PeerEvent.PeerReconnected(playerId, remote.displayName))
            runCurrent()
            val snapshot = reopened.sent.filterIsInstance<HostMessage.PartySnapshot>().last()
            assertTrue(snapshot.revision > checkpoint.revision)
            assertEquals(3L, snapshot.nextExpectedClientSequence)
            reopened.messages.send(ready(2, snapshot.revision))
            runCurrent()
            assertEquals(CommandStatus.Duplicate, reopened.sent.filterIsInstance<HostMessage.PartyCommandResult>().last().status)
            val replayed = startPlaylistMatch(restored, reopened, sequence = 3, winners = emptySet())
            assertNotEquals(interrupted, replayed)
            assertEquals(Result.Success(Unit), restored.returnToLobby(replayed))
            val results = requireNotNull(restored.playlist).results
            assertEquals(listOf(first, replayed), results.map(PartyMatchResult::matchId))
            val receipt = requireNotNull(results.last().score)
            assertFalse(receipt.hasWinner)
            assertEquals(listOf(hostId, playerId), receipt.seats.map(PublicPartyScoredSeat::playerId))
            assertNull(restored.playlist?.nextGame)
        } finally {
            recovering.leave(restored)
        }
        assertNull(reopened.savedCheckpoint)
    }

    @Test
    fun overlapping_approvals_enforce_playlist_seat_cap_before_transport_member_commits() = runTest {
        val room = HostRoom().apply { deferApprovedMemberCommit = true }
        val narrowGame = word.copy(playerCounts = 2..3)
        val host = ProcessPartySession.Host(room, mafia, setOf(mafia, narrowGame), backgroundScope, roomName = null)
        val guest = PlayerId("guest-1")
        val extra = PlayerId("guest-2")
        try {
            room.members.value = listOf(RoomMember(playerId, "Peer", true, games.toList()))
            assertEquals(Result.Success(Unit), host.configurePlaylist(listOf(mafia, narrowGame)))
            room.pendingAdmissions.value = listOf(
                PendingAdmission(guest, "Guest", false, games.toList()),
                PendingAdmission(extra, "Extra", false, games.toList()),
            )
            // First approval succeeds before `guest` enters `room.members`.
            assertEquals(Result.Success(Unit), host.approve(guest))
            assertEquals(listOf(playerId), room.members.value.map { it.playerId })
            // Overlapping approval must still respect the narrow playlist cap of 3 seats.
            assertEquals(Result.Failure(NetError.RoomFull), host.approve(extra))
        } finally {
            host.leave()
        }
    }

    @Test
    fun malformed_member_capabilities_do_not_kill_members_reconciliation_collector() = runTest {
        val room = HostRoom()
        val host = PartyHostRoomBinding(room, mafia, games, backgroundScope)
        val malformed = PlayerId("bad-peer")
        try {
            val duplicateGameIds = listOf(
                GameProtocolRef(GameId("mafia"), 1),
                GameProtocolRef(GameId("mafia"), 2),
            )
            room.members.value = listOf(
                RoomMember(malformed, "Bad", connected = true, partySupportedGames = duplicateGameIds),
            )
            runCurrent()
            assertEquals(setOf(hostId), host.state.value.seats.keys)

            // Collector must still be alive and admit subsequent valid members.
            room.members.value = listOf(
                RoomMember(malformed, "Bad", connected = true, partySupportedGames = duplicateGameIds),
                RoomMember(playerId, "Peer", connected = true, partySupportedGames = games.toList()),
            )
            runCurrent()
            assertEquals(setOf(hostId, playerId), host.state.value.seats.keys)
        } finally {
            host.leave()
        }
    }

    @Test
    fun slow_peer_does_not_head_of_line_block_another_peers_readiness_or_leave() = runTest {
        val slowPeer = PlayerId("slow-peer")
        val fastPeer = PlayerId("fast-peer")
        val room = HostRoom()
        val slowEntered = CompletableDeferred<Unit>()
        val releaseSlow = CompletableDeferred<Unit>()
        room.beforeSendTo = { target, _ ->
            if (target == SendTarget.Direct(slowPeer)) {
                slowEntered.complete(Unit)
                releaseSlow.await()
            }
        }
        val host = PartyHostRoomBinding(room, mafia, games, backgroundScope)
        try {
            room.members.value = listOf(
                RoomMember(slowPeer, "Slow", connected = true, partySupportedGames = games.toList()),
                RoomMember(fastPeer, "Fast", connected = true, partySupportedGames = games.toList()),
            )
            runCurrent()
            slowEntered.await()

            val revision = host.state.value.revision
            room.messages.send(
                PeerMessage.PartySetReady(
                    PartyProtocolHeader(PARTY_WIRE_VERSION, party, "fast-ready-000001", 0),
                    fastPeer,
                    1L,
                    revision,
                    ready = true,
                ),
            )
            runCurrent()

            assertTrue(host.state.value.seats.getValue(fastPeer).ready)
            assertTrue(
                room.sentTargets.any { (target, msg) ->
                    target == SendTarget.Direct(fastPeer) && msg is HostMessage.PartyCommandResult
                },
            )
            // Leave must not block behind the stalled peer send.
            val leaving = async { host.leave() }
            runCurrent()
            assertEquals(Result.Success(Unit), leaving.await())
        } finally {
            releaseSlow.complete(Unit)
        }
    }

    @Test
    fun peer_party_session_attaches_match_room_when_resumed_room_code_is_blank() = runTest {
        val peerRoom = object : LocalRoom {
            override val info = MutableStateFlow(
                RoomInfo(
                    code = "",
                    hostDisplayName = "Host",
                    hostPlayerId = hostId,
                    status = RoomInfo.Status.Joined,
                    partyId = party,
                ),
            )
            override val members = MutableStateFlow(listOf(RoomMember(playerId, "Peer", true, games.toList())))
            override val selfPlayerId = playerId
            override val isHost = false
            val wire = Channel<RoomMessage>(16)
            override val incoming = wire.receiveAsFlow()
            override suspend fun send(target: SendTarget, message: HostMessage): Result<Unit, NetError> =
                Result.Failure(NetError.Unauthorized)
            override suspend fun sendToHost(message: PeerMessage): Result<Unit, NetError> = Result.Success(Unit)
            override suspend fun leave() = Unit
        }
        val peerSession = ProcessPartySession.Peer(peerRoom, "Peer", games, backgroundScope)
        try {
            val matchId = SessionId("${party.raw}-2")
            peerRoom.wire.send(
                HostMessage.PartySnapshot(
                    header = PartyProtocolHeader(PARTY_WIRE_VERSION, party, "host-snap-0000001", 2),
                    revision = 2,
                    nextExpectedClientSequence = 1,
                    lobby = com.parlor.networking.protocol.PublicPartyLobby(
                        phase = PartyLobbyPhase.MatchStarting,
                        selectedGame = mafia.protocol,
                        members = listOf(
                            com.parlor.networking.protocol.PublicPartySeat(hostId, "Host", true, false, true),
                            com.parlor.networking.protocol.PublicPartySeat(playerId, "Peer", true, true, true),
                        ),
                        seatLimit = 4,
                        activeMatchId = matchId,
                        matchOrdinal = 0,
                    ),
                ),
            )
            runCurrent()
            val attached = assertNotNull(peerSession.match.value)
            assertEquals(mafia.protocol.gameId, attached.route.gameId)
            assertTrue(attached.route.resumeExistingSession)
            assertNull(attached.route.roomCode)
        } finally {
            peerSession.leave()
        }
    }

    private class CompletionRuntime : RetainedMultiplayerRuntime {
        override val runtimeKind = "completion-test"
        override var isMatchCompleted = false
        override var partyMatchWinners: Set<PlayerId>? = null
        var termination: SessionEndReason? = null
            private set
        var closed = false
            private set

        override suspend fun terminate(reason: SessionEndReason) {
            check(termination == null || termination == reason) { "The terminal reason changed during a retry" }
            termination = reason
            partyMatchWinners = null
        }

        override suspend fun close() {
            closed = true
        }
    }

    private fun ready(sequence: Long, revision: Long) = PeerMessage.PartySetReady(
        PartyProtocolHeader(PARTY_WIRE_VERSION, party, "peer-message-000$sequence", 0),
        playerId, sequence, revision, ready = true,
    )

    private inner class HostRoom(private val identity: PartyId = party) : LocalRoom {
        override val info = MutableStateFlow(RoomInfo("ABCDEF", "Host", hostId, RoomInfo.Status.Hosting, partyId = identity))
        override val members = MutableStateFlow<List<RoomMember>>(emptyList())
        override val pendingAdmissions = MutableStateFlow<List<PendingAdmission>>(emptyList())
        override val selfPlayerId = hostId
        override val isHost = true
        val messages = Channel<RoomMessage>(16)
        override val incoming = messages.receiveAsFlow()
        val events = MutableSharedFlow<PeerEvent>(extraBufferCapacity = 16)
        override val peerEvents = events
        val sent = mutableListOf<HostMessage>()
        val sentTargets = mutableListOf<Pair<SendTarget, HostMessage>>()
        var beforeSend: suspend (HostMessage) -> Unit = {}
        var beforeSendTo: suspend (SendTarget, HostMessage) -> Unit = { _, _ -> }
        var deferApprovedMemberCommit = false
        var selected = mafia.protocol
        var frozen: SessionId? = null
        var leaveCount = 0
        var reopenFailures = 0
        var savedCheckpoint: HostedPartyCheckpoint? = null
        val reopenAttempts = mutableListOf<SessionId>()

        override suspend fun approveAdmission(playerId: PlayerId): Result<Unit, NetError> {
            val pending = pendingAdmissions.value.singleOrNull { it.playerId == playerId }
                ?: return Result.Failure(NetError.NotConnected)
            if (!deferApprovedMemberCommit) {
                members.value += RoomMember(playerId, pending.displayName, true, pending.partySupportedGames)
            }
            pendingAdmissions.value -= pending
            return Result.Success(Unit)
        }
        override val partyMatches: PartyMatchAdmission = object : PartyMatchAdmission {
            override val partyId = identity
            override val restoredCheckpoint: HostedPartyCheckpoint? get() = savedCheckpoint

            override suspend fun saveCheckpoint(checkpoint: HostedPartyCheckpoint): Result<Unit, NetError> {
                savedCheckpoint = checkpoint
                return Result.Success(Unit)
            }

            override suspend fun discardCheckpoint(): Result<Unit, NetError> {
                savedCheckpoint = null
                return Result.Success(Unit)
            }

            override suspend fun selectGame(
                expected: GameProtocolRef,
                next: GameProtocolRef,
                seatLimit: Int,
                expectedMembers: Set<PlayerId>,
            ): Result<Unit, NetError> {
                if (expected != selected || expectedMembers != setOf(playerId)) return Result.Failure(NetError.StaleRoom)
                selected = next
                return Result.Success(Unit)
            }

            override suspend fun freezeMatch(id: SessionId, expectedPeers: Set<PlayerId>): Result<List<RoomMember>, NetError> {
                if (expectedPeers != setOf(playerId)) return Result.Failure(NetError.NotConnected)
                frozen = id
                return Result.Success(members.value)
            }

            override suspend fun reopenMatch(id: SessionId): Result<Unit, NetError> {
                reopenAttempts += id
                if (frozen != id) return Result.Failure(NetError.StaleRoom)
                if (reopenFailures > 0) {
                    reopenFailures--
                    return Result.Failure(NetError.CommandInFlight)
                }
                frozen = null
                return Result.Success(Unit)
            }

            override suspend fun reopenMatch(id: SessionId, checkpoint: HostedPartyCheckpoint): Result<Unit, NetError> =
                reopenMatch(id).also { if (it is Result.Success) savedCheckpoint = checkpoint }
        }

        override suspend fun send(target: SendTarget, message: HostMessage): Result<Unit, NetError> {
            assertTrue(members.value.any { SendTarget.Direct(it.playerId) == target })
            beforeSendTo(target, message)
            beforeSend(message)
            sent += message
            sentTargets += target to message
            return Result.Success(Unit)
        }

        override suspend fun sendToHost(message: PeerMessage): Result<Unit, NetError> = Result.Failure(NetError.Unauthorized)

        override suspend fun leave() {
            leaveCount++
        }
    }
}
