package com.parlor.app.shell.party

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.parlor.app.shell.game.DefaultGameShellRegistry
import com.parlor.app.shell.game.DominoGameShellBinding
import com.parlor.app.shell.game.LastLightGameShellBinding
import com.parlor.app.shell.profile.ProfileCompletionRecorder
import com.parlor.app.storage.DesktopSnapshotFileSystem
import com.parlor.core.ids.PartyId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.result.Result
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.games.dominoes.DominoDefinition
import com.parlor.games.lastlight.LastLightDefinition
import com.parlor.networking.protocol.GameProtocolRef
import com.parlor.networking.protocol.HostMessage
import com.parlor.networking.protocol.PARTY_WIRE_VERSION
import com.parlor.networking.protocol.PartyProtocolHeader
import com.parlor.networking.protocol.PeerMessage
import com.parlor.networking.protocol.RoomMessage
import com.parlor.networking.protocol.RoomMessageCodec
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.NetError
import com.parlor.networking.room.PartyMatchAdmission
import com.parlor.networking.room.PeerEvent
import com.parlor.networking.room.RoomInfo
import com.parlor.networking.room.RoomMember
import com.parlor.networking.room.SendTarget
import com.parlor.networking.transport.HostConfig
import com.parlor.networking.transport.ResumablePartySessionInfo
import com.parlor.networking.transport.ResumableSessionSelection
import com.parlor.networking.transport.RoomTransport
import com.parlor.networking.transport.TransportCapability
import com.parlor.session.lobby.PartyGame
import com.parlor.session.lobby.ProcessPartySession
import com.parlor.session.lobby.ProcessPartySessionOwner
import com.parlor.session.multidevice.ProcessMultiplayerSession
import com.parlor.session.multidevice.RetainedMultiplayerRuntime
import com.parlor.storage.profile.InMemoryProfileStatsStore
import com.parlor.storage.profile.MatchStanding
import com.parlor.storage.profile.PersistentProfileStatsStore
import com.parlor.storage.settings.InMemorySettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PartyPlaylistJourneyTest {
    private val hostSettings = InMemorySettingsStore()
    private val guestSettings = InMemorySettingsStore()
    private val lastLight = LastLightGameShellBinding(LastLightDefinition())
    private val dominoes = DominoGameShellBinding(DominoDefinition())
    private val registry = DefaultGameShellRegistry(listOf(lastLight, dominoes))
    private val games = registry.all.map { binding ->
        val contract = checkNotNull(binding.multiplayerContract)
        PartyGame(GameProtocolRef(contract.gameId, contract.gameVersion), contract.supportedPlayerCounts)
    }

    @Test
    fun host_builds_a_playlist_and_the_rejoined_guest_sees_the_same_result_once() = runTest {
        val wire = PlaylistWire(games.map(PartyGame::protocol))
        val hostOwner = ProcessPartySessionOwner(wire, backgroundScope)
        val opened = assertIs<Result.Success<ProcessPartySession>>(hostOwner.host("Host", games.toSet(), games.first()))
        val host = assertIs<ProcessPartySession.Host>(opened.data)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { host.lobby.collect {} }
        runCurrent()
        createThroughHostLobby(hostOwner, host, wire)
        runCurrent()
        reviseThroughHostLobby(hostOwner, host, wire)
        runCurrent()
        val revised = checkNotNull(wire.latest?.lobby?.playlist)
        assertEquals(games.map(PartyGame::protocol), revised.games)
        assertEquals(emptyList(), revised.completedMatchIds)

        wire.markGuestReady()
        runCurrent()
        val match = assertIs<Result.Success<ProcessMultiplayerSession>>(host.start()).data
        match.installTerminal()
        val id = checkNotNull(match.room.matchProtocol).sessionId
        assertEquals(Result.Success(Unit), host.confirmStarted(id))
        wire.memberConnected(false)
        runCurrent()
        assertEquals(Result.Success(Unit), host.returnToLobby(id))
        assertEquals(Result.Success(Unit), host.returnToLobby(id))

        val rejoiningOwner = ProcessPartySessionOwner(wire, backgroundScope)
        val resumed = assertIs<Result.Success<ProcessPartySession>>(rejoiningOwner.resume(wire.savedMembership, games.toSet()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { resumed.data.lobby.collect {} }
        wire.memberConnected(true)
        runCurrent()
        wire.announceRejoin()
        runCurrent()
        checkNotNull(wire.latest).let { wire.deliver(it) }
        runCurrent()
        verifyBothLobbies(hostOwner, rejoiningOwner, wire)
    }

    @Test
    fun authoritative_playlist_receipts_restore_guest_profile_once_after_restart() = runTest {
        val directory = Files.createTempDirectory("parlor-party-profile")
        val dispatcher = StandardTestDispatcher(testScheduler)
        val hostProfile = InMemoryProfileStatsStore()
        val wire = PlaylistWire(games.map(PartyGame::protocol))
        fun guestProfile() = PersistentProfileStatsStore(
            DesktopSnapshotFileSystem(directory.resolve("profile"), ioDispatcher = dispatcher), dispatcher,
        )
        fun owner(recorder: ProfileCompletionRecorder) =
            ProcessPartySessionOwner(wire, CoroutineScope(backgroundScope.coroutineContext + recorder))
        val hostOwner = owner(ProfileCompletionRecorder(hostProfile))
        val host = assertIs<ProcessPartySession.Host>(
            assertIs<Result.Success<ProcessPartySession>>(hostOwner.host("Host", games.toSet(), games.first())).data,
        )
        try {
            runCurrent()
            assertEquals(Result.Success(Unit), host.configurePlaylist(games))
            for ((index, game) in games.withIndex()) {
                assertEquals(Result.Success(Unit), host.selectGame(game))
                runCurrent()
                wire.markGuestReady()
                runCurrent()
                val match = assertIs<Result.Success<ProcessMultiplayerSession>>(host.start()).data
                val id = checkNotNull(match.room.matchProtocol).sessionId
                assertEquals(Result.Success(Unit), host.confirmStarted(id))
                assertEquals(index, hostProfile.ledger.value.statistics.matchesPlayed)
                assertEquals(0, hostProfile.ledger.value.statistics.partyNights)
                match.installTerminal(winners = if (index == 0) setOf(PlayerId("host")) else emptySet())
                assertEquals(Result.Success(Unit), host.returnToLobby(id))
                assertEquals(Result.Success(Unit), host.returnToLobby(id))
            }
            assertEquals(2, hostProfile.ledger.value.statistics.matchesPlayed)
            assertEquals(1, hostProfile.ledger.value.statistics.wins)
            assertEquals(1, hostProfile.ledger.value.statistics.partyNights)

            repeat(2) {
                val guestStore = guestProfile()
                val guest = owner(ProfileCompletionRecorder(guestStore))
                val resumed = assertIs<Result.Success<ProcessPartySession>>(guest.resume(wire.savedMembership, games.toSet()))
                val receipt = checkNotNull(wire.latest)
                wire.deliver(receipt)
                wire.deliver(receipt)
                runCurrent()
                assertEquals(2, guestStore.ledger.value.statistics.matchesPlayed)
                assertEquals(MatchStanding.NoWinner, guestStore.ledger.value.recentMatches.first().localStanding)
                assertEquals(0, guestStore.ledger.value.statistics.wins)
                assertEquals(1, guestStore.ledger.value.statistics.partyNights)
                assertEquals(1, guestStore.ledger.value.leaderboard.single().wins)
                assertEquals(Result.Success(Unit), guest.leave(resumed.data))
            }
        } finally {
            hostOwner.leave(host)
            directory.toFile().deleteRecursively()
        }
    }

    private fun createThroughHostLobby(owner: ProcessPartySessionOwner, host: ProcessPartySession.Host, wire: PlaylistWire) =
        runComposeUiTest {
            setContent { RenderLobby(owner, wire, hostSettings) }
            onNodeWithText("Make a playlist").performScrollTo().performClick()
            onNodeWithText("Save playlist").performScrollTo().assertIsNotEnabled()
            onNodeWithText("Add Egyptian Dominoes").performScrollTo().performClick()
            onNodeWithText("Remove 1 · Egyptian Dominoes").performScrollTo().performClick()
            onNodeWithText("Add Last Light").performScrollTo().performClick()
            onNodeWithText("Add Egyptian Dominoes").performScrollTo().performClick()
            onNodeWithText("Save as preset").performScrollTo().performClick()
            onNodeWithText("Load preset 1").assertExists()
            onNodeWithText("Save as preset").assertIsNotEnabled()
            onNodeWithText("Remove 1 · Last Light").performScrollTo().performClick()
            onNodeWithText("Load preset 1").performScrollTo().performClick()
            onNodeWithText("Remove 1 · Last Light").assertExists()
            onNodeWithText("Remove 2 · Egyptian Dominoes").assertExists()
            onNodeWithText("Remove preset 1").performScrollTo().performClick()
            onNodeWithText("Load preset 1").assertDoesNotExist()
            onNodeWithText("Remove 1 · Last Light").performScrollTo().performClick()
            onNodeWithText("Add Last Light").performScrollTo().performClick()
            onNodeWithText("Save playlist").performScrollTo().performClick()
            waitUntil { host.playlist?.games == games.reversed() }
        }

    private fun reviseThroughHostLobby(owner: ProcessPartySessionOwner, host: ProcessPartySession.Host, wire: PlaylistWire) =
        runComposeUiTest {
            setContent { RenderLobby(owner, wire, hostSettings) }
            onNodeWithText("Next game · Egyptian Dominoes").performScrollTo().assertIsDisplayed()
            onNodeWithText("Edit playlist").performScrollTo().performClick()
            onNodeWithText("Remove 1 · Egyptian Dominoes").assertExists()
            onNodeWithText("Remove 2 · Last Light").assertExists()
            onNodeWithText("Remove 1 · Egyptian Dominoes").performScrollTo().performClick()
            onNodeWithText("Add Egyptian Dominoes").performScrollTo().performClick()
            onNodeWithText("Save playlist").performScrollTo().performClick()
            waitUntil { host.playlist?.games == games }
        }

    private suspend fun ProcessMultiplayerSession.installTerminal(winners: Set<PlayerId> = setOf(PlayerId("host"))) {
        getOrCreateRuntime("terminal-test") {
            object : RetainedMultiplayerRuntime {
                override val runtimeKind = "terminal-test"
                override val isMatchCompleted = true
                override val partyMatchWinners = winners
                override suspend fun terminate(reason: SessionEndReason) = Unit
                override suspend fun close() = Unit
            }
        }
    }

    private fun verifyBothLobbies(host: ProcessPartySessionOwner, guest: ProcessPartySessionOwner, wire: PlaylistWire) =
        runComposeUiTest {
            val owner = mutableStateOf(host)
            setContent {
                key(owner.value) { RenderLobby(owner.value, wire, if (owner.value === host) hostSettings else guestSettings) }
            }
            for (session in listOf(host, guest)) {
                runOnIdle { owner.value = session }
                onNodeWithText("Next game · Egyptian Dominoes").performScrollTo().assertIsDisplayed()
                onNodeWithText("1 of 2 matches completed").assertExists()
                onAllNodesWithText("Match 1 · Last Light completed").assertCountEquals(1)
                onNodeWithText("1 of 1 completed matches scored").assertExists()
                onAllNodesWithText("Points: 1 · Played: 1", substring = true).assertCountEquals(1)
                onAllNodesWithText("Points: 0 · Played: 1", substring = true).assertCountEquals(1)
                onNodeWithText("Edit playlist").assertDoesNotExist()
            }
            onNodeWithText("Select next game").assertDoesNotExist()
            onNodeWithText("Ready").performScrollTo().assertIsNotEnabled()
            runOnIdle { owner.value = host }
            onNodeWithText("Select next game").performScrollTo().assertIsDisplayed()
        }

    @Composable
    private fun RenderLobby(owner: ProcessPartySessionOwner, transport: RoomTransport, settings: InMemorySettingsStore) {
        ProvideAppLanguage(AppLanguage.English) {
            ParlorTheme(reducedMotion = true) {
                Box(Modifier.size(320.dp, 640.dp)) {
                    PartyScreen(owner, transport, registry, settings, invitation = null, privateContentCovered = false,
                        backRequest = 0, onExit = {})
                }
            }
        }
    }
}

/** Crosses the real party codec while leaving native transport and gameplay to device acceptance. */
internal class PlaylistWire(private val games: List<GameProtocolRef>) : RoomTransport {
    override val capability = TransportCapability(false, 0, 16_384)
    private val hostId = PlayerId("host")
    private val guestId = PlayerId("guest")
    private var hostedId: PartyId? = null
    private val party get() = checkNotNull(hostedId)
    private val selection = object : ResumableSessionSelection {}
    val savedMembership get() = ResumablePartySessionInfo(party, "Guest", Long.MAX_VALUE, selection)
    private val hostInput = Channel<RoomMessage>(32)
    private val guestInput = Channel<RoomMessage>(32)
    private val events = MutableSharedFlow<PeerEvent>(extraBufferCapacity = 8)
    private val codec = RoomMessageCodec()
    private val members = MutableStateFlow(listOf(RoomMember(guestId, "Guest", true, games)))
    var latest: HostMessage.PartySnapshot? = null
        private set
    private var guestAttached = false
    private var frozen: SessionId? = null

    override suspend fun host(config: HostConfig): Result<LocalRoom, NetError> {
        hostedId = checkNotNull(config.partyProtocol).id
        return Result.Success(Side(isHost = true))
    }

    override suspend fun join(code: String, displayName: String): Result<LocalRoom, NetError> = Result.Failure(NetError.NotConnected)

    override suspend fun resumeParty(expectedPartyId: PartyId, selection: ResumableSessionSelection): Result<LocalRoom, NetError> {
        check(expectedPartyId == party && selection === this.selection)
        guestAttached = true
        return Result.Success(Side(isHost = false))
    }

    fun memberConnected(connected: Boolean) {
        members.value = listOf(members.value.single().copy(connected = connected))
    }

    fun announceRejoin() {
        check(events.tryEmit(PeerEvent.PeerReconnected(guestId, "Guest")))
    }

    fun markGuestReady() {
        val current = checkNotNull(latest)
        val frame = PeerMessage.PartySetReady(
            PartyProtocolHeader(PARTY_WIRE_VERSION, party, "playlist-ready-test", 0), guestId,
            current.nextExpectedClientSequence, current.revision, true,
        )
        check(hostInput.trySend(codec.decode(codec.encode(frame))).isSuccess)
    }

    fun deliver(message: HostMessage) {
        check(guestInput.trySend(codec.decode(codec.encode(message))).isSuccess)
    }

    private inner class Side(override val isHost: Boolean) : LocalRoom {
        override val info = MutableStateFlow(RoomInfo("ABCDEF", "Host", hostId,
            if (isHost) RoomInfo.Status.Hosting else RoomInfo.Status.Joined, partyId = party))
        override val selfPlayerId = if (isHost) hostId else guestId
        override val members = this@PlaylistWire.members
        override val incoming = (if (isHost) hostInput else guestInput).receiveAsFlow()
        override val peerEvents = events
        override val partyMatches = if (isHost) object : PartyMatchAdmission {
            override val partyId = party
            override suspend fun selectGame(expected: GameProtocolRef, next: GameProtocolRef, seatLimit: Int,
                expectedMembers: Set<PlayerId>): Result<Unit, NetError> = Result.Success(Unit)

            override suspend fun freezeMatch(id: SessionId, expectedPeers: Set<PlayerId>): Result<List<RoomMember>, NetError> {
                check(expectedPeers == setOf(guestId))
                frozen = id
                return Result.Success(members.value)
            }

            override suspend fun reopenMatch(id: SessionId): Result<Unit, NetError> {
                check(frozen == id)
                frozen = null
                return Result.Success(Unit)
            }
        } else null

        override suspend fun send(target: SendTarget, message: HostMessage): Result<Unit, NetError> {
            check(isHost && target == SendTarget.Direct(guestId))
            if (message is HostMessage.PartySnapshot) latest = message
            if (guestAttached) deliver(message)
            return Result.Success(Unit)
        }

        override suspend fun sendToHost(message: PeerMessage): Result<Unit, NetError> {
            hostInput.send(codec.decode(codec.encode(message)))
            return Result.Success(Unit)
        }

        override suspend fun leave() = Unit
    }
}
