package com.parlor.app.shell.game.multiplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.parlor.app.shell.game.DominoGameShellBinding
import com.parlor.app.shell.game.GhamzaGameShellBinding
import com.parlor.app.shell.game.WordImpostorGameShellBinding
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.PlayerId
import com.parlor.core.result.Result
import com.parlor.designsystem.components.LocalParlorToastState
import com.parlor.designsystem.components.ParlorToastState
import com.parlor.designsystem.localization.AppLanguage
import com.parlor.designsystem.localization.ProvideAppLanguage
import com.parlor.designsystem.localization.asBidiArgument
import com.parlor.designsystem.theme.ParlorTheme
import com.parlor.engine.action.GameAction
import com.parlor.engine.event.GameEvent
import com.parlor.engine.state.GameState
import com.parlor.games.dominoes.DominoDefinition
import com.parlor.games.dominoes.domain.DominoCompetition
import com.parlor.games.dominoes.domain.DominoSettings
import com.parlor.games.ghamza.GhamzaDefinition
import com.parlor.games.ghamza.domain.GhamzaSettings
import com.parlor.games.wordimpostor.WordImpostorDefinition
import com.parlor.games.wordimpostor.domain.WordImpostorSettings
import com.parlor.games.wordimpostor.domain.WordTopic
import com.parlor.networking.room.LocalRoom
import com.parlor.networking.room.PendingAdmission
import com.parlor.networking.room.RoomMember
import com.parlor.networking.testing.InMemoryHostRoom
import com.parlor.networking.testing.InMemoryRoomBus
import com.parlor.storage.settings.InMemorySettingsStore
import com.parlor.storage.settings.SavedGameRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class RoomGameLobbyRenderingTest {
    @Test
    fun public_lobbies_isolate_mixed_direction_names_and_validate_seat_limits_in_both_languages() {
        for (language in listOf(AppLanguage.English, AppLanguage.Arabic)) {
            verifyLobby(DominoGameShellBinding(DominoDefinition()), language)
            verifyLobby(GhamzaGameShellBinding(GhamzaDefinition()), language)
            verifyLobby(WordImpostorGameShellBinding(WordImpostorDefinition()), language)
        }
    }

    @Test
    fun saved_rules_from_another_version_are_rejected_even_with_a_legal_roster() {
        verifyStalePreset(DominoGameShellBinding(DominoDefinition()), DominoSettings(target = 51).caseId)
        verifyStalePreset(GhamzaGameShellBinding(GhamzaDefinition()), GhamzaSettings(attempts = 2).caseId)
        verifyStalePreset(
            WordImpostorGameShellBinding(WordImpostorDefinition()),
            WordImpostorSettings(topic = WordTopic.Movies).caseId,
        )
    }

    private fun <S : GameState, A : GameAction, E : GameEvent> verifyStalePreset(
        spec: MultiplayerGameSpec<S, A, E>, preset: CaseId,
    ) = runComposeUiTest {
        val count = spec.definition.supportedPlayerCounts.first
        val room = object : LocalRoom by InMemoryHostRoom(InMemoryRoomBus(), PlayerId("host"), "Host") {
            override val members = MutableStateFlow(
                (1 until count).map { RoomMember(PlayerId("guest-$it"), "Player $it", true) },
            )
        }
        val settings = InMemorySettingsStore()
        runTest { settings.setSavedGameRules(spec.definition.id, SavedGameRules(spec.version + 1, preset)) }
        val setup = GameHostSetupCheckpoint(spec.kind("setup"), spec.defaultCaseId)
        val toast = ParlorToastState()
        assertEquals(true, spec.acceptsSettings(preset.raw, count))
        setContent {
            CompositionLocalProvider(LocalParlorToastState provides toast) {
                ProvideAppLanguage(AppLanguage.English) {
                    ParlorTheme(reducedMotion = true) {
                        Box(Modifier.size(390.dp, 740.dp)) {
                            HostRoomControls(spec, room, setup, {}, {}, false, Modifier, settings)
                        }
                    }
                }
            }
        }
        onNodeWithText("Load saved rules").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Saved rules aren’t available for this game version or number of players.")
            .performScrollTo().assertIsDisplayed()
        onNodeWithText("Delete saved rules").performScrollTo().assertIsEnabled().performClick()
        onNodeWithText("Load saved rules").assertDoesNotExist()
        runOnIdle { assertEquals(spec.defaultCaseId, setup.state.value.caseId) }
    }

    @Test
    fun first_phone_viewport_keeps_start_feedback_and_leave_visible_with_many_requests() = runComposeUiTest {
        val spec = DominoGameShellBinding(DominoDefinition())
        val requests = MutableStateFlow((1..8).map {
            PendingAdmission(PlayerId("guest-$it"), "Guest $it", isRejoin = false)
        })
        val members = MutableStateFlow(emptyList<RoomMember>())
        val room = object : LocalRoom by InMemoryHostRoom(InMemoryRoomBus(), PlayerId("host"), "Host") {
            override val pendingAdmissions = requests
            override val members = members

            override suspend fun approveAdmission(playerId: PlayerId): Result<Unit, Nothing> {
                val admitted = requests.value.single { it.playerId == playerId }
                members.value = listOf(RoomMember(playerId, admitted.displayName, true))
                requests.value = requests.value - admitted
                return Result.Success(Unit)
            }

            override suspend fun rejectAdmission(playerId: PlayerId): Result<Unit, Nothing> {
                requests.value = requests.value.filterNot { it.playerId == playerId }
                return Result.Success(Unit)
            }
        }
        val setup = GameHostSetupCheckpoint(spec.kind("setup"), spec.defaultCaseId)
        var started = 0
        var left = 0
        val toast = ParlorToastState()
        val settings = InMemorySettingsStore()
        setContent {
            CompositionLocalProvider(LocalParlorToastState provides toast) {
                ProvideAppLanguage(AppLanguage.English) {
                    ParlorTheme(reducedMotion = true) {
                        Box(Modifier.size(390.dp, 740.dp)) {
                            HostRoomControls(spec, room, setup, { started++ }, { left++ }, false, Modifier, settings)
                        }
                    }
                }
            }
        }
        val leave = onNodeWithContentDescription("Leave").assertIsDisplayed().assertIsEnabled()
        onNodeWithText("Start with 1 player").assertIsDisplayed().assertIsNotEnabled()
        onNodeWithText("Approve or decline each join request before starting.").assertIsDisplayed()
        onNodeWithContentDescription("Approve ${"Guest 1".asBidiArgument()}").performScrollTo().performClick()
        val start = onNodeWithText("Start with 2 players").assertIsDisplayed().assertIsNotEnabled()
        for (request in 2..8) {
            val guest = "Guest $request".asBidiArgument()
            onNodeWithContentDescription("Decline $guest").performScrollTo().performClick()
        }
        start.assertIsDisplayed().assertIsEnabled().performClick()
        leave.assertIsDisplayed().performClick()
        runOnIdle { assertEquals(1, started); assertEquals(1, left) }
    }

    @Test
    fun restoring_default_rules_reenables_start_after_a_dominoes_roster_change() {
        for (language in listOf(AppLanguage.English, AppLanguage.Arabic)) {
            runComposeUiTest {
                val spec = DominoGameShellBinding(DominoDefinition())
                val members = MutableStateFlow(
                    (1..3).map { RoomMember(PlayerId("guest-$it"), "Player $it", true) },
                )
                val room = object : LocalRoom by InMemoryHostRoom(InMemoryRoomBus(), PlayerId("host"), "Host") {
                    override val members = members
                }
                val setup = GameHostSetupCheckpoint(spec.kind("setup"), spec.defaultCaseId)
                setup.select(DominoSettings(competition = DominoCompetition.Teams).caseId)
                val toast = ParlorToastState()
                val settings = InMemorySettingsStore()
                var startedWith: CaseId? = null
                setContent {
                    CompositionLocalProvider(LocalParlorToastState provides toast) {
                        ProvideAppLanguage(language) {
                            ParlorTheme(reducedMotion = true) {
                                Box(Modifier.size(390.dp, 740.dp)) {
                                    HostRoomControls(
                                        spec, room, setup, { startedWith = setup.state.value.caseId },
                                        {}, false, Modifier, settings,
                                    )
                                }
                            }
                        }
                    }
                }
                val arabic = language == AppLanguage.Arabic
                onNodeWithText(startLabel(arabic, 4)).assertIsDisplayed().assertIsEnabled()
                runOnIdle { members.value = members.value.take(1) }
                onNodeWithText(startLabel(arabic, 2)).assertIsDisplayed().assertIsNotEnabled()

                val reset = if (arabic) "استعادة القواعد الافتراضية" else "Restore default rules"
                onNodeWithText(reset).performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
                onNodeWithText(reset).assertDoesNotExist()
                onNodeWithText(startLabel(arabic, 2)).assertIsDisplayed().assertIsEnabled().performClick()
                runOnIdle { assertEquals(spec.defaultCaseId, startedWith) }
            }
        }
    }

    @Test
    fun saved_team_rules_load_only_for_a_compatible_roster_and_delete_without_altering_the_current_rules() =
        runComposeUiTest {
            val spec = DominoGameShellBinding(DominoDefinition())
            val teams = DominoSettings(competition = DominoCompetition.Teams).caseId
            val fourSeats = (1..3).map { RoomMember(PlayerId("guest-$it"), "Player $it", true) }
            val members = MutableStateFlow(fourSeats)
            val room = object : LocalRoom by InMemoryHostRoom(InMemoryRoomBus(), PlayerId("host"), "Host") {
                override val members = members
            }
            val setup = GameHostSetupCheckpoint(spec.kind("setup"), spec.defaultCaseId)
            val settings = InMemorySettingsStore()
            val toast = ParlorToastState()
            setup.select(teams)
            var startedWith: CaseId? = null
            setContent {
                CompositionLocalProvider(LocalParlorToastState provides toast) {
                    ProvideAppLanguage(AppLanguage.English) {
                        ParlorTheme(reducedMotion = true) {
                            Box(Modifier.size(390.dp, 740.dp)) {
                                HostRoomControls(spec, room, setup, { startedWith = setup.state.value.caseId },
                                    {}, false, Modifier, settings)
                            }
                        }
                    }
                }
            }

            onNodeWithText("Save these rules").performScrollTo().assertIsEnabled().performClick()
            runOnIdle {
                assertEquals(SavedGameRules(spec.version, teams), settings.savedGameRules.value[spec.definition.id])
                members.value = fourSeats.take(1)
            }
            onNodeWithText("Restore default rules").performScrollTo().performClick()
            onNodeWithText("Load saved rules").performScrollTo().assertIsNotEnabled()
            onNodeWithText("Saved rules aren’t available for this game version or number of players.")
                .performScrollTo().assertIsDisplayed()
            runOnIdle {
                assertEquals(spec.defaultCaseId, setup.state.value.caseId)
                members.value = fourSeats
            }
            onNodeWithText("Load saved rules").performScrollTo().assertIsEnabled().performClick()
            onNodeWithText("Delete saved rules").performScrollTo().performClick()
            onNodeWithText("Load saved rules").assertDoesNotExist()
            onNodeWithText(startLabel(false, 4)).assertIsEnabled().performClick()
            runOnIdle {
                assertEquals(emptyMap(), settings.savedGameRules.value)
                assertEquals(teams, startedWith)
            }
        }

    private fun <S : GameState, A : GameAction, E : GameEvent> verifyLobby(
        spec: MultiplayerGameSpec<S, A, E>, language: AppLanguage,
    ) = runComposeUiTest {
        val hostName = "أحمد (Ahmed 12)"
        val members = MutableStateFlow(emptyList<RoomMember>())
        val requests = MutableStateFlow(emptyList<PendingAdmission>())
        val room = object : LocalRoom by InMemoryHostRoom(InMemoryRoomBus(), PlayerId("host"), hostName) {
            override val members = members
            override val pendingAdmissions = requests
        }
        val setup = GameHostSetupCheckpoint(spec.kind("setup"), spec.defaultCaseId)
        val toast = ParlorToastState()
        val settings = InMemorySettingsStore()
        var starts = 0
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f), LocalParlorToastState provides toast) {
                ProvideAppLanguage(language) {
                    ParlorTheme(reducedMotion = true) {
                        Box(Modifier.size(320.dp, 740.dp)) {
                            HostRoomControls(spec, room, setup, { starts++ }, {}, false, Modifier, settings)
                        }
                    }
                }
            }
        }
        val arabic = language == AppLanguage.Arabic
        onNodeWithText(if (arabic) "المضيف ${hostName.asBidiArgument()}" else "Hosted by ${hostName.asBidiArgument()}")
            .performScrollTo().assertExists()
        onNodeWithText(startLabel(arabic, 1)).performScrollTo().assertIsNotEnabled()
        val minimum = spec.definition.supportedPlayerCounts.first
        runOnIdle {
            members.value = (1 until minimum).map { RoomMember(PlayerId("guest-$it"), "Player $it", true) }
            requests.value = listOf(PendingAdmission(PlayerId("pending"), "سلمى (Salma)", isRejoin = false))
        }
        onNodeWithText(if (arabic) "طلبات الانضمام" else "Join requests").performScrollTo().assertIsDisplayed()
        val admissionHint = if (arabic) {
            "وافق على طلبات الانضمام أو ارفضها قبل البدء."
        } else {
            "Approve or decline each join request before starting."
        }
        onNodeWithText(admissionHint).performScrollTo().assertIsDisplayed()
        onNodeWithText(startLabel(arabic, minimum)).performScrollTo().assertIsNotEnabled()
        runOnIdle { requests.value = emptyList() }
        onNodeWithText(startLabel(arabic, minimum)).performScrollTo().assertIsEnabled().performClick()
        runOnIdle { assertEquals(1, starts) }
        val maximum = spec.definition.supportedPlayerCounts.last
        runOnIdle {
            members.value = (1 until maximum).map { RoomMember(PlayerId("guest-$it"), "Player $it", true) }
        }
        onNodeWithText(startLabel(arabic, maximum)).performScrollTo().assertIsEnabled()
        runOnIdle {
            members.value = members.value + RoomMember(PlayerId("extra"), "Extra Player", true)
        }
        onNodeWithText(startLabel(arabic, maximum + 1)).performScrollTo().assertIsNotEnabled()
    }

    private fun startLabel(arabic: Boolean, count: Int): String = when {
        !arabic -> if (count == 1) "Start with 1 player" else "Start with $count players"
        count == 1 -> "ابدأ بلاعب واحد (1)"
        count == 2 -> "ابدأ بلاعبين (2)"
        count <= 10 -> "ابدأ بـ $count لاعبين"
        else -> "ابدأ بـ $count لاعبًا"
    }
}
