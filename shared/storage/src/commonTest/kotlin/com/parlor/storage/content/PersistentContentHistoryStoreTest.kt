package com.parlor.storage.content

import com.parlor.content.pack.ContentPack
import com.parlor.content.pack.ContentPackMetadata
import com.parlor.core.ids.GameId
import com.parlor.storage.settings.SettingsKeyValueBacking
import com.parlor.storage.settings.SettingsPersistenceException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PersistentContentHistoryStoreTest {
    @Test
    fun cycleAndExplicitResetSurviveStoreRecreation() = runTest {
        val backing = Backing()
        val pack = pack()
        PersistentContentHistoryStore(backing).record(pack, "first")
        val restored = PersistentContentHistoryStore(backing)
        assertEquals(listOf("second"), pack.available(restored.used(pack)))
        assertFalse(restored.record(pack, "first"))
        restored.record(pack, "second")
        assertEquals(setOf(0, 1), PersistentContentHistoryStore(backing).used(pack))
        restored.record(pack, "first")
        assertEquals(setOf(0), PersistentContentHistoryStore(backing).used(pack))
        restored.reset(pack)
        assertTrue(PersistentContentHistoryStore(backing).used(pack).isEmpty())
        assertFalse(checkNotNull(backing.value).contains("first"))
    }

    @Test
    fun oldestPackIsEvictedAndNewVersionStartsFresh() = runTest {
        val backing = Backing()
        val store = PersistentContentHistoryStore(backing)
        repeat(MAX_PACK_HISTORIES + 1) { store.record(pack(id = "pack-$it"), "first") }
        val restored = PersistentContentHistoryStore(backing)
        assertEquals(MAX_PACK_HISTORIES, restored.history.value.size)
        assertTrue(restored.used(pack("pack-0")).isEmpty())
        assertEquals(setOf(0), restored.used(pack("pack-1")))
        assertTrue(restored.used(pack("pack-1", version = 2)).isEmpty())
    }

    @Test
    fun corruptAndOversizedPayloadsRecoverWithAnEmptyCycle() = runTest {
        for (payload in listOf("{", "x".repeat(ContentHistoryJson.MAX_LENGTH + 1), """{"version":99,"packs":{}}""")) {
            val backing = Backing(payload)
            val store = PersistentContentHistoryStore(backing)
            assertTrue(store.used(pack()).isEmpty())
            store.record(pack(), "second")
            assertEquals(setOf(1), PersistentContentHistoryStore(backing).used(pack()))
        }
    }

    @Test
    fun migratesKnownSchemaWithoutOverwritingOnReadAndDropsInvalidRows() = runTest {
        val legacy = """{"version":1,"packs":{"test-game/built-in/1":[2],"test-game/invalid/1":[0]}}"""
        val backing = Backing(legacy)
        val store = PersistentContentHistoryStore(backing)
        assertEquals(legacy, backing.value)
        assertEquals(setOf(1), store.used(pack()))
        assertTrue(store.used(pack("invalid")).isEmpty())
        store.record(pack(), "first")
        assertTrue(checkNotNull(backing.value).contains(""""version":2"""))
        assertEquals(setOf(0, 1), PersistentContentHistoryStore(backing).used(pack()))
    }

    @Test
    fun failedWriteLeavesThePreviousCycleAvailable() = runTest {
        val backing = Backing()
        val store = PersistentContentHistoryStore(backing)
        store.record(pack(), "first")
        backing.reject = true
        assertFailsWith<SettingsPersistenceException> { store.record(pack(), "second") }
        assertEquals(setOf(0), store.used(pack()))
        assertEquals(setOf(0), PersistentContentHistoryStore(backing).used(pack()))
    }

    @Test
    fun concurrent_duplicate_records_are_rejected_and_subset_rollover_preserves_other_items() = runTest {
        val backing = Backing()
        val store = PersistentContentHistoryStore(backing)
        val pack = ContentPack(
            ContentPackMetadata("built-in", 1, GameId("test-game"), 1..1, setOf("en"), 3),
            listOf("first", "second", "third"),
        )
        val results = List(3) { async { store.record(pack, "first") } }.awaitAll()
        assertEquals(1, results.count { it })
        val subset = setOf("second", "third")
        assertTrue(store.record(pack, "second", subset))
        assertFalse(store.record(pack, "second", subset))
        assertTrue(store.record(pack, "third", subset))
        assertTrue(store.record(pack, "third", subset))
        assertEquals(setOf(0, 2), PersistentContentHistoryStore(backing).used(pack))
    }

    @Test
    fun encode_prunes_oldest_packs_to_stay_within_max_length_limit() {
        val fullOrdinals = (0 until ContentPackMetadata.MAX_ITEMS).toSet()
        val oversized = LinkedHashMap<String, Set<Int>>()
        repeat(MAX_PACK_HISTORIES) { index ->
            val padded = index.toString().padStart(2, '0')
            oversized["very-long-game-identifier/very-long-pack-identifier-$padded/1"] = fullOrdinals
        }

        val (retained, encoded) = ContentHistoryJson.encodeBounded(oversized, maxLength = 2_048)
        assertTrue(encoded.length <= 2_048)
        assertTrue(retained.size < MAX_PACK_HISTORIES)

        val decoded = ContentHistoryJson.decode(encoded)
        assertEquals(retained, decoded)
        assertTrue(decoded.isNotEmpty())
        val newestKey = oversized.keys.last()
        val oldestKey = oversized.keys.first()
        assertEquals(fullOrdinals, decoded[newestKey])
        assertFalse(oldestKey in decoded)
    }

    @Test
    fun persistent_store_keeps_backing_writes_outside_serialization_context() = runTest {
        val marker = HistorySerializationContext()
        val backing = Backing(forbiddenContext = marker)
        val store = PersistentContentHistoryStore(
            backing = backing,
            serializationContext = StandardTestDispatcher(testScheduler) + marker,
        )

        assertTrue(store.record(pack(), "first"))
        assertEquals(setOf(0), PersistentContentHistoryStore(backing).used(pack()))
    }

    private fun pack(id: String = "built-in", version: Int = 1) = ContentPack(
        ContentPackMetadata(id, version, GameId("test-game"), 1..1, setOf("en"), 2),
        listOf("first", "second"),
    )

    private class HistorySerializationContext : CoroutineContext.Element {
        override val key: CoroutineContext.Key<*> = Key

        companion object Key : CoroutineContext.Key<HistorySerializationContext>
    }

    private class Backing(
        var value: String? = null,
        private val forbiddenContext: HistorySerializationContext? = null,
    ) : SettingsKeyValueBacking {
        var reject = false
        override fun readBoolean(key: String): Boolean? = null
        override fun readString(key: String): String? = value
        override suspend fun writeBoolean(key: String, value: Boolean) = error("Unexpected write")
        override suspend fun writeString(key: String, value: String?) {
            forbiddenContext?.let {
                assertNull(currentCoroutineContext()[HistorySerializationContext.Key])
            }
            if (reject) throw SettingsPersistenceException("Test write failed")
            this.value = value
        }
    }
}
