package com.parlor.games.whodunit

import com.parlor.core.ids.PlayerId
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.state.PartyReadiness
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.sdk.multiplayer.GamePendingAck
import com.parlor.sdk.multiplayer.GameReadinessPolicy

/**
 * Whodunit's synchronization policy for phases that gate progression on player
 * acknowledgments.
 *
 *  - [WhodunitPhase.PublicIntro] requires every active seat in
 *    `introAcknowledged` (auto-acknowledged in single-device local play).
 *  - [WhodunitPhase.RulesBriefing] requires every active seat in
 *    `briefingReady` before completing the final card (auto-acknowledged in
 *    single-device local play).
 *  - [WhodunitPhase.CharacterReveal] requires every active seat in
 *    `rolesViewed`, and is NEVER synthesized: each player must unlock and
 *    close their current-generation dossier explicitly.
 */
object WhodunitReadinessPolicy : GameReadinessPolicy<WhodunitState, WhodunitAction> {
    private const val ACK_INTRO: String = "intro"
    private const val ACK_BRIEFING: String = "briefing"
    private const val ACK_CHARACTER_REVEAL: String = "character_reveal"
    private const val BRIEFING_CARD_COUNT: Int = 4

    override fun isGatedAction(state: WhodunitState, action: WhodunitAction): Boolean = when (action) {
        WhodunitAction.AdvanceFromIntro -> state.phase == WhodunitPhase.PublicIntro
        is WhodunitAction.AdvanceBriefingCard ->
            state.phase == WhodunitPhase.RulesBriefing && action.index == BRIEFING_CARD_COUNT
        WhodunitAction.AdvanceFromCharacterReveal -> state.phase is WhodunitPhase.CharacterReveal
        else -> false
    }

    override fun pendingAck(state: WhodunitState): GamePendingAck? {
        val activeIds = PartyReadiness.activeRoster(state.players, state.public.droppedPlayers)
            .mapTo(linkedSetOf()) { it.id }
        return when (state.phase) {
            WhodunitPhase.PublicIntro -> pendingOrNull(
                id = ACK_INTRO,
                missing = activeIds - state.public.introAcknowledged,
                autoInLocalMode = true,
            )
            WhodunitPhase.RulesBriefing -> pendingOrNull(
                id = ACK_BRIEFING,
                missing = activeIds - state.public.briefingReady,
                autoInLocalMode = true,
            )
            is WhodunitPhase.CharacterReveal -> pendingOrNull(
                id = ACK_CHARACTER_REVEAL,
                missing = activeIds - state.public.rolesViewed,
                autoInLocalMode = false,
            )
            else -> null
        }
    }

    override fun ackAction(playerId: PlayerId, ack: GamePendingAck): WhodunitAction = when (ack.id) {
        ACK_INTRO -> WhodunitAction.AcknowledgeIntro(playerId)
        ACK_BRIEFING -> WhodunitAction.AcknowledgeBriefing(playerId)
        ACK_CHARACTER_REVEAL -> error("Character reveal acknowledgements cannot be synthesized")
        else -> error("Unknown Whodunit readiness barrier '${ack.id}'")
    }

    private fun pendingOrNull(
        id: String,
        missing: Set<PlayerId>,
        autoInLocalMode: Boolean,
    ): GamePendingAck? = if (missing.isEmpty()) {
        null
    } else {
        GamePendingAck(
            id = id,
            requiredPlayers = missing,
            autoInLocalMode = autoInLocalMode,
        )
    }
}
