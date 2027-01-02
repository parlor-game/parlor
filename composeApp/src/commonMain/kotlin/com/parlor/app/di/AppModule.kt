package com.parlor.app.di

import com.parlor.app.lifecycle.AppLifecycleCoordinator
import com.parlor.app.StartupMultiplayerRecoveryGate
import com.parlor.app.p2p.p2pBootstrapModules
import com.parlor.app.storage.platformStorageModule
import com.parlor.core.random.SessionSeedSource
import com.parlor.core.time.Clock
import com.parlor.core.time.SystemClock
import com.parlor.games.mafia.di.mafiaModule
import com.parlor.games.lastlight.di.lastLightModule
import com.parlor.games.dominoes.di.dominoModule
import com.parlor.games.ghamza.di.ghamzaModule
import com.parlor.games.wordimpostor.di.wordImpostorModule
import com.parlor.games.whodunit.di.whodunitModule
import com.parlor.networking.security.SecureIds
import com.parlor.networking.transport.RoomTransport
import com.parlor.session.multidevice.ProcessMultiplayerSessionOwner
import com.parlor.session.lobby.ProcessPartySessionOwner
import com.parlor.session.profile.MatchCompletionObserver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * Root Koin assembly for the Parlor shell. Each game module contributes its
 * own Koin module via the list below.
 *
 * Platform-specific actuals (snapshot/settings/credential backing and P2P kit
 * bootstrap) are provided by their respective Android, iOS, and Desktop Koin
 * modules.
 *
 * Persistent settings and snapshot files are bound by
 * [platformStorageModule].
 */
val coreModule: Module = module {
    single<Clock> { SystemClock }
    single<SessionSeedSource> { SecureSessionSeedSource }
    single { AppLifecycleCoordinator(get()) }
    single { StartupMultiplayerRecoveryGate() }
    single<CoroutineScope>(qualifier = named("multiplayerSession")) {
        createMultiplayerSessionScope(get())
    }
    single {
        val roomTransport = get<RoomTransport>()
        ProcessMultiplayerSessionOwner(
            processScope = get(qualifier = named("multiplayerSession")),
            discardResumableSession = roomTransport::discardResumableSession,
            discardSelectedMembership = roomTransport::discardResumableMembership,
        )
    }
    single {
        ProcessPartySessionOwner(
            transport = get(),
            scope = get(qualifier = named("multiplayerSession")),
        )
    }
    // Strict JSON for content validation: unknown fields in case payloads fail
    // validation rather than being silently dropped.
    single<Json> {
        Json {
            ignoreUnknownKeys = false
            isLenient = false
            encodeDefaults = true
        }
    }
}

private fun createMultiplayerSessionScope(
    recorder: MatchCompletionObserver,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): CoroutineScope {
    val exceptionHandler = CoroutineExceptionHandler { _, _ ->
        // Prevent uncaught background observer failures from terminating the process
        // and never log exception messages that could contain private session data.
        Unit
    }
    return CoroutineScope(dispatcher + SupervisorJob() + exceptionHandler + recorder)
}

/** Production-only entropy boundary for hidden-role and role-order fairness. */
internal object SecureSessionSeedSource : SessionSeedSource {
    override fun nextSeed(): Long = SecureIds.randomLong()
}

val allModules: List<Module> = listOf(
    coreModule,
    whodunitModule,
    mafiaModule,
    lastLightModule,
    dominoModule,
    ghamzaModule,
    wordImpostorModule,
    contentModule,
    storageModule,
    platformStorageModule(),
) + p2pBootstrapModules()
