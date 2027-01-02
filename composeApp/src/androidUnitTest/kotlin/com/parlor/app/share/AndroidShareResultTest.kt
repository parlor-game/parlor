package com.parlor.app.share

import com.parlor.app.shell.results.ShareResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidShareResultTest {

    @Test
    fun concurrentLaunchSupersedesPreviousCallerWithoutHanging() = runTest {
        val share = AndroidShareResult()

        val first = async { share.launch {} }
        runCurrent()
        val second = async { share.launch {} }
        runCurrent()

        assertEquals(ShareResult.Unavailable, first.await())

        share.completeCurrent(ShareResult.Finished)
        assertEquals(ShareResult.Finished, second.await())
    }

    @Test
    fun cancelPendingUnblocksSuspendedCallerOnDispose() = runTest {
        val share = AndroidShareResult()

        val pending = async { share.launch {} }
        runCurrent()

        share.cancelPending()
        assertEquals(ShareResult.Unavailable, pending.await())
    }
}
