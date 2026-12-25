package com.parlor.games.mafia.session

import com.parlor.core.ids.PlayerId
import com.parlor.games.mafia.domain.action.MafiaAction
import com.parlor.games.mafia.domain.phase.MafiaPhase
import com.parlor.games.mafia.domain.state.MafiaState
import com.parlor.sdk.multiplayer.GamePendingAck
import com.parlor.sdk.multiplayer.GameReadinessPolicy

/**
 * Mafia's SDK readiness policy for phases gated on per-player acknowledgments:
 *
 *  - [MafiaPhase.RoleAssignment]: every active-roster player must acknowledge
 *    viewing their role before `AdvanceFromRoleAssignment`.
 *  - [MafiaPhase.NightAnnouncement]: every active living player must
 *    acknowledge the dawn announcement before `OpenDiscussion`.
 *  - [MafiaPhase.VoteAnnouncement]: every active living player must
 *    acknowledge the verdict before `AdvanceFromVoteAnnouncement`.
 *
 * In local pass-and-play mode the host shell auto-fills pending acks when the
 * gated advance action is submitted; in multi-device mode each peer submits
 * its own ack action.
 */
object MafiaReadinessPolicy : GameReadinessPolicy<MafiaState, MafiaAction> {

    private const val ROLE_ACK_ID = "role_assignment"
    private const val NIGHT_ACK_ID = "night_announcement"
    private const val VOTE_ACK_ID = "vote_announcement"

    override fun isGatedAction(state: MafiaState, action: MafiaAction): Boolean = when (action) {
        MafiaAction.AdvanceFromRoleAssignment -> state.phase == MafiaPhase.RoleAssignment
        MafiaAction.OpenDiscussion -> state.phase is MafiaPhase.NightAnnouncement
        MafiaAction.AdvanceFromVoteAnnouncement -> state.phase is MafiaPhase.VoteAnnouncement
        else -> false
    }

    override fun pendingAck(state: MafiaState): GamePendingAck? = when (state.phase) {
        MafiaPhase.RoleAssignment -> pendingFor(
            id = ROLE_ACK_ID,
            ids = activeRoster(state),
            acked = { id -> state.privatePerPlayer[id]?.roleAcknowledged == true },
        )

        is MafiaPhase.NightAnnouncement -> pendingFor(
            id = NIGHT_ACK_ID,
            ids = activeAlive(state),
            acked = { id -> state.privatePerPlayer[id]?.nightAcknowledged == true },
        )

        is MafiaPhase.VoteAnnouncement -> pendingFor(
            id = VOTE_ACK_ID,
            ids = activeAlive(state),
            acked = { id -> state.privatePerPlayer[id]?.voteAcknowledged == true },
        )

        else -> null
    }

    override fun ackAction(playerId: PlayerId, ack: GamePendingAck): MafiaAction = when (ack.id) {
        ROLE_ACK_ID -> MafiaAction.AcknowledgeRoleViewed(playerId)
        NIGHT_ACK_ID -> MafiaAction.AcknowledgeNightAnnouncement(playerId)
        VOTE_ACK_ID -> MafiaAction.AcknowledgeVoteAnnouncement(playerId)
        else -> error("Unknown Mafia readiness barrier: ${ack.id}")
    }

    private inline fun pendingFor(
        id: String,
        ids: List<PlayerId>,
        acked: (PlayerId) -> Boolean,
    ): GamePendingAck? {
        val required = ids.filterNot(acked).toSet()
        return if (required.isEmpty()) {
            null
        } else {
            GamePendingAck(id = id, requiredPlayers = required, autoInLocalMode = true)
        }
    }

    private fun activeRoster(state: MafiaState): List<PlayerId> =
        state.players.map { it.id }.filterNot { it in state.public.droppedPlayers }

    private fun activeAlive(state: MafiaState): List<PlayerId> {
        val aliveIds = state.public.roster.filter { it.alive }.map { it.playerId }.toSet()
        return activeRoster(state).filter { it in aliveIds }
    }
}
