package com.parlor.games.wordimpostor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.wordimpostor.content.WordImpostorPacks
import com.parlor.games.wordimpostor.domain.WordImpostorAction
import com.parlor.games.wordimpostor.domain.WordImpostorAuthority
import com.parlor.games.wordimpostor.domain.WordImpostorChanged
import com.parlor.games.wordimpostor.domain.WordImpostorPhase
import com.parlor.games.wordimpostor.domain.WordImpostorRoster
import com.parlor.games.wordimpostor.domain.WordImpostorSettings
import com.parlor.games.wordimpostor.domain.WordImpostorState
import com.parlor.games.wordimpostor.protocol.WordImpostorCodec
import com.parlor.games.wordimpostor.resources.Res
import com.parlor.games.wordimpostor.resources.wi_genre
import com.parlor.games.wordimpostor.resources.wi_open
import com.parlor.games.wordimpostor.resources.wi_open_description
import com.parlor.games.wordimpostor.resources.wi_subtitle
import com.parlor.games.wordimpostor.resources.wi_tagline
import com.parlor.games.wordimpostor.resources.wi_title
import com.parlor.games.wordimpostor.ui.WordImpostorSettingsContent
import com.parlor.games.wordimpostor.ui.WordImpostorTable
import com.parlor.games.wordimpostor.ui.wordPackTitle
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.host.ContentPackOption
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.module.GameCatalogDescriptor
import com.parlor.sdk.module.ParlorGamePlugin
import com.parlor.sdk.multiplayer.DisconnectedSeatPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.multiplayer.MultiplayerGameFeature
import com.parlor.sdk.multiplayer.MultiplayerTableSession
import com.parlor.sdk.multiplayer.PartyGameFeature
import org.jetbrains.compose.resources.stringResource

/** Self-contained SDK plugin for Word Impostor. */
class WordImpostorGamePlugin(
    override val definition: WordImpostorDefinition = WordImpostorDefinition(),
) : ParlorGamePlugin<WordImpostorState, WordImpostorAction, WordImpostorChanged> {
    override val protocolVersion: Int = WordImpostorIds.VERSION

    override val multiplayer: MultiplayerGameFeature<WordImpostorState, WordImpostorAction, WordImpostorChanged> =
        object : MultiplayerGameFeature<WordImpostorState, WordImpostorAction, WordImpostorChanged> {
            override val supportedPlayerCounts: IntRange = definition.supportedPlayerCounts
            override val defaultModeId: ModeId = WordImpostorIds.Standard
            override val defaultSettingsToken: CaseId = WordImpostorSettings().caseId
            override val wireCodec: GameWireCodec<WordImpostorState, WordImpostorAction> =
                WordImpostorCodec.wireCodec
            override val disconnectedSeatPolicy: DisconnectedSeatPolicy<WordImpostorState, WordImpostorAction> =
                DisconnectedSeatPolicy.AbortOnGraceExpiry(WordImpostorAction.Abort)
            override val supportsRulePresets: Boolean = true

            override fun acceptsSettings(settingsToken: String, playerCount: Int): Boolean {
                val settings = WordImpostorSettings.fromCaseId(settingsToken) ?: return false
                return settings.supports(playerCount) && WordImpostorPacks.resolve(settings.topic) != null
            }

            override fun validRoster(players: List<Player>): Boolean =
                WordImpostorRoster.isValidRoster(players)

            override fun isPlayerAction(action: WordImpostorAction): Boolean =
                WordImpostorAuthority.isPlayerAction(action)

            override fun isAllowed(
                action: WordImpostorAction,
                actor: PlayerId,
                host: PlayerId,
                state: WordImpostorState,
            ): Boolean = WordImpostorAuthority.allowed(action, actor, host, state)

            override fun disconnectedPlayers(state: WordImpostorState): Set<PlayerId> =
                state.public.disconnected

            override fun isAborted(state: WordImpostorState): Boolean =
                state.phase == WordImpostorPhase.Aborted

            override fun isCompleted(state: WordImpostorState): Boolean =
                state.phase == WordImpostorPhase.MatchResult

            override fun partyMatchWinners(state: WordImpostorState): Set<PlayerId>? =
                state.matchWinners()

            override fun isRematchAction(action: WordImpostorAction): Boolean =
                action is WordImpostorAction.Rematch

            override fun disconnectedAction(playerId: PlayerId): WordImpostorAction =
                WordImpostorAction.Disconnected(playerId)

            override fun reconnectedAction(playerId: PlayerId): WordImpostorAction =
                WordImpostorAction.Reconnected(playerId)

            override suspend fun validateStartOffer(
                offer: GameStartOffer,
                host: SdkHostServices,
            ): Boolean = offer.gameId == definition.id &&
                offer.gameVersion == protocolVersion &&
                offer.modeId == defaultModeId &&
                WordImpostorRoster.isValidPlayerId(offer.sessionId.raw) &&
                super.validateStartOffer(offer, host)

            override suspend fun createInitialHostState(
                config: SessionConfig,
                host: SdkHostServices,
            ): WordImpostorState {
                val settings = requireNotNull(WordImpostorSettings.fromCaseId(config.caseId.raw))
                val pack = requireNotNull(WordImpostorPacks.resolve(settings.topic))
                return definition.createHostState(config, host.contentPacks.usedOrdinals(pack))
            }

            override suspend fun createPeerPlaceholderState(
                offer: GameStartOffer,
                host: SdkHostServices,
            ): WordImpostorState = definition.projectionPolicy().toPublic(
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

            override suspend fun recordHostDeal(
                previous: WordImpostorState?,
                next: WordImpostorState,
                host: SdkHostServices,
            ): Boolean {
                if (previous?.public?.token == next.public.token) return true
                val wordId = checkNotNull(next.hostOnly.wordId)
                val pack = requireNotNull(WordImpostorPacks.resolve(next.public.settings.topic))
                return host.contentPacks.record(pack, WordImpostorPacks.canonicalWordId(wordId))
            }

            @Composable
            override fun LobbySettings(
                settingsToken: CaseId,
                playerCount: Int,
                enabled: Boolean,
                host: SdkHostServices,
                onChange: (CaseId) -> Unit,
            ) {
                val settings = WordImpostorSettings.fromCaseId(settingsToken.raw) ?: WordImpostorSettings()
                WordImpostorSettingsContent(settingsToken, playerCount, enabled, onChange) {
                    val compatiblePacks = remember(definition.id, protocolVersion) {
                        WordImpostorPacks.catalog.compatible(definition.id, protocolVersion)
                    }
                    val choices = compatiblePacks.map { pack ->
                        val topic = checkNotNull(WordImpostorPacks.topicForPackId(pack.metadata.id))
                        ContentPackOption(pack, stringResource(wordPackTitle(topic)))
                    }
                    host.contentPacks.PackSelector(
                        choices = choices,
                        selectedPackId = WordImpostorPacks.idFor(settings.topic),
                        enabled = enabled,
                    ) { pack ->
                        val topic = checkNotNull(WordImpostorPacks.topicForPackId(pack.metadata.id))
                        onChange(settings.copy(topic = topic).caseId)
                    }
                }
            }

            @Composable
            override fun Table(
                session: MultiplayerTableSession<WordImpostorState, WordImpostorAction>,
                modifier: Modifier,
            ) {
                WordImpostorTable(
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

    override val party: PartyGameFeature<WordImpostorState, WordImpostorAction, WordImpostorChanged> =
        object : PartyGameFeature<WordImpostorState, WordImpostorAction, WordImpostorChanged> {
            @Composable
            override fun RulesPreview(playerCount: Int, host: SdkHostServices) {
                WordImpostorSettingsContent(
                    caseId = multiplayer.defaultSettingsToken,
                    playerCount = playerCount,
                    enabled = false,
                    onChange = {},
                )
            }
        }

    @Composable
    override fun catalogDescriptor(): GameCatalogDescriptor = GameCatalogDescriptor(
        title = stringResource(Res.string.wi_title),
        subtitle = stringResource(Res.string.wi_subtitle),
        tagline = stringResource(Res.string.wi_tagline),
        openLabel = stringResource(Res.string.wi_open),
        openContentDescription = stringResource(Res.string.wi_open_description),
        genre = stringResource(Res.string.wi_genre),
        artwork = ParlorArtwork.Conversation,
    )

    private companion object {
        const val PEER_PLACEHOLDER_SEED: Long = 0L
    }
}
