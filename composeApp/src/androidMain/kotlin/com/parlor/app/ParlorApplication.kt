package com.parlor.app

import com.parlor.app.di.allModules
import com.parlor.app.lifecycle.AppLifecycleCoordinator
import com.parlor.designsystem.localization.LocaleAwareApplication
import com.parlor.storage.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

/**
 * Android Application entry point. Bootstraps Koin with the shared module list.
 */
class ParlorApplication : LocaleAwareApplication() {
    internal val settingsPrewarmer: ProcessSettingsPrewarmer = ProcessSettingsPrewarmer()

    override fun onCreate() {
        super.onCreate()
        val koinApplication = startKoin {
            androidContext(this@ParlorApplication)
            modules(allModules)
        }
        registerActivityLifecycleCallbacks(
            AndroidProcessLifecycleCallbacks(
                coordinatorProvider = { koinApplication.koin.get<AppLifecycleCoordinator>() },
            ),
        )
    }
}

/**
 * Process-scoped off-main-thread loader for [SettingsStore].
 *
 * Cold-start disk I/O begins when the Activity initializes (overlapping view
 * and Compose setup without blocking the UI thread or touching preferences
 * before instrumentation hooks can run). Warm starts and Activity recreations
 * observe [loadedOrNull] synchronously, avoiding a blank first frame.
 */
internal class ProcessSettingsPrewarmer(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val lock = Any()

    @Volatile
    private var loaded: SettingsStore? = null
    private var inFlight: Deferred<SettingsStore>? = null

    fun loadedOrNull(): SettingsStore? = loaded

    fun startOrJoin(
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        load: () -> SettingsStore,
    ): Deferred<SettingsStore> {
        loaded?.let { return CompletableDeferred(it) }
        synchronized(lock) {
            loaded?.let { return CompletableDeferred(it) }
            inFlight?.takeIf { !it.isCancelled }?.let { return it }
            val deferred = CompletableDeferred<SettingsStore>()
            inFlight = deferred
            launchLoad(dispatcher, deferred, load)
            return deferred
        }
    }

    private fun launchLoad(
        dispatcher: CoroutineDispatcher,
        deferred: CompletableDeferred<SettingsStore>,
        load: () -> SettingsStore,
    ) {
        scope.launch(dispatcher) {
            try {
                val store = load()
                loaded = store
                deferred.complete(store)
            } catch (cancelled: CancellationException) {
                clearInFlight(deferred)
                deferred.cancel(cancelled)
                throw cancelled
            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                clearInFlight(deferred)
                deferred.completeExceptionally(failure)
            }
        }
    }

    private fun clearInFlight(deferred: Deferred<SettingsStore>) {
        synchronized(lock) {
            if (inFlight === deferred) inFlight = null
        }
    }
}
