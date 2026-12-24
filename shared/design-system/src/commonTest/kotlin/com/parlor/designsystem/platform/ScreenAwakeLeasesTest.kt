package com.parlor.designsystem.platform

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScreenAwakeLeasesTest {
    @Test
    fun overlappingOwnersAndDuplicateDisposalCannotReleaseTheCurrentMatch() {
        var awake = false
        val leases = ScreenAwakeLeases({ awake }, { awake = it })
        val old = Any()
        val replacement = Any()
        leases.acquire(old)
        leases.acquire(old)
        leases.acquire(replacement)
        leases.release(old)
        leases.release(old)
        assertTrue(awake)
        leases.release(replacement)
        assertFalse(awake)
    }

    @Test
    fun priorNativeSettingIsRestoredRatherThanAssumedFalse() {
        var awake = true
        val leases = ScreenAwakeLeases({ awake }, { awake = it })
        val owner = Any()
        leases.acquire(owner)
        leases.release(owner)
        assertTrue(awake)
        awake = false
        leases.acquire(owner)
        leases.release(owner)
        assertFalse(awake)
    }

    @Test
    fun releasingUnknownOwnerDoesNotMutateNativeSetting() {
        var awake = false
        var writes = 0
        val leases = ScreenAwakeLeases({ awake }, {
            writes++
            awake = it
        })
        leases.release(Any())
        assertFalse(awake)
        assertTrue(writes == 0)
    }
}
