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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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

    private val allPlayerIds: Set<PlayerId> = players.mapTo(HashSet()) { it.id }
    private val remotePlayers = allPlayerIds - room.selfPlayerId
    private val lifecycleMutex = Mutex()

    /** Serializes topology callbacks with grace expiry and completed rejoins. */
    private val recoveryTransitionMutex = Mutex()

    /** Serializes room lifecycle pause/resume transitions against state mutations. */
    private val roomLifecycleMutex = Mutex()
    private val closeMutex = Mutex()
    private val graceJobs = mutableMapOf<PlayerId, Job>()
    private val rejoinJobs = mutableMapOf<PlayerId, Job>()
    private val graceGeneration = mutableMapOf<PlayerId, Long>()
    private val rejoinGeneration = mutableMapOf<PlayerId, Long>()

    /** Transport-offline seats, including eliminated seated participants. */
    private val offlinePlayers = mutableSetOf<PlayerId>()

    /** Permanently retired seats under a ContinueWithout policy. */
    private val retiredPlayers = mutableSetOf<PlayerId>()
    private var pausedByAppLifecycle = false
    private var terminated = false
    private val _readyForAutomaticHostActions = MutableStateFlow(true)
    val readyForAutomaticHostActions: StateFlow<Boolean> = _readyForAutomaticHostActions.asStateFlow()
    private val continueInFlight = MutableStateFlow<Set<PlayerId>>(emptySet())
    val continueWithoutInFlight: StateFlow<Set<PlayerId>> = continueInFlight.asStateFlow()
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
     * Requests retiring a disconnected seat on the process-retained [bridgeScope],
     * deduplicated per seat while a request is already in flight.
     */
    fun requestContinueWithout(playerId: PlayerId) {
        if (spec.disconnectedSeatPolicy !is DisconnectedSeatPolicy.ContinueWithout) return
        if (playerId !in remotePlayers) return
        var claimed = false
        continueInFlight.update { current ->
            if (playerId in current) {
                claimed = false
                current
            } else {
                claimed = true
                current + playerId
            }
        }
        if (!claimed) return
        val job = bridgeScope.launch {
            continueWithout(playerId)
        }
        job.invokeOnCompletion {
            continueInFlight.update { it - playerId }
        }
    }

    /**
     * Permanently retires a disconnected seat when the game's policy is
     * [DisconnectedSeatPolicy.ContinueWithout], before the grace timer expires.
     */
    suspend fun continueWithout(playerId: PlayerId): Boolean {
        val policy = when (val candidate = spec.disconnectedSeatPolicy) {
            is DisconnectedSeatPolicy.ContinueWithout -> candidate
            is DisconnectedSeatPolicy.AbortOnGraceExpiry -> return false
        }
        if (playerId !in remotePlayers) return false
        val changed = recoveryTransitionMutex.withLock {
            val jobsToCancel = lifecycleMutex.withLock {
                if (terminated || playerId in retiredPlayers) {
                    null
                } else {
                    bumpGraceGenerationLocked(playerId)
                    bumpRejoinGenerationLocked(playerId)
                    listOfNotNull(
                        graceJobs.remove(playerId),
                        rejoinJobs.remove(playerId),
                    )
                }
            } ?: return@withLock false
            jobsToCancel.forEach { it.cancel() }
            val applied = retireAndContinue(playerId, policy.continueWithoutAction)
            if (!applied) rearmOfflineRecoveryIfNeeded(playerId)
            applied
        }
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
                    updateReadyForAutomaticHostActionsLocked()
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
                updateReadyForAutomaticHostActionsLocked()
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
        return actor in allPlayerIds && spec.isPlayerAction(action) &&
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
            RoomLifecycleState.Active,
            is RoomLifecycleState.Suspended,
            is RoomLifecycleState.Resuming -> syncRoomLifecyclePause()
            RoomLifecycleState.Expired,
            RoomLifecycleState.Closed -> Unit
        }
    }

    private suspend fun resumeLifecyclePauseIfPossible() {
        syncRoomLifecyclePause()
    }

    private suspend fun syncRoomLifecyclePause() = roomLifecycleMutex.withLock {
        when (room.lifecycle.value) {
            RoomLifecycleState.Active -> resumeFromRoomLifecycle()
            is RoomLifecycleState.Suspended,
            is RoomLifecycleState.Resuming -> suspendByRoomLifecycle()
            RoomLifecycleState.Expired,
            RoomLifecycleState.Closed -> Unit
        }
    }

    private suspend fun suspendByRoomLifecycle() {
        val activeSession = lifecycleMutex.withLock { !terminated }
        if (!activeSession || !coordinator.awaitSessionStarted()) return
        coordinator.applyLifecycleMutation {
            val stillSuspended = room.lifecycle.value is RoomLifecycleState.Suspended ||
                room.lifecycle.value is RoomLifecycleState.Resuming
            val stillOpen = lifecycleMutex.withLock { !terminated }
            if (!stillSuspended || !stillOpen) return@applyLifecycleMutation false
            val action = spec.roomLifecycleAction(suspended = true, state = controller.currentState())
                ?: return@applyLifecycleMutation false
            val submission = controller.submit(action)
            val changed = submission is Result.Success && submission.data.stateChanged
            if (changed) {
                withContext(NonCancellable) {
                    lifecycleMutex.withLock {
                        if (!terminated) pausedByAppLifecycle = true
                    }
                }
            }
            changed
        }
    }

    private suspend fun resumeFromRoomLifecycle() {
        val shouldResume = lifecycleMutex.withLock {
            !terminated && pausedByAppLifecycle && offlinePlayers.isEmpty()
        }
        if (!shouldResume || !coordinator.awaitSessionStarted()) return
        coordinator.applyLifecycleMutation {
            val stillActive = room.lifecycle.value == RoomLifecycleState.Active
            val canResume = lifecycleMutex.withLock {
                !terminated && pausedByAppLifecycle && offlinePlayers.isEmpty()
            }
            if (!stillActive || !canResume) return@applyLifecycleMutation false
            val action = spec.roomLifecycleAction(suspended = false, state = controller.currentState())
                ?: return@applyLifecycleMutation false
            val submission = controller.submit(action)
            val changed = submission is Result.Success && submission.data.stateChanged
            if (changed) {
                withContext(NonCancellable) {
                    lifecycleMutex.withLock { pausedByAppLifecycle = false }
                }
            }
            changed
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
                if (offlinePlayers.add(playerId)) {
                    recoveryCounter.advance()
                    updateReadyForAutomaticHostActionsLocked()
                }
                interruptedRejoin = rejoinJobs.remove(playerId)
                if (interruptedRejoin != null) bumpRejoinGenerationLocked(playerId)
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
        var generation = 0L
        graceJob = bridgeScope.launch(start = CoroutineStart.LAZY) {
            delay(rejoinGraceMs)
            expireGrace(playerId, graceJob, generation)
        }
        val installed = lifecycleMutex.withLock {
            if (terminated || playerId in retiredPlayers || graceJobs[playerId] != null) {
                false
            } else {
                generation = bumpGraceGenerationLocked(playerId)
                graceJobs[playerId] = graceJob
                true
            }
        }
        if (installed) graceJob.start() else graceJob.cancel()
    }

    private suspend fun expireGrace(playerId: PlayerId, graceJob: Job, generation: Long) {
        val shouldResumeLifecycle = recoveryTransitionMutex.withLock {
            var rejoinToCancel: Job? = null
            val ownsDeadline = lifecycleMutex.withLock {
                if (
                    terminated ||
                    playerId in retiredPlayers ||
                    graceJobs[playerId] !== graceJob ||
                    graceGeneration[playerId] != generation
                ) {
                    false
                } else {
                    graceJobs.remove(playerId)
                    rejoinToCancel = rejoinJobs.remove(playerId)
                    bumpGraceGenerationLocked(playerId)
                    bumpRejoinGenerationLocked(playerId)
                    true
                }
            }
            if (!ownsDeadline) return@withLock false
            rejoinToCancel?.cancel()
            if (playerId !in spec.disconnected(controller.currentState())) return@withLock false
            when (val policy = spec.disconnectedSeatPolicy) {
                is DisconnectedSeatPolicy.AbortOnGraceExpiry -> {
                    // Losing a required seat cannot remove its secret hand or turn a
                    // pending claim into another game. Publish an explicit terminal
                    // domain state, then close the authenticated session.
                    applyLifecycleAction(policy.abortAction)
                    terminate(SessionEndReason.Cancelled)
                    false
                }
                is DisconnectedSeatPolicy.ContinueWithout -> {
                    val applied = retireAndContinue(playerId, policy.continueWithoutAction)
                    if (!applied) rearmOfflineRecoveryIfNeeded(playerId)
                    applied
                }
            }
        }
        if (shouldResumeLifecycle) resumeLifecyclePauseIfPossible()
    }

    private suspend fun scheduleRejoin(playerId: PlayerId) {
        lateinit var rejoinJob: Job
        var generation = 0L
        rejoinJob = bridgeScope.launch(start = CoroutineStart.LAZY) {
            try {
                while (ownsRejoinAttempt(playerId, rejoinJob, generation)) {
                    val result = coordinator.resendStart(
                        playerId = playerId,
                        initialRetryMs = startRetryMs,
                        maxRetryMs = startMaxRetryMs,
                        readyDeadlineMs = startDeadlineMs,
                        commitAckDeadlineMs = startDeadlineMs,
                    )
                    if (result is Result.Success && completeRejoin(playerId, rejoinJob, generation)) {
                        return@launch
                    }
                    if (ownsRejoinAttempt(playerId, rejoinJob, generation)) {
                        delay(startMaxRetryMs)
                    }
                }
            } finally {
                withContext(NonCancellable) {
                    lifecycleMutex.withLock {
                        if (rejoinJobs[playerId] === rejoinJob) rejoinJobs.remove(playerId)
                    }
                }
            }
        }
        val installed = lifecycleMutex.withLock {
            if (terminated || playerId in retiredPlayers || rejoinJobs[playerId] != null) {
                false
            } else {
                generation = bumpRejoinGenerationLocked(playerId)
                rejoinJobs[playerId] = rejoinJob
                true
            }
        }
        if (installed) rejoinJob.start() else rejoinJob.cancel()
    }

    private suspend fun ownsRejoinAttempt(playerId: PlayerId, job: Job, generation: Long): Boolean =
        lifecycleMutex.withLock {
            !terminated &&
                playerId !in retiredPlayers &&
                playerId in offlinePlayers &&
                rejoinJobs[playerId] === job &&
                rejoinGeneration[playerId] == generation
        }

    private suspend fun completeRejoin(playerId: PlayerId, rejoinJob: Job, generation: Long): Boolean {
        val completed = recoveryTransitionMutex.withLock {
            val ownsAttempt = ownsRejoinAttempt(playerId, rejoinJob, generation)
            if (!ownsAttempt) return@withLock false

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
                return@withLock false
            }

            var graceToCancel: Job? = null
            val finalized = lifecycleMutex.withLock {
                if (
                    terminated ||
                    playerId in retiredPlayers ||
                    rejoinJobs[playerId] !== rejoinJob ||
                    rejoinGeneration[playerId] != generation ||
                    playerId !in offlinePlayers
                ) {
                    false
                } else {
                    offlinePlayers.remove(playerId)
                    graceToCancel = graceJobs.remove(playerId)
                    bumpGraceGenerationLocked(playerId)
                    bumpRejoinGenerationLocked(playerId)
                    updateReadyForAutomaticHostActionsLocked()
                    true
                }
            }
            if (!finalized) return@withLock false
            graceToCancel?.cancel()
            if (!changed) coordinator.publishState(incrementRevision = false)
            true
        }
        if (completed) resumeLifecyclePauseIfPossible()
        return completed
    }

    private suspend fun rearmOfflineRecoveryIfNeeded(playerId: PlayerId) {
        val stillOffline = lifecycleMutex.withLock {
            !terminated && playerId !in retiredPlayers && playerId in offlinePlayers
        }
        if (!stillOffline) return
        if (room.members.value.any { it.playerId == playerId && it.connected }) {
            scheduleRejoin(playerId)
        } else {
            scheduleGraceExpiry(playerId)
        }
    }

    /** Atomically orders permanent seat revocation against reconnect recovery. */
    private suspend fun retireAndContinue(
        playerId: PlayerId,
        continueAction: (PlayerId) -> A,
    ): Boolean {
        if (!coordinator.awaitSessionStarted()) return false
        var retired = false
        var reducerInvariantFailed = false
        val mutation = coordinator.applyLifecycleMutation {
            val state = controller.currentState()
            if (playerId !in spec.disconnected(state) || !spec.disconnectedSeatPolicy.canContinue(state, playerId)) {
                return@applyLifecycleMutation false
            }
            if (room.retireDisconnectedMember(playerId) is Result.Failure) {
                return@applyLifecycleMutation false
            }
            retired = true
            val changed = commitContinueWithout(playerId, continueAction)
            if (!changed) reducerInvariantFailed = true
            changed
        }
        if (retired && (reducerInvariantFailed || mutation != HostMutationResult.Applied)) {
            terminate(SessionEndReason.Cancelled)
            return false
        }
        return mutation == HostMutationResult.Applied
    }

    private suspend fun commitContinueWithout(
        playerId: PlayerId,
        continueAction: (PlayerId) -> A,
    ): Boolean {
        val submission = controller.submit(continueAction(playerId))
        val changed = submission is Result.Success && submission.data.stateChanged
        if (changed) {
            withContext(NonCancellable) {
                lifecycleMutex.withLock {
                    retiredPlayers += playerId
                    offlinePlayers.remove(playerId)
                    updateReadyForAutomaticHostActionsLocked()
                }
            }
        }
        return changed
    }

    private fun updateReadyForAutomaticHostActionsLocked() {
        _readyForAutomaticHostActions.value = !terminated && offlinePlayers.isEmpty()
    }

    private fun bumpGraceGenerationLocked(playerId: PlayerId): Long {
        val next = (graceGeneration[playerId] ?: 0L) + 1L
        graceGeneration[playerId] = next
        return next
    }

    private fun bumpRejoinGenerationLocked(playerId: PlayerId): Long {
        val next = (rejoinGeneration[playerId] ?: 0L) + 1L
        rejoinGeneration[playerId] = next
        return next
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
