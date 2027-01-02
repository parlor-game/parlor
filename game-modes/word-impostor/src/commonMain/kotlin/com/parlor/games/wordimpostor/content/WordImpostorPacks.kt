package com.parlor.games.wordimpostor.content

import com.parlor.content.pack.ContentPack
import com.parlor.content.pack.ContentPackMetadata
import com.parlor.content.pack.OfflineContentCatalog
import com.parlor.core.random.RandomSource
import com.parlor.games.wordimpostor.WordImpostorIds
import com.parlor.games.wordimpostor.domain.TopicWord
import com.parlor.games.wordimpostor.domain.WordTopic
import com.parlor.games.wordimpostor.domain.WordTopicBank

object WordImpostorPacks {
    private val packIdByTopic: Map<WordTopic, String> = WordTopic.entries.associateWith { "${it.id}-words" }
    private val topicByPackId: Map<String, WordTopic> = WordTopic.entries.associateBy { packIdByTopic.getValue(it) }
    private val wordByCanonicalIdByTopic: Map<WordTopic, Map<String, TopicWord>> =
        WordTopic.entries.associateWith { topic ->
            WordTopicBank.words(topic).associateBy { canonicalWordId(it.id) }
        }

    val all: List<ContentPack> = WordTopic.entries.map { topic ->
        val items = WordTopicBank.words(topic).map { canonicalWordId(it.id) }
        ContentPack(
            ContentPackMetadata(
                id = idFor(topic),
                version = 1,
                gameId = WordImpostorIds.Game,
                gameVersions = WordImpostorIds.VERSION..WordImpostorIds.VERSION,
                locales = setOf("en", "ar"),
                itemCount = items.size,
            ),
            items,
        )
    }
    val catalog = OfflineContentCatalog(all)
    private val packByTopic: Map<WordTopic, ContentPack> = WordTopic.entries.associateWith { topic ->
        requireNotNull(catalog.resolve(WordImpostorIds.Game, WordImpostorIds.VERSION, idFor(topic)))
    }

    fun idFor(topic: WordTopic): String = packIdByTopic.getValue(topic)

    fun topicForPackId(packId: String): WordTopic? = topicByPackId[packId]

    fun resolve(topic: WordTopic): ContentPack? = packByTopic[topic]

    internal fun isValidCycle(topic: WordTopic, used: Set<Int>): Boolean =
        resolve(topic)?.progress(used) == used.size

    internal fun deal(topic: WordTopic, used: Set<Int>, random: RandomSource): WordDeal {
        val pack = requireNotNull(resolve(topic))
        val selected = checkNotNull(pack.draw(used, random))
        val word = checkNotNull(wordByCanonicalIdByTopic.getValue(topic)[selected])
        return WordDeal(word, pack.record(used, selected))
    }

    // Preserve existing resource and wire IDs while using canonical catalog IDs.
    fun canonicalWordId(wireId: String): String = wireId.replace('_', '-')
}

internal data class WordDeal(val word: TopicWord, val usedInCycle: Set<Int>)
