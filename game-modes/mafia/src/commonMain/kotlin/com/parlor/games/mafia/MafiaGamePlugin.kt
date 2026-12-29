package com.parlor.games.mafia

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.components.SessionExitOverlay
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.theme.ParlorAccent
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.mafia.domain.action.MafiaAction
import com.parlor.games.mafia.domain.authority.MafiaActionAuthority
import com.parlor.games.mafia.domain.event.MafiaEvent
import com.parlor.games.mafia.domain.phase.MafiaPhase
import com.parlor.games.mafia.domain.state.MafiaState
import com.parlor.games.mafia.domain.state.completedPartyMatch
import com.parlor.games.mafia.domain.state.partyMatchWinners
import com.parlor.games.mafia.protocol.MafiaWireCodec
import com.parlor.games.mafia.resources.Res
import com.parlor.games.mafia.resources.mafia_genre
import com.parlor.games.mafia.resources.mafia_kicker
import com.parlor.games.mafia.resources.mafia_open
import com.parlor.games.mafia.resources.mafia_open_description
import com.parlor.games.mafia.resources.mafia_party_rules
import com.parlor.games.mafia.resources.mafia_subtitle
import com.parlor.games.mafia.resources.mafia_tagline
import com.parlor.games.mafia.resources.mafia_title
import com.parlor.games.mafia.session.MafiaReadinessPolicy
import com.parlor.games.mafia.snapshot.MafiaSnapshotRecovery
import com.parlor.games.mafia.ui.flow.multidevice.MafiaMultiDevicePhaseRouter
import com.parlor.games.mafia.ui.flow.passandplay.MafiaLocalSetupFlow
import com.parlor.games.mafia.ui.flow.passandplay.MafiaPassAndPlayPhaseRouter
import com.parlor.games.mafia.ui.flow.passandplay.createLocalMafiaSessionConfig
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
import com.parlor.sdk.multiplayer.GameReadinessPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.multiplayer.HostViewMode
import com.parlor.sdk.multiplayer.MultiplayerGameFeature
import com.parlor.sdk.multiplayer.MultiplayerTableSession
import com.parlor.sdk.multiplayer.PartyGameFeature
import com.parlor.sdk.rules.RosterPolicy
import org.jetbrains.compose.resources.stringResource

/** Self-contained SDK plugin for Mafia (Pass-and-Play, LAN Host/Join, and Party). */
class MafiaGamePlugin(
    override val definition: MafiaDefinition = MafiaDefinition(),
) : ParlorGamePlugin<MafiaState, MafiaAction, MafiaEvent> {

    override val protocolVersion: Int = MafiaIds.VERSION

    override val accent: ParlorAccent = ParlorAccent.Crimson

    override val multiplayer: MultiplayerGameFeature<MafiaState, MafiaAction, MafiaEvent> =
        object : MultiplayerGameFeature<MafiaState, MafiaAction, MafiaEvent> {
            override val supportedPlayerCounts: IntRange = definition.supportedPlayerCounts
            override val defaultModeId: ModeId = MafiaIds.ClassicModeId
            override val defaultSettingsToken: CaseId = MafiaIds.DefaultCaseId
            override val wireCodec: GameWireCodec<MafiaState, MafiaAction> = MafiaWireCodec
            override val disconnectedSeatPolicy: DisconnectedSeatPolicy<MafiaState, MafiaAction> =
                DisconnectedSeatPolicy.ContinueWithout(
                    continueWithoutAction = { playerId -> MafiaAction.ContinueWithoutPlayer(playerId) },
                    canContinueWithout = { state, playerId ->
                        state.phase != MafiaPhase.PostGame && playerId in state.public.disconnectedPlayers
                    },
                )
            override val hostViewMode: HostViewMode = HostViewMode.PrivateSeatOnly
            override val disconnectPresentationMode: DisconnectPresentationMode =
                DisconnectPresentationMode.OverlayWithContinueWithout
            override val supportsRulePresets: Boolean = false
            override val readinessPolicy: GameReadinessPolicy<MafiaState, MafiaAction> =
                MafiaReadinessPolicy

            override fun acceptsSettings(settingsToken: String, playerCount: Int): Boolean =
                settingsToken == defaultSettingsToken.raw && playerCount in supportedPlayerCounts

            override fun validRoster(players: List<Player>): Boolean =
                RosterPolicy.isValidRoster(players, supportedPlayerCounts)

            override fun isPlayerAction(action: MafiaAction): Boolean =
                MafiaActionAuthority.isPlayerAction(action)

            override fun isAllowed(
                action: MafiaAction,
                actor: PlayerId,
                host: PlayerId,
                state: MafiaState,
            ): Boolean = state.players.any { it.id == actor } &&
                MafiaActionAuthority.isAllowed(
                    action = action,
                    senderId = actor,
                    hostId = host,
                    droppedPlayers = state.public.droppedPlayers,
                )

            override fun disconnectedPlayers(state: MafiaState): Set<PlayerId> =
                state.public.disconnectedPlayers

            override fun isAborted(state: MafiaState): Boolean = false

            override fun isCompleted(state: MafiaState): Boolean = state.completedPartyMatch

            override fun partyMatchWinners(state: MafiaState): Set<PlayerId>? =
                state.partyMatchWinners()

            override fun isRematchAction(action: MafiaAction): Boolean = false

            override fun disconnectedAction(playerId: PlayerId): MafiaAction =
                MafiaAction.MarkPlayerDisconnected(playerId)

            override fun reconnectedAction(playerId: PlayerId): MafiaAction =
                MafiaAction.MarkPlayerReconnected(playerId)

            override fun nextAutomaticHostAction(state: MafiaState): MafiaAction? =
                nextAutomaticMafiaHostAction(state)

            override suspend fun validateStartOffer(
                offer: GameStartOffer,
                host: SdkHostServices,
            ): Boolean = offer.gameId == definition.id &&
                offer.gameVersion == protocolVersion &&
                offer.modeId == defaultModeId &&
                offer.caseId == defaultSettingsToken &&
                RosterPolicy.isValidPlayerId(offer.sessionId.raw) &&
                super.validateStartOffer(offer, host)

            override suspend fun createInitialHostState(
                config: SessionConfig,
                host: SdkHostServices,
            ): MafiaState = definition.createInitialState(config)

            override suspend fun createPeerPlaceholderState(
                offer: GameStartOffer,
                host: SdkHostServices,
            ): MafiaState = definition.projectionPolicy().toPublic(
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
            override fun Table(
                session: MultiplayerTableSession<MafiaState, MafiaAction>,
                modifier: Modifier,
            ) {
                SessionExitOverlay(
                    title = stringResource(Res.string.mafia_title),
                    visible = session.state.phase != MafiaPhase.PostGame,
                    onClick = session.onLeave,
                    modifier = modifier,
                ) {
                    MafiaMultiDevicePhaseRouter(
                        state = session.state,
                        selfPlayerId = session.selfPlayerId,
                        isHost = session.isHost,
                        onAction = session.onAction,
                        onLeave = session.onLeave,
                        enabled = session.enabled,
                        privacyEpoch = session.privacyEpoch,
                        returnToParty = session.isPartyMatch,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

    override val local: LocalGameFeature<MafiaState, MafiaAction, MafiaEvent> =
        object : LocalGameFeature<MafiaState, MafiaAction, MafiaEvent> {
            override val snapshotEngineVersion: Int = MafiaSnapshotRecovery.VERSION
            override val readinessPolicy: GameReadinessPolicy<MafiaState, MafiaAction> =
                MafiaReadinessPolicy

            override fun snapshotMetadata(
                state: MafiaState,
                config: SessionConfig,
            ): Map<String, String> = MafiaSnapshotRecovery.metadata()

            override fun supportsLocalPlayMode(playModeTag: String?): Boolean =
                MafiaSnapshotRecovery.supportsLocalPlayMode(playModeTag)

            override fun isTerminal(state: MafiaState): Boolean =
                state.phase == MafiaPhase.PostGame

            override suspend fun validateRestoredSnapshot(
                envelope: RestoredSnapshotEnvelope<MafiaState>,
                host: SdkHostServices,
            ): SnapshotRecoveryValidation<MafiaState> =
                MafiaSnapshotRecovery.validateRestoredSnapshot(envelope)

            @Composable
            override fun Setup(
                host: SdkHostServices,
                onStart: (LocalSessionStartRequest<MafiaState>) -> Unit,
                onBack: () -> Unit,
                modifier: Modifier,
            ) {
                MafiaLocalSetupFlow(
                    supportedPlayerCounts = definition.supportedPlayerCounts,
                    onConfirmPlayers = { players ->
                        val config = createLocalMafiaSessionConfig(
                            players = players,
                            randomSeed = host.randomLong(),
                            restoredSessionId = null,
                            sessionIdGenerator = host::randomId128,
                        )
                        val initialState = definition.createInitialState(config)
                        onStart(
                            LocalSessionStartRequest(
                                config = config,
                                initialState = initialState,
                                playModeTag = MafiaSnapshotRecovery.PASS_AND_PLAY_MODE,
                            ),
                        )
                    },
                    onBack = onBack,
                    modifier = modifier,
                )
            }

            @Composable
            override fun Table(
                session: LocalTableSession<MafiaState, MafiaAction>,
                modifier: Modifier,
            ) {
                SessionExitOverlay(
                    title = stringResource(Res.string.mafia_title),
                    visible = session.hostState.phase != MafiaPhase.PostGame,
                    onClick = session.onLeave,
                    modifier = modifier,
                ) {
                    MafiaPassAndPlayPhaseRouter(
                        state = session.hostState,
                        onAction = session.onAction,
                        onLeave = session.onLeave,
                        enabled = session.enabled,
                        privacyEpoch = session.privacyEpoch,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

    override val party: PartyGameFeature<MafiaState, MafiaAction, MafiaEvent> =
        object : PartyGameFeature<MafiaState, MafiaAction, MafiaEvent> {
            @Composable
            override fun RulesPreview(playerCount: Int, host: SdkHostServices) {
                Text(
                    text = stringResource(Res.string.mafia_party_rules),
                    style = ParlorTheme.typography.bodyMedium,
                    color = ParlorTheme.colors.textPrimary,
                )
            }
        }

    @Composable
    override fun catalogDescriptor(): GameCatalogDescriptor = GameCatalogDescriptor(
        title = stringResource(Res.string.mafia_title),
        subtitle = stringResource(Res.string.mafia_subtitle),
        tagline = stringResource(Res.string.mafia_tagline),
        openLabel = stringResource(Res.string.mafia_open),
        openContentDescription = stringResource(Res.string.mafia_open_description),
        genre = stringResource(Res.string.mafia_genre),
        kicker = stringResource(Res.string.mafia_kicker),
        accent = ParlorAccent.Crimson,
        artwork = ParlorArtwork.Moon,
    )

    private companion object {
        const val PEER_PLACEHOLDER_SEED: Long = 0L
    }
}

/**
 * The gated host advance ready for [state], or `null` while the reducer's
 * prerequisites are incomplete. The reducer remains the canonical validator.
 */
internal fun nextAutomaticMafiaHostAction(state: MafiaState): MafiaAction? {
    if (state.public.disconnectedPlayers.isNotEmpty()) return null
    val active = state.players.map { it.id }.filterNot { it in state.public.droppedPlayers }
    val aliveActive = active.filter { id ->
        state.public.roster.firstOrNull { it.playerId == id }?.alive == true
    }
    return when (state.phase) {
        MafiaPhase.RoleAssignment ->
            MafiaAction.AdvanceFromRoleAssignment.takeIf {
                active.isNotEmpty() &&
                    active.all { state.privatePerPlayer[it]?.roleAcknowledged == true }
            }

        is MafiaPhase.Night ->
            MafiaAction.ResolveNight.takeIf { isNightReadyForHostAdvance(state, aliveActive) }

        is MafiaPhase.NightAnnouncement ->
            MafiaAction.OpenDiscussion.takeIf {
                aliveActive.isNotEmpty() &&
                    aliveActive.all { state.privatePerPlayer[it]?.nightAcknowledged == true }
            }

        is MafiaPhase.Voting -> {
            val vote = state.public.activeVote
            MafiaAction.CloseVote.takeIf {
                vote != null && vote.ballot.isNotEmpty() &&
                    vote.ballot.all { it in vote.castSoFar.keys || it in vote.abstained }
            }
        }

        is MafiaPhase.VoteAnnouncement ->
            MafiaAction.AdvanceFromVoteAnnouncement.takeIf {
                aliveActive.isNotEmpty() &&
                    aliveActive.all { state.privatePerPlayer[it]?.voteAcknowledged == true }
            }

        else -> null
    }
}

private fun isNightReadyForHostAdvance(
    state: MafiaState,
    aliveActive: List<PlayerId>,
): Boolean = aliveActive.isNotEmpty() && aliveActive.all { id ->
    val private = state.privatePerPlayer[id]
    private?.nightChoiceSubmitted == true &&
        (private.pendingDetectiveResult == null || private.detectiveResultAcknowledged)
}
