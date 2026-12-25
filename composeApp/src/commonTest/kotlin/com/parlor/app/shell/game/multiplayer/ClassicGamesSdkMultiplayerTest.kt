package com.parlor.app.shell.game.multiplayer

import com.parlor.app.shell.game.sdk.lastLightTestSpec
import com.parlor.app.shell.game.sdk.mafiaTestSpec
import com.parlor.app.shell.game.sdk.whodunitTestSpec
import com.parlor.content.schema.CaseEnvelope
import com.parlor.content.schema.IntRangePair
import com.parlor.content.validation.DefaultCaseValidator
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.PlayerId
import com.parlor.core.result.Result
import com.parlor.core.versioning.SemVer
import com.parlor.engine.registry.DefaultGameRegistry
import com.parlor.games.lastlight.domain.action.LastLightAction
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.mafia.domain.action.MafiaAction
import com.parlor.games.mafia.domain.phase.MafiaPhase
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
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.networking.protocol.CommandStatus
import com.parlor.sdk.codec.CanonicalJsonWireFormat
import com.parlor.sdk.testing.FakeCaseCatalogPort
import com.parlor.sdk.testing.FakeSdkHostServices
import com.parlor.session.SubmissionReceipt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Verifies Last Light, Mafia, and Whodunit over the unified SDK multiplayer runtime. */
@OptIn(ExperimentalCoroutinesApi::class)
class ClassicGamesSdkMultiplayerTest {
    @Test
    fun last_light_syncs_start_handshake_plays_and_isolates_private_hands() = runTest {
        val players = gamePlayers(3)
        val fixture = MultiplayerGameFixture(this, lastLightTestSpec(), players, seed = 11L)
        try {
            fixture.attachPeers()

            val initial = fixture.session.currentState()
            assertEquals(GamePhase.PLAYING, initial.phase)
            players.drop(1).forEach { peer ->
                val projected = fixture.peers.getValue(peer.id).controller.privateStateFor(peer.id).value.state
                assertEquals(setOf(peer.id), projected.privatePerPlayer.keys)
                assertTrue(projected.privatePerPlayer.getValue(peer.id).hand.isNotEmpty())
                assertTrue(projected.hostOnly.burnoutSteps.isEmpty())
                assertTrue(projected.hostOnly.pendingCards.isEmpty())
            }

            val turnId = PlayerId(checkNotNull(initial.public.turnPlayerId))
            val firstCardId = initial.privatePerPlayer.getValue(turnId).hand.first().id
            fixture.perform(LastLightAction.PlayCards(turnId, listOf(firstCardId)), actor = turnId)

            val afterPlay = fixture.session.currentState()
            assertEquals(1L, afterPlay.public.acceptedPlaySequence)
            assertNotNull(afterPlay.public.latestClaim)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun mafia_syncs_start_handshake_role_isolation_and_automatic_host_progression() = runTest {
        val players = gamePlayers(6)
        val spec = mafiaTestSpec()
        val fixture = MultiplayerGameFixture(this, spec, players, seed = 23L)
        try {
            fixture.attachPeers()

            val settings = fixture.session.currentState().public.settings
            fixture.perform(MafiaAction.ConfigureAndStart(settings), actor = gameHostId)
            assertEquals(MafiaPhase.RoleAssignment, fixture.session.currentState().phase)

            players.drop(1).forEach { peer ->
                val projected = fixture.peers.getValue(peer.id).controller.privateStateFor(peer.id).value.state
                assertEquals(setOf(peer.id), projected.privatePerPlayer.keys)
                assertTrue(projected.hostOnly.fullRoleMap.isEmpty())
                assertEquals(0L, projected.hostOnly.randomSeed)
            }

            players.forEach { player ->
                fixture.perform(MafiaAction.AcknowledgeRoleViewed(player.id), actor = player.id)
            }

            val autoAdvance = assertNotNull(spec.nextAutomaticHostAction(fixture.session.currentState()))
            assertEquals(MafiaAction.AdvanceFromRoleAssignment, autoAdvance)
            val applied = assertIs<Result.Success<SubmissionReceipt>>(
                fixture.host.submitAutomaticHostAction(autoAdvance),
            )
            assertTrue(applied.data.stateChanged)
            runCurrent()
            fixture.assertSynchronized()

            assertEquals(MafiaPhase.Night(day = 1), fixture.session.currentState().phase)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun whodunit_syncs_content_bound_start_handshake_redacts_killer_and_enforces_actor_authority() = runTest {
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
        val hostServices = FakeSdkHostServices(caseCatalog = catalog)
        val spec = whodunitTestSpec(
            definition = definition,
            payloadValidator = payloadValidator,
            hostServices = hostServices,
        )
        val players = gamePlayers(6)
        val seed = 37L
        val fixture = MultiplayerGameFixture(this, spec, players, seed = seed, caseId = caseId)
        try {
            fixture.attachPeers()

            val startAction = assertNotNull(spec.startAction(seed, fixture.session.currentState()))
            assertEquals(WhodunitAction.AssignRoles(seed), startAction)
            val assigned = assertIs<Result.Success<SubmissionReceipt>>(
                fixture.host.submitAutomaticHostAction(startAction),
            )
            assertTrue(assigned.data.stateChanged)
            runCurrent()
            fixture.assertSynchronized()

            val canonical = fixture.session.currentState()
            assertEquals(WhodunitPhase.PublicIntro, canonical.phase)
            assertNotEquals(PlayerId("redacted"), canonical.hostOnly.killerId)

            players.drop(1).forEach { peer ->
                val projected = fixture.peers.getValue(peer.id).controller.privateStateFor(peer.id).value.state
                assertEquals(setOf(peer.id), projected.privatePerPlayer.keys)
                assertEquals(PlayerId("redacted"), projected.hostOnly.killerId)
                assertTrue(projected.hostOnly.seatToCharacter.isEmpty())
            }

            val firstPeer = players[1].id
            val secondPeer = players[2].id
            fixture.perform(WhodunitAction.AcknowledgeIntro(firstPeer), actor = firstPeer)
            assertTrue(firstPeer in fixture.session.currentState().public.introAcknowledged)

            val spoofed = fixture.send(
                sender = firstPeer,
                command = fixture.command(WhodunitAction.AcknowledgeIntro(secondPeer), sender = firstPeer),
            )
            assertEquals(CommandStatus.Unauthorized, spoofed.status)
        } finally {
            fixture.close()
        }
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
}
