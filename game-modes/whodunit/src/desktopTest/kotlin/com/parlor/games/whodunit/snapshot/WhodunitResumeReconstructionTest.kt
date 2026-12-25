package com.parlor.games.whodunit.snapshot

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import com.parlor.content.datasource.InMemoryCachedCaseDataSource
import com.parlor.content.datasource.KtorRemoteCaseDataSource
import com.parlor.content.repository.DefaultCaseRepository
import com.parlor.content.validation.DefaultCaseValidator
import com.parlor.content.validation.ValidatedCase
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.random.RandomSource
import com.parlor.core.result.DataError
import com.parlor.core.result.Result
import com.parlor.core.time.FakeClock
import com.parlor.core.versioning.SemVer
import com.parlor.engine.registry.DefaultGameRegistry
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.snapshot.GameSnapshot
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.TestWhodunitDriver
import com.parlor.games.whodunit.WhodunitDefinition
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.ackIntroForAll
import com.parlor.games.whodunit.content.BundledWhodunitCases
import com.parlor.games.whodunit.content.WhodunitCase
import com.parlor.games.whodunit.content.WhodunitPayloadValidator
import com.parlor.games.whodunit.content.contentIdentity
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.reducer.WhodunitReducerContext
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.testing.validatedWhodunitCaseForTest
import com.parlor.games.whodunit.ui.flow.ResumedSession
import com.parlor.games.whodunit.ui.flow.validateResumedSessionForCase
import com.parlor.games.whodunit.ui.flow.validateResumedSnapshotEnvelope
import com.parlor.sdk.local.LocalSessionStartRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.ExperimentalResourceApi
import kotlin.test.Test
import kotlin.time.Instant

/** End-to-end local snapshot decode, envelope validation, and resume reconstruction. */
@OptIn(ExperimentalResourceApi::class, ExperimentalCoroutinesApi::class)
class WhodunitResumeReconstructionTest {

    private val json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
    }

    private val engineVersion = SemVer(1, 0, 0)

    private fun fourPlayers() = listOf(
        Player(PlayerId("p1"), "Alice", seat = 0),
        Player(PlayerId("p2"), "Bob", seat = 1),
        Player(PlayerId("p3"), "Cara", seat = 2),
        Player(PlayerId("p4"), "Diego", seat = 3),
    )

    private fun sixPlayers() = fourPlayers() + listOf(
        Player(PlayerId("p5"), "Eve", seat = 4),
        Player(PlayerId("p6"), "Farah", seat = 5),
    )

    private suspend fun loadValidatedCase(): ValidatedCase<WhodunitCase> {
        val bundled = BundledWhodunitCases(
            knownCaseIds = listOf("last-dinner"),
            loadJson = { id ->
                runCatching { Res.readBytes("files/cases/$id.json").decodeToString() }.getOrNull()
            },
            json = json,
        )
        val emptyRemote = HttpClient(MockEngine { _ ->
            respond(content = ByteReadChannel.Empty, status = HttpStatusCode.NotFound)
        }) {
            install(ContentNegotiation) { json(json) }
        }
        val definition = WhodunitDefinition(json)
        val repo = DefaultCaseRepository(
            remote = KtorRemoteCaseDataSource(client = emptyRemote, baseUrl = "https://test.local"),
            cache = InMemoryCachedCaseDataSource(),
            bundled = bundled,
            validator = DefaultCaseValidator(
                json = json,
                knownSchemaVersion = 1,
                installedAppVersion = engineVersion,
                gameRegistry = DefaultGameRegistry(listOf(definition)),
            ),
            json = json,
        )
        val result = repo.loadCase(CaseId("last-dinner"), WhodunitPayloadValidator(json))
        return (result as Result.Success).data
    }

    private suspend fun loadCase(): WhodunitCase = loadValidatedCase().payload

    @Test
    fun resumed_controller_state_equals_saved_state_and_advances_correctly() = runTest {
        val payload = loadCase()
        val players = fourPlayers()
        val seed = 9999L
        val sessionId = SessionId("resume-roundtrip")
        val sessionConfig = SessionConfig(
            sessionId = sessionId,
            caseId = CaseId("last-dinner"),
            modeId = WhodunitIds.ClassicVoteModeId,
            players = players,
            randomSeed = seed,
        )

        val definitionA = WhodunitDefinition(json)
        val original = TestWhodunitDriver(
            definition = definitionA,
            config = sessionConfig,
            context = WhodunitReducerContext(
                clock = FakeClock(Instant.fromEpochSeconds(1_700_000_000)),
                random = RandomSource.seeded(seed),
                case = validatedWhodunitCaseForTest(payload, caseId = "last-dinner"),
            ),
        )
        original.submit(WhodunitAction.AssignRoles(seed))
        original.ackIntroForAll(players)
        original.submit(WhodunitAction.AdvanceFromIntro)
        original.submit(WhodunitAction.AdvanceBriefingCard(1))
        original.submit(WhodunitAction.AdvanceBriefingCard(2))
        val savedState = original.hostState.value.state
        assertThat(savedState.phase).isInstanceOf(WhodunitPhase.RulesBriefing::class)
        assertThat(savedState.public.briefingCardIndex).isEqualTo(2)
        original.close()

        val codec = WhodunitDefinition(json).snapshotCodec()
        val snapshot = GameSnapshot(
            sessionId = sessionId,
            gameId = WhodunitIds.GameId,
            engineVersion = engineVersion,
            createdAt = Instant.fromEpochSeconds(1_700_000_001),
            phaseId = savedState.phase.id,
            payload = codec.encode(savedState),
        )

        val decoded = codec.decode(snapshot.payload)
        val definitionB = WhodunitDefinition(json)
        val resumed = TestWhodunitDriver(
            definition = definitionB,
            config = sessionConfig.copy(
                sessionId = snapshot.sessionId,
                caseId = CaseId(decoded.public.caseId.raw),
                modeId = decoded.public.modeId,
                players = decoded.players,
                randomSeed = decoded.hostOnly.randomSeed,
            ),
            context = WhodunitReducerContext(
                clock = FakeClock(Instant.fromEpochSeconds(1_700_000_100)),
                random = RandomSource.seeded(decoded.hostOnly.randomSeed),
                case = validatedWhodunitCaseForTest(payload, caseId = "last-dinner"),
            ),
            restoredState = decoded,
        )

        val bootState = resumed.hostState.value.state
        assertThat(bootState).isEqualTo(savedState)
        assertThat(bootState.phase).isInstanceOf(WhodunitPhase.RulesBriefing::class)
        assertThat(bootState.public.briefingCardIndex).isEqualTo(2)

        resumed.submit(WhodunitAction.AdvanceBriefingCard(3))
        val afterAdvance = resumed.hostState.value.state
        assertThat(afterAdvance.public.briefingCardIndex).isEqualTo(3)
        assertThat(afterAdvance.public.briefingCardIndex > savedState.public.briefingCardIndex).isEqualTo(true)
        resumed.close()
    }

    @Test
    fun corrupt_snapshot_payload_does_not_blow_up_decoder() = runTest {
        val codec = WhodunitDefinition(json).snapshotCodec()
        val result = runCatching { codec.decode("not a real whodunit state".encodeToByteArray()) }
        assertThat(result.isFailure).isEqualTo(true)
    }

    @Test
    fun resume_rejects_another_game_before_decoding_its_payload() = runTest {
        val sessionId = SessionId("wrong-game")
        val snapshot = GameSnapshot(
            sessionId = sessionId,
            gameId = GameId("mafia"),
            engineVersion = engineVersion,
            createdAt = Instant.fromEpochSeconds(1_700_000_020),
            phaseId = "not-whodunit",
            payload = "not a Whodunit payload".encodeToByteArray(),
        )

        val result = validateResumedSnapshotEnvelope(snapshot, WhodunitDefinition(json), sessionId)

        assertThat(result).isInstanceOf(Result.Failure::class)
        assertThat((result as Result.Failure).error).isEqualTo(DataError.CorruptedData)
    }

    @Test
    fun resume_rejects_a_future_engine_version_before_decoding_its_payload() = runTest {
        listOf(SemVer(1, 3, 0), SemVer(2, 0, 0)).forEach { futureVersion ->
            val sessionId = SessionId("future-engine-$futureVersion")
            val snapshot = GameSnapshot(
                sessionId = sessionId,
                gameId = WhodunitIds.GameId,
                engineVersion = futureVersion,
                createdAt = Instant.fromEpochSeconds(1_700_000_021),
                phaseId = "not-whodunit",
                payload = "not a Whodunit payload".encodeToByteArray(),
            )

            val result = validateResumedSnapshotEnvelope(snapshot, WhodunitDefinition(json), sessionId)

            assertThat(result).isInstanceOf(Result.Failure::class)
            assertThat((result as Result.Failure).error).isEqualTo(DataError.CorruptedData)
        }
    }

    @Test
    fun resume_accepts_supportedBareVersionsAndCurrentVersionedPayload() = runTest {
        val definition = WhodunitDefinition(json)
        val state = definition.createInitialState(
            SessionConfig(
                sessionId = SessionId("placeholder"),
                caseId = CaseId("last-dinner"),
                modeId = WhodunitIds.ClassicVoteModeId,
                players = fourPlayers(),
                randomSeed = 19L,
            ),
        )
        val legacyPayload = json.encodeToString(WhodunitState.serializer(), state)
            .encodeToByteArray()
        val currentPayload = definition.snapshotCodec().encode(state)

        listOf(
            SemVer(1, 0, 0) to legacyPayload,
            SemVer(1, 1, 0) to legacyPayload,
            WHODUNIT_SNAPSHOT_ENGINE_VERSION to currentPayload,
        ).forEach { (version, payload) ->
            val sessionId = SessionId("supported-engine-$version")
            val snapshot = GameSnapshot(
                sessionId = sessionId,
                gameId = WhodunitIds.GameId,
                engineVersion = version,
                createdAt = Instant.fromEpochSeconds(1_700_000_021),
                phaseId = state.phase.id,
                payload = payload,
            )

            val result = validateResumedSnapshotEnvelope(snapshot, definition, sessionId)

            assertThat(result).isInstanceOf(Result.Success::class)
            assertThat((result as Result.Success).data.state).isEqualTo(state)
        }
    }

    @Test
    fun resume_rejects_retired_solo_and_unknown_play_mode_metadata() = runTest {
        listOf("Solo", "solo", "FutureMode").forEach { mode ->
            val sessionId = SessionId("invalid-play-mode-$mode")
            val snapshot = GameSnapshot(
                sessionId = sessionId,
                gameId = WhodunitIds.GameId,
                engineVersion = engineVersion,
                createdAt = Instant.fromEpochSeconds(1_700_000_022),
                phaseId = "must-not-decode",
                payload = "must not be decoded".encodeToByteArray(),
                metadata = mapOf("playMode" to mode),
            )

            val result = validateResumedSnapshotEnvelope(snapshot, WhodunitDefinition(json), sessionId)

            assertThat(result).isInstanceOf(Result.Failure::class)
            assertThat((result as Result.Failure).error).isEqualTo(DataError.CorruptedData)
        }
    }

    @Test
    fun resume_rejects_partial_or_malformed_content_identity_metadata() = runTest {
        val definition = WhodunitDefinition(json)
        val cases = listOf(
            "partial" to mapOf("caseVersion" to "1.0.0"),
            "malformed" to mapOf(
                "caseVersion" to "not-semver",
                "caseDigest" to "not-a-digest",
            ),
        )

        cases.forEach { (suffix, metadata) ->
            val sessionId = SessionId("bad-content-identity-$suffix")
            val snapshot = GameSnapshot(
                sessionId = sessionId,
                gameId = WhodunitIds.GameId,
                engineVersion = engineVersion,
                createdAt = Instant.fromEpochSeconds(1_700_000_030),
                phaseId = "must-not-decode",
                payload = "must not decode".encodeToByteArray(),
                metadata = metadata,
            )

            val result = validateResumedSnapshotEnvelope(snapshot, definition, sessionId)

            assertThat(result).isInstanceOf(Result.Failure::class)
            assertThat((result as Result.Failure).error).isEqualTo(DataError.CorruptedData)
        }
    }

    @Test
    fun loaded_case_boundary_requires_exact_identity_and_content_compatible_state() = runTest {
        val case = loadValidatedCase()
        val sessionId = SessionId("content-bound-resume")
        val state = WhodunitDefinition(json).createInitialState(
            SessionConfig(
                sessionId = sessionId,
                caseId = CaseId(case.envelope.caseId),
                modeId = WhodunitIds.ClassicVoteModeId,
                players = sixPlayers(),
                randomSeed = 91L,
            ),
        )
        val exact = ResumedSession(
            sessionId = sessionId,
            state = state,
            contentIdentity = case.envelope.contentIdentity(),
            playModeTag = LocalSessionStartRequest.PASS_AND_PLAY_TAG,
        )

        assertThat(validateResumedSessionForCase(exact, case)).isInstanceOf(Result.Success::class)

        val exactIdentity = requireNotNull(exact.contentIdentity) {
            "Exact current-format snapshot must include a content identity"
        }
        val wrongDigest = if (exactIdentity.digest.first() == '0') '1' else '0'
        val mismatched = exact.copy(
            contentIdentity = exactIdentity.copy(
                digest = wrongDigest + exactIdentity.digest.drop(1),
            ),
        )
        assertThat(validateResumedSessionForCase(mismatched, case)).isEqualTo(
            Result.Failure(DataError.CorruptedData),
        )

        assertThat(validateResumedSessionForCase(exact.copy(contentIdentity = null), case))
            .isEqualTo(Result.Failure(DataError.CorruptedData))

        val wrongCase = exact.copy(
            state = state.copy(public = state.public.copy(caseId = CaseId("other-case"))),
        )
        assertThat(validateResumedSessionForCase(wrongCase, case)).isEqualTo(
            Result.Failure(DataError.CorruptedData),
        )
    }
}
