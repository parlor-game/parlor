package com.parlor.games.whodunit

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.content.validation.PayloadValidator
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.random.RandomSource
import com.parlor.core.result.Result
import com.parlor.core.versioning.SemVer
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.theme.ParlorAccent
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.content.WhodunitCase
import com.parlor.games.whodunit.content.WhodunitContentIdentity
import com.parlor.games.whodunit.content.WhodunitPacks
import com.parlor.games.whodunit.content.WhodunitPayloadValidator
import com.parlor.games.whodunit.content.contentIdentity
import com.parlor.games.whodunit.content.matches
import com.parlor.games.whodunit.domain.action.WhodunitAction
import com.parlor.games.whodunit.domain.authority.WhodunitActionAuthority
import com.parlor.games.whodunit.domain.event.WhodunitEvent
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.rules.WhodunitRules
import com.parlor.games.whodunit.domain.state.VoteState
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.games.whodunit.domain.state.completedPartyMatch
import com.parlor.games.whodunit.domain.state.partyMatchWinners
import com.parlor.games.whodunit.protocol.WhodunitWireCodec
import com.parlor.games.whodunit.resources.Res
import com.parlor.games.whodunit.resources.whodunit_genre
import com.parlor.games.whodunit.resources.whodunit_kicker
import com.parlor.games.whodunit.resources.whodunit_open
import com.parlor.games.whodunit.resources.whodunit_open_description
import com.parlor.games.whodunit.resources.whodunit_party_rules
import com.parlor.games.whodunit.resources.whodunit_subtitle
import com.parlor.games.whodunit.resources.whodunit_tagline
import com.parlor.games.whodunit.resources.whodunit_title
import com.parlor.games.whodunit.snapshot.WHODUNIT_SNAPSHOT_ENGINE_VERSION
import com.parlor.games.whodunit.ui.flow.ResumedSession
import com.parlor.games.whodunit.ui.flow.WHODUNIT_CASE_DIGEST_KEY
import com.parlor.games.whodunit.ui.flow.WHODUNIT_CASE_VERSION_KEY
import com.parlor.games.whodunit.ui.flow.WHODUNIT_PLAY_MODE_KEY
import com.parlor.games.whodunit.ui.flow.WhodunitGameTable
import com.parlor.games.whodunit.ui.flow.WhodunitLocalSetupFlow
import com.parlor.games.whodunit.ui.flow.WhodunitPreLobbySetupFlow
import com.parlor.games.whodunit.ui.flow.WhodunitViewer
import com.parlor.games.whodunit.ui.flow.validateResumedSessionForCase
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
import com.parlor.sdk.multiplayer.GameContentIdentity
import com.parlor.sdk.multiplayer.GameLobbySelection
import com.parlor.sdk.multiplayer.GameReadinessPolicy
import com.parlor.sdk.multiplayer.GameStartOffer
import com.parlor.sdk.multiplayer.HostViewMode
import com.parlor.sdk.multiplayer.MultiplayerGameFeature
import com.parlor.sdk.multiplayer.MultiplayerTableSession
import com.parlor.sdk.multiplayer.PartyGameFeature
import com.parlor.sdk.rules.RosterPolicy
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource

/** Self-contained SDK plugin for Whodunit. */
class WhodunitGamePlugin(
    override val definition: WhodunitDefinition = WhodunitDefinition(),
    private val payloadValidator: PayloadValidator<WhodunitCase> = WhodunitPayloadValidator(),
) : ParlorGamePlugin<WhodunitState, WhodunitAction, WhodunitEvent> {

    override val protocolVersion: Int = WhodunitIds.VERSION
    override val accent: ParlorAccent = ParlorAccent.Amber

    private val codec: WhodunitWireCodec = WhodunitWireCodec(caseLookup = definition::validatedCaseFor)

    override val multiplayer: MultiplayerGameFeature<WhodunitState, WhodunitAction, WhodunitEvent> =
        WhodunitMultiplayerFeature()

    override val party: PartyGameFeature<WhodunitState, WhodunitAction, WhodunitEvent> =
        WhodunitPartyFeature()

    override val local: LocalGameFeature<WhodunitState, WhodunitAction, WhodunitEvent> =
        WhodunitLocalFeature()

    @Composable
    override fun catalogDescriptor(): GameCatalogDescriptor = GameCatalogDescriptor(
        title = stringResource(Res.string.whodunit_title),
        subtitle = stringResource(Res.string.whodunit_subtitle),
        tagline = stringResource(Res.string.whodunit_tagline),
        openLabel = stringResource(Res.string.whodunit_open),
        openContentDescription = stringResource(Res.string.whodunit_open_description),
        genre = stringResource(Res.string.whodunit_genre),
        kicker = stringResource(Res.string.whodunit_kicker),
        accent = ParlorAccent.Amber,
        artwork = ParlorArtwork.CaseFile,
    )

    private inner class WhodunitMultiplayerFeature :
        MultiplayerGameFeature<WhodunitState, WhodunitAction, WhodunitEvent> {

        override val supportedPlayerCounts: IntRange = SHIPPED_WHODUNIT_PLAYER_COUNTS
        override val defaultModeId: ModeId = WhodunitIds.ClassicVoteModeId
        override val defaultSettingsToken: CaseId = CaseId(WhodunitPacks.DEFAULT_CASE_ID)
        override val wireCodec: GameWireCodec<WhodunitState, WhodunitAction> = codec
        override val disconnectedSeatPolicy: DisconnectedSeatPolicy<WhodunitState, WhodunitAction> =
            DisconnectedSeatPolicy.ContinueWithout(
                continueWithoutAction = { WhodunitAction.ContinueWithoutPlayer(it) },
                canContinueWithout = { state, playerId ->
                    state.phase != WhodunitPhase.PostGame &&
                        playerId in state.public.disconnectedPlayers
                },
            )
        override val hostViewMode: HostViewMode = HostViewMode.PrivateSeatOnly
        override val disconnectPresentationMode: DisconnectPresentationMode =
            DisconnectPresentationMode.OverlayWithContinueWithout
        override val supportsRulePresets: Boolean = false
        override val readinessPolicy: GameReadinessPolicy<WhodunitState, WhodunitAction> =
            WhodunitReadinessPolicy
        override val hasPreLobbySetup: Boolean = true

        override fun acceptsSettings(settingsToken: String, playerCount: Int): Boolean =
            playerCount in supportedPlayerCounts &&
                WhodunitPacks.resolve()?.ordinal(settingsToken) != null

        override fun validRoster(players: List<Player>): Boolean =
            RosterPolicy.isValidRoster(players, supportedPlayerCounts)

        override fun isPlayerAction(action: WhodunitAction): Boolean = when (action) {
            is WhodunitAction.AssignRoles,
            is WhodunitAction.MarkPlayerDisconnected,
            is WhodunitAction.MarkPlayerReconnected,
            is WhodunitAction.ContinueWithoutPlayer -> false
            else -> true
        }

        override fun isAllowed(
            action: WhodunitAction,
            actor: PlayerId,
            host: PlayerId,
            state: WhodunitState,
        ): Boolean {
            if (state.public.paused && actor != host) return false
            return WhodunitActionAuthority.isAllowed(
                action = action,
                senderId = actor,
                hostId = host,
                droppedPlayers = state.public.droppedPlayers,
            )
        }

        override fun disconnectedPlayers(state: WhodunitState): Set<PlayerId> =
            state.public.disconnectedPlayers

        override fun isAborted(state: WhodunitState): Boolean =
            state.phase == WhodunitPhase.PostGame && state.public.verdict == null

        override fun isCompleted(state: WhodunitState): Boolean = state.completedPartyMatch

        override fun partyMatchWinners(state: WhodunitState): Set<PlayerId>? =
            state.partyMatchWinners()

        override fun isRematchAction(action: WhodunitAction): Boolean =
            action is WhodunitAction.BeginReplay

        override fun disconnectedAction(playerId: PlayerId): WhodunitAction =
            WhodunitAction.MarkPlayerDisconnected(playerId)

        override fun reconnectedAction(playerId: PlayerId): WhodunitAction =
            WhodunitAction.MarkPlayerReconnected(playerId)

        override fun startAction(seed: Long, state: WhodunitState): WhodunitAction? =
            if (state.phase == WhodunitPhase.Setup) WhodunitAction.AssignRoles(seed) else null

        private var pausedByRoomSuspend: Boolean = false

        override fun roomLifecycleAction(suspended: Boolean, state: WhodunitState): WhodunitAction? =
            if (suspended) {
                val canPause = state.phase is WhodunitPhase.Round &&
                    state.public.voteState !is VoteState.Collecting &&
                    state.privatePerPlayer.values.none { it.privateReviewOpen || it.dossierUnlocked }
                if (!state.public.paused && canPause) {
                    pausedByRoomSuspend = true
                    WhodunitAction.Pause
                } else {
                    null
                }
            } else {
                val shouldResume = pausedByRoomSuspend &&
                    state.public.paused &&
                    state.public.disconnectedPlayers.isEmpty()
                pausedByRoomSuspend = false
                if (shouldResume) WhodunitAction.Resume else null
            }

        override suspend fun resolveContentIdentity(
            settingsToken: CaseId,
            host: SdkHostServices,
        ): GameContentIdentity? {
            val loaded = (host.caseCatalog.loadCase(settingsToken, payloadValidator) as? Result.Success)?.data
                ?: return null
            definition.registerValidatedCase(loaded)
            return loaded.envelope.contentIdentity().toGameContentIdentity()
        }

        override suspend fun validateStartOffer(
            offer: GameStartOffer,
            host: SdkHostServices,
        ): Boolean {
            if (offer.gameId != definition.id || offer.gameVersion != protocolVersion) return false
            if (!RosterPolicy.isValidPlayerId(offer.sessionId.raw)) return false
            if (definition.supportedModes.none { it.id == offer.modeId }) return false
            if (!super.validateStartOffer(offer, host)) return false
            val loaded = (host.caseCatalog.loadCase(offer.caseId, payloadValidator) as? Result.Success)?.data
                ?: return false
            if (!WhodunitRules.isSupportedByCase(loaded, offer.caseId, offer.modeId, offer.players.size)) {
                return false
            }
            if (!offer.matches(loaded.envelope)) return false
            definition.registerValidatedCase(loaded)
            return true
        }

        override suspend fun createInitialHostState(
            config: SessionConfig,
            host: SdkHostServices,
        ): WhodunitState {
            val loaded = when (val result = host.caseCatalog.loadCase(config.caseId, payloadValidator)) {
                is Result.Success -> result.data
                is Result.Failure -> error("Failed to load Whodunit case '${config.caseId.raw}'")
            }
            require(WhodunitRules.isSupportedByCase(loaded, config.caseId, config.modeId, config.players.size)) {
                "Whodunit case '${config.caseId.raw}' is incompatible with session configuration"
            }
            definition.registerValidatedCase(loaded)
            return definition.createInitialState(config)
        }

        override suspend fun createPeerPlaceholderState(
            offer: GameStartOffer,
            host: SdkHostServices,
        ): WhodunitState {
            val loaded = when (val result = host.caseCatalog.loadCase(offer.caseId, payloadValidator)) {
                is Result.Success -> result.data
                is Result.Failure -> error("Failed to load Whodunit case '${offer.caseId.raw}'")
            }
            require(offer.matches(loaded.envelope)) {
                "Whodunit start offer content identity mismatch"
            }
            definition.registerValidatedCase(loaded)
            return definition.projectionPolicy().toPublic(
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
        }

        override suspend fun recordHostDeal(
            previous: WhodunitState?,
            next: WhodunitState,
            host: SdkHostServices,
        ): Boolean {
            if (previous != null && previous.public.caseId == next.public.caseId) return true
            val pack = WhodunitPacks.resolve() ?: return false
            val caseId = next.public.caseId.raw
            return pack.ordinal(caseId) != null && host.contentPacks.record(pack, caseId)
        }

        @Composable
        override fun PreLobbySetup(
            host: SdkHostServices,
            initial: GameLobbySelection,
            onConfirm: (GameLobbySelection) -> Unit,
            onBack: () -> Unit,
            modifier: Modifier,
        ) {
            WhodunitPreLobbySetupFlow(
                host = host,
                onConfirm = onConfirm,
                onBack = onBack,
                initialSelectedCaseId = initial.settingsToken.raw,
                modifier = modifier,
            )
        }

        @Composable
        override fun Table(
            session: MultiplayerTableSession<WhodunitState, WhodunitAction>,
            modifier: Modifier,
        ) {
            WhodunitGameTable(
                state = session.state,
                viewer = WhodunitViewer.MultiDevice(
                    selfPlayerId = session.selfPlayerId,
                    isHost = session.isHost,
                ),
                definition = definition,
                payloadValidator = payloadValidator,
                host = session.host,
                onAction = session.onAction,
                onSetActiveViewer = {},
                onLeave = session.onLeave,
                returnToParty = session.isPartyMatch,
                enabled = session.enabled,
                privacyEpoch = session.privacyEpoch,
                modifier = modifier,
            )
        }
    }

    private inner class WhodunitPartyFeature :
        PartyGameFeature<WhodunitState, WhodunitAction, WhodunitEvent> {

        @Composable
        override fun RulesPreview(playerCount: Int, host: SdkHostServices) {
            Text(
                text = stringResource(Res.string.whodunit_party_rules),
                style = ParlorTheme.typography.bodyMedium,
                color = ParlorTheme.colors.textPrimary,
            )
        }

        override suspend fun selectPartySettings(
            playerCount: Int,
            seed: Long,
            host: SdkHostServices,
        ): GameLobbySelection? {
            val pack = WhodunitPacks.resolve() ?: return null
            val summaries = (host.caseCatalog.listCases(definition.id) as? Result.Success)?.data
                ?: return null
            val classic = WhodunitIds.ClassicVoteModeId
            val eligibleIds = summaries
                .filter { summary ->
                    classic.raw in summary.supportedModes &&
                        playerCount in summary.supportedPlayerCounts.toIntRange()
                }
                .mapTo(mutableSetOf()) { it.caseId }
            val drawnId = pack.draw(
                used = host.contentPacks.usedOrdinals(pack),
                random = RandomSource.seeded(seed),
                eligible = eligibleIds,
            ) ?: return null
            val loaded = (host.caseCatalog.loadCase(CaseId(drawnId), payloadValidator) as? Result.Success)?.data
                ?: return null
            val supported = WhodunitRules.supportedPlayerCountsForCase(
                modeId = classic,
                casePlayerCounts = loaded.envelope.supportedPlayerCounts.toIntRange(),
                availableCharacters = loaded.payload.characters.size,
            ) ?: return null
            if (playerCount !in supported) return null
            definition.registerValidatedCase(loaded)
            return GameLobbySelection(settingsToken = CaseId(drawnId), modeId = classic)
        }
    }

    private inner class WhodunitLocalFeature :
        LocalGameFeature<WhodunitState, WhodunitAction, WhodunitEvent> {

        override val snapshotEngineVersion: Int = WHODUNIT_SNAPSHOT_ENGINE_VERSION.major
        override val snapshotEngineSemVer: SemVer = WHODUNIT_SNAPSHOT_ENGINE_VERSION
        override val readinessPolicy: GameReadinessPolicy<WhodunitState, WhodunitAction> =
            WhodunitReadinessPolicy

        override fun snapshotMetadata(state: WhodunitState, config: SessionConfig): Map<String, String> =
            buildMap {
                put(WHODUNIT_PLAY_MODE_KEY, LocalSessionStartRequest.PASS_AND_PLAY_TAG)
                definition.validatedCaseFor(state.public.caseId)?.envelope?.contentIdentity()?.let { identity ->
                    put(WHODUNIT_CASE_VERSION_KEY, identity.version)
                    put(WHODUNIT_CASE_DIGEST_KEY, identity.digest)
                }
            }

        override fun supportsLocalPlayMode(playModeTag: String?): Boolean =
            WhodunitPlayModePolicy.supportsLocalPlayModeTag(playModeTag)

        override fun isTerminal(state: WhodunitState): Boolean =
            state.phase == WhodunitPhase.PostGame

        override suspend fun validateRestoredSnapshot(
            envelope: RestoredSnapshotEnvelope<WhodunitState>,
            host: SdkHostServices,
        ): SnapshotRecoveryValidation<WhodunitState> {
            val snapshot = envelope.snapshot
            val state = envelope.state
            val playModeTag = snapshot.metadata[WHODUNIT_PLAY_MODE_KEY]
            val version = snapshot.metadata[WHODUNIT_CASE_VERSION_KEY]
            val digest = snapshot.metadata[WHODUNIT_CASE_DIGEST_KEY]
            val headerValid = snapshot.gameId == definition.id &&
                snapshot.phaseId == state.phase.id &&
                snapshot.engineVersion.major == WHODUNIT_SNAPSHOT_ENGINE_VERSION.major &&
                snapshot.engineVersion <= WHODUNIT_SNAPSHOT_ENGINE_VERSION &&
                supportsLocalPlayMode(playModeTag)
            if (!headerValid || version == null || digest == null) {
                return SnapshotRecoveryValidation.Incompatible("Snapshot envelope or content identity is invalid")
            }
            val stateRecoverable = state.phase != WhodunitPhase.PostGame &&
                state.public.disconnectedPlayers.isEmpty() &&
                state.public.droppedPlayers.isEmpty()
            if (!stateRecoverable) {
                return SnapshotRecoveryValidation.Incompatible("Snapshot state is not resumable in local play")
            }
            val identity = try {
                WhodunitContentIdentity(version, digest)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                return SnapshotRecoveryValidation.Incompatible("Malformed Whodunit content identity")
            }
            val loadedCase = (host.caseCatalog.loadCase(state.public.caseId, payloadValidator) as? Result.Success)?.data
                ?: return SnapshotRecoveryValidation.Incompatible("Bundled case unavailable")
            val resumed = ResumedSession(
                sessionId = snapshot.sessionId,
                state = state,
                contentIdentity = identity,
                playModeTag = playModeTag,
            )
            if (validateResumedSessionForCase(resumed, loadedCase) !is Result.Success) {
                return SnapshotRecoveryValidation.Incompatible("Snapshot state does not match case content")
            }
            definition.registerValidatedCase(loadedCase)
            return SnapshotRecoveryValidation.Valid(
                state = state,
                config = SessionConfig(
                    sessionId = snapshot.sessionId,
                    caseId = state.public.caseId,
                    modeId = state.public.modeId,
                    players = state.players,
                    randomSeed = state.hostOnly.randomSeed,
                ),
            )
        }

        @Composable
        override fun Setup(
            host: SdkHostServices,
            onStart: (LocalSessionStartRequest<WhodunitState>) -> Unit,
            onBack: () -> Unit,
            modifier: Modifier,
        ) {
            WhodunitLocalSetupFlow(
                definition = definition,
                payloadValidator = payloadValidator,
                host = host,
                onStart = onStart,
                onBack = onBack,
                modifier = modifier,
            )
        }

        @Composable
        override fun Table(
            session: LocalTableSession<WhodunitState, WhodunitAction>,
            modifier: Modifier,
        ) {
            WhodunitGameTable(
                state = session.state,
                viewer = WhodunitViewer.PassAndPlay,
                definition = definition,
                payloadValidator = payloadValidator,
                host = session.host,
                onAction = session.onAction,
                onSetActiveViewer = session.onSetActiveViewer,
                onLeave = session.onLeave,
                setupSeed = session.hostState.hostOnly.randomSeed,
                enabled = session.enabled,
                privacyEpoch = session.privacyEpoch,
                modifier = modifier,
            )
        }
    }

    companion object {
        private const val SHIPPED_MIN_PLAYERS: Int = 6
        private const val SHIPPED_MAX_PLAYERS: Int = 6
        private const val PEER_PLACEHOLDER_SEED: Long = 0L

        val SHIPPED_WHODUNIT_PLAYER_COUNTS: IntRange = SHIPPED_MIN_PLAYERS..SHIPPED_MAX_PLAYERS
    }
}
