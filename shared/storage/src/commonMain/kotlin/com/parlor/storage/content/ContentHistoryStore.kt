package com.parlor.storage.content

import com.parlor.content.pack.ContentPack
import com.parlor.content.pack.RepeatHistory
import com.parlor.storage.settings.SettingsKeyValueBacking
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
        val next = current.toMutableMap()
        next.remove(key)
        if (updated.isNotEmpty()) next[key] = updated
        val bounded = next.entries.toList().takeLast(MAX_PACK_HISTORIES).associate { it.key to it.value }
        withContext(NonCancellable) {
            persist(bounded)
            mutableHistory.value = bounded
        }
        true
    }

    protected abstract suspend fun persist(value: Map<String, Set<Int>>)

    companion object {
        fun key(pack: ContentPack): String = with(pack.metadata) { "${gameId.raw}/$id/$version" }
    }
}

class InMemoryContentHistoryStore : ContentHistoryStore(emptyMap()) {
    override suspend fun persist(value: Map<String, Set<Int>>) = Unit
}

class PersistentContentHistoryStore(private val backing: SettingsKeyValueBacking) :
    ContentHistoryStore(ContentHistoryJson.decode(backing.readString(KEY))) {

    override suspend fun persist(value: Map<String, Set<Int>>) {
        backing.writeString(KEY, ContentHistoryJson.encode(value))
    }

    companion object {
        internal const val KEY = "content-repeat-history"
    }
}
