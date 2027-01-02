package com.parlor.games.whodunit

import com.parlor.content.datasource.InMemoryCachedCaseDataSource
import com.parlor.content.datasource.OfflineRemoteCaseDataSource
import com.parlor.content.repository.DefaultCaseRepository
import com.parlor.content.validation.DefaultCaseValidator
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.random.RandomSource
import com.parlor.core.versioning.SemVer
import com.parlor.engine.reducer.DefaultReducerContext
import com.parlor.engine.registry.DefaultGameRegistry
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.snapshot.GameSnapshot
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.content.BundledWhodunitCases
import com.parlor.games.whodunit.content.WhodunitPacks
import com.parlor.games.whodunit.content.WhodunitPayloadValidator
import com.parlor.games.whodunit.content.bundledWhodunitCaseIds
import com.parlor.games.whodunit.di.whodunitModule
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.projection.WhodunitProjectionPolicy
import com.parlor.games.whodunit.domain.state.PlayerRole
import com.parlor.games.whodunit.domain.state.VoteState
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.snapshot.WHODUNIT_SNAPSHOT_ENGINE_VERSION
import com.parlor.games.whodunit.ui.flow.WHODUNIT_CASE_DIGEST_KEY
import com.parlor.games.whodunit.ui.flow.WHODUNIT_CASE_VERSION_KEY
import com.parlor.games.whodunit.ui.flow.WHODUNIT_PLAY_MODE_KEY
import com.parlor.sdk.local.LocalSessionStartRequest
import com.parlor.sdk.local.RestoredSnapshotEnvelope
import com.parlor.sdk.local.SnapshotRecoveryValidation
import com.parlor.sdk.module.GameEntryCapability
import com.parlor.sdk.multiplayer.DisconnectPresentationMode
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.multiplayer.HostViewMode
import com.parlor.sdk.testing.FakeCaseCatalogPort
import com.parlor.sdk.testing.FakeContentPackPort
import com.parlor.sdk.testing.FakeSdkHostServices
import com.parlor.sdk.testing.GameSdkContractVerifier
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.ExperimentalResourceApi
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

@OptIn(ExperimentalResourceApi::class)
class WhodunitPluginContractTest {
    private val json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
    }
    private val players = (1..6).map { index ->
        Player(PlayerId("p$index"), "Player $index", index - 1)
    }

    @Test
    fun wire_codec_round_trips_and_fails_closed_for_actions_and_projections() = runTest {
        val (plugin, host) = createFixture()
        val assigned = createAssignedState(plugin, host)

        GameSdkContractVerifier.assertWireCodecRoundTripAndFailClosed(
            codec = plugin.multiplayer.wireCodec,
            sampleAction = WhodunitAction.AcknowledgeIntro(players[1].id),
            canonicalState = assigned,
            playerId = players[1].id,
            otherPlayerId = players[2].id,
        )
    }

    @Test
    fun projection_and_wire_codec_redact_killer_identity_and_deflection_targets() = runTest {
        val (plugin, host) = createFixture()
        val assigned = createAssignedState(plugin, host)
        val killerId = assigned.hostOnly.killerId
        val innocentId = players.first { it.id != killerId }.id

        GameSdkContractVerifier.assertProjectionRedaction(
            projectionPolicy = WhodunitProjectionPolicy,
            codec = plugin.multiplayer.wireCodec,
            canonicalState = assigned,
            secretOwner = killerId,
            otherPlayer = innocentId,
            secretSentinels = listOf(
                assigned.hostOnly.killerCharacterId.raw,
                PlayerRole.Killer.name,
                SEED.toString(),
            ),
        )
    }

    @Test
    fun roster_and_display_name_boundaries_enforce_shipped_player_counts() {
        val plugin = WhodunitGamePlugin(WhodunitDefinition(json), WhodunitPayloadValidator(json))

        assertEquals(
            setOf(GameEntryCapability.PassAndPlay, GameEntryCapability.Host, GameEntryCapability.Join),
            plugin.capabilities,
        )
        assertEquals(WhodunitIds.VERSION, plugin.protocolVersion)
        assertEquals(6..6, plugin.multiplayer.supportedPlayerCounts)
        assertEquals(HostViewMode.PrivateSeatOnly, plugin.multiplayer.hostViewMode)
        assertEquals(
            DisconnectPresentationMode.OverlayWithContinueWithout,
            plugin.multiplayer.disconnectPresentationMode,
        )
        assertIs<DisconnectedSeatPolicy.ContinueWithout<WhodunitState, WhodunitAction>>(
            plugin.multiplayer.disconnectedSeatPolicy,
        )
        assertTrue(plugin.multiplayer.hasPreLobbySetup)
        assertFalse(plugin.multiplayer.supportsRulePresets)

        GameSdkContractVerifier.assertRosterBounds(
            supportedCounts = WhodunitGamePlugin.SHIPPED_WHODUNIT_PLAYER_COUNTS,
            isValidRoster = plugin.multiplayer::validRoster,
        )
        GameSdkContractVerifier.assertDisplayScalarBoundaries()
    }

    @Test
    fun multiplayer_offer_validation_and_content_identity_enforce_exact_match() = runTest {
        val (plugin, host) = createFixture()
        val caseId = CaseId(WhodunitPacks.DEFAULT_CASE_ID)
        val identity = assertNotNull(plugin.multiplayer.resolveContentIdentity(caseId, host))
        val validOffer = GameStartOffer(
            gameId = WhodunitIds.GameId,
            gameVersion = WhodunitIds.VERSION,
            sessionId = SessionId("offer-session-1"),
            caseId = caseId,
            modeId = WhodunitIds.ClassicVoteModeId,
            players = players,
            hostPlayerId = players.first().id,
            selfPlayerId = players[1].id,
            contentIdentity = identity,
        )

        assertTrue(plugin.multiplayer.validateStartOffer(validOffer, host))
        assertTrue(
            plugin.multiplayer.validateStartOffer(
                validOffer.copy(modeId = WhodunitIds.EliminationModeId),
                host,
            ),
        )
        assertFalse(
            plugin.multiplayer.validateStartOffer(
                validOffer.copy(
                    contentIdentity = identity.copy(
                        caseVersion = SemVer(identity.caseVersion.major + 1, 0, 0),
                    ),
                ),
                host,
            ),
        )
        assertFalse(
            plugin.multiplayer.validateStartOffer(
                validOffer.copy(contentIdentity = identity.copy(caseDigest = "0".repeat(64))),
                host,
            ),
        )
        assertFalse(
            plugin.multiplayer.validateStartOffer(
                validOffer.copy(contentIdentity = null),
                host,
            ),
        )
        assertFalse(
            plugin.multiplayer.validateStartOffer(
                validOffer.copy(players = players.take(4)),
                host,
            ),
        )

        val placeholder = plugin.multiplayer.createPeerPlaceholderState(validOffer, host)
        assertTrue(placeholder.privatePerPlayer.isEmpty())
        assertEquals(0L, placeholder.hostOnly.randomSeed)
        assertFails {
            plugin.multiplayer.createPeerPlaceholderState(
                validOffer.copy(contentIdentity = identity.copy(caseDigest = "0".repeat(64))),
                host,
            )
        }
    }

    @Test
    fun host_initialization_registers_case_for_default_reducer_context_and_records_deal_once() = runTest {
        val (plugin, host) = createFixture()
        val pack = assertNotNull(WhodunitPacks.resolve())
        val config = SessionConfig(
            sessionId = SessionId("host-init-1"),
            caseId = CaseId(WhodunitPacks.DEFAULT_CASE_ID),
            modeId = WhodunitIds.ClassicVoteModeId,
            players = players,
            randomSeed = SEED,
        )

        val initial = plugin.multiplayer.createInitialHostState(config, host)
        assertEquals(WhodunitPhase.Setup, initial.phase)
        val startAction = assertNotNull(plugin.multiplayer.startAction(SEED, initial))
        assertEquals(WhodunitAction.AssignRoles(SEED), startAction)

        assertTrue(plugin.multiplayer.recordHostDeal(null, initial, host))
        assertEquals(setOf(WhodunitPacks.DEFAULT_CASE_ID), host.contentPacks.used(pack))

        val assigned = plugin.definition.reducer().reduce(
            state = initial,
            action = startAction,
            ctx = DefaultReducerContext(host.clock, RandomSource.seeded(SEED)),
        ).newState
        assertEquals(WhodunitPhase.PublicIntro, assigned.phase)
        assertNull(plugin.multiplayer.startAction(SEED, assigned))

        host.contentPacks.failNextRecord = true
        assertTrue(plugin.multiplayer.recordHostDeal(initial, assigned, host))
        assertFalse(plugin.multiplayer.recordHostDeal(null, initial, host))
    }

    @Test
    fun party_settings_draw_non_repeating_bundled_cases_deterministically() = runTest {
        val (plugin, host) = createFixture()
        val pack = assertNotNull(WhodunitPacks.resolve())
        val drawn = mutableListOf<String>()

        repeat(bundledWhodunitCaseIds.size) { index ->
            val selection = assertNotNull(
                plugin.party.selectPartySettings(playerCount = 6, seed = SEED + index, host = host),
            )
            assertEquals(WhodunitIds.ClassicVoteModeId, selection.modeId)
            assertTrue(host.contentPacks.record(pack, selection.settingsToken.raw))
            drawn += selection.settingsToken.raw
        }

        assertEquals(bundledWhodunitCaseIds.toSet(), drawn.toSet())
        assertNull(plugin.party.selectPartySettings(playerCount = 4, seed = SEED, host = host))
    }

    @Test
    fun local_snapshot_metadata_and_recovery_validation_enforce_exact_case_identity() = runTest {
        val (plugin, host) = createFixture()
        val assigned = createAssignedState(plugin, host)
        val config = SessionConfig(
            sessionId = SessionId("local-recovery-1"),
            caseId = assigned.public.caseId,
            modeId = assigned.public.modeId,
            players = assigned.players,
            randomSeed = assigned.hostOnly.randomSeed,
        )
        val metadata = plugin.local.snapshotMetadata(assigned, config)
        assertEquals(LocalSessionStartRequest.PASS_AND_PLAY_TAG, metadata[WHODUNIT_PLAY_MODE_KEY])
        assertNotNull(metadata[WHODUNIT_CASE_VERSION_KEY])
        assertNotNull(metadata[WHODUNIT_CASE_DIGEST_KEY])

        val validSnapshot = GameSnapshot(
            sessionId = config.sessionId,
            gameId = WhodunitIds.GameId,
            engineVersion = WHODUNIT_SNAPSHOT_ENGINE_VERSION,
            createdAt = host.clock.now(),
            phaseId = assigned.phase.id,
            payload = plugin.definition.snapshotCodec().encode(assigned),
            metadata = metadata,
        )
        val restored = plugin.local.validateRestoredSnapshot(
            envelope = RestoredSnapshotEnvelope(validSnapshot, assigned),
            host = host,
        )
        val valid = assertIs<SnapshotRecoveryValidation.Valid<WhodunitState>>(restored)
        assertEquals(assigned, valid.state)
        assertEquals(config, valid.config)

        val missingIdentity = plugin.local.validateRestoredSnapshot(
            envelope = RestoredSnapshotEnvelope(
                validSnapshot.copy(metadata = mapOf(WHODUNIT_PLAY_MODE_KEY to LocalSessionStartRequest.PASS_AND_PLAY_TAG)),
                assigned,
            ),
            host = host,
        )
        assertIs<SnapshotRecoveryValidation.Incompatible<WhodunitState>>(missingIdentity)

        val wrongDigest = plugin.local.validateRestoredSnapshot(
            envelope = RestoredSnapshotEnvelope(
                validSnapshot.copy(metadata = metadata + (WHODUNIT_CASE_DIGEST_KEY to "0".repeat(64))),
                assigned,
            ),
            host = host,
        )
        assertIs<SnapshotRecoveryValidation.Incompatible<WhodunitState>>(wrongDigest)

        val retiredSolo = plugin.local.validateRestoredSnapshot(
            envelope = RestoredSnapshotEnvelope(
                validSnapshot.copy(metadata = metadata + (WHODUNIT_PLAY_MODE_KEY to "Solo")),
                assigned,
            ),
            host = host,
        )
        assertIs<SnapshotRecoveryValidation.Incompatible<WhodunitState>>(retiredSolo)

        val ctx = DefaultReducerContext(host.clock, RandomSource.seeded(SEED))
        val disconnected = plugin.definition.reducer().reduce(
            state = assigned,
            action = WhodunitAction.MarkPlayerDisconnected(players[1].id),
            ctx = ctx,
        ).newState
        val dropped = plugin.definition.reducer().reduce(
            state = disconnected,
            action = WhodunitAction.ContinueWithoutPlayer(players[1].id),
            ctx = ctx,
        ).newState
        val droppedInPlay = assigned.copy(
            public = assigned.public.copy(droppedPlayers = setOf(players[1].id)),
        )
        val ended = plugin.definition.reducer().reduce(
            state = assigned,
            action = WhodunitAction.EndGameEarly(withReveal = false),
            ctx = ctx,
        ).newState
        assertFalse(plugin.local.isTerminal(assigned))
        assertTrue(plugin.local.isTerminal(ended))
        assertNull(plugin.definition.completedOutcome(ended, localSeat = null))

        val completedWin = assigned.copy(
            phase = WhodunitPhase.PostGame,
            public = assigned.public.copy(
                verdict = com.parlor.games.whodunit.domain.event.Verdict.PlayersWin(
                    assigned.hostOnly.killerCharacterId.raw,
                ),
            ),
        )
        val publicCompleted = WhodunitProjectionPolicy.toPublic(completedWin).state
        assertNull(plugin.definition.completedOutcome(publicCompleted, localSeat = null))
        assertNotNull(plugin.definition.completedOutcome(completedWin, localSeat = null))

        listOf(disconnected, dropped, droppedInPlay, ended).forEach { nonResumable ->
            val snapshot = validSnapshot.copy(phaseId = nonResumable.phase.id)
            assertIs<SnapshotRecoveryValidation.Incompatible<WhodunitState>>(
                plugin.local.validateRestoredSnapshot(
                    envelope = RestoredSnapshotEnvelope(snapshot, nonResumable),
                    host = host,
                ),
            )
        }
    }

    @Test
    fun readiness_policy_auto_acks_intro_and_briefing_but_never_character_reveal() = runTest {
        val (plugin, host) = createFixture()
        var state = createAssignedState(plugin, host)

        assertTrue(WhodunitReadinessPolicy.isGatedAction(state, WhodunitAction.AdvanceFromIntro))
        assertFalse(WhodunitReadinessPolicy.isGatedAction(state, WhodunitAction.Pause))
        assertFalse(WhodunitReadinessPolicy.isGatedAction(state, WhodunitAction.EndGameEarly(withReveal = false)))
        val introAck = assertNotNull(WhodunitReadinessPolicy.pendingAck(state))
        assertTrue(introAck.autoInLocalMode)
        assertEquals(players.map { it.id }.toSet(), introAck.requiredPlayers)
        assertEquals(
            WhodunitAction.AcknowledgeIntro(players.first().id),
            WhodunitReadinessPolicy.ackAction(players.first().id, introAck),
        )

        val ctx = DefaultReducerContext(host.clock, RandomSource.seeded(SEED))
        players.forEach { player ->
            state = plugin.definition.reducer().reduce(
                state,
                WhodunitReadinessPolicy.ackAction(player.id, introAck),
                ctx,
            ).newState
        }
        assertNull(WhodunitReadinessPolicy.pendingAck(state))
        state = plugin.definition.reducer().reduce(state, WhodunitAction.AdvanceFromIntro, ctx).newState
        assertEquals(WhodunitPhase.RulesBriefing, state.phase)

        assertFalse(WhodunitReadinessPolicy.isGatedAction(state, WhodunitAction.AdvanceBriefingCard(1)))
        assertTrue(WhodunitReadinessPolicy.isGatedAction(state, WhodunitAction.AdvanceBriefingCard(4)))
        assertFalse(WhodunitReadinessPolicy.isGatedAction(state, WhodunitAction.Pause))
        val briefingAck = assertNotNull(WhodunitReadinessPolicy.pendingAck(state))
        assertTrue(briefingAck.autoInLocalMode)
        players.forEach { player ->
            state = plugin.definition.reducer().reduce(
                state,
                WhodunitReadinessPolicy.ackAction(player.id, briefingAck),
                ctx,
            ).newState
        }
        for (card in 1..4) {
            state = plugin.definition.reducer().reduce(state, WhodunitAction.AdvanceBriefingCard(card), ctx).newState
        }
        assertIs<WhodunitPhase.CharacterReveal>(state.phase)

        assertTrue(WhodunitReadinessPolicy.isGatedAction(state, WhodunitAction.AdvanceFromCharacterReveal))
        assertFalse(WhodunitReadinessPolicy.isGatedAction(state, WhodunitAction.Pause))
        val revealAck = assertNotNull(WhodunitReadinessPolicy.pendingAck(state))
        assertFalse(revealAck.autoInLocalMode)
        assertEquals(players.map { it.id }.toSet(), revealAck.requiredPlayers)
    }

    @Test
    fun authority_and_lifecycle_actions_respect_pause_drop_and_phase_boundaries() = runTest {
        val (plugin, host) = createFixture()
        val assigned = createAssignedState(plugin, host)
        val hostId = players.first().id
        val peerId = players[1].id

        assertFalse(plugin.multiplayer.isPlayerAction(WhodunitAction.AssignRoles(SEED)))
        assertFalse(plugin.multiplayer.isPlayerAction(WhodunitAction.MarkPlayerDisconnected(peerId)))
        assertFalse(plugin.multiplayer.isPlayerAction(WhodunitAction.MarkPlayerReconnected(peerId)))
        assertFalse(plugin.multiplayer.isPlayerAction(WhodunitAction.ContinueWithoutPlayer(peerId)))
        assertTrue(plugin.multiplayer.isPlayerAction(WhodunitAction.AcknowledgeIntro(peerId)))
        assertTrue(plugin.multiplayer.isPlayerAction(WhodunitAction.Pause))
        assertTrue(plugin.multiplayer.isPlayerAction(WhodunitAction.Resume))

        assertTrue(plugin.multiplayer.isAllowed(WhodunitAction.AcknowledgeIntro(peerId), peerId, hostId, assigned))
        assertFalse(plugin.multiplayer.isAllowed(WhodunitAction.AdvanceFromIntro, peerId, hostId, assigned))
        assertTrue(plugin.multiplayer.isAllowed(WhodunitAction.AdvanceFromIntro, hostId, hostId, assigned))

        // roomLifecycleAction aligns with WhodunitReducer.pauseSession (Round only, not voting, not exposed)
        // and remains stateless (HostedGameBridge owns per-session pausedByAppLifecycle tracking).
        assertNull(plugin.multiplayer.roomLifecycleAction(suspended = true, state = assigned))
        assertNull(plugin.multiplayer.roomLifecycleAction(suspended = false, state = assigned))

        val roundState = assigned.copy(phase = WhodunitPhase.Round(1))
        val collectingVote = roundState.copy(
            public = roundState.public.copy(
                voteState = VoteState.Collecting(
                    isElimination = false,
                    ballotPlayerIds = players.map { it.id },
                ),
            ),
        )
        assertNull(plugin.multiplayer.roomLifecycleAction(suspended = true, state = collectingVote))

        assertEquals(WhodunitAction.Pause, plugin.multiplayer.roomLifecycleAction(suspended = true, state = roundState))
        val suspendPaused = roundState.copy(public = roundState.public.copy(paused = true))
        assertNull(plugin.multiplayer.roomLifecycleAction(suspended = true, state = suspendPaused))
        assertEquals(WhodunitAction.Resume, plugin.multiplayer.roomLifecycleAction(suspended = false, state = suspendPaused))

        val disconnectedPaused = suspendPaused.copy(
            public = suspendPaused.public.copy(disconnectedPlayers = setOf(peerId)),
        )
        assertNull(plugin.multiplayer.roomLifecycleAction(suspended = false, state = disconnectedPaused))
        // After the peer reconnects, stateless roomLifecycleAction still permits resume.
        assertEquals(WhodunitAction.Resume, plugin.multiplayer.roomLifecycleAction(suspended = false, state = suspendPaused))

        val paused = assigned.copy(public = assigned.public.copy(paused = true))
        assertFalse(plugin.multiplayer.isAllowed(WhodunitAction.AcknowledgeIntro(peerId), peerId, hostId, paused))
        assertTrue(plugin.multiplayer.isAllowed(WhodunitAction.Resume, hostId, hostId, paused))

        // AssignRoles must reject starting while a seated player is disconnected.
        val setupConfig = SessionConfig(
            sessionId = SessionId("contract-disconnected-setup"),
            caseId = CaseId(WhodunitPacks.DEFAULT_CASE_ID),
            modeId = WhodunitIds.ClassicVoteModeId,
            players = players,
            randomSeed = SEED,
        )
        val setupState = plugin.multiplayer.createInitialHostState(setupConfig, host)
        val ctx = DefaultReducerContext(host.clock, RandomSource.seeded(SEED))
        val setupDisconnected = plugin.definition.reducer()
            .reduce(setupState, WhodunitAction.MarkPlayerDisconnected(peerId), ctx)
            .newState
        val assignWhileDisconnected = plugin.definition.reducer()
            .reduce(setupDisconnected, WhodunitAction.AssignRoles(SEED), ctx)
            .newState
        assertEquals(setupDisconnected, assignWhileDisconnected)
        assertEquals(WhodunitPhase.Setup, assignWhileDisconnected.phase)
    }

    @Test
    fun koin_module_registers_whodunit_game_plugin() {
        val app = koinApplication {
            modules(
                module { single { json } },
                whodunitModule,
            )
        }
        try {
            val plugin = app.koin.get<WhodunitGamePlugin>()
            assertEquals(WhodunitIds.GameId, plugin.definition.id)
            assertEquals(WhodunitIds.VERSION, plugin.protocolVersion)
        } finally {
            app.close()
        }
    }

    private fun createFixture(): Pair<WhodunitGamePlugin, FakeSdkHostServices> {
        val definition = WhodunitDefinition(json)
        val payloadValidator = WhodunitPayloadValidator(json)
        val plugin = WhodunitGamePlugin(definition, payloadValidator)
        val repository = DefaultCaseRepository(
            remote = OfflineRemoteCaseDataSource(),
            cache = InMemoryCachedCaseDataSource(),
            bundled = BundledWhodunitCases(
                knownCaseIds = bundledWhodunitCaseIds,
                loadJson = { id ->
                    runCatching { Res.readBytes("files/cases/$id.json").decodeToString() }.getOrNull()
                },
                json = json,
            ),
            validator = DefaultCaseValidator(
                json = json,
                knownSchemaVersion = 1,
                installedAppVersion = SemVer(1, 0, 0),
                gameRegistry = DefaultGameRegistry(listOf(definition)),
            ),
            json = json,
        )
        val host = FakeSdkHostServices(
            initialSeed = SEED,
            contentPacks = FakeContentPackPort(),
            caseCatalog = FakeCaseCatalogPort(delegate = repository),
        )
        return plugin to host
    }

    private suspend fun createAssignedState(
        plugin: WhodunitGamePlugin,
        host: FakeSdkHostServices,
    ): WhodunitState {
        val config = SessionConfig(
            sessionId = SessionId("contract-session"),
            caseId = CaseId(WhodunitPacks.DEFAULT_CASE_ID),
            modeId = WhodunitIds.ClassicVoteModeId,
            players = players,
            randomSeed = SEED,
        )
        val initial = plugin.multiplayer.createInitialHostState(config, host)
        return plugin.definition.reducer().reduce(
            state = initial,
            action = WhodunitAction.AssignRoles(SEED),
            ctx = DefaultReducerContext(host.clock, RandomSource.seeded(SEED)),
        ).newState
    }

    private companion object {
        const val SEED: Long = 91L
    }
}
