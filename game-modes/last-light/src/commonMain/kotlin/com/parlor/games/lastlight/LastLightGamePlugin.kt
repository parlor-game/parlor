package com.parlor.games.lastlight

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.text.DisplayNamePolicy
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.theme.ParlorAccent
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.lastlight.domain.action.LastLightAction
import com.parlor.games.lastlight.domain.authority.LastLightActionAuthority
import com.parlor.games.lastlight.domain.event.LastLightEvent
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.domain.rules.LastLightSessionRules
import com.parlor.games.lastlight.domain.state.LastLightState
import com.parlor.games.lastlight.protocol.LastLightWireCodec
import com.parlor.games.lastlight.resources.Res
import com.parlor.games.lastlight.resources.lastlight_genre
import com.parlor.games.lastlight.resources.lastlight_kicker
import com.parlor.games.lastlight.resources.lastlight_open
import com.parlor.games.lastlight.resources.lastlight_open_description
import com.parlor.games.lastlight.resources.lastlight_party_rules
import com.parlor.games.lastlight.resources.lastlight_subtitle
import com.parlor.games.lastlight.resources.lastlight_tagline
import com.parlor.games.lastlight.resources.lastlight_title
import com.parlor.games.lastlight.snapshot.LastLightSnapshotRecovery
import com.parlor.games.lastlight.ui.flow.multidevice.LastLightMultiplayerTable
import com.parlor.games.lastlight.ui.flow.passandplay.LastLightLocalSetupScreen
import com.parlor.games.lastlight.ui.flow.passandplay.LastLightLocalTable
import com.parlor.games.lastlight.ui.flow.passandplay.createLocalLastLightSessionConfig
import com.parlor.games.lastlight.ui.flow.passandplay.lastLightLocalPlayers
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.local.LocalGameFeature
import com.parlor.sdk.local.LocalSessionStartRequest
import com.parlor.sdk.local.LocalTableSession
import com.parlor.sdk.local.RestoredSnapshotEnvelope
import com.parlor.sdk.local.SnapshotRecoveryValidation
import com.parlor.sdk.module.GameCatalogDescriptor
import com.parlor.sdk.module.ParlorGamePlugin
import com.parlor.sdk.multiplayer.DisconnectPresentationMode
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.multiplayer.HostViewMode
import com.parlor.sdk.multiplayer.MultiplayerGameFeature
import com.parlor.sdk.multiplayer.MultiplayerTableSession
import com.parlor.sdk.multiplayer.PartyGameFeature
import org.jetbrains.compose.resources.stringResource

/** Single SDK registration plugin for Last Light. */
class LastLightGamePlugin(
    override val definition: LastLightDefinition = LastLightDefinition(),
) : ParlorGamePlugin<LastLightState, LastLightAction, LastLightEvent> {
    override val protocolVersion: Int = LastLightIds.VERSION
    override val accent: ParlorAccent = ParlorAccent.Amber

    override val multiplayer: MultiplayerGameFeature<LastLightState, LastLightAction, LastLightEvent> =
        LastLightMultiplayerFeature(definition, protocolVersion)

    override val local: LocalGameFeature<LastLightState, LastLightAction, LastLightEvent> =
        LastLightLocalFeature(definition)

    override val party: PartyGameFeature<LastLightState, LastLightAction, LastLightEvent> =
        object : PartyGameFeature<LastLightState, LastLightAction, LastLightEvent> {
            @Composable
            override fun RulesPreview(playerCount: Int, host: SdkHostServices) {
                Text(
                    text = stringResource(Res.string.lastlight_party_rules),
                    style = ParlorTheme.typography.bodyMedium,
                    color = ParlorTheme.colors.textPrimary,
                )
            }
        }

    @Composable
    override fun catalogDescriptor(): GameCatalogDescriptor = GameCatalogDescriptor(
        title = stringResource(Res.string.lastlight_title),
        subtitle = stringResource(Res.string.lastlight_subtitle),
        tagline = stringResource(Res.string.lastlight_tagline),
        openLabel = stringResource(Res.string.lastlight_open),
        openContentDescription = stringResource(Res.string.lastlight_open_description),
        genre = stringResource(Res.string.lastlight_genre),
        kicker = stringResource(Res.string.lastlight_kicker),
        accent = ParlorAccent.Amber,
        artwork = ParlorArtwork.Cards,
    )
}

private class LastLightMultiplayerFeature(
    private val definition: LastLightDefinition,
    private val protocolVersion: Int,
) : MultiplayerGameFeature<LastLightState, LastLightAction, LastLightEvent> {
    override val supportedPlayerCounts: IntRange = definition.supportedPlayerCounts
    override val defaultModeId: ModeId = LastLightIds.StandardModeId
    override val defaultSettingsToken: CaseId = LastLightIds.CaseId
    override val wireCodec: GameWireCodec<LastLightState, LastLightAction> = LastLightWireCodec
    override val disconnectedSeatPolicy: DisconnectedSeatPolicy<LastLightState, LastLightAction> =
        DisconnectedSeatPolicy.AbortOnGraceExpiry(LastLightAction.EndGame)
    override val hostViewMode: HostViewMode = HostViewMode.PrivateSeatOnly
    override val disconnectPresentationMode: DisconnectPresentationMode = DisconnectPresentationMode.ReplaceTable
    override val supportsRulePresets: Boolean = false

    override fun acceptsSettings(settingsToken: String, playerCount: Int): Boolean =
        settingsToken == LastLightIds.CaseId.raw && playerCount in supportedPlayerCounts

    override fun validRoster(players: List<Player>): Boolean = LastLightSessionRules.isValidRoster(players)

    override fun isPlayerAction(action: LastLightAction): Boolean = when (action) {
        is LastLightAction.PlayCards,
        is LastLightAction.Challenge,
        LastLightAction.NextRound,
        -> true
        LastLightAction.EndGame,
        is LastLightAction.MarkPlayerDisconnected,
        is LastLightAction.MarkPlayerReconnected,
        is LastLightAction.ContinueWithoutPlayer,
        -> false
    }

    override fun isAllowed(
        action: LastLightAction,
        actor: PlayerId,
        host: PlayerId,
        state: LastLightState,
    ): Boolean = isPlayerAction(action) &&
        LastLightActionAuthority.isAllowed(
            action = action,
            senderId = actor,
            hostId = host,
            state = state,
        )

    override fun disconnectedPlayers(state: LastLightState): Set<PlayerId> = state.public.disconnectedPlayers

    override fun isAborted(state: LastLightState): Boolean = state.public.endedEarly

    override fun isCompleted(state: LastLightState): Boolean =
        state.phase == GamePhase.FINISHED && !state.public.endedEarly

    override fun partyMatchWinners(state: LastLightState): Set<PlayerId>? =
        if (isCompleted(state)) state.public.winnerId?.let { setOf(PlayerId(it)) } else null

    override fun isRematchAction(action: LastLightAction): Boolean = false

    override fun disconnectedAction(playerId: PlayerId): LastLightAction =
        LastLightAction.MarkPlayerDisconnected(playerId)

    override fun reconnectedAction(playerId: PlayerId): LastLightAction =
        LastLightAction.MarkPlayerReconnected(playerId)

    override suspend fun validateStartOffer(offer: GameStartOffer, host: SdkHostServices): Boolean =
        offer.gameId == definition.id &&
            offer.gameVersion == protocolVersion &&
            offer.modeId == defaultModeId &&
            LastLightSessionRules.isValidPlayerId(offer.sessionId.raw) &&
            super.validateStartOffer(offer, host)

    override suspend fun createInitialHostState(config: SessionConfig, host: SdkHostServices): LastLightState =
        definition.createInitialState(config)

    override suspend fun createPeerPlaceholderState(offer: GameStartOffer, host: SdkHostServices): LastLightState =
        definition.projectionPolicy().toPublic(
            definition.createInitialState(
                SessionConfig(
                    sessionId = offer.sessionId,
                    caseId = offer.caseId,
                    modeId = defaultModeId,
                    players = offer.players,
                    randomSeed = PEER_PLACEHOLDER_SEED,
                ),
            ),
        ).state

    @Composable
    override fun Table(session: MultiplayerTableSession<LastLightState, LastLightAction>, modifier: Modifier) {
        LastLightMultiplayerTable(session = session, modifier = modifier)
    }

    private companion object {
        const val PEER_PLACEHOLDER_SEED: Long = 0L
    }
}

private class LastLightLocalFeature(
    private val definition: LastLightDefinition,
) : LocalGameFeature<LastLightState, LastLightAction, LastLightEvent> {
    override val snapshotEngineVersion: Int = LastLightSnapshotRecovery.VERSION.major

    override fun snapshotMetadata(state: LastLightState, config: SessionConfig): Map<String, String> =
        LastLightSnapshotRecovery.metadata()

    override fun supportsLocalPlayMode(playModeTag: String?): Boolean =
        playModeTag == LastLightSnapshotRecovery.PASS_AND_PLAY_MODE

    override fun isTerminal(state: LastLightState): Boolean =
        state.phase == GamePhase.FINISHED || state.public.endedEarly

    override suspend fun validateRestoredSnapshot(
        envelope: RestoredSnapshotEnvelope<LastLightState>,
        host: SdkHostServices,
    ): SnapshotRecoveryValidation<LastLightState> = LastLightSnapshotRecovery.validate(envelope)

    @Composable
    override fun Setup(
        host: SdkHostServices,
        onStart: (LocalSessionStartRequest<LastLightState>) -> Unit,
        onBack: () -> Unit,
        modifier: Modifier,
    ) {
        val visibility by host.visibility.collectAsState()
        val foreground = visibility.isForeground && !visibility.privateContentCovered
        var names by remember { mutableStateOf(listOf("", "")) }
        LastLightLocalSetupScreen(
            names = names,
            onNamesChanged = { names = it },
            onStart = {
                val normalized = names.map(DisplayNamePolicy::normalizeDisplayName)
                val live = host.currentVisibility()
                if (
                    live.isForeground &&
                    !live.privateContentCovered &&
                    normalized.size in definition.supportedPlayerCounts &&
                    DisplayNamePolicy.areValidDistinctDisplayNames(normalized)
                ) {
                    val config = createLocalLastLightSessionConfig(
                        players = lastLightLocalPlayers(normalized),
                        randomSeed = host.randomLong(),
                        sessionIdGenerator = host::randomId128,
                    )
                    onStart(
                        LocalSessionStartRequest(
                            config = config,
                            initialState = definition.createInitialState(config),
                            playModeTag = LastLightSnapshotRecovery.PASS_AND_PLAY_MODE,
                        ),
                    )
                }
            },
            onBack = onBack,
            actionsEnabled = foreground,
            modifier = modifier,
        )
    }

    @Composable
    override fun Table(session: LocalTableSession<LastLightState, LastLightAction>, modifier: Modifier) {
        LastLightLocalTable(session = session, modifier = modifier)
    }
}
