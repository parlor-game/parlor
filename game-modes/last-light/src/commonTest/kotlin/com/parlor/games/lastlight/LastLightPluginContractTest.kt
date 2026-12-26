package com.parlor.games.lastlight

import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.designsystem.theme.ParlorAccent
import com.parlor.engine.snapshot.GameSnapshot
import com.parlor.games.lastlight.di.lastLightModule
import com.parlor.games.lastlight.domain.action.LastLightAction
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.domain.rules.LastLightSessionRules
import com.parlor.games.lastlight.domain.state.LastLightHostOnly
import com.parlor.games.lastlight.domain.state.LastLightState
import com.parlor.games.lastlight.snapshot.LastLightSnapshotRecovery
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
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class LastLightPluginContractTest {
    private val fixture = LastLightTestFixture()
    private val plugin = LastLightGamePlugin(fixture.definition)
    private val host = FakeSdkHostServices()

    @Test
    fun pluginExposesExpectedIdentityCapabilitiesAndPolicies() {
        assertEquals(LastLightIds.GameId, plugin.definition.id)
        assertEquals(LastLightIds.VERSION, plugin.protocolVersion)
        assertEquals(ParlorAccent.Amber, plugin.accent)
        assertEquals(
            setOf(GameEntryCapability.PassAndPlay, GameEntryCapability.Host, GameEntryCapability.Join),
            plugin.capabilities,
        )
        assertEquals(2..6, plugin.multiplayer.supportedPlayerCounts)
        assertEquals(LastLightIds.StandardModeId, plugin.multiplayer.defaultModeId)
        assertEquals(LastLightIds.CaseId, plugin.multiplayer.defaultSettingsToken)
        assertEquals<DisconnectedSeatPolicy<LastLightState, LastLightAction>>(
            DisconnectedSeatPolicy.AbortOnGraceExpiry(LastLightAction.EndGame),
            plugin.multiplayer.disconnectedSeatPolicy,
        )
        assertEquals(HostViewMode.PrivateSeatOnly, plugin.multiplayer.hostViewMode)
        assertEquals(DisconnectPresentationMode.ReplaceTable, plugin.multiplayer.disconnectPresentationMode)
        assertFalse(plugin.multiplayer.supportsRulePresets)
        assertEquals(LastLightSnapshotRecovery.VERSION.major, plugin.local.snapshotEngineVersion)
    }

    @Test
    fun wireCodecAndProjectionPassSdkSecurityContract() {
        val canonical = fixture.initial(count = 4, seed = 71L)
        val player0 = canonical.players[0].id
        val player1 = canonical.players[1].id
        GameSdkContractVerifier.assertWireCodecRoundTripAndFailClosed(
            codec = plugin.multiplayer.wireCodec,
            sampleAction = LastLightAction.NextRound,
            canonicalState = canonical,
            playerId = player0,
            otherPlayerId = player1,
        )
        // Cross-player hand delivery must still fail closed after latestClaim != null.
        val afterFirstClaim = fixture.accepted(canonical, fixture.legalAction(canonical))
        assertNotNull(afterFirstClaim.public.latestClaim)
        val claimedPublic = plugin.multiplayer.wireCodec.decodePublic(
            plugin.multiplayer.wireCodec.encodePublic(afterFirstClaim),
        )
        val recipient0Private = plugin.multiplayer.wireCodec.encodePrivate(afterFirstClaim, player0)
        assertFails("Private projection must reject cross-player delivery after first claim") {
            plugin.multiplayer.wireCodec.decodePlayer(claimedPublic, recipient0Private, player1)
        }
        GameSdkContractVerifier.assertProjectionRedaction(
            projectionPolicy = plugin.definition.projectionPolicy(),
            codec = plugin.multiplayer.wireCodec,
            canonicalState = canonical,
            secretOwner = player0,
            otherPlayer = player1,
            secretSentinels = canonical.privatePerPlayer.getValue(player0).hand.map { "\"id\":\"${it.id}\"" },
        )
        GameSdkContractVerifier.assertDisplayScalarBoundaries(LastLightSessionRules::isValidDisplayName)
        GameSdkContractVerifier.assertRosterBounds(
            supportedCounts = plugin.multiplayer.supportedPlayerCounts,
            isValidRoster = plugin.multiplayer::validRoster,
        )
    }

    @Test
    fun multiplayerFeatureValidatesSettingsOffersAuthorityAndCompletion() = runTest {
        val mp = plugin.multiplayer
        assertTrue(mp.acceptsSettings(LastLightIds.CaseId.raw, 2))
        assertTrue(mp.acceptsSettings(LastLightIds.CaseId.raw, 6))
        assertFalse(mp.acceptsSettings(LastLightIds.CaseId.raw, 1))
        assertFalse(mp.acceptsSettings(LastLightIds.CaseId.raw, 7))
        assertFalse(mp.acceptsSettings("unknown-case", 4))

        val config = fixture.config(count = 3, seed = 71L)
        val initial = mp.createInitialHostState(config, host)
        val offer = GameStartOffer(
            gameId = LastLightIds.GameId,
            gameVersion = LastLightIds.VERSION,
            sessionId = config.sessionId,
            caseId = LastLightIds.CaseId,
            modeId = LastLightIds.StandardModeId,
            players = config.players,
            hostPlayerId = config.players.first().id,
            selfPlayerId = config.players[1].id,
        )
        assertTrue(mp.validateStartOffer(offer, host))
        assertFalse(mp.validateStartOffer(offer.copy(gameId = GameId("other")), host))
        assertFalse(mp.validateStartOffer(offer.copy(gameVersion = LastLightIds.VERSION + 1), host))
        assertFalse(mp.validateStartOffer(offer.copy(modeId = ModeId("other")), host))
        assertFalse(mp.validateStartOffer(offer.copy(caseId = CaseId("other")), host))
        assertFalse(mp.validateStartOffer(offer.copy(sessionId = SessionId("s".repeat(65))), host))

        val placeholder = mp.createPeerPlaceholderState(offer, host)
        assertTrue(placeholder.privatePerPlayer.isEmpty())
        assertEquals(LastLightHostOnly.Redacted, placeholder.hostOnly)

        val hostId = config.players.first().id
        val peerId = config.players[1].id
        assertTrue(mp.isPlayerAction(LastLightAction.NextRound))
        assertFalse(mp.isPlayerAction(LastLightAction.EndGame))
        assertFalse(mp.isPlayerAction(mp.disconnectedAction(peerId)))
        assertFalse(mp.isPlayerAction(mp.reconnectedAction(peerId)))
        assertTrue(mp.isAllowed(LastLightAction.NextRound, hostId, hostId, initial))
        assertFalse(mp.isAllowed(LastLightAction.NextRound, peerId, hostId, initial))
        assertFalse(mp.isAllowed(LastLightAction.EndGame, hostId, hostId, initial))

        val disconnected = fixture.accepted(initial, mp.disconnectedAction(peerId))
        assertEquals(setOf(peerId), mp.disconnectedPlayers(disconnected))
        val aborted = fixture.accepted(initial, LastLightAction.EndGame)
        assertTrue(mp.isAborted(aborted))
        assertFalse(mp.isCompleted(aborted))
        assertNull(mp.partyMatchWinners(aborted))

        var finished = initial
        while (finished.phase != GamePhase.FINISHED) {
            finished = fixture.accepted(finished, fixture.legalAction(finished))
        }
        assertFalse(mp.isAborted(finished))
        assertTrue(mp.isCompleted(finished))
        val winnerId = PlayerId(assertNotNull(finished.public.winnerId))
        assertEquals(setOf(winnerId), mp.partyMatchWinners(finished))
    }

    @Test
    fun localFeatureValidatesMetadataPlayModeAndRestoredSnapshot() = runTest {
        val local = plugin.local
        val config = fixture.config()
        val state = fixture.initial()
        assertEquals(
            mapOf(LastLightSnapshotRecovery.PLAY_MODE_KEY to LastLightSnapshotRecovery.PASS_AND_PLAY_MODE),
            local.snapshotMetadata(state, config),
        )
        assertTrue(local.supportsLocalPlayMode(LastLightSnapshotRecovery.PASS_AND_PLAY_MODE))
        assertFalse(local.supportsLocalPlayMode("LocalP2P"))
        assertFalse(local.supportsLocalPlayMode(null))

        val snapshot = GameSnapshot(
            sessionId = config.sessionId,
            gameId = LastLightIds.GameId,
            engineVersion = LastLightSnapshotRecovery.VERSION,
            createdAt = Instant.fromEpochSeconds(1),
            phaseId = state.phase.id,
            payload = plugin.definition.snapshotCodec().encode(state),
            metadata = local.snapshotMetadata(state, config),
        )
        val restored = local.validateRestoredSnapshot(RestoredSnapshotEnvelope(snapshot, state), host)
        val valid = assertIs<SnapshotRecoveryValidation.Valid<LastLightState>>(restored)
        assertEquals(state, valid.state)
        assertEquals(config.sessionId, valid.config.sessionId)
        assertFalse(local.isTerminal(state))
        assertTrue(local.isTerminal(fixture.accepted(state, LastLightAction.EndGame)))
    }

    @Test
    fun diModuleRegistersDefinitionAndPlugin() {
        val app = koinApplication {
            modules(
                module { single<Json> { Json } },
                lastLightModule,
            )
        }
        val definition = app.koin.get<LastLightDefinition>()
        val resolvedPlugin = app.koin.get<LastLightGamePlugin>()
        assertEquals(definition.id, resolvedPlugin.definition.id)
        app.close()
    }
}
