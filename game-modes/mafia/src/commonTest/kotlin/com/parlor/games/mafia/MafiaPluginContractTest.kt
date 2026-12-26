package com.parlor.games.mafia

import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.random.RandomSource
import com.parlor.core.text.DisplayNamePolicy
import com.parlor.core.versioning.SemVer
import com.parlor.designsystem.theme.ParlorAccent
import com.parlor.engine.reducer.DefaultReducerContext
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.snapshot.GameSnapshot
import com.parlor.engine.state.Player
import com.parlor.games.mafia.domain.action.MafiaAction
import com.parlor.games.mafia.domain.phase.MafiaPhase
import com.parlor.games.mafia.domain.reducer.MafiaReducer
import com.parlor.games.mafia.domain.settings.MafiaSettings
import com.parlor.games.mafia.domain.state.MafiaState
import com.parlor.games.mafia.domain.state.Role
import com.parlor.games.mafia.domain.state.Team
import com.parlor.games.mafia.protocol.MafiaWireCodec
import com.parlor.games.mafia.session.MafiaReadinessPolicy
import com.parlor.games.mafia.snapshot.MafiaSnapshotRecovery
import com.parlor.sdk.codec.SdkWireBounds
import com.parlor.sdk.local.RestoredSnapshotEnvelope
import com.parlor.sdk.local.SnapshotRecoveryValidation
import com.parlor.sdk.module.GameEntryCapability
import com.parlor.sdk.multiplayer.DisconnectPresentationMode
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.multiplayer.HostViewMode
import com.parlor.sdk.testing.FakeSdkHostServices
import com.parlor.sdk.testing.GameSdkContractVerifier
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MafiaPluginContractTest {

    private val plugin = MafiaGamePlugin()
    private val rawJson = Json {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
    }

    @Test
    fun pluginMetadataCapabilitiesAndPoliciesMatchContract() {
        assertEquals(MafiaIds.GameId, plugin.definition.id)
        assertEquals(MafiaIds.VERSION, plugin.protocolVersion)
        assertEquals(ParlorAccent.Crimson, plugin.accent)
        assertEquals(
            setOf(
                GameEntryCapability.PassAndPlay,
                GameEntryCapability.Host,
                GameEntryCapability.Join,
            ),
            plugin.capabilities,
        )
        assertNotNull(plugin.party)

        val mp = plugin.multiplayer
        assertEquals(MafiaSettings.MIN_PLAYERS..MafiaSettings.MAX_PLAYERS, mp.supportedPlayerCounts)
        assertEquals(MafiaIds.ClassicModeId, mp.defaultModeId)
        assertEquals(MafiaIds.DefaultCaseId, mp.defaultSettingsToken)
        assertEquals(HostViewMode.PrivateSeatOnly, mp.hostViewMode)
        assertEquals(DisconnectPresentationMode.OverlayWithContinueWithout, mp.disconnectPresentationMode)
        assertFalse(mp.supportsRulePresets)
        assertEquals(MafiaReadinessPolicy, mp.readinessPolicy)
        assertIs<DisconnectedSeatPolicy.ContinueWithout<MafiaState, MafiaAction>>(mp.disconnectedSeatPolicy)

        val local = plugin.local
        assertEquals(MafiaSnapshotRecovery.VERSION, local.snapshotEngineVersion)
        assertEquals(MafiaReadinessPolicy, local.readinessPolicy)
        assertTrue(local.supportsLocalPlayMode(MafiaSnapshotRecovery.PASS_AND_PLAY_MODE))
        assertFalse(local.supportsLocalPlayMode("Solo"))
        assertFalse(local.supportsLocalPlayMode(null))
    }

    @Test
    fun sdkContractVerifierValidatesRosterScalarsAndProjectionRedaction() {
        GameSdkContractVerifier.assertRosterBounds(
            supportedCounts = plugin.multiplayer.supportedPlayerCounts,
            isValidRoster = plugin.multiplayer::validRoster,
        )
        GameSdkContractVerifier.assertDisplayScalarBoundaries { name ->
            name == DisplayNamePolicy.normalizeDisplayName(name) &&
                DisplayNamePolicy.isValidDisplayName(name)
        }

        val host = FakeSdkHostServices()
        val players = samplePlayers(7)
        val secretSeed = 8_472_910_364_518_293L
        val nightState = advanceToFirstNight(players, secretSeed, host)
        val detective = nightState.privatePerPlayer.entries.first { it.value.role == Role.Detective }.key
        val civilian = nightState.privatePerPlayer.entries.first { it.value.role == Role.Civilian }.key
        val target = nightState.players.first { it.id != detective }.id
        val withResult = reduce(nightState, MafiaAction.SubmitDetectiveInspect(detective, target), host)

        GameSdkContractVerifier.assertProjectionRedaction(
            projectionPolicy = plugin.definition.projectionPolicy(),
            codec = plugin.multiplayer.wireCodec,
            canonicalState = withResult,
            secretOwner = detective,
            otherPlayer = civilian,
            secretSentinels = listOf(
                secretSeed.toString(),
                "\"role\":\"Detective\"",
                "\"pendingDetectiveResult\":{\"day\":1",
            ),
        )
    }

    @Test
    fun wireCodecRoundTripsAndFailsClosedOnHostileOrCrossPlayerPayloads() {
        val host = FakeSdkHostServices()
        val players = samplePlayers(7)
        val setupState = plugin.definition.createInitialState(sampleConfig(players, seed = 42L))
        val self = players[1].id

        // Setup phase has empty private bytes before roles are assigned.
        val setupPublicBytes = MafiaWireCodec.encodePublic(setupState)
        val setupPrivateBytes = MafiaWireCodec.encodePrivate(setupState, self)
        assertTrue(setupPrivateBytes.isEmpty())
        val decodedSetupPublic = MafiaWireCodec.decodePublic(setupPublicBytes)
        val decodedSetupPlayer = MafiaWireCodec.decodePlayer(decodedSetupPublic, setupPrivateBytes, self)
        assertEquals(MafiaPhase.Setup, decodedSetupPlayer.phase)
        assertTrue(decodedSetupPlayer.privatePerPlayer.isEmpty())

        // Active Night phase: action, public, and private projections round-trip canonically.
        val nightState = advanceToFirstNight(players, seed = 77L, host = host)
        val mafiaMembers = nightState.privatePerPlayer.entries
            .filter { it.value.role == Role.Mafia }
            .map { it.key }
        assertEquals(2, mafiaMembers.size)
        val mafiaOne = mafiaMembers[0]
        val mafiaTwo = mafiaMembers[1]
        val sampleAction = MafiaAction.SubmitMafiaKillVote(mafiaOne, players.first { it.id !in mafiaMembers }.id)

        GameSdkContractVerifier.assertWireCodecRoundTripAndFailClosed(
            codec = MafiaWireCodec,
            sampleAction = sampleAction,
            canonicalState = nightState,
            playerId = mafiaOne,
            otherPlayerId = mafiaTwo,
        )

        val actionBytes = MafiaWireCodec.encodeAction(sampleAction)
        assertEquals(sampleAction, MafiaWireCodec.decodeAction(actionBytes))

        val publicBytes = MafiaWireCodec.encodePublic(nightState)
        val decodedPublic = MafiaWireCodec.decodePublic(publicBytes)
        assertTrue(publicBytes.contentEquals(MafiaWireCodec.encodePublic(decodedPublic)))

        val privateBytes = MafiaWireCodec.encodePrivate(nightState, mafiaOne)
        val decodedPlayer = MafiaWireCodec.decodePlayer(decodedPublic, privateBytes, mafiaOne)
        assertTrue(privateBytes.contentEquals(MafiaWireCodec.encodePrivate(decodedPlayer, mafiaOne)))

        // Cross-role recipient rejection: Detective, Doctor, and Mafia payloads must fail if delivered to a Civilian.
        val detective = nightState.privatePerPlayer.entries.first { it.value.role == Role.Detective }.key
        val doctor = nightState.privatePerPlayer.entries.first { it.value.role == Role.Doctor }.key
        val civilian = nightState.privatePerPlayer.entries.first { it.value.role == Role.Civilian }.key
        assertFails("Private projection must reject Detective payload delivered to Civilian") {
            MafiaWireCodec.decodePlayer(decodedPublic, MafiaWireCodec.encodePrivate(nightState, detective), civilian)
        }
        assertFails("Private projection must reject Doctor payload delivered to Civilian") {
            MafiaWireCodec.decodePlayer(decodedPublic, MafiaWireCodec.encodePrivate(nightState, doctor), civilian)
        }
        assertFails("Private projection must reject Mafia payload delivered to Civilian") {
            MafiaWireCodec.decodePlayer(decodedPublic, privateBytes, civilian)
        }

        // Lone-Mafia 5-player game (empty knownTeammates): Mafia payload decoded as Civilian must still fail closed.
        val fivePlayers = samplePlayers(5)
        val loneMafiaNight = advanceToFirstNight(fivePlayers, seed = 88L, host = host)
        val loneMafia = loneMafiaNight.privatePerPlayer.entries.single { it.value.role == Role.Mafia }.key
        val fivePlayerCivilian = loneMafiaNight.privatePerPlayer.entries.first { it.value.role == Role.Civilian }.key
        val fivePlayerPublic = MafiaWireCodec.decodePublic(MafiaWireCodec.encodePublic(loneMafiaNight))
        assertFails("Private projection must reject lone-Mafia payload delivered to Civilian") {
            MafiaWireCodec.decodePlayer(
                fivePlayerPublic,
                MafiaWireCodec.encodePrivate(loneMafiaNight, loneMafia),
                fivePlayerCivilian,
            )
        }

        // Canonical host state passed as publicPayload must fail closed.
        val canonicalBytes = rawJson.encodeToString(MafiaState.serializer(), nightState).encodeToByteArray()
        assertFails("Public decoder must reject unredacted host state") {
            MafiaWireCodec.decodePublic(canonicalBytes)
        }
        assertFails("Player decoder must reject unredacted host state") {
            MafiaWireCodec.decodePlayer(nightState, privateBytes, mafiaOne)
        }

        // Empty, trailing whitespace, unknown fields, deeply nested, oversized, and invalid UTF-8 fail closed.
        val deepJson = ("{".repeat(80) + "}".repeat(80)).encodeToByteArray()
        assertFails { MafiaWireCodec.decodeAction(ByteArray(0)) }
        assertFails { MafiaWireCodec.decodeAction(actionBytes + " ".encodeToByteArray()) }
        assertFails {
            val withUnknown = actionBytes.decodeToString().dropLast(1) + ""","unknown":1}"""
            MafiaWireCodec.decodeAction(withUnknown.encodeToByteArray())
        }
        assertFails { MafiaWireCodec.decodeAction(deepJson) }
        assertFails {
            MafiaWireCodec.decodeAction(ByteArray(SdkWireBounds.MAX_PROTOCOL_COMMAND_BYTES + 1) { ' '.code.toByte() })
        }

        assertFails { MafiaWireCodec.decodePublic(ByteArray(0)) }
        assertFails { MafiaWireCodec.decodePublic(publicBytes + " ".encodeToByteArray()) }
        assertFails { MafiaWireCodec.decodePublic(deepJson) }
        assertFails {
            MafiaWireCodec.decodePublic(ByteArray(SdkWireBounds.MAX_PROTOCOL_SNAPSHOT_BYTES + 1) { ' '.code.toByte() })
        }
        assertFails { MafiaWireCodec.decodePublic(byteArrayOf('{'.code.toByte(), 0xC3.toByte(), '}'.code.toByte())) }

        assertFails { MafiaWireCodec.decodePlayer(decodedPublic, privateBytes + " ".encodeToByteArray(), mafiaOne) }
        assertFails { MafiaWireCodec.decodePlayer(decodedPublic, deepJson, mafiaOne) }
        assertFails {
            MafiaWireCodec.decodePlayer(
                decodedPublic,
                ByteArray(SdkWireBounds.MAX_PROTOCOL_SNAPSHOT_BYTES + 1) { ' '.code.toByte() },
                mafiaOne,
            )
        }
    }

    @Test
    fun startOfferAuthorityLifecycleAndReadinessMatchContract() = runTest {
        val host = FakeSdkHostServices()
        val players = samplePlayers(5)
        val hostId = players.first().id
        val peerId = players[1].id
        val otherPeerId = players[2].id
        val offer = GameStartOffer(
            gameId = MafiaIds.GameId,
            gameVersion = MafiaIds.VERSION,
            sessionId = SessionId("mafia-offer-1"),
            caseId = MafiaIds.DefaultCaseId,
            modeId = MafiaIds.ClassicModeId,
            players = players,
            hostPlayerId = hostId,
            selfPlayerId = peerId,
        )

        assertTrue(plugin.multiplayer.validateStartOffer(offer, host))
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(gameId = GameId("other")), host))
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(gameVersion = MafiaIds.VERSION + 1), host))
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(modeId = ModeId("other")), host))
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(caseId = CaseId("other")), host))
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(players = samplePlayers(4)), host))
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(hostPlayerId = peerId), host))
        assertFalse(plugin.multiplayer.validateStartOffer(offer.copy(selfPlayerId = PlayerId("outsider")), host))

        assertTrue(plugin.multiplayer.acceptsSettings(MafiaIds.DefaultCaseId.raw, 5))
        assertFalse(plugin.multiplayer.acceptsSettings(MafiaIds.DefaultCaseId.raw, 4))
        assertFalse(plugin.multiplayer.acceptsSettings("unknown", 5))

        val placeholder = plugin.multiplayer.createPeerPlaceholderState(offer, host)
        assertEquals(players, placeholder.players)
        assertTrue(placeholder.privatePerPlayer.isEmpty())
        assertEquals(0L, placeholder.hostOnly.randomSeed)

        val initial = plugin.multiplayer.createInitialHostState(sampleConfig(players, seed = 17L), host)
        val roleAssignment = reduce(initial, MafiaAction.StartGame, host)

        // Authority & player-action boundary
        assertTrue(plugin.multiplayer.isPlayerAction(MafiaAction.ConfigureAndStart(initial.public.settings)))
        assertTrue(plugin.multiplayer.isPlayerAction(MafiaAction.AcknowledgeRoleViewed(peerId)))
        assertFalse(plugin.multiplayer.isPlayerAction(MafiaAction.MarkPlayerDisconnected(peerId)))
        assertFalse(plugin.multiplayer.isPlayerAction(MafiaAction.MarkPlayerReconnected(peerId)))
        assertFalse(plugin.multiplayer.isPlayerAction(MafiaAction.ContinueWithoutPlayer(peerId)))

        assertTrue(plugin.multiplayer.isAllowed(MafiaAction.OpenVote, hostId, hostId, roleAssignment))
        assertFalse(plugin.multiplayer.isAllowed(MafiaAction.OpenVote, peerId, hostId, roleAssignment))
        assertTrue(plugin.multiplayer.isAllowed(MafiaAction.AcknowledgeRoleViewed(peerId), peerId, hostId, roleAssignment))
        assertFalse(
            plugin.multiplayer.isAllowed(MafiaAction.AcknowledgeRoleViewed(peerId), otherPeerId, hostId, roleAssignment),
        )
        assertFalse(
            plugin.multiplayer.isAllowed(
                MafiaAction.AcknowledgeRoleViewed(peerId),
                PlayerId("outsider"),
                hostId,
                roleAssignment,
            ),
        )

        // Readiness policy during RoleAssignment
        assertTrue(MafiaReadinessPolicy.isGatedAction(roleAssignment, MafiaAction.AdvanceFromRoleAssignment))
        assertFalse(MafiaReadinessPolicy.isGatedAction(roleAssignment, MafiaAction.OpenDiscussion))
        assertFalse(MafiaReadinessPolicy.isGatedAction(roleAssignment, MafiaAction.EndGame))
        assertFalse(MafiaReadinessPolicy.isGatedAction(roleAssignment, MafiaAction.AcknowledgeRoleViewed(peerId)))
        val roleAck = assertNotNull(MafiaReadinessPolicy.pendingAck(roleAssignment))
        assertEquals(players.map { it.id }.toSet(), roleAck.requiredPlayers)
        assertTrue(roleAck.autoInLocalMode)
        assertEquals(MafiaAction.AcknowledgeRoleViewed(peerId), MafiaReadinessPolicy.ackAction(peerId, roleAck))

        // Disconnect / Reconnect / ContinueWithout lifecycle
        val disconnected = reduce(roleAssignment, plugin.multiplayer.disconnectedAction(peerId), host)
        assertEquals(setOf(peerId), plugin.multiplayer.disconnectedPlayers(disconnected))
        val policy = assertIs<DisconnectedSeatPolicy.ContinueWithout<MafiaState, MafiaAction>>(
            plugin.multiplayer.disconnectedSeatPolicy,
        )
        assertTrue(policy.canContinueWithout(disconnected, peerId))
        val reconnected = reduce(disconnected, plugin.multiplayer.reconnectedAction(peerId), host)
        assertTrue(plugin.multiplayer.disconnectedPlayers(reconnected).isEmpty())

        val droppedTerminal = reduce(disconnected, policy.continueWithoutAction(peerId), host)
        assertEquals(MafiaPhase.PostGame, droppedTerminal.phase)
        assertFalse(plugin.multiplayer.isAborted(droppedTerminal))
        assertFalse(plugin.multiplayer.isCompleted(droppedTerminal))
        assertNull(plugin.multiplayer.partyMatchWinners(droppedTerminal))
        assertFalse(
            plugin.multiplayer.isAllowed(MafiaAction.AcknowledgeRoleViewed(peerId), peerId, hostId, droppedTerminal),
        )

        // Clean win publishes completion and party winners
        val townWin = driveToTownWin(players, seed = 77L, host = host)
        assertEquals(MafiaPhase.PostGame, townWin.phase)
        assertFalse(plugin.local.isTerminal(roleAssignment))
        assertTrue(plugin.local.isTerminal(townWin))
        assertEquals(Team.Town, townWin.public.winner)
        assertTrue(plugin.multiplayer.isCompleted(townWin))
        val winners = assertNotNull(plugin.multiplayer.partyMatchWinners(townWin))
        assertEquals(
            townWin.hostOnly.fullRoleMap.filterValues { it != Role.Mafia }.keys,
            winners,
        )
    }

    @Test
    fun localFeatureMetadataAndRecoveryValidationMatchContract() = runTest {
        val host = FakeSdkHostServices()
        val players = samplePlayers(5)
        val config = sampleConfig(players, seed = 99L)
        val state = advanceToFirstNight(players, seed = 99L, host = host)

        assertEquals(
            mapOf(MafiaSnapshotRecovery.PLAY_MODE_KEY to MafiaSnapshotRecovery.PASS_AND_PLAY_MODE),
            plugin.local.snapshotMetadata(state, config),
        )

        val encoded = plugin.definition.snapshotCodec().encode(state)
        val decoded = plugin.definition.snapshotCodec().decode(encoded)
        val validSnapshot = GameSnapshot(
            sessionId = config.sessionId,
            gameId = MafiaIds.GameId,
            engineVersion = SemVer(plugin.local.snapshotEngineVersion, 0, 0),
            createdAt = host.clock.now(),
            phaseId = state.phase.id,
            payload = encoded,
            metadata = plugin.local.snapshotMetadata(state, config),
        )
        val restored = assertIs<SnapshotRecoveryValidation.Valid<MafiaState>>(
            plugin.local.validateRestoredSnapshot(RestoredSnapshotEnvelope(validSnapshot, decoded), host),
        )
        assertEquals(state, restored.state)
        assertEquals(config.sessionId, restored.config.sessionId)
        assertEquals(config.randomSeed, restored.config.randomSeed)

        assertIs<SnapshotRecoveryValidation.Incompatible<MafiaState>>(
            plugin.local.validateRestoredSnapshot(
                RestoredSnapshotEnvelope(validSnapshot.copy(metadata = emptyMap()), decoded),
                host,
            ),
        )
    }

    private fun advanceToFirstNight(
        players: List<Player>,
        seed: Long,
        host: FakeSdkHostServices,
    ): MafiaState {
        var state = plugin.definition.createInitialState(sampleConfig(players, seed))
        state = reduce(state, MafiaAction.StartGame, host)
        players.forEach { state = reduce(state, MafiaAction.AcknowledgeRoleViewed(it.id), host) }
        return reduce(state, MafiaAction.AdvanceFromRoleAssignment, host)
    }

    private fun driveToTownWin(
        players: List<Player>,
        seed: Long,
        host: FakeSdkHostServices,
    ): MafiaState {
        var state = advanceToFirstNight(players, seed, host)
        players.forEach { player ->
            val role = state.privatePerPlayer.getValue(player.id).role
            val action = when (role) {
                Role.Mafia -> MafiaAction.SubmitMafiaKillVote(player.id, null)
                Role.Doctor -> MafiaAction.SubmitDoctorProtect(player.id, null)
                Role.Detective -> MafiaAction.SubmitDetectiveInspect(player.id, null)
                Role.Civilian -> MafiaAction.SubmitCivilianSuspicion(player.id, null)
            }
            state = reduce(state, action, host)
        }
        state = reduce(state, MafiaAction.ResolveNight, host)
        players.forEach { state = reduce(state, MafiaAction.AcknowledgeNightAnnouncement(it.id), host) }
        state = reduce(state, MafiaAction.OpenDiscussion, host)
        state = reduce(state, MafiaAction.OpenVote, host)
        val mafiaId = state.hostOnly.fullRoleMap.entries.single { it.value == Role.Mafia }.key
        requireNotNull(state.public.activeVote).ballot.forEach { voter ->
            state = reduce(
                state,
                if (voter == mafiaId) {
                    MafiaAction.AbstainVote(voter)
                } else {
                    MafiaAction.CastVote(voter, mafiaId)
                },
                host,
            )
        }
        return reduce(state, MafiaAction.CloseVote, host)
    }

    private fun reduce(
        state: MafiaState,
        action: MafiaAction,
        host: FakeSdkHostServices,
    ): MafiaState = MafiaReducer.reduce(
        state = state,
        action = action,
        ctx = DefaultReducerContext(host.clock, RandomSource.seeded(state.hostOnly.randomSeed)),
    ).newState

    private fun sampleConfig(players: List<Player>, seed: Long): SessionConfig = SessionConfig(
        sessionId = SessionId("mafia-contract-$seed"),
        caseId = MafiaIds.DefaultCaseId,
        modeId = MafiaIds.ClassicModeId,
        players = players,
        randomSeed = seed,
    )

    private fun samplePlayers(count: Int): List<Player> =
        List(count) { seat -> Player(PlayerId("seat-$seat"), "Player $seat", seat) }
}
