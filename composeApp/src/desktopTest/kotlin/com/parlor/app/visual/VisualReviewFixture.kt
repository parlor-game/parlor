package com.parlor.app.visual

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.parlor.app.AppNavigationBar
import com.parlor.app.AppTopLevelDestination
import com.parlor.app.shell.game.DefaultGameShellRegistry
import com.parlor.app.shell.game.DominoGameShellBinding
import com.parlor.app.shell.game.GameShellBinding
import com.parlor.app.shell.game.GhamzaGameShellBinding
import com.parlor.app.shell.game.LastLightGameShellBinding
import com.parlor.app.shell.game.MafiaGameShellBinding
import com.parlor.app.shell.game.WhodunitGameShellBinding
import com.parlor.app.shell.game.WordImpostorGameShellBinding
import com.parlor.app.shell.game.multiplayer.GameHostSetupCheckpoint
import com.parlor.app.shell.game.multiplayer.HostRoomControls
import com.parlor.app.shell.game.multiplayer.MultiplayerGameSpec
import com.parlor.app.shell.game.multiplayer.kind
import com.parlor.app.shell.home.HomeScreen
import com.parlor.app.shell.party.PartyScreen
import com.parlor.app.shell.party.PlaylistWire
import com.parlor.app.shell.playmode.PlayModePickerScreen
import com.parlor.app.shell.profile.ProfileScreen
import com.parlor.app.shell.results.LocalResultShareAction
import com.parlor.app.shell.results.MatchResultFixtures
import com.parlor.app.shell.results.MatchSummaryShareCard
import com.parlor.app.shell.results.PlatformShareBridge
import com.parlor.app.shell.results.ShareResult
import com.parlor.app.shell.results.rememberResultShareAction
import com.parlor.app.shell.settings.SettingsScreen
import com.parlor.core.ids.PlayerId
import com.parlor.core.result.Result
import com.parlor.designsystem.components.LibrarySurface
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.parlorSafeContentPadding
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.results.LocalPublicMatchSummary
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.designsystem.theme.ThemeMode
import com.parlor.games.dominoes.DominoDefinition
import com.parlor.games.ghamza.GhamzaDefinition
import com.parlor.games.ghamza.domain.GhamzaProjection
import com.parlor.games.ghamza.ui.GhamzaTable
import com.parlor.games.ghamza.ui.completedMatchOutcome
import com.parlor.games.lastlight.LastLightDefinition
import com.parlor.games.lastlight.domain.model.AvailableActions
import com.parlor.games.lastlight.domain.model.Card
import com.parlor.games.lastlight.domain.model.CardRank
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.ui.game.GameplayScreen
import com.parlor.games.lastlight.ui.theme.LastLightTheme
import com.parlor.games.mafia.MafiaDefinition
import com.parlor.games.mafia.domain.settings.MafiaSettingsPresets
import com.parlor.games.mafia.ui.screens.setup.MafiaSetupScreen
import com.parlor.games.whodunit.WhodunitDefinition
import com.parlor.games.whodunit.ui.screens.setup.PlayerCountScreen
import com.parlor.games.wordimpostor.WordImpostorDefinition
import com.parlor.networking.protocol.GameProtocolRef
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.RoomInfo
import com.parlor.networking.room.RoomMember
import com.parlor.networking.testing.InMemoryHostRoom
import com.parlor.networking.testing.InMemoryRoomBus
import com.parlor.session.lobby.PartyGame
import com.parlor.session.lobby.ProcessPartySession
import com.parlor.session.lobby.ProcessPartySessionOwner
import com.parlor.storage.profile.InMemoryProfileStatsStore
import com.parlor.storage.profile.MatchHistoryRecord
import com.parlor.storage.profile.MatchParticipant
import com.parlor.storage.profile.MatchStanding
import com.parlor.storage.settings.InMemorySettingsStore
import com.parlor.storage.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import org.koin.compose.KoinApplication
import org.koin.dsl.module

internal enum class ReviewScreen(val id: String) {
    Home("home-catalog"),
    Profile("profile-achievements"),
    Settings("settings"),
    PlayMode("play-mode"),
    HostLobby("host-lobby"),
    PartyLobby("party-night-lobby"),
    Results("results"),
    ShareCard("share-card"),
    Whodunit("whodunit-setup"),
    Mafia("mafia-setup"),
    LastLight("last-light-gameplay"),
    WordImpostor("word-impostor-setup"),
    Ghamza("ghamza-setup"),
    Dominoes("egyptian-dominoes-setup"),
}

/** Supplies deterministic public or own-seat data to the shipping composables. */
internal class VisualReviewFixture(language: AppLanguage, theme: ThemeMode) {
    private val arabic = language == AppLanguage.Arabic
    private val playerNames = if (arabic) listOf("ليلى", "سارة", "مازن") else listOf("Layla", "Sara", "Mazen")
    val displayName = playerNames.first()
    private val settings = InMemorySettingsStore(
        initialLanguageOverride = language.tag,
        initialThemeMode = theme.tag,
        initialPreferredDisplayName = displayName,
    )
    private val profile = InMemoryProfileStatsStore()
    private val whodunit = WhodunitGameShellBinding(WhodunitDefinition(Json.Default))
    private val mafia = MafiaGameShellBinding(MafiaDefinition(Json.Default))
    private val dominoes = DominoGameShellBinding(DominoDefinition())
    private val ghamza = GhamzaGameShellBinding(GhamzaDefinition())
    private val wordImpostor = WordImpostorGameShellBinding(WordImpostorDefinition())
    private val games: List<GameShellBinding> = listOf(
        whodunit, mafia, LastLightGameShellBinding(LastLightDefinition()), dominoes, ghamza, wordImpostor,
    )
    private val host = PlayerId("visual-host")
    private val hostRoom = object : LocalRoom by InMemoryHostRoom(InMemoryRoomBus(), host, displayName) {
        override val info = MutableStateFlow(RoomInfo("WX2Y3Z", displayName, host, RoomInfo.Status.Hosting))
        override val members = MutableStateFlow(
            playerNames.drop(1).mapIndexed { index, name -> RoomMember(PlayerId("visual-guest-$index"), name, true) },
        )
    }
    private val partyGames = games.map { binding ->
        val contract = checkNotNull(binding.multiplayerContract)
        PartyGame(GameProtocolRef(contract.gameId, contract.gameVersion), contract.supportedPlayerCounts)
    }
    private val partyTransport = PlaylistWire(partyGames.map { it.protocol })
    private lateinit var partyOwner: ProcessPartySessionOwner

    suspend fun prepare(scope: CoroutineScope, screens: List<ReviewScreen>) {
        if (ReviewScreen.Profile in screens) {
            profile.recordMatch(
                MatchHistoryRecord(
                    "match:visual-review", ghamza.definition.id,
                    listOf(
                        MatchParticipant(displayName, MatchStanding.Win),
                        MatchParticipant(playerNames[1], MatchStanding.Loss),
                    ),
                    localSeatIndex = 0,
                ),
            )
        }
        if (ReviewScreen.PartyLobby in screens) {
            partyOwner = ProcessPartySessionOwner(partyTransport, scope)
            val initial = partyGames.first { it.protocol.gameId == wordImpostor.definition.id }
            val roomName = if (arabic) "ليلة الأصدقاء" else "Friends Game Night"
            val result = partyOwner.host(displayName, partyGames.toSet(), initial, roomName)
            check(result is Result.Success && result.data is ProcessPartySession.Host) { "Cannot prepare Party Night: $result" }
        }
    }

    @Composable
    fun Render(screen: ReviewScreen) {
        when (screen) {
            ReviewScreen.Home -> Box(Modifier.fillMaxSize()) {
                HomeScreen(games, {}, Modifier.fillMaxSize(), onParty = {}, onOpenProfile = {})
                AppNavigationBar(AppTopLevelDestination.Games, {}, Modifier.align(Alignment.BottomCenter))
            }
            ReviewScreen.Profile -> Box(Modifier.fillMaxSize()) {
                ProfileScreen(
                    settings, rememberCoroutineScope(), Modifier.fillMaxSize(), profile,
                    games.associate { it.definition.id to it.catalogPresentation().title },
                )
                AppNavigationBar(AppTopLevelDestination.Profile, {}, Modifier.align(Alignment.BottomCenter))
            }
            ReviewScreen.Settings -> KoinApplication(application = { modules(module { single<SettingsStore> { settings } }) }) {
                Box(Modifier.fillMaxSize()) {
                    SettingsScreen(rememberCoroutineScope(), Modifier.fillMaxSize(), onOpenProfile = {})
                    AppNavigationBar(AppTopLevelDestination.Settings, {}, Modifier.align(Alignment.BottomCenter))
                }
            }
            ReviewScreen.PlayMode -> PlayModePickerScreen(
                onModeSelected = {}, onHost = {}, onJoin = {}, onBack = {},
                presentation = whodunit.catalogPresentation(),
                capabilities = whodunit.capabilities,
                supportedPlayerCounts = whodunit.multiplayerContract.supportedPlayerCounts,
            )
            ReviewScreen.HostLobby -> DominoHostLobby()
            ReviewScreen.PartyLobby -> PartyScreen(
                partyOwner, partyTransport, DefaultGameShellRegistry(games), settings,
                invitation = null, privateContentCovered = false, backRequest = 0, onExit = {},
            )
            ReviewScreen.Results -> Results(showCardOnly = false)
            ReviewScreen.ShareCard -> Results(showCardOnly = true)
            ReviewScreen.Whodunit -> PlayerCountScreen(
                whodunit.definition.supportedPlayerCounts, whodunit.multiplayerContract.supportedPlayerCounts,
                onCountSelected = {}, onBack = {},
            )
            ReviewScreen.Mafia -> MafiaSetupScreen(6, MafiaSettingsPresets.forPlayerCount(6), {})
            ReviewScreen.LastLight -> LastLightGame()
            ReviewScreen.WordImpostor -> Setup(wordImpostor, wordImpostor.catalogPresentation().title)
            ReviewScreen.Ghamza -> Setup(ghamza, ghamza.catalogPresentation().title)
            ReviewScreen.Dominoes -> Setup(dominoes, dominoes.catalogPresentation().title)
        }
    }

    @Composable
    private fun DominoHostLobby() {
        val setup = remember { GameHostSetupCheckpoint(dominoes.kind("setup"), dominoes.defaultCaseId) }
        HostRoomControls(
            dominoes, hostRoom, setup, {}, {}, false, Modifier, settings, dominoes.catalogPresentation(),
        )
    }

    @Composable
    private fun Setup(spec: MultiplayerGameSpec<*, *, *>, title: String) {
        ReviewPanel {
            Text(title, color = ParlorTheme.colors.textPrimary, style = ParlorTheme.typography.headingLarge)
            spec.Settings(spec.defaultCaseId, spec.definition.supportedPlayerCounts.first, enabled = true, onChange = {})
        }
    }

    @Composable
    private fun Results(showCardOnly: Boolean) {
        val state = remember {
            val fixture = MatchResultFixtures.ghamza()
            val self = MatchResultFixtures.first
            val projection = GhamzaProjection.toPlayer(fixture, self).state
            projection.copy(players = projection.players.zip(playerNames) { player, name ->
                player.copy(displayName = name)
            })
        }
        val bridge = remember { PlatformShareBridge { _, _ -> ShareResult.Finished } }
        val shareAction = rememberResultShareAction(bridge, LocalParlorToastState.current)
        CompositionLocalProvider(
            LocalResultShareAction provides shareAction,
            LocalPublicMatchSummary provides { MatchSummaryShareCard(it) },
        ) {
            if (showCardOnly) {
                ReviewPanel { MatchSummaryShareCard(checkNotNull(state.completedMatchOutcome())) }
            } else {
                GhamzaTable(state, MatchResultFixtures.first, true, true, 0, {}, {})
            }
        }
    }

    @Composable
    private fun LastLightGame() {
        val view = remember {
            val fixture = MatchResultFixtures.lastLight()
            fixture.copy(
                phase = GamePhase.PLAYING,
                players = fixture.players.zip(playerNames) { player, name -> player.copy(displayName = name) },
                yourHand = listOf(Card("visual-card", CardRank.STAR)),
                turnPlayerId = fixture.viewerId,
                availableActions = AvailableActions(canPlay = true, maxPlayableCards = 1),
                winnerId = null,
            )
        }
        LastLightTheme {
            GameplayScreen(
                view, isHost = true, canSendAction = true, pendingAction = null, privateContentVisible = true,
                canAdvanceRound = false, canReturnToLobby = true,
                onPlay = {}, onChallenge = {}, onNextRound = {}, onReturnToLobby = {},
            )
        }
    }
}

@Composable
private fun ReviewPanel(content: @Composable () -> Unit) {
    LibrarySurface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).parlorSafeContentPadding(ParlorTheme.spacing.l),
            verticalArrangement = Arrangement.spacedBy(ParlorTheme.spacing.m),
        ) {
            content()
        }
    }
}
