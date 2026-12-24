package com.parlor.games.whodunit

import com.parlor.core.ids.PlayerId
import com.parlor.engine.projection.HostProjection
import com.parlor.engine.projection.PublicProjection
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.event.WhodunitEvent
import com.parlor.games.whodunit.domain.reducer.WhodunitReducerContext
import com.parlor.games.whodunit.domain.state.WhodunitState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure-engine deterministic driver for Whodunit reducer/flow tests without any
 * `:shared:session` dependency.
 */
internal class TestWhodunitDriver(
    definition: WhodunitDefinition,
    config: SessionConfig,
    private val context: WhodunitReducerContext,
    restoredState: WhodunitState? = null,
) {
    private val reducer = definition.reducer()
    private val projection = definition.projectionPolicy()
    private val initial = restoredState ?: definition.createInitialState(config)
    private val _canonicalState = MutableStateFlow(initial)
    private val _hostState = MutableStateFlow(projection.toHost(initial))
    private val _publicState = MutableStateFlow(projection.toPublic(initial))
    private val _events = MutableSharedFlow<WhodunitEvent>(extraBufferCapacity = EVENT_BUFFER_CAPACITY)

    val canonicalState: StateFlow<WhodunitState> = _canonicalState.asStateFlow()
    val hostState: StateFlow<HostProjection<WhodunitState>> = _hostState.asStateFlow()
    val publicState: StateFlow<PublicProjection<WhodunitState>> = _publicState.asStateFlow()
    val events: SharedFlow<WhodunitEvent> = _events.asSharedFlow()

    fun submit(action: WhodunitAction) {
        val before = _canonicalState.value
        val reduction = reducer.reduce(before, action, context)
        if (reduction.newState != before) {
            _canonicalState.value = reduction.newState
            _hostState.value = projection.toHost(reduction.newState)
            _publicState.value = projection.toPublic(reduction.newState)
        }
        for (event in reduction.events) {
            check(_events.tryEmit(event)) { "TestWhodunitDriver event buffer overflow" }
        }
    }

    fun close() = Unit

    private companion object {
        const val EVENT_BUFFER_CAPACITY: Int = 1024
    }
}

internal fun TestWhodunitDriver.ackIntroForAll(players: List<Player>) {
    for (player in players) submit(WhodunitAction.AcknowledgeIntro(player.id))
}

internal fun TestWhodunitDriver.ackBriefingForAll(players: List<Player>) {
    for (player in players) submit(WhodunitAction.AcknowledgeBriefing(player.id))
}

internal fun TestWhodunitDriver.revealRolesAndAdvance(players: List<Player>) {
    val generation = hostState.value.state.public.roleAssignmentGeneration
    for (player in players) {
        submit(WhodunitAction.StartCharacterReveal(player.id, generation))
        submit(WhodunitAction.CompleteCharacterReveal(player.id, generation))
    }
    submit(WhodunitAction.AdvanceFromCharacterReveal)
}

internal fun TestWhodunitDriver.accuseWithAllOtherVoters(
    ballot: List<PlayerId>,
    target: PlayerId,
) {
    for (voter in ballot) {
        if (voter == target) submit(WhodunitAction.AbstainVote(voter))
        else submit(WhodunitAction.CastVote(voter, target))
    }
}

internal fun TestWhodunitDriver.castSplitVote(
    ballot: List<PlayerId>,
    targetA: PlayerId,
    votesForA: Int,
    targetB: PlayerId,
    votesForB: Int,
    refuseRemainder: Boolean = false,
) {
    var remainingA = votesForA
    var remainingB = votesForB
    for (voter in ballot) {
        when {
            remainingA > 0 && voter != targetA -> {
                submit(WhodunitAction.CastVote(voter, targetA))
                remainingA -= 1
            }
            remainingB > 0 && voter != targetB -> {
                submit(WhodunitAction.CastVote(voter, targetB))
                remainingB -= 1
            }
            remainingA > 0 -> {
                submit(WhodunitAction.CastVote(voter, targetA))
                remainingA -= 1
            }
            remainingB > 0 -> {
                submit(WhodunitAction.CastVote(voter, targetB))
                remainingB -= 1
            }
            refuseRemainder -> submit(WhodunitAction.RefuseToVote(voter))
            else -> submit(WhodunitAction.AbstainVote(voter))
        }
    }
    check(remainingA == 0 && remainingB == 0) {
        "Unable to construct requested split for the supplied ballot"
    }
}
