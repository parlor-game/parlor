package com.parlor.app.shell.game.multiplayer

import com.parlor.core.ids.PlayerId
import com.parlor.core.result.Result
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.session.SubmitError
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.protocol.SessionProtocol
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.NetError
import com.parlor.networking.room.PeerEvent
import com.parlor.networking.room.RoomLifecycleState
import com.parlor.networking.room.RoomMember
import com.parlor.networking.security.SecureIds
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameContentIdentity
import com.parlor.session.SubmissionReceipt
import com.parlor.session.multidevice.CommandApplication
import com.parlor.session.multidevice.HostAuthoritativeSessionCoordinator
import com.parlor.session.multidevice.HostMutationResult
import com.parlor.session.multidevice.PlayerSnapshotPayload
import com.parlor.session.multidevice.hostSessionProtocol
import com.parlor.session.passandplay.PassAndPlaySessionController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Typed game's single-writer, host-authoritative room bridge.
 *
 * Each accepted peer command is authenticated by transport identity,
 * actor-authorized, ordered and deduplicated before it reaches the reducer.
 * State replication is one atomic public + own-private envelope per revision.
 */
internal class HostedGameBridge<S : GameState, A : GameAction, E : GameEvent>(
    private val spec: MultiplayerGameSpec<S, A, E>,
    private val controller: PassAndPlaySessionController<S, A, E>,
    private val room: LocalRoom,
    private val players: List<Player>,
    private val scope: CoroutineScope,
    private val rejoinGraceMs: Long = REJOIN_GRACE_MS,
    heartbeatIntervalMs: Long = HEARTBEAT_INTERVAL_MS,
    private val startRetryMs: Long = START_RETRY_MS,
    private val startMaxRetryMs: Long = START_MAX_RETRY_MS,
    private val startDeadlineMs: Long = START_DEADLINE_MS,
    sessionIdGenerator: () -> String = SecureIds::id128,
    reconcileRoomTopology: Boolean = false,
    requireStartHandshake: Boolean = true,
) {
    val protocol: SessionProtocol = room.hostSessionProtocol(spec.definition.id, spec.version, sessionIdGenerator)

    private val remotePlayers = players.map(Player::id).toSet() - room.selfPlayerId
    private val lifecycleMutex = Mutex()

    /** Serializes topology callbacks with grace expiry and completed rejoins. */
    private val recoveryTransitionMutex = Mutex()
    private val closeMutex = Mutex()
    private val graceJobs = mutableMapOf<PlayerId, Job>()
    private val rejoinJobs = mutableMapOf<PlayerId, Job>()

    /** Transport-offline seats, including eliminated seated participants. */
    private val offlinePlayers = mutableSetOf<PlayerId>()

    /** Permanently retired seats under a ContinueWithout policy. */
    private val retiredPlayers = mutableSetOf<PlayerId>()
    private var pausedByAppLifecycle = false
    private var terminated = false
    private val _terminalReason = MutableStateFlow<SessionEndReason?>(null)
    val terminalReason = _terminalReason.asStateFlow()
    private val recoveryCounter = GameRecoveryEpoch()
    val recoveryEpoch = recoveryCounter.value
    private var closed = false
    private val bridgeJob = SupervisorJob(scope.coroutineContext[Job])
    private val bridgeScope = CoroutineScope(scope.coroutineContext + bridgeJob)

    private val coordinator = HostAuthoritativeSessionCoordinator(
        room = room,
        protocol = protocol,
        remotePlayers = remotePlayers,
        scope = bridgeScope,
        applyCommand = ::applyRemoteCommand,
        snapshotFor = ::snapshotFor,
        heartbeatIntervalMs = heartbeatIntervalMs,
        requireStartHandshake = requireStartHandshake,
    )

    init {
        if (reconcileRoomTopology) {
            // Membership state can conflate offline -> online before its
            // collector runs. Keep the raw interruption for privacy without
            // giving a second observer ownership of domain topology changes.
            bridgeScope.launch(start = CoroutineStart.UNDISPATCHED) {
                room.peerEvents.collect(::recordRecoveryEvent)
            }
            bridgeScope.launch { room.members.collect(::reconcileMembers) }
        } else {
            bridgeScope.launch { room.peerEvents.collect(::handlePeerEvent) }
        }
        bridgeScope.launch { room.lifecycle.collect(::handleRoomLifecycle) }
    }

    suspend fun announceStart(
        caseId: String,
        modeId: String,
        contentIdentity: GameContentIdentity? = null,
    ): Result<Unit, NetError> =
        when (
            val started = coordinator.startSession(
                caseId = caseId,
                modeId = modeId,
                players = players,
                sessionNonce = room.info.value.code.hashCode().toLong(),
                caseVersion = contentIdentity?.caseVersion?.toString(),
                caseDigest = contentIdentity?.caseDigest,
                initialRetryMs = startRetryMs,
                maxRetryMs = startMaxRetryMs,
                deadlineMs = startDeadlineMs,
            )
        ) {
            is Result.Success -> Result.Success(Unit)
            is Result.Failure -> Result.Failure(started.error)
        }

    /** Applies only the host seat's actions; lifecycle changes remain bridge-owned. */
    suspend fun submitHostAction(
        action: A,
    ): Result<SubmissionReceipt, SubmitError> {
        if (!coordinator.awaitSessionStarted()) {
            return Result.Failure(SubmitError.SessionClosed)
        }
        var submission: Result<SubmissionReceipt, SubmitError>? = null
        val mutation = coordinator.applyHostMutation {
            val before = controller.currentState()
            when {
                isClosedOrPaused(before) -> {
                    submission = Result.Failure(SubmitError.IllegalForPhase)
                    false
                }
                !isPlayerActionAllowed(action, room.selfPlayerId, before) -> {
                    submission = Result.Failure(SubmitError.IllegalForPhase)
                    false
                }
                else -> controller.submit(action).also { submission = it }
                    .let { it is Result.Success && it.data.stateChanged }
            }
        }
        return mapHostMutation(mutation, submission)
    }

    /** Applies host-driven start or automatic progression actions returned by the game spec. */
    internal suspend fun submitAutomaticHostAction(
        action: A,
    ): Result<SubmissionReceipt, SubmitError> {
        if (!coordinator.awaitSessionStarted()) {
            return Result.Failure(SubmitError.SessionClosed)
        }
        var submission: Result<SubmissionReceipt, SubmitError>? = null
        val mutation = coordinator.applyHostMutation {
            val before = controller.currentState()
            if (isClosedOrPaused(before)) {
                submission = Result.Failure(SubmitError.IllegalForPhase)
                false
            } else {
                controller.submit(action).also { submission = it }
                    .let { it is Result.Success && it.data.stateChanged }
            }
        }
        return mapHostMutation(mutation, submission)
    }

    /**
     * Permanently retires a disconnected seat when the game's policy is
     * [DisconnectedSeatPolicy.ContinueWithout], before the grace timer expires.
     */
    suspend fun continueWithout(playerId: PlayerId): Boolean {
        val policy = spec.disconnectedSeatPolicy as? DisconnectedSeatPolicy.ContinueWithout ?: return false
        if (playerId !in remotePlayers) return false
        val jobsToCancel = lifecycleMutex.withLock {
            if (terminated || playerId in retiredPlayers) {
                null
            } else {
                listOfNotNull(
                    graceJobs.remove(playerId),
                    rejoinJobs.remove(playerId),
                )
            }
        } ?: return false
        jobsToCancel.forEach { it.cancelAndJoin() }
        val changed = recoveryTransitionMutex.withLock { retireAndContinue(playerId, policy) }
        if (changed) resumeLifecyclePauseIfPossible()
        return changed
    }

    suspend fun terminate(reason: SessionEndReason = SessionEndReason.HostLeft) {
        val jobsToCancel = lifecycleMutex.withLock {
            if (terminated) {
                null
            } else {
                terminated = true
                pausedByAppLifecycle = false
                (graceJobs.values + rejoinJobs.values).also {
                    graceJobs.clear()
                    rejoinJobs.clear()
                    offlinePlayers.clear()
                }
            }
        } ?: return
        jobsToCancel.forEach { it.cancelAndJoin() }
        coordinator.end(reason)
        _terminalReason.value = reason
    }

    suspend fun close() = closeMutex.withLock {
        if (closed) return@withLock
        closed = true
        val jobsToCancel = lifecycleMutex.withLock {
            terminated = true
            pausedByAppLifecycle = false
            (graceJobs.values + rejoinJobs.values).also {
                graceJobs.clear()
                rejoinJobs.clear()
                offlinePlayers.clear()
            }
        }
        jobsToCancel.forEach { it.cancelAndJoin() }
        coordinator.close()
        bridgeJob.cancelAndJoin()
    }

    private fun mapHostMutation(
        mutation: HostMutationResult,
        submission: Result<SubmissionReceipt, SubmitError>?,
    ): Result<SubmissionReceipt, SubmitError> = when (mutation) {
        HostMutationResult.Closed,
        HostMutationResult.NotStarted -> Result.Failure(SubmitError.SessionClosed)
        HostMutationResult.Suspended -> Result.Failure(SubmitError.SessionSuspended)
        HostMutationResult.Applied,
        HostMutationResult.Unchanged -> checkNotNull(submission)
    }

    private suspend fun applyRemoteCommand(
        actor: PlayerId,
        payload: ByteArray,
    ): CommandApplication {
        val action = try {
            spec.decodeAction(payload)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            return CommandApplication.InvalidAction
        }
        val before = controller.currentState()
        if (isClosedOrPaused(before)) return CommandApplication.InvalidAction
        if (!isPlayerActionAllowed(action, actor, before)) return CommandApplication.Unauthorized
        return when (val result = controller.submit(action)) {
            is Result.Failure -> CommandApplication.InvalidAction
            is Result.Success -> if (result.data.stateChanged) {
                CommandApplication.Applied
            } else {
                CommandApplication.InvalidAction
            }
        }
    }

    private suspend fun isClosedOrPaused(state: S): Boolean =
        lifecycleMutex.withLock {
            terminated || spec.disconnected(state).isNotEmpty() ||
                offlinePlayers.isNotEmpty()
        }

    private fun isPlayerActionAllowed(
        action: A,
        actor: PlayerId,
        state: S,
    ): Boolean {
        return actor in players.map(Player::id) && spec.isPlayerAction(action) &&
            spec.isAllowed(action, actor, room.selfPlayerId, state)
    }

    private suspend fun snapshotFor(playerId: PlayerId): PlayerSnapshotPayload =
        spec.snapshotFor(controller.currentState(), playerId)

    private suspend fun recordRecoveryEvent(event: PeerEvent) {
        if (event !is PeerEvent.PeerLeft || event.playerId !in remotePlayers) return
        lifecycleMutex.withLock {
            if (!terminated && event.playerId !in retiredPlayers) recoveryCounter.advance()
        }
    }

    private suspend fun handleRoomLifecycle(lifecycle: RoomLifecycleState) {
        when (lifecycle) {
            RoomLifecycleState.Active -> resumeLifecyclePauseIfPossible()
            is RoomLifecycleState.Suspended,
            is RoomLifecycleState.Resuming -> {
                val action = spec.roomLifecycleAction(suspended = true, state = controller.currentState())
                if (action != null && applyLifecycleAction(action)) {
                    lifecycleMutex.withLock {
                        if (!terminated) pausedByAppLifecycle = true
                    }
                }
            }
            RoomLifecycleState.Expired,
            RoomLifecycleState.Closed -> Unit
        }
    }

    private suspend fun resumeLifecyclePauseIfPossible() {
        val shouldResume = lifecycleMutex.withLock {
            !terminated && pausedByAppLifecycle && offlinePlayers.isEmpty() &&
                room.lifecycle.value == RoomLifecycleState.Active
        }
        if (!shouldResume) return
        val action = spec.roomLifecycleAction(suspended = false, state = controller.currentState()) ?: return
        if (applyLifecycleAction(action)) {
            lifecycleMutex.withLock { pausedByAppLifecycle = false }
        }
    }

    private suspend fun handlePeerEvent(event: PeerEvent) {
        when (event) {
            is PeerEvent.PeerLeft -> handlePeerLeft(event.playerId)
            is PeerEvent.PeerReconnected -> handlePeerReconnected(event.playerId)
            is PeerEvent.AdmissionRequested,
            is PeerEvent.PeerJoined,
            PeerEvent.HostLost,
            PeerEvent.HostRestored,
            PeerEvent.SelfOffline,
            PeerEvent.SelfOnline -> Unit
        }
    }

    private suspend fun reconcileMembers(members: List<RoomMember>) {
        val connected = members.asSequence()
            .filter(RoomMember::connected)
            .map(RoomMember::playerId)
            .toSet()
        remotePlayers.forEach { playerId ->
            val (retired, transportOffline) = lifecycleMutex.withLock {
                (playerId in retiredPlayers) to (playerId in offlinePlayers)
            }
            if (retired) return@forEach
            when {
                playerId !in connected && !transportOffline -> handlePeerLeft(playerId)
                playerId in connected && transportOffline -> handlePeerReconnected(playerId)
            }
        }
    }

    private suspend fun handlePeerLeft(playerId: PlayerId) = recoveryTransitionMutex.withLock {
        if (playerId !in remotePlayers) return@withLock
        var interruptedRejoin: Job? = null
        val accepted = lifecycleMutex.withLock {
            if (terminated || playerId in retiredPlayers) {
                false
            } else {
                if (offlinePlayers.add(playerId)) recoveryCounter.advance()
                interruptedRejoin = rejoinJobs.remove(playerId)
                true
            }
        }
        if (!accepted) return@withLock
        interruptedRejoin?.cancel()

        applyLifecycleAction(spec.disconnectedAction(playerId))
        val state = controller.currentState()
        if (
            playerId in spec.disconnected(state) &&
            !spec.isAborted(state) &&
            !spec.isCompleted(state)
        ) {
            scheduleGraceExpiry(playerId)
        }
    }

    private suspend fun handlePeerReconnected(playerId: PlayerId) =
        recoveryTransitionMutex.withLock {
            if (playerId !in remotePlayers) return@withLock
            val mayRejoin = lifecycleMutex.withLock {
                !terminated &&
                    playerId !in retiredPlayers &&
                    playerId in offlinePlayers &&
                    rejoinJobs[playerId] == null
            }
            if (mayRejoin) scheduleRejoin(playerId)
        }

    private suspend fun scheduleGraceExpiry(playerId: PlayerId) {
        lateinit var graceJob: Job
        graceJob = bridgeScope.launch(start = CoroutineStart.LAZY) {
            delay(rejoinGraceMs)
            expireGrace(playerId, graceJob)
        }
        val installed = lifecycleMutex.withLock {
            if (terminated || playerId in retiredPlayers || graceJobs[playerId] != null) {
                false
            } else {
                graceJobs[playerId] = graceJob
                true
            }
        }
        if (installed) graceJob.start() else graceJob.cancel()
    }

    private suspend fun expireGrace(playerId: PlayerId, graceJob: Job) =
        recoveryTransitionMutex.withLock {
            var rejoinToCancel: Job? = null
            val ownsDeadline = lifecycleMutex.withLock {
                if (terminated || playerId in retiredPlayers || graceJobs[playerId] !== graceJob) {
                    false
                } else {
                    graceJobs.remove(playerId)
                    rejoinToCancel = rejoinJobs.remove(playerId)
                    true
                }
            }
            if (!ownsDeadline) return@withLock
            rejoinToCancel?.cancel()
            if (playerId !in spec.disconnected(controller.currentState())) return@withLock
            when (val policy = spec.disconnectedSeatPolicy) {
                is DisconnectedSeatPolicy.AbortOnGraceExpiry -> {
                    // Losing a required seat cannot remove its secret hand or turn a
                    // pending claim into another game. Publish an explicit terminal
                    // domain state, then close the authenticated session.
                    applyLifecycleAction(policy.abortAction)
                    terminate(SessionEndReason.Cancelled)
                }
                is DisconnectedSeatPolicy.ContinueWithout -> {
                    if (retireAndContinue(playerId, policy)) {
                        resumeLifecyclePauseIfPossible()
                    }
                }
            }
        }

    private suspend fun scheduleRejoin(playerId: PlayerId) {
        lateinit var rejoinJob: Job
        rejoinJob = bridgeScope.launch(start = CoroutineStart.LAZY) {
            try {
                while (ownsRejoinAttempt(playerId, rejoinJob)) {
                    val result = coordinator.resendStart(
                        playerId = playerId,
                        initialRetryMs = startRetryMs,
                        maxRetryMs = startMaxRetryMs,
                        readyDeadlineMs = startDeadlineMs,
                        commitAckDeadlineMs = startDeadlineMs,
                    )
                    if (result is Result.Success) {
                        completeRejoin(playerId, rejoinJob)
                        return@launch
                    }
                    delay(startMaxRetryMs)
                }
            } finally {
                lifecycleMutex.withLock {
                    if (rejoinJobs[playerId] === rejoinJob) rejoinJobs.remove(playerId)
                }
            }
        }
        val installed = lifecycleMutex.withLock {
            if (terminated || playerId in retiredPlayers || rejoinJobs[playerId] != null) {
                false
            } else {
                rejoinJobs[playerId] = rejoinJob
                true
            }
        }
        if (installed) rejoinJob.start() else rejoinJob.cancel()
    }

    private suspend fun ownsRejoinAttempt(playerId: PlayerId, job: Job): Boolean =
        lifecycleMutex.withLock {
            !terminated &&
                playerId !in retiredPlayers &&
                playerId in offlinePlayers &&
                rejoinJobs[playerId] === job
        }

    private suspend fun completeRejoin(playerId: PlayerId, rejoinJob: Job) =
        recoveryTransitionMutex.withLock {
            val ownsAttempt = lifecycleMutex.withLock {
                !terminated &&
                    playerId !in retiredPlayers &&
                    rejoinJobs[playerId] === rejoinJob &&
                    playerId in offlinePlayers
            }
            if (!ownsAttempt) return@withLock

            val wasGameplayDisconnected =
                playerId in spec.disconnected(controller.currentState())
            val changed = if (wasGameplayDisconnected) {
                applyLifecycleAction(spec.reconnectedAction(playerId))
            } else {
                false
            }
            if (
                wasGameplayDisconnected &&
                playerId in spec.disconnected(controller.currentState())
            ) {
                return@withLock
            }

            var graceToCancel: Job? = null
            val completed = lifecycleMutex.withLock {
                if (
                    terminated ||
                    playerId in retiredPlayers ||
                    rejoinJobs[playerId] !== rejoinJob ||
                    playerId !in offlinePlayers
                ) {
                    false
                } else {
                    offlinePlayers.remove(playerId)
                    graceToCancel = graceJobs.remove(playerId)
                    true
                }
            }
            if (!completed) return@withLock
            graceToCancel?.cancel()
            if (!changed) coordinator.publishState(incrementRevision = false)
            resumeLifecyclePauseIfPossible()
        }

    /** Atomically orders permanent seat revocation against reconnect recovery. */
    private suspend fun retireAndContinue(
        playerId: PlayerId,
        policy: DisconnectedSeatPolicy.ContinueWithout<S, A>,
    ): Boolean {
        if (!coordinator.awaitSessionStarted()) return false
        var retired = false
        var reducerInvariantFailed = false
        val mutation = coordinator.applyLifecycleMutation {
            val state = controller.currentState()
            if (playerId !in spec.disconnected(state) || !policy.canContinueWithout(state, playerId)) {
                return@applyLifecycleMutation false
            }
            when (room.retireDisconnectedMember(playerId)) {
                is Result.Failure -> false
                is Result.Success -> {
                    retired = true
                    when (val submission = controller.submit(policy.continueWithoutAction(playerId))) {
                        is Result.Success -> submission.data.stateChanged.also { changed ->
                            if (!changed) reducerInvariantFailed = true
                        }
                        is Result.Failure -> {
                            reducerInvariantFailed = true
                            false
                        }
                    }
                }
            }
        }
        if (retired && (reducerInvariantFailed || mutation != HostMutationResult.Applied)) {
            terminate(SessionEndReason.Cancelled)
            return false
        }
        val applied = mutation == HostMutationResult.Applied
        if (applied) {
            lifecycleMutex.withLock {
                retiredPlayers += playerId
                offlinePlayers.remove(playerId)
            }
        }
        return applied
    }

    private suspend fun applyLifecycleAction(action: A): Boolean {
        if (!coordinator.awaitSessionStarted()) return false
        var submission: Result<SubmissionReceipt, SubmitError>? = null
        val mutation = coordinator.applyLifecycleMutation {
            controller.submit(action).also { submission = it }
                .let { it is Result.Success && it.data.stateChanged }
        }
        return mutation == HostMutationResult.Applied && submission is Result.Success
    }

    companion object {
        const val REJOIN_GRACE_MS: Long = 120_000L
        const val HEARTBEAT_INTERVAL_MS: Long = 10_000L
        const val START_RETRY_MS: Long = 250L
        const val START_MAX_RETRY_MS: Long = 2_000L
        const val START_DEADLINE_MS: Long = 20_000L
    }
}
