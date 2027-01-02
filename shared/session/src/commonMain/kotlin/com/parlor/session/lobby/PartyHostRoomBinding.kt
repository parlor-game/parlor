package com.parlor.session.lobby

import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.result.Result
import com.parlor.networking.protocol.GameProtocolRef
import com.parlor.networking.protocol.HostMessage
import com.parlor.networking.protocol.PeerMessage
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.NetError
import com.parlor.networking.room.PeerEvent
import com.parlor.networking.room.RoomMember
import com.parlor.networking.room.SendTarget
import com.parlor.networking.security.SecureIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Owns the host party until an explicit party-level leave. Match rooms can come and go independently. */
internal class PartyHostRoomBinding(
    private val room: LocalRoom,
    initialGame: PartyGame,
    supportedGames: Set<GameProtocolRef>,
    parentScope: CoroutineScope,
    private val messageId: () -> String = SecureIds::id128,
    roomName: String? = null,
    restored: PartyLobby? = null,
) {
    private val admissions = checkNotNull(room.partyMatches)
    private val hostId = room.selfPlayerId

    init {
        require(room.isHost && room.info.value.partyId == admissions.partyId && room.info.value.hostPlayerId == hostId)
    }

    private val scope = CoroutineScope(parentScope.coroutineContext + Job(parentScope.coroutineContext[Job]))
    private val transactions = Mutex()
    private val outboxes = mutableMapOf<PlayerId, PartyPeerOutbox>()
    private val inFlightApprovals = mutableSetOf<PlayerId>()
    private var broadcastRevision = 0L
    private val host = PartyHostCoordinator(
        initial = restored ?: PartyLobby.open(
            admissions.partyId,
            PartySeat(RoomMember(hostId, room.info.value.hostDisplayName, connected = true), supportedGames),
            initialGame,
            roomName,
        ),
        matchAdmission = admissions,
        initialCursors = admissions.restoredCheckpoint?.cursors.orEmpty(),
    )
    private val inbox = PartyRoomInbox(admissions.partyId, hostId, true, room.incoming, scope)
    private var active: Pair<SessionId, PartyMatchRoom>? = null
    val state = host.state
    val pending = room.pendingAdmissions

    init {
        scope.launch {
            room.members.collect { synchronizeMembers() }
        }
        scope.launch {
            host.state.collect {
                publishState()
            }
        }
        scope.launch {
            room.peerEvents.collect { event ->
                when (event) {
                    is PeerEvent.PeerJoined -> publishState(event.playerId)
                    is PeerEvent.PeerReconnected -> publishState(event.playerId)
                    else -> Unit
                }
            }
        }
        scope.launch {
            inbox.controls.collect { message ->
                if (message is PeerMessage.PartySetReady) receiveReady(message)
            }
        }
    }

    suspend fun approve(player: PlayerId): Result<Unit, NetError> = transactions.withLock {
        if (reconcileMembers() == PartyRejection.StorageUnavailable) {
            return@withLock Result.Failure(NetError.SecureStorageUnavailable)
        }
        val current = state.value
        if (current.phase != PartyPhase.Lobby) return@withLock Result.Failure(NetError.SessionStarted)
        val request = pending.value.firstOrNull { it.playerId == player }
            ?: return@withLock Result.Failure(NetError.NotConnected)
        if (request.isRejoin) return@withLock room.approveAdmission(player)
        val remaining = current.playlist?.let { it.games.drop(it.results.size) }.orEmpty()
        if (remaining.any { it.protocol !in request.partySupportedGames }) {
            return@withLock Result.Failure(NetError.IncompatibleProtocol)
        }
        val observedIds = room.members.value.mapTo(mutableSetOf(), RoomMember::playerId)
        inFlightApprovals.retainAll { it !in observedIds }
        val reservedRemoteCount = (observedIds + inFlightApprovals - hostId - player).size
        val seatCountAfterApproval = reservedRemoteCount + HOST_AND_APPROVAL_SEATS
        if (
            seatCountAfterApproval > current.game.playerCounts.last ||
            remaining.any { seatCountAfterApproval > it.playerCounts.last }
        ) {
            return@withLock Result.Failure(NetError.RoomFull)
        }
        room.approveAdmission(player).also { outcome ->
            if (outcome is Result.Success) {
                if (room.members.value.none { it.playerId == player }) {
                    inFlightApprovals += player
                }
            } else {
                inFlightApprovals.remove(player)
            }
        }
    }

    suspend fun reject(player: PlayerId): Result<Unit, NetError> {
        transactions.withLock { inFlightApprovals.remove(player) }
        return room.rejectAdmission(player)
    }

    suspend fun prepareHosting(): Result<Unit, NetError> = when (val saved = host.saveCurrent()) {
        is Result.Failure -> saved
        is Result.Success -> admissions.activateRestoredHost()
    }

    suspend fun configurePlaylist(games: List<PartyGame>): Result<PartyLobby, PartyRejection> = transactions.withLock {
        if (!room.acceptsLocalGameCommands) return@withLock Result.Failure(PartyRejection.InvalidPhase)
        if (reconcileMembers() == PartyRejection.StorageUnavailable) {
            return@withLock Result.Failure(PartyRejection.StorageUnavailable)
        }
        host.configurePlaylist(games)
    }

    suspend fun selectGame(game: PartyGame): Result<PartyLobby, PartyRejection> = transactions.withLock {
        if (!room.acceptsLocalGameCommands) return@withLock Result.Failure(PartyRejection.InvalidPhase)
        if (reconcileMembers() == PartyRejection.StorageUnavailable) {
            return@withLock Result.Failure(PartyRejection.StorageUnavailable)
        }
        host.selectGame(game)
    }

    suspend fun prepareMatch(): Result<PartyMatchRoom, PartyRejection> {
        val preparedOutcome = transactions.withLock {
            if (!room.acceptsLocalGameCommands) return@withLock Result.Failure(PartyRejection.InvalidPhase)
            if (reconcileMembers() == PartyRejection.StorageUnavailable) {
                return@withLock Result.Failure(PartyRejection.StorageUnavailable)
            }
            when (val prepared = host.prepareMatch()) {
                is Result.Failure -> prepared
                is Result.Success -> when (val attached = attachMatch(prepared.data)) {
                    is Result.Failure -> attached
                    is Result.Success -> {
                        broadcastRevision = state.value.revision
                        val waiters = enqueueBroadcastSnapshotsLocked(onePlayer = null, awaitDelivery = true)
                        Result.Success(attached.data to waiters)
                    }
                }
            }
        }
        return when (preparedOutcome) {
            is Result.Failure -> preparedOutcome
            is Result.Success -> {
                // Peers need the scoped roster before the game runtime sends its first start offer.
                preparedOutcome.data.second.awaitAll()
                Result.Success(preparedOutcome.data.first)
            }
        }
    }

    suspend fun commitMatch(match: SessionId): Result<PartyLobby, PartyRejection> = transactions.withLock {
        if (active?.first != match) return@withLock Result.Failure(PartyRejection.StaleMatch)
        if (reconcileMembers() == PartyRejection.StorageUnavailable) {
            return@withLock Result.Failure(PartyRejection.StorageUnavailable)
        }
        host.commitMatch(match)
    }

    suspend fun returnToLobby(
        match: SessionId, completed: Boolean = false, winners: Set<PlayerId>? = null,
    ): Result<PartyLobby, PartyRejection> = transactions.withLock {
        if (active?.first != match) return@withLock Result.Failure(PartyRejection.StaleMatch)
        withContext(NonCancellable) {
            host.returnToLobby(match, completed, winners).also { result ->
                if (result is Result.Success) {
                    active?.second?.leave()
                    active = null
                }
            }
        }
    }

    suspend fun leave(): Result<Unit, NetError> = transactions.withLock {
        withContext(NonCancellable) {
            closeOutboxesLocked()
            if (state.value.phase != PartyPhase.Ended) {
                val discarded = admissions.discardCheckpoint()
                if (discarded is Result.Failure) return@withContext discarded
                host.close()
                publishTerminal()
            }
            room.finalLeave().also { result ->
                if (result is Result.Success) {
                    active?.second?.leave()
                    active = null
                    inFlightApprovals.clear()
                    inbox.close()
                    scope.cancel()
                }
            }
        }
    }

    private suspend fun publishTerminal() {
        // A reachable peer can revoke its credential immediately. When delivery
        // is impossible the transport's existing bounded rejoin expiry owns cleanup.
        val recipients = connectedRemoteRecipients()
        val changes = host.snapshotsFor(recipients, messageId)
        withTimeoutOrNull(TERMINAL_DELIVERY_MS) {
            coroutineScope {
                changes.forEach { (recipient, message) ->
                    launch { room.send(SendTarget.Direct(recipient), message) }
                }
            }
        }
    }

    private suspend fun attachMatch(prepared: PartyLobby): Result<PartyMatchRoom, PartyRejection> =
        withContext(NonCancellable) {
            val match = (prepared.phase as PartyPhase.Starting).match
            val matchRoom = PartyMatchRoom.attach(room, match, inbox, scope, prepared.seats.values.map(PartySeat::member))
            if (matchRoom == null) {
                host.returnToLobby(match.id)
                Result.Failure(PartyRejection.InvalidPhase)
            } else {
                active = match.id to matchRoom
                Result.Success(matchRoom)
            }
        }

    private suspend fun synchronizeMembers() {
        transactions.withLock { reconcileMembers() }
    }

    /** Only the transport's confirmed authenticated seats can become party members. */
    private suspend fun reconcileMembers(): PartyRejection? {
        val observed = room.members.value.associateBy(RoomMember::playerId)
        if (state.value.phase != PartyPhase.Lobby) {
            inFlightApprovals.clear()
        } else {
            inFlightApprovals.retainAll { it !in observed }
        }
        var storageFailure: PartyRejection? = null
        for ((player, seat) in state.value.seats) {
            if (player == hostId) continue
            val current = observed[player]
            val outcome = when {
                current == null -> {
                    closeOutboxLocked(player)
                    host.removeSeat(player)
                }
                current.connected != seat.member.connected -> {
                    if (!current.connected) closeOutboxLocked(player)
                    host.presence(player, current.connected)
                }
                else -> null
            }
            if (outcome is Result.Failure && outcome.error == PartyRejection.StorageUnavailable) {
                storageFailure = PartyRejection.StorageUnavailable
            }
        }
        for (member in observed.values) {
            if (member.playerId == hostId || member.playerId in state.value.seats) continue
            val seat = member.toValidatedPartySeat() ?: continue
            val outcome = host.admit(seat)
            if (outcome is Result.Failure && outcome.error == PartyRejection.StorageUnavailable) {
                storageFailure = PartyRejection.StorageUnavailable
            }
        }
        return storageFailure
    }

    private suspend fun receiveReady(message: PeerMessage.PartySetReady) {
        transactions.withLock {
            reconcileMembers()
            if (!room.acceptsRemoteGameCommands) return@withLock
            val receipt = host.handleReady(message.actor, message, messageId())
            val outbox = outboxForLocked(message.actor)
            outbox.enqueueReceipt(receipt)
            // A rejected command can consume a client sequence without changing the lobby revision.
            host.snapshotFor(message.actor, messageId())?.let { snapshot ->
                outbox.enqueueSnapshot(snapshot)
            }
        }
    }

    private suspend fun publishState(onePlayer: PlayerId? = null) {
        transactions.withLock {
            val current = state.value.revision
            if (onePlayer == null && current <= broadcastRevision) return@withLock
            enqueueBroadcastSnapshotsLocked(onePlayer, awaitDelivery = false)
            if (onePlayer == null) broadcastRevision = current
        }
    }

    private suspend fun enqueueBroadcastSnapshotsLocked(
        onePlayer: PlayerId?,
        awaitDelivery: Boolean,
    ): List<CompletableDeferred<Boolean>> {
        val recipients = connectedRemoteRecipients(onePlayer)
        if (recipients.isEmpty()) return emptyList()
        val snapshots = host.snapshotsFor(recipients, messageId)
        val waiters = mutableListOf<CompletableDeferred<Boolean>>()
        for ((recipient, snapshot) in snapshots) {
            val waiter = if (awaitDelivery) CompletableDeferred<Boolean>() else null
            outboxForLocked(recipient).enqueueSnapshot(snapshot, waiter)
            if (waiter != null) waiters += waiter
        }
        return waiters
    }

    private fun connectedRemoteRecipients(onePlayer: PlayerId? = null): List<PlayerId> =
        state.value.seats.values.mapNotNull { seat ->
            val recipient = seat.member.playerId
            if (recipient == hostId || !seat.member.connected || (onePlayer != null && onePlayer != recipient)) {
                null
            } else {
                recipient
            }
        }

    private fun outboxForLocked(playerId: PlayerId): PartyPeerOutbox =
        outboxes.getOrPut(playerId) { PartyPeerOutbox(playerId, room, scope, CONTROL_DELIVERY_MS) }

    private suspend fun closeOutboxLocked(playerId: PlayerId) {
        outboxes.remove(playerId)?.close()
    }

    private suspend fun closeOutboxesLocked() {
        val current = outboxes.values.toList()
        outboxes.clear()
        current.forEach { it.close() }
    }

    private fun RoomMember.toValidatedPartySeat(): PartySeat? {
        val capabilities = partySupportedGames.toSet()
        val valid = capabilities.isNotEmpty() &&
            capabilities.size <= PartySeat.MAX_CAPABILITIES &&
            capabilities.all(GameProtocolRef::isValid) &&
            capabilities.map(GameProtocolRef::gameId).distinct().size == capabilities.size
        return if (valid) PartySeat(this, capabilities) else null
    }

    private companion object {
        const val HOST_AND_APPROVAL_SEATS = 2
        const val TERMINAL_DELIVERY_MS = 1_500L
        const val CONTROL_DELIVERY_MS = 2_000L
    }
}

/**
 * Isolated per-peer outbound lane for party lobby control traffic.
 *
 * Readiness receipts are FIFO-bounded while lobby snapshots are conflated to
 * the newest revision, preventing one stalled peer from delaying lobby updates,
 * readiness acknowledgements, or host leave for other party members.
 */
private class PartyPeerOutbox(
    private val playerId: PlayerId,
    private val room: LocalRoom,
    scope: CoroutineScope,
    private val sendTimeoutMs: Long,
) {
    private class PendingSnapshot(
        val message: HostMessage.PartySnapshot,
        val waiters: MutableList<CompletableDeferred<Boolean>>,
    )

    private sealed interface OutboundItem {
        data class Receipt(val message: HostMessage.PartyCommandResult) : OutboundItem
        data class Snapshot(val pending: PendingSnapshot) : OutboundItem
    }

    private val lock = Mutex()
    private val wakeUp = Channel<Unit>(Channel.CONFLATED)
    private val receipts = ArrayDeque<HostMessage.PartyCommandResult>()
    private var latestSnapshot: PendingSnapshot? = null
    private var closed = false

    private val worker: Job = scope.launch {
        for (ignored in wakeUp) {
            while (true) {
                val item = lock.withLock { takeNextLocked() } ?: break
                deliver(item)
            }
        }
    }

    suspend fun enqueueReceipt(receipt: HostMessage.PartyCommandResult) = lock.withLock {
        if (closed || !worker.isActive) return@withLock
        if (receipts.size >= MAX_RECEIPTS) receipts.removeFirst()
        receipts.addLast(receipt)
        wakeUp.trySend(Unit)
    }

    suspend fun enqueueSnapshot(
        snapshot: HostMessage.PartySnapshot,
        waiter: CompletableDeferred<Boolean>? = null,
    ) = lock.withLock {
        if (closed || !worker.isActive) {
            waiter?.complete(false)
            return@withLock
        }
        val mergedWaiters = latestSnapshot?.waiters ?: mutableListOf()
        if (waiter != null) mergedWaiters += waiter
        latestSnapshot = PendingSnapshot(snapshot, mergedWaiters)
        wakeUp.trySend(Unit)
    }

    suspend fun close() {
        val orphanedWaiters = lock.withLock {
            closed = true
            receipts.clear()
            val waiters = latestSnapshot?.waiters.orEmpty().toList()
            latestSnapshot = null
            wakeUp.close()
            waiters
        }
        orphanedWaiters.forEach { it.complete(false) }
        withContext(NonCancellable) {
            worker.cancelAndJoin()
        }
    }

    private fun takeNextLocked(): OutboundItem? {
        if (closed) return null
        if (receipts.isNotEmpty()) {
            return OutboundItem.Receipt(receipts.removeFirst())
        }
        val snapshot = latestSnapshot ?: return null
        latestSnapshot = null
        return OutboundItem.Snapshot(snapshot)
    }

    private suspend fun deliver(item: OutboundItem) {
        when (item) {
            is OutboundItem.Receipt -> sendBounded(item.message)
            is OutboundItem.Snapshot -> {
                var succeeded = false
                try {
                    succeeded = sendBounded(item.pending.message)
                } finally {
                    item.pending.waiters.forEach { it.complete(succeeded) }
                }
            }
        }
    }

    private suspend fun sendBounded(message: HostMessage): Boolean =
        withTimeoutOrNull(sendTimeoutMs) {
            try {
                room.send(SendTarget.Direct(playerId), message) is Result.Success
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                false
            }
        } == true

    private companion object {
        const val MAX_RECEIPTS = 16
    }
}
