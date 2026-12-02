package com.parlor.content.pack

import com.parlor.core.ids.GameId
import com.parlor.core.random.RandomSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OfflineContentCatalogTest {
    private val game = GameId("test-game")
    private val items = listOf("first", "second", "third")
    private val metadata = ContentPackMetadata("offline", 1, game, 2..4, setOf("en", "ar"), items.size)
    private val pack = ContentPack(metadata, items)

    @Test
    fun compatibilityChecksExactIdGameLocaleAndInclusiveVersionBounds() {
        val catalog = OfflineContentCatalog(listOf(pack))
        assertEquals(pack, catalog.resolve(game, 2, "offline", "en"))
        assertEquals(pack, catalog.resolve(game, 4, "offline", "ar"))
        assertNull(catalog.resolve(game, 1, "offline"))
        assertNull(catalog.resolve(game, 5, "offline"))
        assertNull(catalog.resolve(game, 3, "Offline"))
        assertNull(catalog.resolve(game, 3, "offline", "fr"))
        assertTrue(catalog.compatible(GameId("another-game"), 3).isEmpty())
    }

    @Test
    fun invalidMetadataAndInconsistentOfflineItemsAreRejected() {
        assertFailsWith<IllegalArgumentException> { metadata.copy(id = "invalid_pack") }
        assertFailsWith<IllegalArgumentException> { metadata.copy(gameVersions = IntRange.EMPTY) }
        assertFailsWith<IllegalArgumentException> { metadata.copy(itemCount = ContentPackMetadata.MAX_ITEMS + 1) }
        assertFailsWith<IllegalArgumentException> { ContentPack(metadata, listOf("first", "first", "third")) }
        assertFailsWith<IllegalArgumentException> { ContentPack(metadata, listOf("first", "second")) }
        assertFailsWith<IllegalArgumentException> { OfflineContentCatalog(listOf(pack, pack)) }
    }

    @Test
    fun seededDrawExhaustsEachCycleBeforeRepeating() {
        var used: Set<Int> = setOf(-1, Int.MAX_VALUE)
        val dealt = mutableListOf<String>()
        val rng = RandomSource.seeded(42)
        repeat(items.size * 2) {
            val selected = checkNotNull(pack.draw(used, rng))
            dealt += selected
            used = pack.record(used, selected)
            assertTrue(used.size <= items.size)
        }
        assertEquals(listOf(items.toSet(), items.toSet()), dealt.chunked(items.size).map { it.toSet() })
    }

    @Test
    fun incompatibleItemsDoNotEnterTheEligibleDraw() {
        val eligible = setOf("second")
        assertNull(pack.draw(emptySet(), RandomSource.seeded(1), setOf("unknown")))
        assertEquals(listOf("second"), pack.available(setOf(1), eligible))
        assertFailsWith<IllegalArgumentException> { pack.record(emptySet(), "first", eligible) }
    }
}
