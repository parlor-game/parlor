package com.parlor.app.shell.game.multiplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import com.parlor.app.resources.Res
import com.parlor.app.resources.room_game_error
import com.parlor.app.resources.room_game_starting
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.state.GameState
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.networking.room.NetError
import com.parlor.sdk.multiplayer.GameLobbySelection
import com.parlor.session.multidevice.ProcessMultiplayerSession
import com.parlor.session.multidevice.RetainedValueResult
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource

/** Uses the registered game's real start barrier and seated projection on an already scoped match. */
@Composable
internal fun <S : GameState, A : GameAction, E : GameEvent> PartyMatchContent(
    spec: MultiplayerGameSpec<S, A, E>,
    session: ProcessMultiplayerSession,
    onEndHostMatch: (SessionEndReason) -> Unit,
    onReturnToParty: () -> Unit,
    onStarted: suspend () -> Unit,
    modifier: Modifier,
    busy: Boolean = false,
) {
    val protocol = checkNotNull(session.room.matchProtocol)
    require(protocol.gameId == spec.definition.id && protocol.gameVersion == spec.version)
    if (session.room.isHost) {
        PartyHostMatchContent(spec, session, onEndHostMatch, onStarted, busy, modifier)
    } else {
        PartyPeerMatchContent(spec, session, onReturnToParty, busy, modifier)
    }
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> PartyHostMatchContent(
    spec: MultiplayerGameSpec<S, A, E>,
    session: ProcessMultiplayerSession,
    onEndHostMatch: (SessionEndReason) -> Unit,
    onStarted: suspend () -> Unit,
    busy: Boolean,
    modifier: Modifier,
) {
    val roster = checkNotNull(session.frozenRoster.value)
    val cancel = { onEndHostMatch(SessionEndReason.Cancelled) }
    val explicitSelection = session.route.contentId?.takeIf(String::isNotBlank)?.let { contentId ->
        GameLobbySelection(
            settingsToken = CaseId(contentId),
            modeId = session.route.modeId?.takeIf(String::isNotBlank)?.let(::ModeId) ?: spec.modeId,
        )
    }
    val selectionLookup by produceState<RetainedValueResult<*>?>(null, session, explicitSelection) {
        val kind = spec.kind("party-selection")
        if (session.checkpoint.value != null) {
            value = session.getOrCreateCheckpoint(kind) { error("Party selection already installed") }
            return@produceState
        }
        value = try {
            val resolved = explicitSelection
                ?: spec.selectPartySettings(roster.size + 1, checkNotNull(session.hostSeed))
                ?: GameLobbySelection(spec.defaultCaseId, spec.modeId)
            session.getOrCreateCheckpoint(kind) { GamePartySelectionCheckpoint(kind, resolved) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            RetainedValueResult.CreationFailed(NetError.TransportFailure("party settings selection failed"))
        }
    }
    val selection = ((selectionLookup as? RetainedValueResult.Ready<*>)?.value as? GamePartySelectionCheckpoint)
        ?.selection
    when {
        selectionLookup == null -> RoomGameStatus(stringResource(Res.string.room_game_starting), cancel, modifier)
        selection == null || !spec.acceptsSettings(selection.settingsToken.raw, roster.size + 1) ->
            RoomGameStatus(stringResource(Res.string.room_game_error), cancel, modifier)
        else -> HostedGamePanel(
            spec = spec,
            session = session,
            roster = roster,
            caseId = selection.settingsToken,
            onLeave = cancel,
            onNewRoom = cancel,
            busy = busy,
            modifier = modifier,
            onStarted = onStarted,
            onCompleted = { onEndHostMatch(SessionEndReason.Completed) },
            modeId = selection.modeId,
            isPartyMatch = true,
        )
    }
}

@Composable
private fun <S : GameState, A : GameAction, E : GameEvent> PartyPeerMatchContent(
    spec: MultiplayerGameSpec<S, A, E>,
    session: ProcessMultiplayerSession,
    onExit: () -> Unit,
    busy: Boolean,
    modifier: Modifier,
) {
    val lookup by produceState<RetainedValueResult<*>?>(null, session) {
        value = session.getOrCreateCheckpoint(spec.kind("party-start")) {
            GamePeerStartCheckpoint(spec.kind("party-start"))
        }
    }
    val checkpoint = (lookup as? RetainedValueResult.Ready<*>)?.value as? GamePeerStartCheckpoint
    if (checkpoint == null) {
        RoomGameStatus(
            stringResource(if (lookup == null) Res.string.room_game_starting else Res.string.room_game_error),
            onExit,
            modifier,
        )
        return
    }
    LaunchedEffect(session, checkpoint) { checkpoint.start(spec, session, owner = null) }
    val start by checkpoint.state.collectAsState()
    when (val state = start) {
        GameStartState.Waiting -> RoomGameStatus(stringResource(Res.string.room_game_starting), onExit, modifier)
        is GameStartState.Failed -> RoomGameStatus(
            stringResource(Res.string.room_game_error),
            onExit,
            modifier,
            body = roomGameError(state.error),
        )
        is GameStartState.Started -> PeerGamePanel(
            spec,
            session,
            state.value,
            onExit,
            onExit,
            busy,
            modifier,
            isPartyMatch = true,
        )
    }
}
