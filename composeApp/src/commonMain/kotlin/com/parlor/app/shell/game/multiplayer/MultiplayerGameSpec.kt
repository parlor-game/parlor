package com.parlor.app.shell.game.multiplayer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.versioning.SemVer
import com.parlor.engine.action.GameAction
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.event.GameEvent
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import com.parlor.networking.protocol.HostMessage
import com.parlor.networking.room.LocalRoom
import com.parlor.sdk.multiplayer.DisconnectPresentationMode
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameContentIdentity
import com.parlor.sdk.multiplayer.GameLobbySelection
import com.parlor.sdk.multiplayer.GameReadinessPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.multiplayer.HostViewMode
import com.parlor.session.multidevice.PlayerSnapshotPayload

/** Only game-owned rules/codecs/UI vary. Room identity, admission, ordering and recovery do not. */
internal interface MultiplayerGameSpec<S : GameState, A : GameAction, E : GameEvent> {
    val definition: GameDefinition<S, A, E>
    val version: Int
    val supportedPlayerCounts: IntRange get() = definition.supportedPlayerCounts
    val modeId: ModeId
    val defaultCaseId: CaseId
    val disconnectedSeatPolicy: DisconnectedSeatPolicy<S, A>
    val hostViewMode: HostViewMode get() = HostViewMode.PrivateSeatOnly
    val disconnectPresentationMode: DisconnectPresentationMode get() = DisconnectPresentationMode.ReplaceTable
    val supportsRulePresets: Boolean get() = false
    val readinessPolicy: GameReadinessPolicy<S, A>? get() = null
    val hasPreLobbySetup: Boolean get() = false

    suspend fun initialHostState(config: SessionConfig): S = definition.createInitialState(config)
    suspend fun peerPlaceholderState(offer: GameStartOffer): S = definition.createInitialState(
        SessionConfig(offer.sessionId, offer.caseId, offer.modeId, offer.players, 0L),
    )
    suspend fun recordHostDeal(previous: S?, next: S): Boolean = true
    suspend fun resolveContentIdentity(settingsToken: CaseId): GameContentIdentity? = null
    suspend fun validateStartOffer(offer: GameStartOffer): Boolean =
        validRoster(offer.players) &&
            acceptsSettings(offer.caseId.raw, offer.players.size) &&
            offer.players.firstOrNull()?.id == offer.hostPlayerId &&
            offer.players.any { it.id == offer.selfPlayerId }

    suspend fun selectPartySettings(playerCount: Int, seed: Long): GameLobbySelection? = null

    fun acceptsSettings(caseId: String, players: Int): Boolean
    fun validRoster(players: List<Player>): Boolean
    fun isPlayerAction(action: A): Boolean
    fun isAllowed(action: A, actor: PlayerId, host: PlayerId, state: S): Boolean
    fun disconnected(state: S): Set<PlayerId>
    fun isAborted(state: S): Boolean
    fun isCompleted(state: S): Boolean = false
    fun partyMatchWinners(state: S): Set<PlayerId>? = null
    fun isRematch(action: A): Boolean = false
    fun disconnectedAction(id: PlayerId): A
    fun reconnectedAction(id: PlayerId): A
    fun startAction(seed: Long, state: S): A? = null
    fun nextAutomaticHostAction(state: S): A? = null
    fun roomLifecycleAction(suspended: Boolean, state: S): A? = null
    fun encodeAction(action: A): ByteArray
    fun decodeAction(bytes: ByteArray): A
    fun snapshotFor(state: S, id: PlayerId): PlayerSnapshotPayload
    fun decodePublic(bytes: ByteArray): S
    fun decodePlayer(public: S, bytes: ByteArray, id: PlayerId): S

    @Composable
    fun PreLobbySetup(
        initial: GameLobbySelection,
        onConfirm: (GameLobbySelection) -> Unit,
        onBack: () -> Unit,
        modifier: Modifier,
    ) = Unit

    @Composable
    fun Settings(caseId: CaseId, playerCount: Int, enabled: Boolean, onChange: (CaseId) -> Unit)

    /** Peers receive only their seated projection; hosts follow [hostViewMode]. */
    @Composable
    fun Table(
        state: S,
        self: PlayerId,
        isHost: Boolean,
        enabled: Boolean,
        privacyEpoch: Long,
        onAction: (A) -> Unit,
        onLeave: () -> Unit,
        modifier: Modifier,
        isForeground: Boolean = true,
        isConnected: Boolean = true,
        sessionId: String = "",
        isPartyMatch: Boolean = false,
    )
}

internal fun HostMessage.SessionStarting.toGameStartOffer(room: LocalRoom): GameStartOffer? {
    if (caseId.isBlank() || modeId.isBlank()) return null
    val rawVersion = caseVersion
    val rawDigest = caseDigest
    val contentIdentity = when {
        rawVersion == null && rawDigest == null -> null
        rawVersion != null && rawDigest != null -> {
            val parsedVersion = try {
                SemVer.parse(rawVersion)
            } catch (_: IllegalArgumentException) {
                return null
            }
            GameContentIdentity(caseVersion = parsedVersion, caseDigest = rawDigest)
        }
        else -> return null
    }
    return GameStartOffer(
        gameId = header.gameId,
        gameVersion = header.gameVersion,
        sessionId = header.sessionId,
        caseId = CaseId(caseId),
        modeId = ModeId(modeId),
        players = players,
        hostPlayerId = room.info.value.hostPlayerId,
        selfPlayerId = room.selfPlayerId,
        contentIdentity = contentIdentity,
    )
}

internal suspend fun <S : GameState, A : GameAction, E : GameEvent> MultiplayerGameSpec<S, A, E>.acceptsStart(
    offer: HostMessage.SessionStarting,
    room: LocalRoom,
): Boolean {
    if (offer.header.gameId != definition.id || offer.header.gameVersion != version) return false
    val modeValid = if (hasPreLobbySetup) {
        definition.supportedModes.any { mode -> mode.id.raw == offer.modeId }
    } else {
        offer.modeId == modeId.raw
    }
    if (!modeValid) return false
    val gameOffer = offer.toGameStartOffer(room) ?: return false
    return validateStartOffer(gameOffer)
}

internal fun <S : GameState, A : GameAction, E : GameEvent> MultiplayerGameSpec<S, A, E>.kind(role: String): String =
    "${definition.id.raw}/$role/v$version"
