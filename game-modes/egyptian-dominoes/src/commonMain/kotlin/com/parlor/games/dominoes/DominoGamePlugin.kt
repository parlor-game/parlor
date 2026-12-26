package com.parlor.games.dominoes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.dominoes.domain.DominoAction
import com.parlor.games.dominoes.domain.DominoAuthority
import com.parlor.games.dominoes.domain.DominoChanged
import com.parlor.games.dominoes.domain.DominoPhase
import com.parlor.games.dominoes.domain.DominoRoster
import com.parlor.games.dominoes.domain.DominoSettings
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.protocol.DominoCodec
import com.parlor.games.dominoes.resources.Res
import com.parlor.games.dominoes.resources.dom_open
import com.parlor.games.dominoes.resources.dom_open_description
import com.parlor.games.dominoes.resources.dom_subtitle
import com.parlor.games.dominoes.resources.dom_tagline
import com.parlor.games.dominoes.resources.dom_title
import com.parlor.games.dominoes.resources.domino_genre
import com.parlor.games.dominoes.ui.DominoSettingsContent
import com.parlor.games.dominoes.ui.DominoTable
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.module.GameCatalogDescriptor
import com.parlor.sdk.module.ParlorGamePlugin
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.multiplayer.MultiplayerGameFeature
import com.parlor.sdk.multiplayer.MultiplayerTableSession
import org.jetbrains.compose.resources.stringResource

/** Single SDK registration plugin for Egyptian Dominoes. */
class DominoGamePlugin(
    override val definition: DominoDefinition = DominoDefinition(),
) : ParlorGamePlugin<DominoState, DominoAction, DominoChanged> {
    override val protocolVersion: Int = DominoIds.VERSION

    override val multiplayer: MultiplayerGameFeature<DominoState, DominoAction, DominoChanged> =
        DominoMultiplayerFeature(definition, protocolVersion)

    @Composable
    override fun catalogDescriptor(): GameCatalogDescriptor = GameCatalogDescriptor(
        title = stringResource(Res.string.dom_title),
        subtitle = stringResource(Res.string.dom_subtitle),
        tagline = stringResource(Res.string.dom_tagline),
        openLabel = stringResource(Res.string.dom_open),
        openContentDescription = stringResource(Res.string.dom_open_description),
        genre = stringResource(Res.string.domino_genre),
        artwork = ParlorArtwork.Tiles,
    )
}

private class DominoMultiplayerFeature(
    private val definition: DominoDefinition,
    private val protocolVersion: Int,
) : MultiplayerGameFeature<DominoState, DominoAction, DominoChanged> {
    override val supportedPlayerCounts: IntRange = definition.supportedPlayerCounts
    override val defaultModeId: ModeId = DominoIds.Standard
    override val defaultSettingsToken: CaseId = DominoSettings().caseId
    override val wireCodec: GameWireCodec<DominoState, DominoAction> = DominoCodec.wireCodec
    override val disconnectedSeatPolicy: DisconnectedSeatPolicy<DominoState, DominoAction> =
        DisconnectedSeatPolicy.AbortOnGraceExpiry(DominoAction.Abort)
    override val supportsRulePresets: Boolean = true

    override fun acceptsSettings(settingsToken: String, playerCount: Int): Boolean =
        playerCount in supportedPlayerCounts && DominoSettings.fromCaseId(settingsToken)?.supports(playerCount) == true

    override fun validRoster(players: List<Player>): Boolean = DominoRoster.isValidRoster(players)

    override fun isPlayerAction(action: DominoAction): Boolean = DominoAuthority.isPlayerAction(action)

    override fun isAllowed(
        action: DominoAction,
        actor: PlayerId,
        host: PlayerId,
        state: DominoState,
    ): Boolean = DominoAuthority.allowed(action, actor, host, state)

    override fun disconnectedPlayers(state: DominoState): Set<PlayerId> = state.public.disconnected

    override fun isAborted(state: DominoState): Boolean = state.phase == DominoPhase.Aborted

    override fun isCompleted(state: DominoState): Boolean = state.phase == DominoPhase.MatchResult

    override fun partyMatchWinners(state: DominoState): Set<PlayerId>? =
        state.public.matchWinners.takeIf { isCompleted(state) }

    override fun isRematchAction(action: DominoAction): Boolean = action is DominoAction.Rematch

    override fun disconnectedAction(playerId: PlayerId): DominoAction = DominoAction.Disconnected(playerId)

    override fun reconnectedAction(playerId: PlayerId): DominoAction = DominoAction.Reconnected(playerId)

    override suspend fun validateStartOffer(offer: GameStartOffer, host: SdkHostServices): Boolean =
        offer.gameId == definition.id &&
            offer.gameVersion == protocolVersion &&
            offer.modeId == defaultModeId &&
            DominoRoster.isValidPlayerId(offer.sessionId.raw) &&
            super.validateStartOffer(offer, host)

    override suspend fun createInitialHostState(config: SessionConfig, host: SdkHostServices): DominoState =
        definition.createInitialState(config)

    override suspend fun createPeerPlaceholderState(offer: GameStartOffer, host: SdkHostServices): DominoState =
        definition.projectionPolicy().toPublic(
            definition.createInitialState(
                SessionConfig(
                    sessionId = offer.sessionId,
                    caseId = offer.caseId,
                    modeId = defaultModeId,
                    players = offer.players,
                    randomSeed = PLACEHOLDER_SEED,
                ),
            ),
        ).state

    @Composable
    override fun LobbySettings(
        settingsToken: CaseId,
        playerCount: Int,
        enabled: Boolean,
        host: SdkHostServices,
        onChange: (CaseId) -> Unit,
    ) {
        DominoSettingsContent(
            caseId = settingsToken,
            playerCount = playerCount,
            enabled = enabled,
            onChange = onChange,
        )
    }

    @Composable
    override fun Table(session: MultiplayerTableSession<DominoState, DominoAction>, modifier: Modifier) {
        DominoTable(
            state = session.state,
            self = session.selfPlayerId,
            isHost = session.isHost,
            enabled = session.enabled,
            privacyEpoch = session.privacyEpoch,
            onAction = session.onAction,
            onLeave = session.onLeave,
            modifier = modifier,
            isPartyMatch = session.isPartyMatch,
        )
    }

    private companion object {
        const val PLACEHOLDER_SEED: Long = 0L
    }
}
