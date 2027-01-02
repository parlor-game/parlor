package com.parlor.app

import com.parlor.storage.settings.InMemorySettingsStore
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

class MainActivityStartupTest {
    @Test
    fun settingsAreResolvedOnTheOwnedInitializationDispatcher() = runBlocking {
        val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, SETTINGS_THREAD_NAME)
        }
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            val expected = InMemorySettingsStore()
            var resolutionThread: String? = null

            val actual = loadSettingsForFirstComposition(dispatcher = dispatcher) {
                resolutionThread = Thread.currentThread().name
                expected
            }

            assertSame(expected, actual)
            assertTrue(resolutionThread?.startsWith(SETTINGS_THREAD_NAME) == true)
        } finally {
            dispatcher.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun prewarmerLoadsOffCallerThreadAndExposesWarmStoreSynchronously() = runBlocking {
        val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, SETTINGS_THREAD_NAME)
        }
        val dispatcher = executor.asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val prewarmer = ProcessSettingsPrewarmer(scope)
            val expected = InMemorySettingsStore()
            var loads = 0
            var resolutionThread: String? = null

            assertNull(prewarmer.loadedOrNull())
            val first = prewarmer.startOrJoin(dispatcher) {
                loads++
                resolutionThread = Thread.currentThread().name
                expected
            }.await()

            assertSame(expected, first)
            assertSame(expected, prewarmer.loadedOrNull())
            assertTrue(resolutionThread?.startsWith(SETTINGS_THREAD_NAME) == true)

            val second = prewarmer.startOrJoin(dispatcher) {
                loads++
                InMemorySettingsStore()
            }.await()

            assertSame(expected, second)
            assertEquals(1, loads)
        } finally {
            scope.cancel()
            dispatcher.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun prewarmerClearsInFlightHandleAfterFailureSoRetrySucceeds() = runBlocking {
        val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, SETTINGS_THREAD_NAME)
        }
        val dispatcher = executor.asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val prewarmer = ProcessSettingsPrewarmer(scope)
            val expected = InMemorySettingsStore()

            assertFailsWith<IllegalStateException> {
                prewarmer.startOrJoin(dispatcher) {
                    throw IllegalStateException("transient settings load failure")
                }.await()
            }
            assertNull(prewarmer.loadedOrNull())

            val recovered = prewarmer.startOrJoin(dispatcher) { expected }.await()
            assertSame(expected, recovered)
            assertSame(expected, prewarmer.loadedOrNull())
        } finally {
            scope.cancel()
            dispatcher.close()
            executor.shutdownNow()
        }
    }

    private companion object {
        const val SETTINGS_THREAD_NAME = "parlor-settings-initialization-test"
    }
}
