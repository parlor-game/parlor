package com.parlor.sdk.multiplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.core.versioning.SemVer
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.rules.RosterPolicy

/** Optional content version and digest included in a multiplayer start offer. */
data class GameContentIdentity(
    val caseVersion: SemVer,
    val caseDigest: String,
)

/** Host-signed start offer delivered to peers before entering the game table. */
data class GameStartOffer(
    val gameId: GameId,
    val gameVersion: Int,
    val sessionId: SessionId,
    val caseId: CaseId,
    val modeId: ModeId,
    val players: List<Player>,
    val hostPlayerId: PlayerId,
    val selfPlayerId: PlayerId,
    val contentIdentity: GameContentIdentity? = null,
)

/** Settings and mode pair selected before or inside a multiplayer lobby. */
data class GameLobbySelection(
    val settingsToken: CaseId,
    val modeId: ModeId,
)

/** Policy invoked by the host shell when a disconnected player's grace window expires. */
sealed interface DisconnectedSeatPolicy<in S : GameState, A : GameAction> {
    fun canContinue(state: S, playerId: PlayerId): Boolean = false

    data class AbortOnGraceExpiry<A : GameAction>(
        val abortAction: A,
    ) : DisconnectedSeatPolicy<GameState, A>

    data class ContinueWithout<S : GameState, A : GameAction>(
        val continueWithoutAction: (PlayerId) -> A,
        val canContinueWithout: (S, PlayerId) -> Boolean = { _, _ -> true },
    ) : DisconnectedSeatPolicy<S, A> {
        override fun canContinue(state: S, playerId: PlayerId): Boolean =
            canContinueWithout(state, playerId)
    }
}

/** Barrier requiring explicit acknowledgments from [requiredPlayers] before advancing. */
data class GamePendingAck(
    val id: String,
    val requiredPlayers: Set<PlayerId>,
    val autoInLocalMode: Boolean = true,
)

/** Optional synchronization policy for phases that wait on player acknowledgments. */
interface GameReadinessPolicy<S : GameState, A : GameAction> {
    fun pendingAck(state: S): GamePendingAck?
    fun ackAction(playerId: PlayerId, ack: GamePendingAck): A
    fun isGatedAction(state: S, action: A): Boolean = true
}

/** Controls whether the host device renders only its seated projection or the host projection. */
enum class HostViewMode {
    PrivateSeatOnly,
    HostProjection,
}

/** Controls how disconnected seats are surfaced on the multiplayer table. */
enum class DisconnectPresentationMode {
    ReplaceTable,
    OverlayWithContinueWithout,
}

/** Live multiplayer session state and callbacks passed to [MultiplayerGameFeature.Table]. */
@Stable
data class MultiplayerTableSession<S : GameState, A : GameAction>(
    val state: S,
    val selfPlayerId: PlayerId,
    val isHost: Boolean,
    val enabled: Boolean,
    val privacyEpoch: Long,
    val isForeground: Boolean,
    val isConnected: Boolean,
    val sessionId: String,
    val onAction: (A) -> Unit,
    val onLeave: () -> Unit,
    val host: SdkHostServices,
    val isPartyMatch: Boolean = false,
) {
    override fun toString(): String =
        "MultiplayerTableSession(selfPlayerId=$selfPlayerId, isHost=$isHost, enabled=$enabled, privacyEpoch=$privacyEpoch)"
}

/**
 * Multiplayer contract owned by a game plugin.
 *
 * Only game-owned rules, codecs, lobby settings, and table UI live here;
 * room transport, admission, ordering, rejoin, and recovery remain in the shell.
 */
@Stable
interface MultiplayerGameFeature<S : GameState, A : GameAction, E : GameEvent> {
    val supportedPlayerCounts: IntRange
    val defaultModeId: ModeId
    val defaultSettingsToken: CaseId
    val wireCodec: GameWireCodec<S, A>
    val disconnectedSeatPolicy: DisconnectedSeatPolicy<S, A>
    val hostViewMode: HostViewMode get() = HostViewMode.PrivateSeatOnly
    val disconnectPresentationMode: DisconnectPresentationMode get() = DisconnectPresentationMode.ReplaceTable
    val supportsRulePresets: Boolean get() = false
    val readinessPolicy: GameReadinessPolicy<S, A>? get() = null
    val hasPreLobbySetup: Boolean get() = false

    fun acceptsSettings(settingsToken: String, playerCount: Int): Boolean
    fun validRoster(players: List<Player>): Boolean
    fun isPlayerAction(action: A): Boolean
    fun isAllowed(action: A, actor: PlayerId, host: PlayerId, state: S): Boolean
    fun disconnectedPlayers(state: S): Set<PlayerId>
    fun isAborted(state: S): Boolean
    fun isCompleted(state: S): Boolean = false
    fun partyMatchWinners(state: S): Set<PlayerId>? = null
    fun isRematchAction(action: A): Boolean = false
    fun disconnectedAction(playerId: PlayerId): A
    fun reconnectedAction(playerId: PlayerId): A
    fun startAction(seed: Long, state: S): A? = null
    fun nextAutomaticHostAction(state: S): A? = null
    fun roomLifecycleAction(suspended: Boolean, state: S): A? = null

    suspend fun resolveContentIdentity(
        settingsToken: CaseId,
        host: SdkHostServices,
    ): GameContentIdentity? = null

    suspend fun validateStartOffer(
        offer: GameStartOffer,
        host: SdkHostServices,
    ): Boolean = RosterPolicy.isValidPlayerId(offer.sessionId.raw) &&
        validRoster(offer.players) &&
        acceptsSettings(offer.caseId.raw, offer.players.size) &&
        offer.players.firstOrNull()?.id == offer.hostPlayerId &&
        offer.players.any { it.id == offer.selfPlayerId }

    suspend fun createInitialHostState(config: SessionConfig, host: SdkHostServices): S
    suspend fun createPeerPlaceholderState(offer: GameStartOffer, host: SdkHostServices): S
    suspend fun recordHostDeal(previous: S?, next: S, host: SdkHostServices): Boolean = true

    @Composable
    fun PreLobbySetup(
        host: SdkHostServices,
        initial: GameLobbySelection,
        onConfirm: (GameLobbySelection) -> Unit,
        onBack: () -> Unit,
        modifier: Modifier,
    ) = Unit

    @Composable
    fun LobbySettings(
        settingsToken: CaseId,
        playerCount: Int,
        enabled: Boolean,
        host: SdkHostServices,
        onChange: (CaseId) -> Unit,
    ) = Unit

    @Composable
    fun Table(session: MultiplayerTableSession<S, A>, modifier: Modifier)

    fun defaultPartyFeature(): PartyGameFeature<S, A, E> = DefaultPartyGameFeature(this)
}

/** Optional party-playlist customization owned by a multiplayer game plugin. */
@Stable
interface PartyGameFeature<S : GameState, A : GameAction, E : GameEvent> {
    @Composable
    fun RulesPreview(playerCount: Int, host: SdkHostServices)

    suspend fun selectPartySettings(
        playerCount: Int,
        seed: Long,
        host: SdkHostServices,
    ): GameLobbySelection? = null
}

@Immutable
private data class DefaultPartyGameFeature<S : GameState, A : GameAction, E : GameEvent>(
    private val feature: MultiplayerGameFeature<S, A, E>,
) : PartyGameFeature<S, A, E> {
    @Composable
    override fun RulesPreview(playerCount: Int, host: SdkHostServices) {
        feature.LobbySettings(
            settingsToken = feature.defaultSettingsToken,
            playerCount = playerCount,
            enabled = false,
            host = host,
            onChange = NO_OP_CASE_CHANGE,
        )
    }
}

private val NO_OP_CASE_CHANGE: (CaseId) -> Unit = {}
