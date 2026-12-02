package com.parlor.session.passandplay

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class QueuedEventCancellationTest {
    @Test
    fun cancelling_a_queued_batch_cannot_release_events_past_its_active_predecessor() = runTest {
        val queue = OrderedEventEmissionQueue<Int>(Mutex())
        val releaseFirst = CompletableDeferred<Unit>()
        val emitted = mutableListOf<Int>()
        val first = queue.reserve(listOf(1, 2))
        val cancelled = queue.reserve(listOf(3))
        val last = queue.reserve(listOf(4))

        backgroundScope.launch {
            queue.emit(first) { event ->
                emitted += event
                if (event == 1) releaseFirst.await()
            }
        }
        val cancelledJob = backgroundScope.launch { queue.emit(cancelled) { emitted += it } }
        val lastJob = backgroundScope.launch { queue.emit(last) { emitted += it } }
        runCurrent()
        assertEquals(listOf(1), emitted)

        cancelledJob.cancelAndJoin()
        runCurrent()
        assertFalse(lastJob.isCompleted)
        assertEquals(listOf(1), emitted)

        releaseFirst.complete(Unit)
        runCurrent()
        assertEquals(listOf(1, 2, 4), emitted)
        assertTrue(lastJob.isCompleted)
    }

    @Test
    fun consecutive_cancelled_batches_preserve_the_original_ordering_gate() = runTest {
        val queue = OrderedEventEmissionQueue<Int>(Mutex())
        val releaseFirst = CompletableDeferred<Unit>()
        val first = queue.reserve(listOf(0))
        val emitted = mutableListOf<Int>()
        backgroundScope.launch { queue.emit(first) { releaseFirst.await() } }
        repeat(128) {
            val turn = queue.reserve(listOf(-1))
            val job = backgroundScope.launch { queue.emit(turn) { emitted += it } }
            runCurrent()
            job.cancelAndJoin()
        }
        val last = queue.reserve(listOf(1))
        val lastJob = backgroundScope.launch { queue.emit(last) { emitted += it } }
        runCurrent()
        assertEquals(emptyList(), emitted)
        assertFalse(lastJob.isCompleted)

        releaseFirst.complete(Unit)
        runCurrent()
        assertEquals(listOf(1), emitted)
        assertTrue(lastJob.isCompleted)
    }

    @Test
    fun cancellation_after_own_emission_starts_releases_the_successor_without_replaying() = runTest {
        val queue = OrderedEventEmissionQueue<Int>(Mutex())
        val release = CompletableDeferred<Unit>()
        val emitted = mutableListOf<Int>()
        val cancelled = queue.reserve(listOf(1, 2))
        val last = queue.reserve(listOf(3))
        val job = backgroundScope.launch {
            queue.emit(cancelled) { event ->
                emitted += event
                release.await()
            }
        }
        val lastJob = backgroundScope.launch { queue.emit(last) { emitted += it } }
        runCurrent()
        assertEquals(listOf(1), emitted)

        job.cancelAndJoin()
        runCurrent()
        assertEquals(listOf(1, 3), emitted)
        assertTrue(lastJob.isCompleted)
    }

    @Test
    fun a_full_queue_admits_replacement_work_without_reordering_the_remaining_batches() = runTest {
        val queue = OrderedEventEmissionQueue<Int>(Mutex())
        val turns = List(64) { index -> queue.reserve(listOf(index)) }
        assertTrue(queue.isFull)
        val emitted = mutableListOf<Int>()
        val cancelled = backgroundScope.launch { queue.emit(turns[32]) { emitted += it } }
        runCurrent()
        cancelled.cancelAndJoin()
        val replacement = queue.reserve(listOf(64))
        val jobs = (turns.filterIndexed { index, _ -> index != 32 } + replacement)
            .reversed().map { turn -> backgroundScope.launch { queue.emit(turn) { emitted += it } } }

        runCurrent()
        assertTrue(jobs.all { it.isCompleted })
        assertEquals((0..64).filter { it != 32 }, emitted)
    }

    @Test
    fun a_failed_emitter_preserves_the_exception_and_releases_the_next_batch() = runTest {
        val queue = OrderedEventEmissionQueue<Int>(Mutex())
        val failed = queue.reserve(listOf(1, 2))
        val next = queue.reserve(listOf(3))
        val emitted = mutableListOf<Int>()
        assertFailsWith<IllegalStateException> {
            queue.emit(failed) { event ->
                emitted += event
                error("Synthetic emitter failure")
            }
        }
        queue.emit(next) { emitted += it }
        assertEquals(listOf(1, 3), emitted)
    }
}
