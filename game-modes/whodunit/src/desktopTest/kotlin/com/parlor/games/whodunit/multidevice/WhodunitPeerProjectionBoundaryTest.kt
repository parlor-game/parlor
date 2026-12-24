package com.parlor.games.whodunit.multidevice

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.CharacterId
import com.parlor.core.ids.ClueId
import com.parlor.core.ids.PlayerId
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.projection.WhodunitProjectionPolicy
import com.parlor.games.whodunit.domain.state.PlayerRole
import com.parlor.games.whodunit.domain.state.PublicTimerState
import com.parlor.games.whodunit.domain.state.RevealedClue
import com.parlor.games.whodunit.domain.state.WhodunitHostOnly
import com.parlor.games.whodunit.domain.state.WhodunitPrivate
import com.parlor.games.whodunit.domain.state.WhodunitPublic
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.games.whodunit.protocol.WhodunitWireCodec
import com.parlor.games.whodunit.testing.whodunitPeerCaseForTest
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFalse

/** Regression coverage for the game-specific public/private wire projection boundary. */
class WhodunitPeerProjectionBoundaryTest {
    private val host = PlayerId("host")
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val players = listOf(
        Player(host, "Host", 0),
        Player(alice, "Alice", 1),
        Player(bob, "Bob", 2),
        Player(PlayerId("carol"), "Carol", 3),
    )
    private val case = whodunitPeerCaseForTest()
    private val codec = WhodunitWireCodec(caseLookup = { id -> case.takeIf { id.raw == case.envelope.caseId } })

    private fun canonicalSecretState() = WhodunitState(
        public = WhodunitPublic(
            caseId = CaseId("last-dinner"),
            modeId = WhodunitIds.ClassicVoteModeId,
            playersAtTable = players,
            roleAssignmentGeneration = 7L,
        ),
        privatePerPlayer = mapOf(
            host to WhodunitPrivate(PlayerRole.Innocent, CharacterId("chef")),
            alice to WhodunitPrivate(
                PlayerRole.Killer,
                CharacterId("heir"),
                deflectionTargets = listOf(CharacterId("doctor")),
            ),
            bob to WhodunitPrivate(PlayerRole.Innocent, CharacterId("doctor")),
        ),
        hostOnly = WhodunitHostOnly(
            killerId = alice,
            killerCharacterId = CharacterId("heir"),
            randomSeed = 9_001L,
            seatToCharacter = mapOf(alice to CharacterId("heir")),
            redHerringTargets = listOf(CharacterId("doctor")),
        ),
        phase = WhodunitPhase.PublicIntro,
        players = players,
    )

    @Test
    fun diagnostic_strings_do_not_expose_unrevealed_assignments_or_clues() {
        val original = canonicalSecretState()
        val state = original.copy(
            hostOnly = original.hostOnly.copy(
                drawnClueIds = setOf(ClueId("unrevealed-clue")),
            ),
        )
        val private = state.privatePerPlayer.getValue(alice)
        val playerView = WhodunitProjectionPolicy.toPlayer(state, alice)
        val diagnostics = listOf(state, state.hostOnly, private, playerView).joinToString()
        for (secret in listOf("heir", "doctor", "unrevealed-clue", "9001", "role=Killer", "killerId=")) {
            assertFalse(secret in diagnostics, "Diagnostic output exposed $secret")
        }
    }

    @Test
    fun serialized_innocent_snapshot_omits_other_assignments_and_the_unrevealed_clue() {
        val original = canonicalSecretState()
        val state = original.copy(
            hostOnly = original.hostOnly.copy(
                drawnClueIds = setOf(ClueId("unrevealed-clue")),
            ),
        )
        val publicPayload = codec.encodePublic(state).decodeToString()
        val privatePayload = codec.encodePrivate(state, bob).decodeToString()
        for (secret in listOf("\"heir\"", "\"chef\"", "\"Killer\"", "unrevealed-clue", "9001")) {
            assertFalse(secret in publicPayload || secret in privatePayload, "Innocent snapshot exposed $secret")
        }
        assertFalse("\"doctor\"" in publicPayload)
        val decodedPublic = codec.decodePublic(publicPayload.encodeToByteArray())
        val decodedBob = codec.decodePlayer(decodedPublic, privatePayload.encodeToByteArray(), bob)
        assertThat(decodedBob.privatePerPlayer.getValue(bob).characterId).isEqualTo(CharacterId("doctor"))
    }

    @Test
    fun wire_codec_rejects_public_projection_containing_host_secrets() {
        val validPrivate = codec.encodePrivate(canonicalSecretState(), alice)
        assertFails {
            codec.decodePlayer(canonicalSecretState(), validPrivate, alice)
        }
    }

    @Test
    fun wire_codec_rejects_privacy_safe_but_reducer_impossible_public_snapshot() {
        val impossible = canonicalSecretState().copy(
            phase = WhodunitPhase.Round(2),
            public = canonicalSecretState().public.copy(currentRound = 2),
        )
        val publicState = codec.decodePublic(codec.encodePublic(impossible))
        val validPrivate = codec.encodePrivate(canonicalSecretState(), alice)
        assertFails {
            codec.decodePlayer(publicState, validPrivate, alice)
        }
    }

    @Test
    fun wire_codec_rejects_malformed_utf8_payload() {
        val invalidUtf8 = byteArrayOf('{'.code.toByte(), 0xC3.toByte(), '}'.code.toByte())
        assertFails { codec.decodePublic(invalidUtf8) }
        val publicState = codec.decodePublic(codec.encodePublic(canonicalSecretState()))
        assertFails { codec.decodePlayer(publicState, invalidUtf8, alice) }
    }

    @Test
    fun peer_case_boundary_accepts_authored_round_and_rejects_forged_content_atomically() {
        fun roundState(clueId: String, clueText: String, discussionSeconds: Int) =
            canonicalSecretState().copy(
                public = canonicalSecretState().public.copy(
                    currentRound = 1,
                    revealedClues = listOf(RevealedClue(ClueId(clueId), clueText, 1)),
                    timer = PublicTimerState(
                        timerId = "discussion-1",
                        totalSeconds = discussionSeconds,
                        remainingSeconds = discussionSeconds,
                    ),
                ),
                phase = WhodunitPhase.Round(1),
            )

        val authored = roundState("public-one", "Public clue", discussionSeconds = 180)
        val authoredPublic = codec.decodePublic(codec.encodePublic(authored))
        val authoredPlayer = codec.decodePlayer(authoredPublic, codec.encodePrivate(authored, alice), alice)
        assertThat(authoredPlayer.public.revealedClues).isEqualTo(authored.public.revealedClues)
        assertThat(authoredPlayer.hostOnly.seatToCharacter).isEmpty()

        val forgedClue = roundState("public-one", "Host-substituted text", discussionSeconds = 180)
        val forgedCluePublic = codec.decodePublic(codec.encodePublic(forgedClue))
        assertFails { codec.encodePrivate(forgedClue, alice) }
        assertFails {
            codec.decodePlayer(forgedCluePublic, codec.encodePrivate(authored, alice), alice)
        }

        val forgedTimer = roundState("public-one", "Public clue", discussionSeconds = 181)
        val forgedTimerPublic = codec.decodePublic(codec.encodePublic(forgedTimer))
        assertFails { codec.encodePrivate(forgedTimer, alice) }
        assertFails {
            codec.decodePlayer(forgedTimerPublic, codec.encodePrivate(authored, alice), alice)
        }
    }

    @Test
    fun ownProjectionKeepsAssignmentEpochAndDossierFromTheSameRevision() {
        val first = canonicalSecretState().copy(
            phase = WhodunitPhase.CharacterReveal(0),
            privatePerPlayer = canonicalSecretState().privatePerPlayer + (
                alice to canonicalSecretState().privatePerPlayer.getValue(alice).copy(
                    dossierUnlocked = true,
                )
            ),
        )
        val second = first.copy(
            public = first.public.copy(roleAssignmentGeneration = 8L),
            privatePerPlayer = first.privatePerPlayer + (
                alice to WhodunitPrivate(
                    role = PlayerRole.Innocent,
                    characterId = CharacterId("doctor"),
                    dossierUnlocked = false,
                )
            ),
        )

        val firstPublic = codec.decodePublic(codec.encodePublic(first))
        val firstRenderState = codec.decodePlayer(firstPublic, codec.encodePrivate(first, alice), alice)
        assertThat(firstRenderState.public.roleAssignmentGeneration).isEqualTo(7L)
        assertThat(firstRenderState.privatePerPlayer.getValue(alice).characterId)
            .isEqualTo(CharacterId("heir"))
        assertThat(firstRenderState.privatePerPlayer.getValue(alice).dossierUnlocked).isTrue()

        val secondPublic = codec.decodePublic(codec.encodePublic(second))
        val secondRenderState = codec.decodePlayer(secondPublic, codec.encodePrivate(second, alice), alice)
        assertThat(secondRenderState.public.roleAssignmentGeneration).isEqualTo(8L)
        assertThat(secondRenderState.privatePerPlayer.getValue(alice).characterId)
            .isEqualTo(CharacterId("doctor"))
        assertThat(secondRenderState.privatePerPlayer.getValue(alice).dossierUnlocked).isFalse()
    }
}
