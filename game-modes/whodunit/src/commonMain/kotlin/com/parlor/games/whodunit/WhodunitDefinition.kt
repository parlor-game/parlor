package com.parlor.games.whodunit

import com.parlor.content.validation.ValidatedCase
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.CharacterId
import com.parlor.core.ids.PlayerId
import com.parlor.core.localization.UiText
import com.parlor.core.time.DurationRange
import com.parlor.engine.definition.CompletedOutcome
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.definition.GameMetadata
import com.parlor.engine.definition.GameMode
import com.parlor.engine.definition.standingsFor
import com.parlor.engine.projection.ProjectionPolicy
import com.parlor.engine.reducer.GameReducer
import com.parlor.engine.reducer.ReducerContext
import com.parlor.engine.reducer.Reduction
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.snapshot.SnapshotCodec
import com.parlor.games.whodunit.content.WhodunitCase
import com.parlor.games.whodunit.content.WhodunitContentIdentity
import com.parlor.games.whodunit.content.contentIdentity
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.event.Verdict
import com.parlor.games.whodunit.domain.event.WhodunitEvent
import com.parlor.games.whodunit.domain.modes.ClassicVoteMode
import com.parlor.games.whodunit.domain.modes.EliminationMode
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.projection.WhodunitProjectionPolicy
import com.parlor.games.whodunit.domain.reducer.WhodunitReducer
import com.parlor.games.whodunit.domain.reducer.WhodunitReducerContext
import com.parlor.games.whodunit.domain.rules.WhodunitRules
import com.parlor.games.whodunit.domain.state.PlayerRole
import com.parlor.games.whodunit.domain.state.WhodunitHostOnly
import com.parlor.games.whodunit.domain.state.WhodunitPublic
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.games.whodunit.domain.state.completedPartyMatch
import com.parlor.games.whodunit.domain.state.partyMatchWinners
import com.parlor.games.whodunit.snapshot.WhodunitSnapshotCodec
import com.parlor.sdk.codec.CanonicalJsonWireFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.minutes

class WhodunitDefinition(
    private val json: Json = CanonicalJsonWireFormat.json,
) : GameDefinition<WhodunitState, WhodunitAction, WhodunitEvent> {

    private data class RegisteredCase(
        val validated: ValidatedCase<WhodunitCase>,
        val identity: WhodunitContentIdentity,
    )

    private val validatedCases = MutableStateFlow<Map<CaseId, RegisteredCase>>(emptyMap())

    private val cachedReducer: GameReducer<WhodunitState, WhodunitAction, WhodunitEvent> =
        object : GameReducer<WhodunitState, WhodunitAction, WhodunitEvent> {
            override fun reduce(
                state: WhodunitState,
                action: WhodunitAction,
                ctx: ReducerContext,
            ): Reduction<WhodunitState, WhodunitEvent> {
                val resolvedCtx = if (ctx is WhodunitReducerContext) {
                    ctx
                } else {
                    val loadedCase = requireNotNull(validatedCaseFor(state.public.caseId)) {
                        "Validated Whodunit case '${state.public.caseId.raw}' was not registered"
                    }
                    WhodunitReducerContext(
                        clock = ctx.clock,
                        random = ctx.random,
                        case = loadedCase,
                    )
                }
                return WhodunitReducer.reduce(state, action, resolvedCtx)
            }
        }

    private val cachedSnapshotCodec: SnapshotCodec<WhodunitState> = WhodunitSnapshotCodec(json)

    override val id = WhodunitIds.GameId

    override val metadata = GameMetadata(
        displayName = UiText.Literal("Whodunit"),
        tagline = UiText.Literal("A murder mystery for the table."),
        estimatedDuration = DurationRange(MIN_DURATION_MINUTES.minutes, MAX_DURATION_MINUTES.minutes),
        themeOverlayId = "cozy-noir",
    )

    override val supportedModes: List<GameMode> = listOf(ClassicVoteMode, EliminationMode)
    override val supportedPlayerCounts: IntRange = MIN_PLAYERS..MAX_PLAYERS

    internal fun registerValidatedCase(case: ValidatedCase<WhodunitCase>): WhodunitContentIdentity {
        val caseId = CaseId(case.envelope.caseId)
        val existing = validatedCases.value[caseId]
        if (existing != null && existing.validated == case) {
            return existing.identity
        }
        val identity = case.envelope.contentIdentity()
        val entry = RegisteredCase(validated = case, identity = identity)
        validatedCases.update { current -> current + (caseId to entry) }
        return identity
    }

    internal fun validatedCaseFor(caseId: CaseId): ValidatedCase<WhodunitCase>? =
        validatedCases.value[caseId]?.validated

    internal fun contentIdentityFor(caseId: CaseId): WhodunitContentIdentity? =
        validatedCases.value[caseId]?.identity

    override fun createInitialState(config: SessionConfig): WhodunitState {
        val players = config.players.toList()
        require(WhodunitRules.isValidRoster(config.modeId, players)) {
            "Invalid Whodunit roster for mode '${config.modeId.raw}'"
        }
        return WhodunitState(
            public = WhodunitPublic(
                caseId = CaseId(config.caseId.raw),
                modeId = config.modeId,
                playersAtTable = players,
            ),
            privatePerPlayer = emptyMap(),
            hostOnly = WhodunitHostOnly(
                killerId = PlayerId(UNASSIGNED_ID),
                killerCharacterId = CharacterId(UNASSIGNED_ID),
                randomSeed = config.randomSeed,
                seatToCharacter = emptyMap(),
                redHerringTargets = emptyList(),
            ),
            phase = WhodunitPhase.Setup,
            players = players,
        )
    }

    override fun reducer(): GameReducer<WhodunitState, WhodunitAction, WhodunitEvent> = cachedReducer

    override fun projectionPolicy(): ProjectionPolicy<WhodunitState> = WhodunitProjectionPolicy

    override fun completedOutcome(state: WhodunitState, localSeat: PlayerId?): CompletedOutcome? {
        if (!state.completedPartyMatch) return null
        val standings = state.partyMatchWinners()?.standingsFor(state.players.map { it.id })
            ?: state.privatePerPlayer[localSeat]?.let { own ->
                val seat = requireNotNull(localSeat)
                val won = (own.role == PlayerRole.Killer) == (state.public.verdict is Verdict.KillerWins)
                mapOf(seat to won)
            }
            ?: return null
        return CompletedOutcome(state.public.roleAssignmentGeneration, standings)
    }

    override fun snapshotCodec(): SnapshotCodec<WhodunitState> = cachedSnapshotCodec

    private companion object {
        const val MIN_DURATION_MINUTES: Int = 15
        const val MAX_DURATION_MINUTES: Int = 35
        const val MIN_PLAYERS: Int = 4
        const val MAX_PLAYERS: Int = 8
        const val UNASSIGNED_ID: String = "unassigned"
    }
}
