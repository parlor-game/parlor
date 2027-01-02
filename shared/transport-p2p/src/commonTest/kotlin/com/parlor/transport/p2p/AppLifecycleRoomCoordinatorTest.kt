package com.parlor.transport.p2p

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalCoroutinesApi::class)
class AppLifecycleRoomCoordinatorTest {
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun foreground_cannot_be_overtaken_by_background_captured_during_room_registration() = runTest {
        val coordinator = AppLifecycleRoomCoordinator(backgroundScope, nowMillis = { testScheduler.currentTime }, elapsedMillis = { testScheduler.currentTime })
        val room = BlockingLifecycleRoom()
        coordinator.backgrounded(atEpochMillis = 100L)

        val registration = async { coordinator.register("room-generation-1", room) }
        room.backgroundStarted.await()
        val foreground = async { coordinator.foregrounded(atEpochMillis = 200L) }
        runCurrent()

        assertFalse(
            foreground.isCompleted,
            "foreground must serialize behind the captured background application",
        )
        room.allowBackgroundCompletion.complete(Unit)
        registration.await()
        foreground.await()

        assertEquals(RoomVisibility.Foreground, room.visibility)
        assertEquals(
            listOf("background-start", "background-complete", "foreground"),
            room.calls,
        )
    }

    @Test
    fun close_from_an_old_generation_cannot_detach_the_replacement_room() = runTest {
        val coordinator = AppLifecycleRoomCoordinator(backgroundScope, nowMillis = { testScheduler.currentTime }, elapsedMillis = { testScheduler.currentTime })
        val oldRoom = RecordingLifecycleRoom()
        val replacement = RecordingLifecycleRoom()
        coordinator.register("old", oldRoom)
        coordinator.register("replacement", replacement)

        coordinator.roomClosed("old")
        coordinator.backgrounded(atEpochMillis = 300L)

        assertEquals(emptyList(), oldRoom.calls)
        assertEquals(listOf("background"), replacement.calls)
    }

    @Test
    fun background_time_expiring_forces_immediate_suspension_and_notifies_settled() = runTest {
        var now = 400L
        val coordinator = AppLifecycleRoomCoordinator(
            backgroundScope,
            nowMillis = { now },
            elapsedMillis = { now },
        )
        var settled = 0
        coordinator.onBackgroundWorkSettled = { settled++ }
        val room = RetainableLifecycleRoom()
        assertFalse(coordinator.hasActiveRoom)

        coordinator.register("active-room", room)
        kotlin.test.assertTrue(coordinator.hasActiveRoom)

        coordinator.backgrounded(atEpochMillis = now)
        assertEquals(emptyList(), room.calls)

        now = 1_400L
        coordinator.backgroundTimeExpiring(atEpochMillis = now)
        assertEquals(listOf("background"), room.calls)
        assertEquals(listOf(400L to 1_400L), room.backgroundEvents)
        kotlin.test.assertTrue(settled >= 1)

        coordinator.roomClosed("active-room")
        assertFalse(coordinator.hasActiveRoom)
    }

    @Test
    fun background_time_expiring_after_foregrounded_does_not_suspend_active_room() = runTest {
        var now = 400L
        val coordinator = AppLifecycleRoomCoordinator(
            backgroundScope,
            nowMillis = { now },
            elapsedMillis = { now },
        )
        var settled = 0
        coordinator.onBackgroundWorkSettled = { settled++ }
        val room = RetainableLifecycleRoom()
        coordinator.register("active-room", room)

        coordinator.backgrounded(atEpochMillis = now)
        now = 900L
        coordinator.foregrounded(atEpochMillis = now)
        assertEquals(1, room.validations)
        assertEquals(emptyList(), room.calls)

        val settledBeforeStaleExpiry = settled
        now = 1_400L
        coordinator.backgroundTimeExpiring(atEpochMillis = now)
        assertEquals(emptyList(), room.calls)
        assertEquals(emptyList(), room.backgroundEvents)
        kotlin.test.assertTrue(settled > settledBeforeStaleExpiry)

        // Confirm coordinator remains foregrounded and can still retain a subsequent background.
        now = 2_000L
        coordinator.backgrounded(atEpochMillis = now)
        assertEquals(2, room.retentions)
        assertEquals(emptyList(), room.calls)
    }
}

private class RetainableLifecycleRoom : AppLifecycleAwareRoom, RetainedRoomConnection {
    val calls = mutableListOf<String>()
    val backgroundEvents = mutableListOf<Pair<Long, Long>>()
    var retentions = 0
    var validations = 0
    override val health = kotlinx.coroutines.flow.MutableStateFlow(true)

    override suspend fun retainInBackground(
        atEpochMillis: Long,
        deadlineEpochMillis: Long,
    ): RetainedRoomConnection {
        retentions += 1
        return this
    }

    override suspend fun resumeRetainedConnection(atEpochMillis: Long): Boolean {
        validations += 1
        return true
    }

    override suspend fun appBackgrounded(atEpochMillis: Long) =
        appBackgrounded(atEpochMillis, atEpochMillis)

    override suspend fun appBackgrounded(atEpochMillis: Long, observedAtEpochMillis: Long) {
        calls += "background"
        backgroundEvents += atEpochMillis to observedAtEpochMillis
    }

    override suspend fun appForegrounded(atEpochMillis: Long) {
        calls += "foreground"
    }
}

private enum class RoomVisibility {
    Active,
    Background,
    Foreground,
}

private class BlockingLifecycleRoom : AppLifecycleAwareRoom {
    val backgroundStarted = CompletableDeferred<Unit>()
    val allowBackgroundCompletion = CompletableDeferred<Unit>()
    val calls = mutableListOf<String>()
    var visibility: RoomVisibility = RoomVisibility.Active

    override suspend fun appBackgrounded(atEpochMillis: Long) {
        calls += "background-start"
        backgroundStarted.complete(Unit)
        allowBackgroundCompletion.await()
        visibility = RoomVisibility.Background
        calls += "background-complete"
    }

    override suspend fun appForegrounded(atEpochMillis: Long) {
        visibility = RoomVisibility.Foreground
        calls += "foreground"
    }
}

private class RecordingLifecycleRoom : AppLifecycleAwareRoom {
    val calls = mutableListOf<String>()

    override suspend fun appBackgrounded(atEpochMillis: Long) {
        calls += "background"
    }

    override suspend fun appForegrounded(atEpochMillis: Long) {
        calls += "foreground"
    }
}
