package com.parlor.app.shell.game.sdk

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.app.shell.game.multiplayer.MultiplayerGameSpec
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.engine.action.GameAction
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.event.GameEvent
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.GameState
import com.parlor.engine.state.Player
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.module.ParlorGamePlugin
import com.parlor.sdk.multiplayer.DisconnectPresentationMode
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameContentIdentity
import com.parlor.sdk.multiplayer.GameLobbySelection
import com.parlor.sdk.multiplayer.GameReadinessPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.multiplayer.HostViewMode
import com.parlor.sdk.multiplayer.MultiplayerGameFeature
import com.parlor.sdk.multiplayer.MultiplayerTableSession
import com.parlor.sdk.multiplayer.PartyGameFeature
import com.parlor.session.multidevice.PlayerSnapshotPayload

/** Adapts any [ParlorGamePlugin] with a [MultiplayerGameFeature] to [MultiplayerGameSpec]. */
internal class PluginMultiplayerSpec<S : GameState, A : GameAction, E : GameEvent>(
    private val plugin: ParlorGamePlugin<S, A, E>,
    private val feature: MultiplayerGameFeature<S, A, E>,
    private val partyFeature: PartyGameFeature<S, A, E>?,
    private val host: SdkHostServices,
) : MultiplayerGameSpec<S, A, E> {
    override val definition: GameDefinition<S, A, E> = plugin.definition
    override val version: Int = plugin.protocolVersion
    override val supportedPlayerCounts: IntRange = feature.supportedPlayerCounts
    override val modeId: ModeId = feature.defaultModeId
    override val defaultCaseId: CaseId = feature.defaultSettingsToken
    override val disconnectedSeatPolicy: DisconnectedSeatPolicy<S, A> = feature.disconnectedSeatPolicy
    override val hostViewMode: HostViewMode = feature.hostViewMode
    override val disconnectPresentationMode: DisconnectPresentationMode = feature.disconnectPresentationMode
    override val supportsRulePresets: Boolean = feature.supportsRulePresets
    override val readinessPolicy: GameReadinessPolicy<S, A>? = feature.readinessPolicy
    override val hasPreLobbySetup: Boolean = feature.hasPreLobbySetup

    override suspend fun initialHostState(config: SessionConfig): S =
        feature.createInitialHostState(config, host)

    override suspend fun peerPlaceholderState(offer: GameStartOffer): S =
        feature.createPeerPlaceholderState(offer, host)

    override suspend fun recordHostDeal(previous: S?, next: S): Boolean =
        feature.recordHostDeal(previous, next, host)

    override suspend fun resolveContentIdentity(settingsToken: CaseId): GameContentIdentity? =
        feature.resolveContentIdentity(settingsToken, host)

    override suspend fun validateStartOffer(offer: GameStartOffer): Boolean =
        feature.validateStartOffer(offer, host)

    override suspend fun selectPartySettings(playerCount: Int, seed: Long): GameLobbySelection? =
        partyFeature?.selectPartySettings(playerCount, seed, host)

    override fun acceptsSettings(caseId: String, players: Int): Boolean =
        feature.acceptsSettings(caseId, players)

    override fun validRoster(players: List<Player>): Boolean =
        feature.validRoster(players)

    override fun isPlayerAction(action: A): Boolean =
        feature.isPlayerAction(action)

    override fun isAllowed(action: A, actor: PlayerId, host: PlayerId, state: S): Boolean =
        feature.isAllowed(action, actor, host, state)

    override fun disconnected(state: S): Set<PlayerId> =
        feature.disconnectedPlayers(state)

    override fun isAborted(state: S): Boolean =
        feature.isAborted(state)

    override fun isCompleted(state: S): Boolean =
        feature.isCompleted(state)

    override fun partyMatchWinners(state: S): Set<PlayerId>? =
        feature.partyMatchWinners(state)

    override fun isRematch(action: A): Boolean =
        feature.isRematchAction(action)

    override fun disconnectedAction(id: PlayerId): A =
        feature.disconnectedAction(id)

    override fun reconnectedAction(id: PlayerId): A =
        feature.reconnectedAction(id)

    override fun startAction(seed: Long, state: S): A? =
        feature.startAction(seed, state)

    override fun nextAutomaticHostAction(state: S): A? =
        feature.nextAutomaticHostAction(state)

    override fun roomLifecycleAction(suspended: Boolean, state: S): A? =
        feature.roomLifecycleAction(suspended, state)

    override fun encodeAction(action: A): ByteArray =
        feature.wireCodec.encodeAction(action)

    override fun decodeAction(bytes: ByteArray): A =
        feature.wireCodec.decodeAction(bytes)

    override fun snapshotFor(state: S, id: PlayerId): PlayerSnapshotPayload =
        PlayerSnapshotPayload(
            publicPayload = feature.wireCodec.encodePublic(state),
            privatePayload = feature.wireCodec.encodePrivate(state, id),
        )

    override fun decodePublic(bytes: ByteArray): S =
        feature.wireCodec.decodePublic(bytes)

    override fun decodePlayer(public: S, bytes: ByteArray, id: PlayerId): S =
        feature.wireCodec.decodePlayer(public, bytes, id)

    @Composable
    override fun PreLobbySetup(
        initial: GameLobbySelection,
        onConfirm: (GameLobbySelection) -> Unit,
        onBack: () -> Unit,
        modifier: Modifier,
    ) {
        feature.PreLobbySetup(
            host = host,
            initial = initial,
            onConfirm = onConfirm,
            onBack = onBack,
            modifier = modifier,
        )
    }

    @Composable
    override fun Settings(
        caseId: CaseId,
        playerCount: Int,
        enabled: Boolean,
        onChange: (CaseId) -> Unit,
    ) {
        feature.LobbySettings(
            settingsToken = caseId,
            playerCount = playerCount,
            enabled = enabled,
            host = host,
            onChange = onChange,
        )
    }

    @Composable
    override fun Table(
        state: S,
        self: PlayerId,
        isHost: Boolean,
        enabled: Boolean,
        privacyEpoch: Long,
        onAction: (A) -> Unit,
        onLeave: () -> Unit,
        modifier: Modifier,
        isForeground: Boolean,
        isConnected: Boolean,
        sessionId: String,
        onContinueWithout: ((PlayerId) -> Unit)?,
    ) {
        feature.Table(
            session = MultiplayerTableSession(
                state = state,
                selfPlayerId = self,
                isHost = isHost,
                enabled = enabled,
                privacyEpoch = privacyEpoch,
                isForeground = isForeground,
                isConnected = isConnected,
                sessionId = sessionId,
                onAction = onAction,
                onLeave = onLeave,
                onContinueWithout = onContinueWithout,
                host = host,
            ),
            modifier = modifier,
        )
    }
}

internal fun <S : GameState, A : GameAction, E : GameEvent> ParlorGamePlugin<S, A, E>.toMultiplayerSpec(
    host: SdkHostServices,
): MultiplayerGameSpec<S, A, E> {
    val feature = requireNotNull(multiplayer) {
        "Plugin '${definition.id.raw}' does not expose multiplayer"
    }
    return PluginMultiplayerSpec(
        plugin = this,
        feature = feature,
        partyFeature = party,
        host = host,
    )
}
