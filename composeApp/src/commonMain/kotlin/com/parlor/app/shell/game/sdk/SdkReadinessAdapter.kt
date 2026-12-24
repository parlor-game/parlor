package com.parlor.app.shell.game.sdk

import com.parlor.engine.action.GameAction
import com.parlor.engine.state.GameState
import com.parlor.sdk.multiplayer.GameReadinessPolicy
import com.parlor.session.party.PartyReadinessGate
import com.parlor.session.party.PendingAck

/** Adapts an SDK [GameReadinessPolicy] to the session layer's [PartyReadinessGate]. */
internal fun <S : GameState, A : GameAction> GameReadinessPolicy<S, A>.asPartyReadinessGate():
    PartyReadinessGate<S, A> = object : PartyReadinessGate<S, A> {
    override fun pendingAcks(state: S, hostAction: A): List<PendingAck<A>> {
        val ack = pendingAck(state) ?: return emptyList()
        if (!ack.autoInLocalMode) return emptyList()
        if (!isGatedAction(state, hostAction)) return emptyList()
        val pending = ack.requiredPlayers.map { playerId ->
            PendingAck(playerId = playerId, ackAction = ackAction(playerId, ack))
        }
        return if (pending.any { it.ackAction == hostAction }) emptyList() else pending
    }
}
