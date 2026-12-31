package com.parlor.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Structural guard for custom Compose interactions that cannot be exercised by
 * the repository's headless domain tests. Physical TalkBack/VoiceOver remains
 * a release gate; these assertions prevent known inaccessible implementations
 * from silently returning before that matrix runs.
 */
class ProductionUiAccessibilityContractTest {
    private val root: File by lazy(::findProjectRoot)

    @Test
    fun ios_app_settings_uses_the_supported_async_uikit_api() {
        val source = read(
            "composeApp/src/iosMain/kotlin/com/parlor/app/permissions/P2pPermissionGate.ios.kt",
        )

        assertContains(source, "NSURL.URLWithString(UIApplicationOpenSettingsURLString)")
        assertTrue(
            Regex(
                "UIApplication\\.sharedApplication\\.openURL\\(\\s*settingsUrl,\\s*" +
                    "options = emptyMap<Any\\?, Any>\\(\\),\\s*completionHandler = null,?\\s*\\)",
            ).containsMatchIn(source),
            "Settings must use openURL:options:completionHandler:, not deprecated openURL:",
        )
        assertFalse(Regex("\\.openURL\\(\\s*settingsUrl\\s*\\)").containsMatchIn(source))
    }

    @Test
    fun wax_seal_exposes_a_one_shot_button_action_beside_pointer_hold() {
        val source = read(
            "game-modes/whodunit/src/commonMain/kotlin/com/parlor/games/whodunit/" +
                "ui/components/WaxSealReveal.kt",
        )

        assertContains(source, "role = Role.Button")
        assertContains(source, "onClick(label = a11y)")
        assertContains(source, ".pointerInput(reduced, completed, holdMs)")
    }

    @Test
    fun mafia_target_rows_expose_radio_selection_and_revalidate_stale_selection() {
        val source = read(
            "game-modes/mafia/src/commonMain/kotlin/com/parlor/games/mafia/" +
                "ui/screens/night/TargetPickerScreen.kt",
        )

        assertContains(source, ".selectable(")
        assertContains(source, "role = Role.RadioButton")
        assertContains(source, "val validSelection")
        assertFalse(source.contains(".clickable(enabled = target.enabled"))
    }

    @Test
    fun recovery_surfaces_are_announced_and_continuous_indicators_are_motion_aware() {
        listOf(
            "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/" +
                "ReconnectingOverlay.kt",
            "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/" +
                "HostDisconnectedOverlay.kt",
            "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/" +
                "OfflineBanner.kt",
        ).forEach { path ->
            assertContains(read(path), "liveRegion")
        }

        val activitySources = listOf(
            "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/" +
                "CandleFlame.kt",
            "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/" +
                "ReconnectingOverlay.kt",
            "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/" +
                "OfflineBanner.kt",
            "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/" +
                "ParlorButton.kt",
        )
        activitySources.forEach { path ->
            assertContains(read(path), "ParlorActivityIndicator")
        }
    }

    @Test
    fun passive_waiting_surfaces_do_not_publish_no_op_click_actions() {
        val router = read(
            "game-modes/whodunit/src/commonMain/kotlin/com/parlor/games/whodunit/" +
                "ui/flow/WhodunitPhaseRouter.kt",
        )
        assertFalse(router.contains("onTap = {}"))
        assertFalse(router.contains("peer cannot acknowledge"))
        assertFalse(router.contains("only the named player's device"))
        assertContains(router, "onAcknowledge = null")
        assertContains(router, "is VoteTurnPresentation.WaitingForVoter -> {")
        assertContains(router, "PeerWaitingForHostScreen(")

        val mafiaRouter = read(
            "game-modes/mafia/src/commonMain/kotlin/com/parlor/games/mafia/ui/flow/" +
                "multidevice/MafiaMultiDevicePhaseRouter.kt",
        )
        assertFalse(mafiaRouter.contains(".value ==="))
        assertFalse(
            mafiaRouter.contains("MafiaAction.ResolveNight"),
            "Multiplayer night resolution must remain owned by the retained host progression driver",
        )
        assertContains(mafiaRouter, "canAcknowledgeAnnouncement(state, selfPlayerId)")
        assertContains(mafiaRouter, "onAcknowledged = if (mayAcknowledge)")
    }

    @Test
    fun game_catalog_renders_only_registered_shipping_games() {
        val home = read("composeApp/src/commonMain/kotlin/com/parlor/app/shell/home/HomeScreen.kt")
        val english = read("composeApp/src/commonMain/composeResources/values/strings.xml")
        val arabic = read("composeApp/src/commonMain/composeResources/values-ar/strings.xml")

        assertContains(home, "val sizedGames = games.filter { game -> partySize?.let { it in game.groupSizes() } ?: true }")
        assertContains(home, "val filteredGames = sizedGames.filter { selectedFilter.accepts(it.capabilities) }")
        assertContains(home, "FeaturedGames(filteredGames, onGameSelected)")
        assertContains(home, "items = filteredGames")
        assertContains(home, "game.definition.id")
        assertFalse(home.contains("WhodunitIds"))
        assertFalse(home.contains("MafiaIds"))
        assertFalse(home.contains("ComingSoonTile"))
        assertFalse(english.contains("home_coming_soon_state"))
        assertFalse(arabic.contains("home_coming_soon_state"))
    }

    @Test
    fun nullable_language_override_and_platform_motion_preference_reach_the_app_shell() {
        val app = read("composeApp/src/commonMain/kotlin/com/parlor/app/App.kt")
        val settings = read(
            "composeApp/src/commonMain/kotlin/com/parlor/app/shell/settings/SettingsScreen.kt",
        )

        assertContains(app, "languageTag?.let(AppLanguage::fromTag)")
        assertContains(app, "rememberSystemReducedMotion()")
        assertContains(app, "shouldReduceMotion(")
        assertContains(settings, "settings.setLanguageOverride(null)")
        assertContains(settings, ".selectableGroup()")
        assertContains(settings, "ParlorThemePreview(mode")
        assertContains(settings, "ParlorOptionChipRow(")
        val controls = read("shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/ParlorSettings.kt")
        assertContains(controls, "modifier.fillMaxWidth().selectableGroup()")
        assertContains(controls, "modifier = Modifier.fillMaxWidth().selectableGroup()")
    }

    @Test
    fun ios_host_leaves_keyboard_insets_to_compose_without_removing_the_privacy_cover() {
        val host = read("iosApp/iosApp/ContentView.swift")
        assertContains(host, ".ignoresSafeArea(.all, edges: .all)")
        assertContains(host, ".accessibilityHidden(scenePhase != .active)")
        assertContains(host, "if scenePhase != .active {")
        assertContains(host, "Color.black")
        assertContains(host, "MainViewControllerKt.NotifyAppInactive()")
        assertContains(host, "MainViewControllerKt.NotifyAppBackgrounded()")
        assertContains(
            read("composeApp/src/iosMain/kotlin/com/parlor/app/MainViewController.kt"),
            "onFocusBehavior = OnFocusBehavior.DoNothing",
        )

        listOf("NameInputScreen.kt", "JoinPromptScreen.kt").forEach { file ->
            val source = read("composeApp/src/commonMain/kotlin/com/parlor/app/shell/multiplayer/$file")
            assertContains(source, ".parlorImePadding()")
            assertContains(source, ".verticalScroll(rememberScrollState())")
        }
    }

    @Test
    fun shell_done_actions_dismiss_the_software_keyboard() {
        val textField = read(
            "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/" +
                "ParlorTextField.kt",
        )
        assertContains(textField, "keyboardActions: KeyboardActions")
        assertContains(textField, "keyboardActions = keyboardActions")

        listOf(
            "composeApp/src/commonMain/kotlin/com/parlor/app/shell/multiplayer/" +
                "JoinPromptScreen.kt",
            "composeApp/src/commonMain/kotlin/com/parlor/app/shell/multiplayer/" +
                "NameInputScreen.kt",
        ).forEach { path ->
            val source = read(path)
            assertContains(source, "keyboardActions = KeyboardActions(")
            assertContains(source, "onDone = {")
            assertContains(source, "focusManager.clearFocus()")
            assertContains(source, "keyboardController?.hide()")
        }
    }

    @Test
    fun fullscreen_recovery_and_confirmation_states_hide_or_replace_interactive_content() {
        val gamePanels = read(
            "composeApp/src/commonMain/kotlin/com/parlor/app/shell/game/multiplayer/" +
                "GamePanels.kt",
        )
        val peerLobby = read(
            "composeApp/src/commonMain/kotlin/com/parlor/app/shell/game/multiplayer/" +
                "PeerGameLobby.kt",
        )
        val hostedLobby = read(
            "composeApp/src/commonMain/kotlin/com/parlor/app/shell/game/multiplayer/" +
                "HostedGameLobby.kt",
        )
        val reveal = read(
            "game-modes/whodunit/src/commonMain/kotlin/com/parlor/games/whodunit/ui/flow/" +
                "WhodunitPhaseRouter.kt",
        )
        val privacyDialog = read(
            "game-modes/whodunit/src/commonMain/kotlin/com/parlor/games/whodunit/ui/screens/" +
                "safety/PrivacyConcernOverlay.kt",
        )

        assertContains(gamePanels, "gate is HostStartGateState.Failed -> RoomGameStatus(")
        assertContains(gamePanels, "gate != HostStartGateState.Started -> RoomGameStatus(")
        assertContains(gamePanels, "connection.hostLost || connection.selfOffline -> RoomGameStatus(")
        assertContains(gamePanels, "visibility.privateContentCovered -> RoomGameStatus(")
        assertContains(gamePanels, "canOfferContinueWithout -> HostDisconnectRecoverySurface(")
        assertContains(gamePanels, "ContinueWithoutDialog(")
        assertContains(gamePanels, "HostDisconnectedOverlay(")
        assertContains(peerLobby, "confirm -> SessionExitConfirmation(")
        assertContains(hostedLobby, "model.confirm -> SessionExitConfirmation(")
        assertTrue(Regex("if \\(privacyOpen\\)").findAll(reveal).count() == 2)
        assertContains(privacyDialog, "variant = ParlorButtonVariant.Destructive")

        val reconnecting = read(
            "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/" +
                "ReconnectingOverlay.kt",
        )
        assertContains(reconnecting, "awaitPointerEvent(PointerEventPass.Initial)")
    }

    @Test
    fun platform_locale_overrides_are_commit_scoped_and_do_not_mutate_shared_resources() {
        val android = read(
            "shared/design-system/src/androidMain/kotlin/com/parlor/designsystem/localization/" +
                "LocalAppLocale.android.kt",
        )
        val ios = read(
            "shared/design-system/src/iosMain/kotlin/com/parlor/designsystem/localization/" +
                "LocalAppLocale.ios.kt",
        )
        val iosOwner = read(
            "shared/design-system/src/iosMain/kotlin/com/parlor/designsystem/localization/" +
                "IosLanguageOverrideOwner.kt",
        )
        val desktop = read(
            "shared/design-system/src/desktopMain/kotlin/com/parlor/designsystem/localization/" +
                "LocalAppLocale.desktop.kt",
        )

        listOf(android, ios, desktop).forEach { source ->
            assertContains(source, "DisposableEffect(")
            assertContains(source, "onDispose")
        }
        assertFalse(android.contains("updateConfiguration"))
        assertFalse(android.contains("@Suppress(\"DEPRECATION\")"))
        assertContains(android, "androidLocaleOverrides.acquire(requestedDefaults)")
        assertContains(android, "DisposableEffect(applicationContext, languageTag, requestedDefaults)")
        assertContains(android, "applicationContext.registerComponentCallbacks(callbacks)")
        assertContains(android, "override fun onConfigurationChanged(newConfig: Configuration)")
        assertContains(android, "defaults = defaultLocales(languageTag, newConfig.locales)")
        assertContains(android, "platformDefaults = newConfig.locales")
        assertContains(android, "onDispose {\n            try {\n" +
            "                applicationContext.unregisterComponentCallbacks(callbacks)\n" +
            "            } finally {\n                try {\n                    releaseLocale()\n" +
            "                } finally {\n                    releaseResources?.invoke()")
        assertContains(android, "read = { LocaleList.getAdjustedDefault() }")
        assertContains(android, "LocaleList.setDefault(defaults)")
        assertTrue(android.indexOf("LocaleList.setDefault") > android.indexOf("DisposableEffect("))
        assertContains(ios, "val overrideOwner = remember {")
        assertContains(ios, "IosLanguageOverrideOwner(")
        assertContains(ios, "DisposableEffect(languageTag) {\n        overrideOwner.apply(languageTag)")
        assertContains(ios, "onDispose {\n            overrideOwner.release()")
        assertFalse(ios.contains(".setObject("), "Preference writes belong to the effect-owned override owner")
        assertContains(iosOwner, "defaults.persistentDomainForName(applicationDomain)")
        assertContains(iosOwner, "domain[APPLE_LANGUAGES_KEY] == listOf(installed)")
        assertFalse(iosOwner.contains("arrayForKey("), "Do not promote a resolved OS fallback to owned state")
        assertTrue(desktop.indexOf("Locale.setDefault") > desktop.indexOf("DisposableEffect("))
    }

    @Test
    fun android_framework_locale_authority_uses_owned_configuration_resources() {
        val prefix = "shared/design-system/src/androidMain/kotlin/com/parlor/designsystem/localization/"
        val owner = read(prefix + "LocaleAwareApplication.kt")
        val adapter = read(prefix + "LocalAppLocale.android.kt")
        val application = read("composeApp/src/androidMain/kotlin/com/parlor/app/ParlorApplication.kt")

        assertContains(application, "class ParlorApplication : LocaleAwareApplication()")
        assertContains(owner, "override fun getResources(): Resources = localizedContext?.resources ?: super.getResources()")
        assertContains(owner, "@Volatile\n    private var localizedContext: Context? = null")
        assertContains(owner, "ScopedLocaleOverrides<Context?>")
        assertContains(owner, "baseContext.createConfigurationContext(")
        assertContains(owner, "Configuration().apply { setLocale(Locale.forLanguageTag(tag)) }")
        assertContains(owner, "resourceOverrides.acquire(context)")
        assertContains(owner, "check(Looper.myLooper() == Looper.getMainLooper())")
        assertFalse(owner.contains("updateConfiguration"))
        assertFalse(owner.contains("Locale.getDefault"), "The reset source must not depend on already-reset defaults")
        assertFalse(owner.contains("Configuration(baseContext.resources.configuration)"), "Only locale is overridden")
        assertContains(adapter, "(applicationContext as? LocaleAwareApplication)?.acquireLocaleResources(languageTag)")
        assertContains(adapter, "val ordered = orderedLocaleDefaults(")
        assertContains(adapter, "if (languageTag == null) return platformDefaults")
        assertContains(adapter, "LocaleList.forLanguageTags(ordered.joinToString(\",\") { it.toLanguageTag() })")
        assertContains(adapter, "platformDefaults = List(platformDefaults.size()) { platformDefaults[it] }")
    }

    @Test
    fun localized_format_resources_use_the_platform_formatter() {
        productionKotlinFiles().forEach { sourceFile ->
            val source = sourceFile.readText()
            assertFalse(
                Regex("""\.replace\(\"%[0-9]+\\\$[sd]\"""").containsMatchIn(source),
                "Manual format replacement bypasses localization in " +
                    sourceFile.relativeTo(root).path,
            )
        }
    }

    @Test
    fun every_custom_click_or_selection_surface_declares_an_accessibility_role() {
        productionKotlinFiles().forEach { sourceFile ->
            val source = sourceFile.readText()
            Regex("\\.(clickable|selectable|toggleable)\\s*\\(").findAll(source).forEach { match ->
                val end = (match.range.last + INTERACTION_WINDOW_CHARS).coerceAtMost(source.length)
                val invocation = source.substring(match.range.first, end)
                assertContains(
                    invocation,
                    "role = Role.",
                    message =
                        "Missing role near ${sourceFile.relativeTo(root).path}:" +
                            lineAt(source, match.range.first),
                )
            }
        }
    }

    @Test
    fun controls_use_vector_icons_instead_of_font_dependent_text_glyphs() {
        val forbiddenIconLiterals = listOf("⚙", "←", "→", "‹", "›", "II", "+", "−")
        productionKotlinFiles().forEach { sourceFile ->
            val source = sourceFile.readText()
            forbiddenIconLiterals.forEach { literal ->
                val textAssignment = Regex(
                    """(?:text|label|glyph)\s*=\s*${Regex.escape("\"$literal\"")}""",
                )
                assertFalse(
                    textAssignment.containsMatchIn(source),
                    "Text icon $literal found in ${sourceFile.relativeTo(root).path}",
                )
            }
        }

        assertContains(
            read("composeApp/src/commonMain/kotlin/com/parlor/app/AppNavigationHost.kt"),
            "icon = ParlorIcons.Settings",
        )
        val dock = read("composeApp/src/commonMain/kotlin/com/parlor/app/AppNavigationHost.kt")
        assertContains(dock, "icon = ParlorIcons.GamesGrid")
        assertContains(dock, "icon = ParlorIcons.Profile")
        assertContains(
            read("composeApp/src/commonMain/kotlin/com/parlor/app/shell/home/HomeScreen.kt"),
            "imageVector = ParlorIcons.Forward",
        )
        assertContains(
            read(
                "game-modes/whodunit/src/commonMain/kotlin/com/parlor/games/whodunit/" +
                    "ui/flow/WhodunitGameFlow.kt",
            ),
            "icon = ParlorIcons.Pause",
        )
        val mafiaSetup = read(
            "game-modes/mafia/src/commonMain/kotlin/com/parlor/games/mafia/" +
                "ui/screens/setup/MafiaSetupScreen.kt",
        )
        assertContains(mafiaSetup, "ParlorStepperRow(")
        val stepper = read(
            "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/ParlorSettings.kt",
        )
        assertContains(stepper, "CompactStepperButton(ParlorIcons.Remove, decreaseDescription")
        assertContains(stepper, "CompactStepperButton(ParlorIcons.Add, increaseDescription")
        assertContains(
            read(
                "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/" +
                    "components/EmptyState.kt",
            ),
            "icon: ImageVector = ParlorIcons.FolderOpen",
        )

        val mafiaResources = listOf(
            "game-modes/mafia/src/commonMain/composeResources/values/strings.xml",
            "game-modes/mafia/src/commonMain/composeResources/values-ar/strings.xml",
        )
        mafiaResources.forEach { path ->
            val resources = read(path)
            assertFalse(resources.contains("settings_role_count_decrement_label"))
            assertFalse(resources.contains("settings_role_count_increment_label"))
        }
    }

    @Test
    fun fullscreen_text_surfaces_keep_actions_reachable_with_large_text() {
        val expectedScrollContainers = mapOf(
            "game-modes/mafia/src/commonMain/kotlin/com/parlor/games/mafia/ui/" +
                "components/MafiaTable.kt" to 1,
            "game-modes/whodunit/src/commonMain/kotlin/com/parlor/games/whodunit/ui/" +
                "components/WhodunitTable.kt" to 1,
            "game-modes/mafia/src/commonMain/kotlin/com/parlor/games/mafia/ui/" +
                "components/MafiaCover.kt" to 2,
            "game-modes/mafia/src/commonMain/kotlin/com/parlor/games/mafia/ui/" +
                "screens/announce/NightAnnouncementScreen.kt" to 1,
            "game-modes/mafia/src/commonMain/kotlin/com/parlor/games/mafia/ui/" +
                "screens/handoff/MafiaHandoffScreens.kt" to 2,
            "game-modes/mafia/src/commonMain/kotlin/com/parlor/games/mafia/ui/" +
                "screens/night/DetectiveInspectScreen.kt" to 1,
            "game-modes/mafia/src/commonMain/kotlin/com/parlor/games/mafia/ui/flow/" +
                "multidevice/MafiaMultiDevicePhaseRouter.kt" to 1,
            "game-modes/whodunit/src/commonMain/kotlin/com/parlor/games/whodunit/ui/" +
                "components/CandlelitCover.kt" to 2,
            "game-modes/whodunit/src/commonMain/kotlin/com/parlor/games/whodunit/ui/" +
                "screens/reveal/CharacterRevealScreens.kt" to 2,
            "game-modes/whodunit/src/commonMain/kotlin/com/parlor/games/whodunit/ui/" +
                "screens/round/RoundScreens.kt" to 3,
            "game-modes/whodunit/src/commonMain/kotlin/com/parlor/games/whodunit/ui/" +
                "screens/safety/PauseOverlay.kt" to 2,
            "game-modes/whodunit/src/commonMain/kotlin/com/parlor/games/whodunit/ui/" +
                "screens/safety/PrivacyConcernOverlay.kt" to 1,
            "shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/" +
                "ReconnectingOverlay.kt" to 1,
        )

        // Game table components own scrolling for their callers and are checked above as well.
        val scrollContainer = Regex("""\.verticalScroll\(|^\s+(?:MafiaTable|WhodunitTable)\(""", RegexOption.MULTILINE)
        expectedScrollContainers.forEach { (path, expectedMinimum) ->
            val actual = scrollContainer.findAll(read(path)).count()
            assertTrue(
                actual >= expectedMinimum,
                "$path exposes $actual scroll containers; expected at least $expectedMinimum",
            )
        }
    }

    @Test
    fun source_contract_text_normalizes_only_crlf_line_endings() {
        val lf = "DisposableEffect(languageTag) {\n        overrideOwner.apply(languageTag)\n" +
            "        onDispose {\n            overrideOwner.release()\n        }\n    }"
        assertEquals(lf, normalizeSourceLineEndings(lf))
        assertEquals(lf, normalizeSourceLineEndings(lf.replace("\n", "\r\n")))
        val otherContent = "unchanged\t literal \\r\\n and lone\rcarriage return"
        assertEquals(otherContent, normalizeSourceLineEndings(otherContent))
    }

    private fun read(path: String): String = normalizeSourceLineEndings(File(root, path).readText())

    private fun normalizeSourceLineEndings(source: String): String = source.replace("\r\n", "\n")

    private fun productionKotlinFiles(): Sequence<File> {
        val gameModeRoots = File(root, "game-modes")
            .listFiles { file -> file.isDirectory }
            ?.sortedBy(File::getName)
            ?.map { File(it, "src/commonMain") }
            ?.filter(File::isDirectory)
            .orEmpty()
        assertTrue(gameModeRoots.isNotEmpty(), "No game-modes/*/src/commonMain roots discovered")
        val sourceRoots = listOf(
            File(root, "composeApp/src/commonMain"),
            File(root, "shared/design-system/src/commonMain"),
            File(root, "shared/game-sdk/src/commonMain"),
        ) + gameModeRoots
        return sourceRoots.asSequence().flatMap { sourceRoot ->
            sourceRoot.walkTopDown().asSequence().filter { file -> file.isFile && file.extension == "kt" }
        }
    }

    private fun lineAt(source: String, offset: Int): Int = source.take(offset).count { it == '\n' } + 1

    private fun findProjectRoot(): File {
        var directory = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(8) {
            if (File(directory, "settings.gradle.kts").isFile) return directory
            directory = directory.parentFile ?: return@repeat
        }
        error("Could not locate project root")
    }

    private companion object {
        const val INTERACTION_WINDOW_CHARS: Int = 320
    }
}
