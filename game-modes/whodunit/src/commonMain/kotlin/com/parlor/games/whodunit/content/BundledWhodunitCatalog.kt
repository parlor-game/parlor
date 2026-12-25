package com.parlor.games.whodunit.content

import com.parlor.content.pack.ContentPack
import com.parlor.content.pack.ContentPackMetadata
import com.parlor.content.pack.OfflineContentCatalog
import com.parlor.games.whodunit.WhodunitIds

/**
 * The complete set of Whodunit case resources packaged by this release.
 *
 * A desktop contract test compares this catalog with the JSON files on disk,
 * so adding, removing, or renaming a resource cannot silently diverge from the
 * cases exposed by production dependency injection.
 */
internal val bundledWhodunitCaseIds: List<String> = listOf(
    "last-dinner",
    "layla-halabi",
    "jasmine-ring",
    "khan-el-khalili",
    "iskenderia-corniche",
    "zamalek-ramadan",
    "saidi-inheritance",
)

object WhodunitPacks {
    const val BUILT_IN_ID = "case-collection"
    const val DEFAULT_CASE_ID = "last-dinner"
    private val bundled = ContentPack(
        ContentPackMetadata(
            id = BUILT_IN_ID,
            version = 1,
            gameId = WhodunitIds.GameId,
            gameVersions = WhodunitIds.VERSION..WhodunitIds.VERSION,
            locales = setOf("en", "ar"),
            itemCount = bundledWhodunitCaseIds.size,
        ),
        bundledWhodunitCaseIds,
    )
    val catalog = OfflineContentCatalog(listOf(bundled))

    fun resolve(): ContentPack? = catalog.resolve(WhodunitIds.GameId, WhodunitIds.VERSION, BUILT_IN_ID)
}
