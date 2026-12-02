package com.parlor.session.passandplay

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class OrderedEventEmissionTurnTest {
    @Test
    fun later_batch_waits_for_the_complete_earlier_batch() = runBlocking {
        val queue = OrderedEventEmissionQueue<Int>(Mutex())
        val releaseFirst = CompletableDeferred<Unit>()
        val emitted = mutableListOf<Int>()
        val first = queue.reserve(listOf(1, 2))
        val second = queue.reserve(listOf(3))

        val firstJob = async {
            queue.emit(first) { event ->
                emitted += event
                if (event == 1) releaseFirst.await()
            }
        }
        while (emitted.isEmpty()) yield()
        val secondJob = async { queue.emit(second) { event -> emitted.add(event) } }
        yield()

        assertEquals(listOf(1), emitted)
        assertFalse(secondJob.isCompleted)
        releaseFirst.complete(Unit)
        firstJob.await()
        secondJob.await()
        assertEquals(listOf(1, 2, 3), emitted)
    }

    @Test
    fun cancelled_batch_releases_its_successor() = runBlocking {
        val queue = OrderedEventEmissionQueue<Int>(Mutex())
        val predecessor = queue.reserve(listOf(0))
        val cancelled = queue.reserve(listOf(1))
        val successor = queue.reserve(listOf(2))
        val emitted = mutableListOf<Int>()

        val cancelledJob = async { queue.emit(cancelled) { event -> emitted.add(event) } }
        yield()
        cancelledJob.cancelAndJoin()
        val successorJob = async { queue.emit(successor) { event -> emitted.add(event) } }
        yield()
        assertFalse(successorJob.isCompleted, "Cancellation cannot release an unfinished predecessor")
        assertEquals(emptyList(), emitted)
        queue.emit(predecessor) { }
        successorJob.await()

        assertEquals(listOf(2), emitted)
    }
}
