package com.parlor.games.ghamza

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.ghamza.domain.GhamzaAction
import com.parlor.games.ghamza.domain.GhamzaAuthority
import com.parlor.games.ghamza.domain.GhamzaChanged
import com.parlor.games.ghamza.domain.GhamzaPhase
import com.parlor.games.ghamza.domain.GhamzaRoster
import com.parlor.games.ghamza.domain.GhamzaSettings
import com.parlor.games.ghamza.domain.GhamzaState
import com.parlor.games.ghamza.protocol.GhamzaCodec
import com.parlor.games.ghamza.resources.Res
import com.parlor.games.ghamza.resources.gh_open
import com.parlor.games.ghamza.resources.gh_open_description
import com.parlor.games.ghamza.resources.gh_subtitle
import com.parlor.games.ghamza.resources.gh_tagline
import com.parlor.games.ghamza.resources.gh_title
import com.parlor.games.ghamza.resources.ghamza_genre
import com.parlor.games.ghamza.ui.GhamzaSettingsContent
import com.parlor.games.ghamza.ui.GhamzaTable
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.module.GameCatalogDescriptor
import com.parlor.sdk.module.ParlorGamePlugin
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.multiplayer.MultiplayerGameFeature
import com.parlor.sdk.multiplayer.MultiplayerTableSession
import org.jetbrains.compose.resources.stringResource

/** Parlor SDK plugin registration for Ghamza. */
class GhamzaGamePlugin(
    override val definition: GhamzaDefinition = GhamzaDefinition(),
) : ParlorGamePlugin<GhamzaState, GhamzaAction, GhamzaChanged> {
    override val protocolVersion: Int = GhamzaIds.VERSION

    override val multiplayer: MultiplayerGameFeature<GhamzaState, GhamzaAction, GhamzaChanged> =
        object : MultiplayerGameFeature<GhamzaState, GhamzaAction, GhamzaChanged> {
            override val supportedPlayerCounts: IntRange = definition.supportedPlayerCounts
            override val defaultModeId: ModeId = GhamzaIds.Standard
            override val defaultSettingsToken: CaseId = GhamzaSettings().caseId
            override val wireCodec: GameWireCodec<GhamzaState, GhamzaAction> = GhamzaCodec.wireCodec
            override val disconnectedSeatPolicy: DisconnectedSeatPolicy<GhamzaState, GhamzaAction> =
                DisconnectedSeatPolicy.AbortOnGraceExpiry(GhamzaAction.Abort)
            override val supportsRulePresets: Boolean = true

            override fun acceptsSettings(settingsToken: String, playerCount: Int): Boolean =
                playerCount in supportedPlayerCounts && GhamzaSettings.fromCaseId(settingsToken) != null

            override fun validRoster(players: List<Player>): Boolean = GhamzaRoster.isValidRoster(players)

            override fun isPlayerAction(action: GhamzaAction): Boolean = GhamzaAuthority.isPlayerAction(action)

            override fun isAllowed(
                action: GhamzaAction,
                actor: PlayerId,
                host: PlayerId,
                state: GhamzaState,
            ): Boolean = GhamzaAuthority.allowed(action, actor, host, state)

            override fun disconnectedPlayers(state: GhamzaState): Set<PlayerId> = state.public.disconnected

            override fun isAborted(state: GhamzaState): Boolean = state.phase == GhamzaPhase.Aborted

            override fun isCompleted(state: GhamzaState): Boolean = state.phase == GhamzaPhase.MatchResult

            // An empty set publishes the frozen roster without awarding a Party point.
            override fun partyMatchWinners(state: GhamzaState): Set<PlayerId>? =
                emptySet<PlayerId>().takeIf { isCompleted(state) }

            override fun isRematchAction(action: GhamzaAction): Boolean = action is GhamzaAction.Rematch

            override fun disconnectedAction(playerId: PlayerId): GhamzaAction =
                GhamzaAction.Disconnected(playerId)

            override fun reconnectedAction(playerId: PlayerId): GhamzaAction =
                GhamzaAction.Reconnected(playerId)

            override suspend fun validateStartOffer(
                offer: GameStartOffer,
                host: SdkHostServices,
            ): Boolean = offer.gameId == definition.id &&
                offer.gameVersion == protocolVersion &&
                offer.modeId == defaultModeId &&
                GhamzaRoster.isValidPlayerId(offer.sessionId.raw) &&
                super.validateStartOffer(offer, host)

            override suspend fun createInitialHostState(
                config: SessionConfig,
                host: SdkHostServices,
            ): GhamzaState = definition.createInitialState(config)

            override suspend fun createPeerPlaceholderState(
                offer: GameStartOffer,
                host: SdkHostServices,
            ): GhamzaState = definition.projectionPolicy().toPublic(
                definition.createInitialState(
                    SessionConfig(
                        sessionId = offer.sessionId,
                        caseId = offer.caseId,
                        modeId = offer.modeId,
                        players = offer.players,
                        randomSeed = PEER_PLACEHOLDER_SEED,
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
                GhamzaSettingsContent(caseId = settingsToken, enabled = enabled, onChange = onChange)
            }

            @Composable
            override fun Table(
                session: MultiplayerTableSession<GhamzaState, GhamzaAction>,
                modifier: Modifier,
            ) {
                GhamzaTable(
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
        }

    @Composable
    override fun catalogDescriptor(): GameCatalogDescriptor = GameCatalogDescriptor(
        title = stringResource(Res.string.gh_title),
        subtitle = stringResource(Res.string.gh_subtitle),
        tagline = stringResource(Res.string.gh_tagline),
        openLabel = stringResource(Res.string.gh_open),
        openContentDescription = stringResource(Res.string.gh_open_description),
        genre = stringResource(Res.string.ghamza_genre),
        artwork = ParlorArtwork.Wink,
    )

    private companion object {
        const val PEER_PLACEHOLDER_SEED: Long = 0L
    }
}
