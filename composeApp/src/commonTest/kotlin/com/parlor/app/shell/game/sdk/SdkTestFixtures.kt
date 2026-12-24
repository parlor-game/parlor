package com.parlor.app.shell.game.sdk

import com.parlor.app.shell.game.multiplayer.MultiplayerGameSpec
import com.parlor.content.repository.CaseRepository
import com.parlor.core.time.Clock
import com.parlor.core.time.SystemClock
import com.parlor.games.dominoes.DominoDefinition
import com.parlor.games.dominoes.DominoGamePlugin
import com.parlor.games.dominoes.domain.DominoAction
import com.parlor.games.dominoes.domain.DominoChanged
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.ghamza.GhamzaDefinition
import com.parlor.games.ghamza.GhamzaGamePlugin
import com.parlor.games.ghamza.domain.GhamzaAction
import com.parlor.games.ghamza.domain.GhamzaChanged
import com.parlor.games.ghamza.domain.GhamzaState
import com.parlor.games.wordimpostor.WordImpostorDefinition
import com.parlor.games.wordimpostor.WordImpostorGamePlugin
import com.parlor.games.wordimpostor.domain.WordImpostorAction
import com.parlor.games.wordimpostor.domain.WordImpostorChanged
import com.parlor.games.wordimpostor.domain.WordImpostorState
import com.parlor.sdk.host.SdkHostServices
import com.parlor.storage.content.ContentHistoryStore
import com.parlor.storage.content.InMemoryContentHistoryStore

internal fun testSdkHostServices(
    history: ContentHistoryStore = InMemoryContentHistoryStore(),
    clock: Clock = SystemClock,
    caseRepositoryProvider: () -> CaseRepository = { error("CaseRepository unused in this test") },
): SdkHostServices = SdkHostServicesImpl(
    clock = clock,
    history = history,
    caseRepositoryProvider = caseRepositoryProvider,
)

internal fun dominoTestBinding(
    definition: DominoDefinition = DominoDefinition(),
    hostServices: SdkHostServices = testSdkHostServices(),
): SdkGameShellBinding<DominoState, DominoAction, DominoChanged> =
    SdkGameShellBinding(DominoGamePlugin(definition), hostServices)

internal fun ghamzaTestBinding(
    definition: GhamzaDefinition = GhamzaDefinition(),
    hostServices: SdkHostServices = testSdkHostServices(),
): SdkGameShellBinding<GhamzaState, GhamzaAction, GhamzaChanged> =
    SdkGameShellBinding(GhamzaGamePlugin(definition), hostServices)

internal fun wordImpostorTestBinding(
    definition: WordImpostorDefinition = WordImpostorDefinition(),
    history: ContentHistoryStore = InMemoryContentHistoryStore(),
    hostServices: SdkHostServices = testSdkHostServices(history = history),
): SdkGameShellBinding<WordImpostorState, WordImpostorAction, WordImpostorChanged> =
    SdkGameShellBinding(WordImpostorGamePlugin(definition), hostServices)

internal fun dominoTestSpec(
    definition: DominoDefinition = DominoDefinition(),
    hostServices: SdkHostServices = testSdkHostServices(),
): MultiplayerGameSpec<DominoState, DominoAction, DominoChanged> =
    dominoTestBinding(definition, hostServices).requireMultiplayerSpec()

internal fun ghamzaTestSpec(
    definition: GhamzaDefinition = GhamzaDefinition(),
    hostServices: SdkHostServices = testSdkHostServices(),
): MultiplayerGameSpec<GhamzaState, GhamzaAction, GhamzaChanged> =
    ghamzaTestBinding(definition, hostServices).requireMultiplayerSpec()

internal fun wordImpostorTestSpec(
    definition: WordImpostorDefinition = WordImpostorDefinition(),
    history: ContentHistoryStore = InMemoryContentHistoryStore(),
    hostServices: SdkHostServices = testSdkHostServices(history = history),
): MultiplayerGameSpec<WordImpostorState, WordImpostorAction, WordImpostorChanged> =
    wordImpostorTestBinding(definition, history, hostServices).requireMultiplayerSpec()
