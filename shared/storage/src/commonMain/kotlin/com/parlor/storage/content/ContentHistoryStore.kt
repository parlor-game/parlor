package com.parlor.storage.content

import com.parlor.content.pack.ContentPack
import com.parlor.content.pack.RepeatHistory
import com.parlor.storage.settings.SettingsKeyValueBacking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

abstract class ContentHistoryStore internal constructor(initial: Map<String, Set<Int>>) : RepeatHistory {
    private val lock = Mutex()
    private val mutableHistory = MutableStateFlow(initial)

    val history: StateFlow<Map<String, Set<Int>>> = mutableHistory.asStateFlow()

    override fun used(pack: ContentPack): Set<Int> =
        history.value[key(pack)].orEmpty().filterTo(mutableSetOf()) { it in 0 until pack.metadata.itemCount }

    override suspend fun record(pack: ContentPack, itemId: String, eligible: Set<String>?): Boolean =
        update(pack) { used ->
            if (itemId in pack.available(used, eligible)) pack.record(used, itemId, eligible) else null
        }

    override suspend fun reset(pack: ContentPack) {
        update(pack) { emptySet() }
    }

    private suspend fun update(pack: ContentPack, change: (Set<Int>) -> Set<Int>?): Boolean = lock.withLock {
        val current = history.value
        val key = key(pack)
        val used = current[key].orEmpty()
        val updated = change(used) ?: return@withLock false
        if (updated == used) return@withLock true
        val next = LinkedHashMap(current)
        next.remove(key)
        if (updated.isNotEmpty()) next[key] = updated
        val bounded = next.entries.toList().takeLast(MAX_PACK_HISTORIES)
            .associateTo(LinkedHashMap()) { it.key to it.value }
        val (retained, encoded) = preparePersist(bounded)
        withContext(NonCancellable) {
            commitPersist(encoded)
            mutableHistory.value = retained
        }
        true
    }

    protected open suspend fun preparePersist(value: Map<String, Set<Int>>): Pair<Map<String, Set<Int>>, String?> =
        value to null

    protected abstract suspend fun commitPersist(encoded: String?)

    companion object {
        fun key(pack: ContentPack): String = with(pack.metadata) { "${gameId.raw}/$id/$version" }
    }
}

class InMemoryContentHistoryStore : ContentHistoryStore(emptyMap()) {
    override suspend fun commitPersist(encoded: String?) = Unit
}

class PersistentContentHistoryStore(
    private val backing: SettingsKeyValueBacking,
    private val serializationContext: CoroutineContext = Dispatchers.Default,
) : ContentHistoryStore(ContentHistoryJson.decode(backing.readString(KEY))) {

    override suspend fun preparePersist(value: Map<String, Set<Int>>): Pair<Map<String, Set<Int>>, String?> =
        withContext(serializationContext) {
            ContentHistoryJson.encodeBounded(value)
        }

    override suspend fun commitPersist(encoded: String?) {
        backing.writeString(KEY, encoded)
    }

    companion object {
        internal const val KEY = "content-repeat-history"
    }
}
