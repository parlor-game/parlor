package com.parlor.app.shell.game.multiplayer

import com.parlor.app.shell.game.sdk.dominoTestSpec
import com.parlor.app.shell.game.sdk.lastLightTestSpec
import com.parlor.app.shell.game.sdk.mafiaTestSpec
import com.parlor.app.shell.game.sdk.whodunitTestSpec
import com.parlor.content.schema.CaseEnvelope
import com.parlor.content.schema.IntRangePair
import com.parlor.content.validation.DefaultCaseValidator
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.result.Result
import com.parlor.core.time.FakeClock
import com.parlor.core.versioning.SemVer
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.registry.DefaultGameRegistry
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.session.SubmitError
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import com.parlor.games.lastlight.domain.action.LastLightAction
import com.parlor.games.mafia.domain.action.MafiaAction
import com.parlor.games.mafia.domain.phase.MafiaPhase
import com.parlor.games.mafia.domain.state.MafiaState
import com.parlor.games.whodunit.WhodunitDefinition
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.content.Character
import com.parlor.games.whodunit.content.Clue
import com.parlor.games.whodunit.content.CluePools
import com.parlor.games.whodunit.content.GuiltyBrief
import com.parlor.games.whodunit.content.InnocentBrief
import com.parlor.games.whodunit.content.TimelineEntry
import com.parlor.games.whodunit.content.WhodunitCase
import com.parlor.games.whodunit.content.WhodunitPacks
import com.parlor.games.whodunit.content.WhodunitPayloadValidator
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.event.WhodunitEvent
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.networking.protocol.CommandStatus
import com.parlor.networking.protocol.HostMessage
import com.parlor.networking.protocol.PARLOR_PROTOCOL_MINOR
import com.parlor.networking.protocol.PeerMessage
import com.parlor.networking.protocol.ProtocolVersion
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.room.RoomLifecycleState
import com.parlor.networking.room.SendTarget
import com.parlor.networking.testing.InMemoryPeerRoom
import com.parlor.networking.testing.InMemoryRoomBus
import com.parlor.sdk.codec.CanonicalJsonWireFormat
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.testing.FakeCaseCatalogPort
import com.parlor.sdk.testing.FakeSdkHostServices
import com.parlor.session.SubmissionReceipt
import com.parlor.session.multidevice.HostStartGateState
import com.parlor.session.multidevice.MultiplayerSessionRoute
import com.parlor.session.multidevice.PlayerSnapshotPayload
import com.parlor.session.multidevice.ProcessMultiplayerSession
import com.parlor.session.multidevice.ProcessMultiplayerSessionOwner
import com.parlor.session.multidevice.RetainedValueResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Security, wire-redaction, authority, malformed/cross-game snapshot rejection,
 * recovery, and UI-recreation retention coverage for classic games
 * (`last-light`, `mafia`, and `whodunit`) at the `composeApp` bridge layer.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ClassicGamesMultiplayerHardeningTest {

    // ------------------------------------------------------------------
    // 1. Host-only / seed / role-map wire redaction & recipient binding
    // ------------------------------------------------------------------

    @Test
    fun classic_game_wire_projections_redact_host_secrets_seed_and_role_maps() = runTest {
        verifyLastLightWireRedaction()
        verifyMafiaWireRedaction()
        verifyWhodunitWireRedaction()
    }

    private fun verifyLastLightWireRedaction() {
        val spec = lastLightTestSpec()
        val state = spec.definition.createInitialState(
            SessionConfig(SessionId("ll-wire"), spec.defaultCaseId, spec.modeId, gamePlayers(3), SECRET_SEED),
        )
        val payloads = state.players.associate { it.id to spec.snapshotFor(state, it.id) }
        assertCommonProjectionContract(spec, state, payloads, rejectUnadmittedEncode = true)
        payloads.values.forEach { payload ->
            for (bytes in listOf(payload.publicPayload, payload.privatePayload)) {
                val text = bytes.decodeToString()
                assertFalse(text.contains(SECRET_SEED.toString()))
                assertFalse(text.contains("hostOnly"))
                assertFalse(text.contains("burnoutSteps"))
                assertFalse(text.contains("pendingCards"))
                assertFalse(text.contains("privatePerPlayer"))
            }
        }
    }

    private suspend fun TestScope.verifyMafiaWireRedaction() {
        val spec = mafiaTestSpec()
        val fixture = MultiplayerGameFixture(this, spec, gamePlayers(6), seed = SECRET_SEED)
        try {
            fixture.attachPeers()
            fixture.perform(MafiaAction.ConfigureAndStart(fixture.session.currentState().public.settings), actor = gameHostId)
            val state = fixture.session.currentState()
            assertEquals(MafiaPhase.RoleAssignment, state.phase)
            assertEquals(6, state.hostOnly.fullRoleMap.size)
            assertEquals(SECRET_SEED, state.hostOnly.randomSeed)

            val payloads = state.players.associate { it.id to spec.snapshotFor(state, it.id) }
            assertCommonProjectionContract(spec, state, payloads, rejectUnadmittedEncode = false)
            payloads.forEach { (id, payload) ->
                val decodedPublic = spec.decodePublic(payload.publicPayload)
                assertTrue(decodedPublic.hostOnly.fullRoleMap.isEmpty())
                assertEquals(0L, decodedPublic.hostOnly.randomSeed)
                assertTrue(decodedPublic.privatePerPlayer.isEmpty())
                assertFailsWith<IllegalArgumentException> {
                    spec.decodePlayer(decodedPublic, ByteArray(0), PlayerId("unadmitted-seat"))
                }
                for (bytes in listOf(payload.publicPayload, payload.privatePayload)) {
                    val text = bytes.decodeToString()
                    assertFalse(text.contains(SECRET_SEED.toString()))
                }
                val publicText = payload.publicPayload.decodeToString()
                assertTrue(publicText.contains("\"fullRoleMap\":{}"))
                assertTrue(publicText.contains("\"randomSeed\":0"))
                assertTrue(publicText.contains("\"privatePerPlayer\":{}"))
                val decodedOwn = spec.decodePlayer(decodedPublic, payload.privatePayload, id)
                assertEquals(setOf(id), decodedOwn.privatePerPlayer.keys)
            }
        } finally {
            fixture.close()
        }
    }

    private suspend fun TestScope.verifyWhodunitWireRedaction() {
        val (spec, caseId) = createWhodunitSpec()
        val fixture = MultiplayerGameFixture(this, spec, gamePlayers(6), seed = SECRET_SEED, caseId = caseId)
        try {
            fixture.attachPeers()
            val assign = assertNotNull(spec.startAction(SECRET_SEED, fixture.session.currentState()))
            val applied = assertIs<Result.Success<SubmissionReceipt>>(fixture.host.submitAutomaticHostAction(assign))
            assertTrue(applied.data.stateChanged)
            runCurrent()
            fixture.assertSynchronized()

            val state = fixture.session.currentState()
            assertEquals(WhodunitPhase.PublicIntro, state.phase)
            assertNotEquals(PlayerId("redacted"), state.hostOnly.killerId)
            assertEquals(6, state.hostOnly.seatToCharacter.size)
            assertEquals(SECRET_SEED, state.hostOnly.randomSeed)

            val payloads = state.players.associate { it.id to spec.snapshotFor(state, it.id) }
            assertCommonProjectionContract(spec, state, payloads, rejectUnadmittedEncode = true)
            payloads.values.forEach { payload ->
                for (bytes in listOf(payload.publicPayload, payload.privatePayload)) {
                    val text = bytes.decodeToString()
                    assertFalse(text.contains(SECRET_SEED.toString()))
                    assertFalse(text.contains("hostOnly"))
                    assertFalse(text.contains("killerId"))
                    assertFalse(text.contains("seatToCharacter"))
                    assertFalse(text.contains("privatePerPlayer"))
                }
                assertFalse(payload.publicPayload.decodeToString().contains("Hidden debt"))
            }
        } finally {
            fixture.close()
        }
    }

    private fun <S : GameState, A : GameAction, E : GameEvent> assertCommonProjectionContract(
        spec: MultiplayerGameSpec<S, A, E>,
        state: S,
        payloads: Map<PlayerId, PlayerSnapshotPayload>,
        rejectUnadmittedEncode: Boolean,
    ) {
        payloads.forEach { (id, payload) ->
            val publicState = spec.decodePublic(payload.publicPayload)
            assertEquals(spec.definition.projectionPolicy().toPublic(state).state, publicState)
            assertEquals(
                spec.definition.projectionPolicy().toPlayer(state, id).state,
                spec.decodePlayer(publicState, payload.privatePayload, id),
            )
            val other = state.players.first { it.id != id }.id
            assertFailsWith<IllegalArgumentException> {
                spec.decodePlayer(publicState, payload.privatePayload, other)
            }
        }
        if (rejectUnadmittedEncode) {
            assertFailsWith<IllegalArgumentException> { spec.snapshotFor(state, PlayerId("unadmitted-seat")) }
        }
        assertTrue(
            payloads.values.map(PlayerSnapshotPayload::publicPayload).zipWithNext().all { (a, b) -> a.contentEquals(b) },
        )
    }

    // ------------------------------------------------------------------
    // 2. Malformed, wrong-recipient, roster-mutated & cross-game snapshots
    // ------------------------------------------------------------------

    @Test
    fun malformed_wrong_recipient_roster_mutated_and_cross_game_snapshots_never_install_in_classic_games() = runTest {
        val dominoSpec = dominoTestSpec()
        val dominoState = dominoSpec.definition.createInitialState(
            SessionConfig(SessionId("foreign-domino"), dominoSpec.defaultCaseId, dominoSpec.modeId, gamePlayers(3), 7L),
        )
        val foreignDominoSnapshot = dominoSpec.snapshotFor(dominoState, gamePlayers(3)[1].id)

        verifySnapshotRejection(
            spec = lastLightTestSpec(),
            players = gamePlayers(3),
            foreignSnapshot = foreignDominoSnapshot,
            prepareDealtState = {},
        )
        verifySnapshotRejection(
            spec = mafiaTestSpec(),
            players = gamePlayers(6),
            foreignSnapshot = foreignDominoSnapshot,
            prepareDealtState = { fixture ->
                fixture.perform(
                    MafiaAction.ConfigureAndStart(fixture.session.currentState().public.settings),
                    actor = gameHostId,
                )
            },
        )
        val (whodunitSpec, whodunitCaseId) = createWhodunitSpec()
        verifySnapshotRejection(
            spec = whodunitSpec,
            players = gamePlayers(6),
            caseId = whodunitCaseId,
            foreignSnapshot = foreignDominoSnapshot,
            prepareDealtState = { fixture ->
                val assign = assertNotNull(whodunitSpec.startAction(42L, fixture.session.currentState()))
                assertIs<Result.Success<SubmissionReceipt>>(fixture.host.submitAutomaticHostAction(assign))
                runCurrent()
                fixture.assertSynchronized()
            },
        )
    }

    private suspend fun <S : GameState, A : GameAction, E : GameEvent> TestScope.verifySnapshotRejection(
        spec: MultiplayerGameSpec<S, A, E>,
        players: List<Player>,
        foreignSnapshot: PlayerSnapshotPayload,
        caseId: CaseId = spec.defaultCaseId,
        prepareDealtState: suspend (MultiplayerGameFixture<S, A, E>) -> Unit,
    ) {
        repeat(4) { mutation ->
            val fixture = MultiplayerGameFixture(this, spec, players, caseId = caseId)
            try {
                fixture.attachPeers()
                prepareDealtState(fixture)
                val id = fixture.players[1].id
                val peer = fixture.peers.getValue(id)
                val before = peer.controller.privateStateFor(id).value
                val snapshot = fixture.latestSnapshot(id)
                val replacement = snapshot.publicPayload.decodeToString()
                    .replace("\"displayName\":\"Player 1\"", "\"displayName\":\"Unexpected seat\"")
                assertNotEquals(snapshot.publicPayload.decodeToString(), replacement)
                // Mutation 2 must be valid game JSON caught by PeerGameBridge roster binding.
                spec.decodePublic(replacement.encodeToByteArray())

                val malicious = snapshot.copy(
                    header = fixture.header("invalid-classic-snapshot"),
                    revision = snapshot.revision + 1,
                    publicPayload = when (mutation) {
                        0 -> "{}".encodeToByteArray()
                        2 -> replacement.encodeToByteArray()
                        3 -> foreignSnapshot.publicPayload
                        else -> snapshot.publicPayload
                    },
                    privatePayload = when (mutation) {
                        1 -> fixture.latestSnapshot(fixture.players[2].id).privatePayload
                        3 -> foreignSnapshot.privatePayload
                        else -> snapshot.privatePayload
                    },
                )
                fixture.deliver(SendTarget.Direct(id), malicious)
                runCurrent()
                assertEquals(SessionEndReason.IncompatibleVersion, peer.terminalReason.value)
                assertEquals(before, peer.controller.privateStateFor(id).value)
                assertEquals(fixture.session.publicState.value, peer.controller.publicState.value)
            } finally {
                fixture.close()
            }
        }
    }

    // ------------------------------------------------------------------
    // 3. Authority, actor spoofing, sequence-gap & duplicate rejection
    // ------------------------------------------------------------------

    @Test
    fun last_light_authenticates_actors_and_rejects_duplicate_stale_reordered_and_foreign_commands() = runTest {
        verifyAuthority(
            spec = lastLightTestSpec(),
            players = gamePlayers(3),
            prepare = { fixture ->
                val initial = fixture.session.currentState()
                if (PlayerId(checkNotNull(initial.public.turnPlayerId)) == gameHostId) {
                    val firstCard = initial.privatePerPlayer.getValue(gameHostId).hand.first().id
                    fixture.perform(LastLightAction.PlayCards(gameHostId, listOf(firstCard)), actor = gameHostId)
                }
            },
            actor = { PlayerId(checkNotNull(it.public.turnPlayerId)) },
            action = { state, id ->
                LastLightAction.PlayCards(id, listOf(state.privatePerPlayer.getValue(id).hand.first().id))
            },
            hostOnly = { LastLightAction.EndGame },
        )
    }

    @Test
    fun mafia_authenticates_actors_and_rejects_duplicate_stale_reordered_and_foreign_commands() = runTest {
        verifyAuthority(
            spec = mafiaTestSpec(),
            players = gamePlayers(6),
            prepare = { fixture ->
                fixture.perform(
                    MafiaAction.ConfigureAndStart(fixture.session.currentState().public.settings),
                    actor = gameHostId,
                )
            },
            actor = { it.players[1].id },
            action = { _, id -> MafiaAction.AcknowledgeRoleViewed(id) },
            hostOnly = { MafiaAction.AdvanceFromRoleAssignment },
        )
    }

    @Test
    fun whodunit_authenticates_actors_and_rejects_duplicate_stale_reordered_and_foreign_commands() = runTest {
        val (spec, caseId) = createWhodunitSpec()
        verifyAuthority(
            spec = spec,
            players = gamePlayers(6),
            caseId = caseId,
            prepare = { fixture ->
                val assign = assertNotNull(spec.startAction(42L, fixture.session.currentState()))
                assertIs<Result.Success<SubmissionReceipt>>(fixture.host.submitAutomaticHostAction(assign))
                runCurrent()
                fixture.assertSynchronized()
            },
            actor = { it.players[1].id },
            action = { _, id -> WhodunitAction.AcknowledgeIntro(id) },
            hostOnly = { WhodunitAction.AssignRoles(42L) },
        )
    }

    private suspend fun <S : GameState, A : GameAction, E : GameEvent> TestScope.verifyAuthority(
        spec: MultiplayerGameSpec<S, A, E>,
        players: List<Player>,
        caseId: CaseId = spec.defaultCaseId,
        prepare: suspend (MultiplayerGameFixture<S, A, E>) -> Unit,
        actor: (S) -> PlayerId,
        action: (S, PlayerId) -> A,
        hostOnly: (S) -> A,
    ) {
        val fixture = MultiplayerGameFixture(this, spec, players, caseId = caseId)
        try {
            fixture.attachPeers()
            prepare(fixture)
            val before = fixture.session.currentState()
            val sender = actor(before)
            assertNotEquals(gameHostId, sender)
            val legitimate = action(before, sender)
            val foreignHeaders = listOf(
                fixture.header("old-session").copy(sessionId = SessionId("expired-session")),
                fixture.header("wrong-game").copy(gameId = GameId("another-game")),
                fixture.header("wrong-codec").copy(gameVersion = spec.version + 1),
                fixture.header("old-protocol").copy(protocol = ProtocolVersion(minor = PARLOR_PROTOCOL_MINOR - 1)),
                fixture.header("new-protocol").copy(protocol = ProtocolVersion(minor = PARLOR_PROTOCOL_MINOR + 1)),
            )
            foreignHeaders.forEach { header ->
                val command = fixture.command(legitimate, sender).copy(header = header, commandId = header.messageId)
                assertEquals(CommandStatus.IncompatibleVersion, fixture.send(sender, command).status)
            }
            assertEquals(before, fixture.session.currentState())

            val forged = fixture.command(action(before, gameHostId), sender).copy(actor = gameHostId)
            assertEquals(CommandStatus.Unauthorized, fixture.send(sender, forged).status)
            fixture.requestSnapshot(sender)
            assertEquals(CommandStatus.Unauthorized, fixture.send(sender, fixture.command(hostOnly(before), sender)).status)
            fixture.requestSnapshot(sender)

            val malformedPayload = fixture.command(legitimate, sender).copy(
                payload = """{"version":${spec.version},"action":{"type":"abort"}}""".encodeToByteArray(),
            )
            assertEquals(CommandStatus.InvalidAction, fixture.send(sender, malformedPayload).status)
            assertEquals(before, fixture.session.currentState())
            fixture.requestSnapshot(sender)

            fixture.hostRoom.lifecycleState.value = RoomLifecycleState.Suspended(120_000L)
            assertEquals(Result.Failure(SubmitError.SessionSuspended), fixture.host.submitHostAction(hostOnly(before)))
            assertEquals(CommandStatus.SessionSuspended, fixture.send(sender, fixture.command(legitimate, sender)).status)
            fixture.hostRoom.lifecycleState.value = RoomLifecycleState.Active
            fixture.requestSnapshot(sender)

            val sequence = fixture.latestSnapshot(sender).nextExpectedClientSequence
            val outOfOrder = fixture.command(legitimate, sender, sequence = sequence + 1)
            assertEquals(CommandStatus.SequenceGap, fixture.send(sender, outOfOrder).status)
            assertEquals(before, fixture.session.currentState())
            val accepted = fixture.command(legitimate, sender, sequence = sequence)
            assertEquals(CommandStatus.Applied, fixture.send(sender, accepted).status)
            val applied = fixture.session.currentState()
            assertNotEquals(before, applied)
            // Exact duplicate envelope returns its recorded receipt without re-executing.
            assertEquals(CommandStatus.Applied, fixture.send(sender, accepted).status)
            assertEquals(applied, fixture.session.currentState())
            val replayHeader = fixture.header("replayed-sequence")
            assertEquals(
                CommandStatus.Duplicate,
                fixture.send(sender, accepted.copy(header = replayHeader, commandId = replayHeader.messageId)).status,
            )
            assertEquals(CommandStatus.StaleRevision, fixture.send(sender, outOfOrder).status)
            assertEquals(applied, fixture.session.currentState())
            fixture.assertSynchronized()
        } finally {
            fixture.close()
        }
    }

    // ------------------------------------------------------------------
    // 4. Disconnect / rejoin, peer recreation & grace-expiry recovery
    // ------------------------------------------------------------------

    @Test
    fun last_light_preserves_hands_through_rejoin_recreation_and_aborts_on_grace_expiry() = runTest {
        verifyRecovery(
            spec = lastLightTestSpec(),
            players = gamePlayers(3),
            prepare = {},
            peerSubmitAfterHostLeft = { LastLightAction.EndGame },
            assertGraceExpiry = { fixture, _, _ ->
                assertTrue(fixture.spec.isAborted(fixture.session.currentState()))
                assertEquals(SessionEndReason.Cancelled, fixture.host.terminalReason.value)
                fixture.peers.values.forEach { assertEquals(SessionEndReason.Cancelled, it.terminalReason.value) }
                assertTrue(fixture.hostRoom.retired.isEmpty())
            },
        )
    }

    @Test
    fun mafia_preserves_roles_through_rejoin_recreation_and_retires_seat_on_grace_expiry() = runTest {
        verifyRecovery(
            spec = mafiaTestSpec(),
            players = gamePlayers(6),
            prepare = { fixture ->
                fixture.perform(
                    MafiaAction.ConfigureAndStart(fixture.session.currentState().public.settings),
                    actor = gameHostId,
                )
            },
            peerSubmitAfterHostLeft = { MafiaAction.AcknowledgeRoleViewed(it) },
            assertGraceExpiry = { fixture, alice, bob ->
                assertIs<DisconnectedSeatPolicy.ContinueWithout<MafiaState, MafiaAction>>(fixture.spec.disconnectedSeatPolicy)
                val state = fixture.session.currentState()
                assertTrue(alice in fixture.hostRoom.retired)
                assertTrue(alice in state.public.droppedPlayers)
                assertTrue(alice !in fixture.spec.disconnected(state))
                assertNull(fixture.host.terminalReason.value)
                assertNull(fixture.peers.getValue(bob).terminalReason.value)
                assertEquals(
                    fixture.spec.definition.projectionPolicy().toPlayer(state, bob),
                    fixture.peers.getValue(bob).controller.privateStateFor(bob).value,
                )
            },
        )
    }

    @Test
    fun whodunit_preserves_dossiers_through_rejoin_recreation_and_retires_seat_on_grace_expiry() = runTest {
        val (spec, caseId) = createWhodunitSpec()
        verifyRecovery(
            spec = spec,
            players = gamePlayers(6),
            caseId = caseId,
            prepare = { fixture ->
                val assign = assertNotNull(spec.startAction(42L, fixture.session.currentState()))
                assertIs<Result.Success<SubmissionReceipt>>(fixture.host.submitAutomaticHostAction(assign))
                runCurrent()
                fixture.assertSynchronized()
            },
            peerSubmitAfterHostLeft = { WhodunitAction.AcknowledgeIntro(it) },
            assertRestoredProjection = { playerId, before, after ->
                // Whodunit intentionally engages pause on disconnect and keeps it paused until the host resumes.
                assertTrue(after.public.paused)
                assertEquals(before.privatePerPlayer[playerId], after.privatePerPlayer[playerId])
                assertEquals(before.copy(public = before.public.copy(paused = true)), after)
            },
            assertGraceExpiry = { fixture, alice, bob ->
                assertIs<DisconnectedSeatPolicy.ContinueWithout<WhodunitState, WhodunitAction>>(
                    fixture.spec.disconnectedSeatPolicy,
                )
                val state = fixture.session.currentState()
                assertTrue(alice in fixture.hostRoom.retired)
                assertTrue(alice in state.public.droppedPlayers)
                assertTrue(alice !in fixture.spec.disconnected(state))
                // After roles are assigned, retiring a seat ends the case early with the killer reveal.
                assertEquals(WhodunitPhase.Reveal, state.phase)
                assertNull(fixture.host.terminalReason.value)
                assertNull(fixture.peers.getValue(bob).terminalReason.value)
                assertEquals(
                    fixture.spec.definition.projectionPolicy().toPlayer(state, bob),
                    fixture.peers.getValue(bob).controller.privateStateFor(bob).value,
                )
            },
        )
    }

    private suspend fun <S : GameState, A : GameAction, E : GameEvent> TestScope.verifyRecovery(
        spec: MultiplayerGameSpec<S, A, E>,
        players: List<Player>,
        caseId: CaseId = spec.defaultCaseId,
        prepare: suspend (MultiplayerGameFixture<S, A, E>) -> Unit,
        peerSubmitAfterHostLeft: (PlayerId) -> A,
        assertRestoredProjection: (PlayerId, S, S) -> Unit = { _, before, after -> assertEquals(before, after) },
        assertGraceExpiry: (MultiplayerGameFixture<S, A, E>, PlayerId, PlayerId) -> Unit,
    ) {
        val fixture = MultiplayerGameFixture(this, spec, players, caseId = caseId)
        val alice = fixture.players[1].id
        val bob = fixture.players[2].id
        val gate = CompletableDeferred<Unit>()
        try {
            fixture.peerRooms.getValue(bob).readyGate = gate
            val attaching = async { fixture.attachPeers() }
            runCurrent()
            assertFalse(attaching.isCompleted)
            assertTrue(fixture.hostRoom.sent.none { it.second is HostMessage.PlayerSnapshot })
            assertTrue(fixture.hostRoom.sent.none { it.second is HostMessage.SessionStartCommitted })
            gate.complete(Unit)
            attaching.await()
            prepare(fixture)

            val start = fixture.starts.getValue(alice).offer
            val room = fixture.peerRooms.getValue(alice)
            assertTrue(spec.acceptsStart(start, room))
            assertFalse(spec.acceptsStart(start.copy(modeId = "wrong-mode"), room))
            assertFalse(spec.acceptsStart(start.copy(caseId = "corrupt-settings"), room))
            assertFalse(spec.acceptsStart(start.copy(players = start.players.filter { it.id != alice }), room))
            if (start.caseDigest != null) {
                assertFalse(spec.acceptsStart(start.copy(caseDigest = "0".repeat(64)), room))
            }

            val before = spec.definition.projectionPolicy().toPlayer(fixture.session.currentState(), alice)
            fixture.bus.emitPeerLeft(alice, "Alice")
            runCurrent()
            assertEquals(setOf(alice), spec.disconnected(fixture.session.currentState()))
            fixture.bus.emitPeerReconnected(alice, "Alice")
            runCurrent()
            assertTrue(spec.disconnected(fixture.session.currentState()).isEmpty())
            val reconnectedProjection = fixture.peers.getValue(alice).controller.privateStateFor(alice).value
            assertEquals(spec.definition.projectionPolicy().toPlayer(fixture.session.currentState(), alice), reconnectedProjection)
            assertRestoredProjection(alice, before.state, reconnectedProjection.state)
            val replayed = fixture.hostRoom.sent.filter { it.first == SendTarget.Direct(alice) }
                .mapNotNull { it.second as? HostMessage.SessionStarting }
            assertTrue(replayed.size >= 2)
            assertEquals(setOf(start.startId), replayed.map { it.startId }.toSet())
            advanceTimeBy(201)
            runCurrent()
            assertNull(fixture.host.terminalReason.value)

            // Recreate peer UI while disconnected with held snapshots: placeholder must strip private state.
            fixture.peers.getValue(alice).close()
            fixture.hostRoom.holdSnapshots = true
            fixture.bus.emitPeerLeft(alice, "Alice")
            runCurrent()
            val replacement = fixture.createPeer(alice)
            fixture.peers[alice] = replacement
            assertEquals(
                spec.definition.projectionPolicy().toPublic(fixture.session.currentState()).state,
                replacement.controller.privateStateFor(alice).value.state,
            )
            assertFalse(replacement.hasAuthoritativeSnapshot.value)
            fixture.bus.emitPeerReconnected(alice, "Alice")
            runCurrent()
            fixture.hostRoom.releaseSnapshots()
            runCurrent()
            fixture.assertSynchronized()
            val replacementProjection = replacement.controller.privateStateFor(alice).value
            assertEquals(spec.definition.projectionPolicy().toPlayer(fixture.session.currentState(), alice), replacementProjection)
            assertRestoredProjection(alice, before.state, replacementProjection.state)

            val epoch = replacement.recoveryEpoch.value
            fixture.bus.emitHostLost()
            fixture.bus.emitHostRestored()
            runCurrent()
            assertFalse(replacement.connectionState.value.hostLost)
            assertTrue(replacement.recoveryEpoch.value > epoch)

            // Duplicate loss and failed start replays cannot extend the original grace deadline.
            fixture.hostRoom.dropStartOffers = true
            fixture.bus.emitPeerLeft(alice, "Alice")
            runCurrent()
            advanceTimeBy(100)
            fixture.bus.emitPeerLeft(alice, "Alice")
            fixture.bus.emitPeerReconnected(alice, "Alice")
            runCurrent()
            advanceTimeBy(101)
            runCurrent()
            assertGraceExpiry(fixture, alice, bob)
            val afterExpiry = fixture.session.currentState()
            fixture.peerRooms.getValue(alice).sendToHost(
                PeerMessage.SessionStartReady(fixture.header("late"), alice, start.startId),
            )
            runCurrent()
            assertEquals(afterExpiry, fixture.session.currentState())
        } finally {
            gate.complete(Unit)
            fixture.close()
        }

        val leaving = MultiplayerGameFixture(this, spec, players, caseId = caseId)
        try {
            leaving.attachPeers()
            prepare(leaving)
            val before = leaving.session.currentState()
            leaving.host.terminate(SessionEndReason.HostLeft)
            runCurrent()
            leaving.peers.forEach { (id, peer) ->
                assertEquals(SessionEndReason.HostLeft, peer.terminalReason.value)
                assertEquals(
                    Result.Failure(SubmitError.SessionClosed),
                    peer.controller.submit(peerSubmitAfterHostLeft(id)),
                )
            }
            assertIs<Result.Failure<SubmitError>>(leaving.host.submitHostAction(peerSubmitAfterHostLeft(gameHostId)))
            assertEquals(before, leaving.session.currentState())
        } finally {
            leaving.close()
        }
    }

    // ------------------------------------------------------------------
    // 5. UI-recreation retention of checkpoints and host/peer runtimes
    // ------------------------------------------------------------------

    @Test
    fun all_three_classic_games_reuse_frozen_settings_checkpoints_and_authority_after_ui_recreation() = runTest {
        verifyRetention(lastLightTestSpec(), gamePlayers(3))
        verifyRetention(mafiaTestSpec(), gamePlayers(6))
        val (whodunitSpec, whodunitCaseId) = createWhodunitSpec()
        verifyRetention(whodunitSpec, gamePlayers(6), caseId = whodunitCaseId)
    }

    private suspend fun <S : GameState, A : GameAction, E : GameEvent> TestScope.verifyRetention(
        spec: MultiplayerGameSpec<S, A, E>,
        players: List<Player>,
        caseId: CaseId = spec.defaultCaseId,
    ) {
        val bus = InMemoryRoomBus()
        val inboxes = players.drop(1).associate { it.id to Channel<HostMessage>(128) }
        val hostRoom = RecordingGameHostRoom(bus, players) { target, message ->
            when (target) {
                SendTarget.Broadcast -> inboxes.values.forEach { assertTrue(it.trySend(message).isSuccess) }
                is SendTarget.Direct -> assertTrue(inboxes.getValue(target.playerId).trySend(message).isSuccess)
            }
        }
        val owner = ProcessMultiplayerSessionOwner(backgroundScope)
        val route = MultiplayerSessionRoute.host(spec.definition.id, "Host")
        val session = assertIs<Result.Success<ProcessMultiplayerSession>>(
            owner.acquire(route, 42L) { Result.Success(hostRoom) },
        ).data
        val peerOwners = mutableMapOf<PlayerId, ProcessMultiplayerSessionOwner>()
        val peerSessions = mutableMapOf<PlayerId, ProcessMultiplayerSession>()
        val checkpoints = mutableMapOf<PlayerId, GamePeerStartCheckpoint>()
        val peers = mutableMapOf<PlayerId, PeerGameRuntime<S, A, E>>()
        try {
            val setup = GameHostSetupCheckpoint(spec.kind("setup"), caseId)
            val setupLookup = session.getOrCreateCheckpoint(setup.checkpointKind) { setup }
            assertSame(setup, assertIs<RetainedValueResult.Ready<*>>(setupLookup).value)
            setup.freeze(session)
            setup.freeze(session)
            runCurrent()
            assertTrue(setup.state.value.frozen)
            assertEquals(1, hostRoom.closeAdmissionsCalls)
            assertEquals(players.drop(1).map { it.id }, session.frozenRoster.value?.map { it.playerId })
            assertSame(
                setup,
                assertIs<RetainedValueResult.Ready<*>>(
                    session.getOrCreateCheckpoint(setup.checkpointKind) { error("Recreation must not reset settings") },
                ).value,
            )

            for (player in players.drop(1)) {
                bus.registerPeer(player.id)
                val room = RecordingGamePeerRoom(
                    InMemoryPeerRoom(bus, player.id, player.displayName, gameHostId),
                    inboxes.getValue(player.id).receiveAsFlow(),
                )
                val peerOwner = ProcessMultiplayerSessionOwner(backgroundScope)
                val peerRoute = MultiplayerSessionRoute.peer(spec.definition.id, player.displayName, "A23456")
                val peerSession = assertIs<Result.Success<ProcessMultiplayerSession>>(
                    peerOwner.acquire(peerRoute) { Result.Success(room) },
                ).data
                val checkpoint = GamePeerStartCheckpoint(spec.kind("start"))
                peerSession.getOrCreateCheckpoint(checkpoint.checkpointKind) { checkpoint }
                peerOwners[player.id] = peerOwner
                peerSessions[player.id] = peerSession
                checkpoints[player.id] = checkpoint
                checkpoint.start(spec, peerSession, peerOwner)
            }
            val runtime = HostedGameRuntime.create(
                spec, FakeClock(Instant.fromEpochSeconds(0)), players,
                checkNotNull(session.hostSeed), setup.state.value.caseId, hostRoom, session.scope,
            )
            session.getOrCreateRuntime(spec.kind("host")) { runtime }
            runCurrent()
            assertEquals(HostStartGateState.Started, runtime.startGate.value)
            for ((id, peerSession) in peerSessions) {
                val started = assertIs<GameStartState.Started>(checkpoints.getValue(id).state.value).value
                val peer = PeerGameRuntime.create(spec, started.offer, started.protocol, peerSession.room, peerSession.scope)
                peers[id] = peer
                peerSession.getOrCreateRuntime(spec.kind("peer")) { peer }
            }
            runCurrent()
            assertSame(
                session,
                assertIs<Result.Success<ProcessMultiplayerSession>>(
                    owner.acquire(route, 99L) { error("UI recreation must not reopen the room") },
                ).data,
            )
            assertEquals(42L, session.hostSeed)
            assertSame(
                runtime,
                assertIs<RetainedValueResult.Ready<*>>(
                    session.getOrCreateRuntime(spec.kind("host")) { error("No second reducer") },
                ).value,
            )
            assertIs<RetainedValueResult.KindConflict>(
                session.getOrCreateRuntime("wrong-game/host/v1") { error("An incompatible runtime cannot be installed") },
            )
            peers.forEach { (id, peer) ->
                assertTrue(peer.bridge.hasAuthoritativeSnapshot.value)
                assertEquals(runtime.session.privateStateFor(id).value, peer.session.privateStateFor(id).value)
                val peerSession = peerSessions.getValue(id)
                assertSame(
                    peer,
                    assertIs<RetainedValueResult.Ready<*>>(
                        peerSession.getOrCreateRuntime(spec.kind("peer")) { error("No second inbox collector") },
                    ).value,
                )
            }
            assertIs<Result.Success<Unit>>(owner.leaveRoute(route, SessionEndReason.HostLeft))
            runCurrent()
            peers.values.forEach { assertEquals(SessionEndReason.HostLeft, it.bridge.terminalReason.value) }
        } finally {
            owner.leaveRoute(route, SessionEndReason.Cancelled)
            peerSessions.forEach { (id, peer) -> peerOwners.getValue(id).leaveRoute(peer.route, SessionEndReason.Cancelled) }
            inboxes.values.forEach { it.close() }
        }
    }

    private fun createWhodunitSpec(): Pair<MultiplayerGameSpec<WhodunitState, WhodunitAction, WhodunitEvent>, CaseId> {
        val json = CanonicalJsonWireFormat.json
        val definition = WhodunitDefinition(json)
        val payloadValidator = WhodunitPayloadValidator(json)
        val caseId = CaseId(WhodunitPacks.DEFAULT_CASE_ID)
        val validator = DefaultCaseValidator(
            json = json,
            knownSchemaVersion = 1,
            installedAppVersion = SemVer(1, 0, 0),
            gameRegistry = DefaultGameRegistry(listOf(definition)),
        )
        val catalog = FakeCaseCatalogPort(
            envelopes = mapOf(caseId to syntheticWhodunitEnvelope(caseId.raw)),
            validator = validator,
            json = json,
        )
        val spec = whodunitTestSpec(
            definition = definition,
            payloadValidator = payloadValidator,
            hostServices = FakeSdkHostServices(caseCatalog = catalog),
        )
        return spec to caseId
    }

    private fun syntheticWhodunitEnvelope(caseId: String): CaseEnvelope {
        val json = CanonicalJsonWireFormat.json
        val ids = (1..6).map { "char-$it" }
        val characters = ids.mapIndexed { index, id ->
            val target = ids[(index + 1) % ids.size]
            Character(
                id = id,
                displayName = "Suspect ${index + 1}",
                relationshipToVictim = "Guest",
                publicIdentity = "Attendee ${index + 1}",
                publicMotive = "Dispute over the estate",
                privateSecret = "Hidden debt $index",
                innocentBrief = InnocentBrief(
                    verdictLine = "You are innocent.",
                    alibi = "In the parlor.",
                    goal = "Find the culprit.",
                    canSayFreely = "Shared dinner.",
                    mustHide = "Personal dispute.",
                ),
                guiltyBrief = GuiltyBrief(
                    verdictLine = "You are the killer.",
                    method = "Poisoned goblet.",
                    timeline = listOf(TimelineEntry("20:00", "Entered the dining room.")),
                    fakeAlibi = "Reading in the library.",
                    deflectionTargets = listOf(target),
                    panicMove = "Change the subject.",
                ),
            )
        }
        val payload = WhodunitCase(
            publicIntro = "A sudden blackout ends dinner in tragedy.",
            bedrockClues = listOf("The chandelier fell at midnight."),
            characters = characters,
            cluePools = CluePools(
                publicUniversal = listOf(
                    Clue("pub-1", "The dining doors were locked from inside."),
                    Clue("pub-2", "A silver locket was found near the table."),
                ),
                killerPointing = ids.associateWith { id ->
                    listOf(
                        Clue("kp-$id-1", "Footprints lead toward $id."),
                        Clue("kp-$id-2", "A torn cuff matches $id."),
                        Clue("kp-$id-3", "A witness saw $id near the cellar."),
                    )
                },
                redHerring = ids.associateWith { id ->
                    listOf(Clue("rh-$id-1", "An unrelated note mentions $id."))
                },
                contradiction = ids.associateWith { id ->
                    listOf(Clue("ct-$id-1", "The clock contradicts the alibi of $id."))
                },
                finalStrong = ids.associateWith { id ->
                    listOf(
                        Clue("fs-$id-1", "A signed confession links $id."),
                        Clue("fs-$id-2", "The key belongs exclusively to $id."),
                    )
                },
            ),
            revealNarratives = ids.associateWith { id -> "The evidence points conclusively to $id." },
        )
        return CaseEnvelope(
            schemaVersion = 1,
            caseId = caseId,
            title = "Last Dinner",
            version = SemVer(1, 0, 0),
            minimumAppVersion = SemVer(1, 0, 0),
            gameId = WhodunitIds.GameId.raw,
            supportedPlayerCounts = IntRangePair(6, 6),
            supportedModes = listOf(WhodunitIds.ClassicVoteModeId.raw),
            language = "en",
            theme = "cozy-noir",
            estimatedDuration = IntRangePair(15, 35),
            payload = json.encodeToJsonElement(WhodunitCase.serializer(), payload),
        )
    }

    private companion object {
        const val SECRET_SEED = 928_184_317_445_978_313L
    }
}
