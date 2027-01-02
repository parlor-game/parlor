package com.parlor.session.lobby

import com.parlor.core.ids.GameId
import com.parlor.core.ids.PartyId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.networking.protocol.GameProtocolRef
import com.parlor.networking.protocol.HostMessage
import com.parlor.networking.protocol.PARTY_WIRE_VERSION
import com.parlor.networking.protocol.PartyLobbyPhase
import com.parlor.networking.protocol.PartyProtocolHeader
import com.parlor.networking.protocol.PeerMessage
import com.parlor.networking.protocol.ProtocolVersion
import com.parlor.networking.protocol.PublicPartyLobby
import com.parlor.networking.protocol.PublicPartySeat
import com.parlor.networking.protocol.RoomMessage
import com.parlor.networking.protocol.SessionEnvelopeHeader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PartyRoomInboxTest {
    private val party = PartyId("a".repeat(32))
    private val otherParty = PartyId("b".repeat(32))
    private val host = PlayerId("host")
    private val player = PlayerId("approved-player")
    private val excluded = PlayerId("disconnected-seat")
    private val mafia = GameProtocolRef(GameId("mafia"), 2)
    private val word = GameProtocolRef(GameId("word-impostor"), 1)

    @Test
    fun a_single_peer_burst_never_fatally_closes_the_match_inbox_or_starves_honest_peers() = runTest {
        val honest = PlayerId("honest-player")
        val physical = Channel<RoomMessage>(128)
        val router = PartyRoomInbox(party, host, true, physical.receiveAsFlow(), backgroundScope)
        try {
            val first = PartyMatch(SessionId("mafia-first"), mafia, setOf(host, player, honest), 1)
            val game = assertNotNull(router.openMatch(first))
            // Rogue peer sends 64 heartbeats (exceeding the legacy 32-frame fatal cap).
            repeat(64) { index ->
                physical.send(heartbeat(first, player).copy(lastAppliedRevision = index.toLong()))
            }
            val honestCommand = PeerMessage.ClientCommand(
                header = heartbeat(first, honest).header.copy(messageId = "honest-command-00001"),
                actor = honest,
                commandId = "honest-command-00001",
                clientSequence = 1L,
                expectedRevision = 0L,
                payload = byteArrayOf(1, 2, 3),
            )
            physical.send(honestCommand)
            runCurrent()

            // Match inbox stays open and delivers both bounded flooder traffic and honest peer's command.
            val received = game.take(17).toList()
            assertEquals(16, received.count { it.matchActor() == player })
            assertEquals(honestCommand, received.single { it.matchActor() == honest })

            // Subsequent frames still flow on the same open match inbox.
            val followUp = heartbeat(first, honest).copy(lastAppliedRevision = 99L)
            physical.send(followUp)
            assertEquals(followUp, game.first())

            // Control frames and subsequent matches remain completely unaffected.
            val ready = PeerMessage.PartySetReady(
                PartyProtocolHeader(PARTY_WIRE_VERSION, party, "party-ready-00001", 0), player, 1, 1, true,
            )
            physical.send(ready)
            assertEquals(ready, router.controls.first())
            assertTrue(router.closeMatch(first.id))
            val second = PartyMatch(SessionId("word-second"), word, setOf(host, player), 2)
            val nextGame = assertNotNull(router.openMatch(second))
            physical.send(followUp)
            physical.send(heartbeat(second, player))
            assertEquals(heartbeat(second, player), nextGame.first())
        } finally {
            router.close()
        }
    }

    @Test
    fun a_full_16_player_start_burst_of_45_frames_is_delivered_without_drops() = runTest {
        val peers = List(15) { index -> PlayerId("peer-${index + 1}") }
        val physical = Channel<RoomMessage>(64)
        val router = PartyRoomInbox(party, host, true, physical.receiveAsFlow(), backgroundScope)
        try {
            val match = PartyMatch(SessionId("mafia-full-party"), mafia, setOf(host) + peers, 1)
            val game = assertNotNull(router.openMatch(match))
            val expected = mutableListOf<RoomMessage>()
            for (peer in peers) {
                val baseHeader = heartbeat(match, peer).header
                val frames = listOf<RoomMessage>(
                    PeerMessage.SessionStartReady(baseHeader.copy(messageId = "ready-${peer.raw}-00000001"), peer, "start-0000000000000001"),
                    PeerMessage.SessionStartCommitAck(baseHeader.copy(messageId = "ack-${peer.raw}-0000000001"), peer, "start-0000000000000001"),
                    PeerMessage.SnapshotRequest(baseHeader.copy(messageId = "snap-${peer.raw}-00000001"), peer, -1L),
                )
                expected += frames
                frames.forEach { physical.send(it) }
            }
            runCurrent()
            val delivered = game.take(expected.size).toList()
            assertEquals(45, delivered.size)
            assertEquals(expected, delivered)
        } finally {
            router.close()
        }
    }

    @Test
    fun a_single_inbox_sends_control_and_the_current_matches_frames_to_separate_consumers() = runTest {
        val physical = Channel<RoomMessage>(16)
        val router = PartyRoomInbox(party, host, true, physical.receiveAsFlow(), backgroundScope)
        try {
            val first = PartyMatch(SessionId("mafia-first"), mafia, setOf(host, player), 1)
            val game = assertNotNull(router.openMatch(first))
            val matchResponse = async { game.first() }
            val controlResponse = async { router.controls.first() }
            val ready = PeerMessage.PartySetReady(
                PartyProtocolHeader(PARTY_WIRE_VERSION, party, "party-ready-00001", 0), player, 1, 1, true,
            )
            physical.send(ready.copy(header = ready.header.copy(partyId = otherParty)))
            physical.send(ready)
            physical.send(heartbeat(first, excluded))
            physical.send(heartbeat(first, player, partyOverride = otherParty))
            physical.send(heartbeat(first, player, protocol = ProtocolVersion(4, 3)))
            val frame = heartbeat(first, player)
            physical.send(frame)
            assertEquals(ready, controlResponse.await())
            assertEquals(frame, matchResponse.await())

            assertFalse(router.closeMatch(SessionId("previous-lease")))
            assertTrue(router.closeMatch(first.id))
            assertNull(router.openMatch(first.copy(roster = setOf(player))))
            val second = PartyMatch(SessionId("word-second"), word, setOf(host, player), 2)
            val nextGame = assertNotNull(router.openMatch(second))
            val nextResponse = async { nextGame.first() }
            physical.send(frame)
            physical.send(heartbeat(second.copy(game = mafia), player))
            physical.send(heartbeat(second, player))
            assertEquals(heartbeat(second, player), nextResponse.await())
        } finally {
            router.close()
        }
    }

    @Test
    fun a_peer_filters_other_parties_rooms_and_game_versions_before_delivering_host_data() = runTest {
        val physical = Channel<RoomMessage>(16)
        val router = PartyRoomInbox(party, player, false, physical.receiveAsFlow(), backgroundScope)
        try {
            val match = PartyMatch(SessionId("word-second"), word, setOf(host, player), 2)
            val game = assertNotNull(router.openMatch(match))
            val response = async { game.first() }
            val wanted = HostMessage.Heartbeat(heartbeat(match, player).header, 0)
            physical.send(heartbeat(match, player))
            physical.send(wanted.copy(header = wanted.header.copy(gameVersion = 2)))
            physical.send(wanted.copy(header = wanted.header.copy(partyId = null)))
            physical.send(wanted)
            assertEquals(wanted, response.await())
        } finally {
            router.close()
        }
    }

    @Test
    fun peer_routes_the_first_game_frame_after_its_matching_party_snapshot_is_installed() = runTest {
        val physical = Channel<RoomMessage>(16)
        val router = PartyRoomInbox(party, player, false, physical.receiveAsFlow(), backgroundScope)
        try {
            val match = PartyMatch(SessionId("word-first"), word, setOf(host, player), 1)
            val header = PartyProtocolHeader(PARTY_WIRE_VERSION, party, "party-snapshot-0001", 1)
            val snapshot = HostMessage.PartySnapshot(
                header, 1, 1,
                PublicPartyLobby(
                    PartyLobbyPhase.MatchStarting, word,
                    listOf(
                        PublicPartySeat(host, "Host", connected = true, ready = false, inActiveMatch = true),
                        PublicPartySeat(player, "Peer", connected = true, ready = true, inActiveMatch = true),
                    ),
                    4, match.id, 0,
                ),
            )
            val received = CompletableDeferred<Unit>()
            val install = CompletableDeferred<Unit>()
            val scopeInstalled = CompletableDeferred<Flow<RoomMessage>>()
            val installation = async {
                router.controls.first {
                    assertEquals(snapshot, it)
                    received.complete(Unit)
                    install.await()
                    scopeInstalled.complete(assertNotNull(router.openMatch(match)))
                    true
                }
            }
            physical.send(snapshot)
            received.await()
            val first = HostMessage.Heartbeat(heartbeat(match, player).header, 0)
            physical.send(first.copy(header = first.header.copy(gameId = mafia.gameId)))
            physical.send(first)
            runCurrent()
            install.complete(Unit)
            installation.await()
            assertEquals(first, withTimeout(1_000L) { scopeInstalled.await().first() })
        } finally {
            router.close()
        }
    }

    private fun heartbeat(
        match: PartyMatch,
        actor: PlayerId,
        partyOverride: PartyId = party,
        protocol: ProtocolVersion = PARTY_WIRE_VERSION,
    ) = PeerMessage.SessionHeartbeat(
        SessionEnvelopeHeader(
            protocol = protocol,
            sessionId = match.id,
            gameId = match.game.gameId,
            gameVersion = match.game.gameVersion,
            messageId = "party-game-heartbeat",
            sequence = 0,
            partyId = partyOverride,
        ),
        actor,
        lastAppliedRevision = 0,
    )
}
