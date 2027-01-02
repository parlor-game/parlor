package com.parlor.sdk.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.parlor.content.pack.ContentPack
import com.parlor.content.repository.CaseRepository
import com.parlor.content.repository.CaseUpdate
import com.parlor.content.schema.CaseSummary
import com.parlor.content.validation.PayloadValidator
import com.parlor.content.validation.ValidatedCase
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.result.DataError
import com.parlor.core.result.EmptyOk
import com.parlor.core.result.Result
import com.parlor.core.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Foreground and privacy-cover state reported by the host shell. */
@Immutable
data class GameVisibilityState(
    val isForeground: Boolean,
    val privateContentCovered: Boolean,
    val privacyEpoch: Long,
)

/** Public label paired with a compatible offline content pack for selection UI. */
@Immutable
data class ContentPackOption(
    val pack: ContentPack,
    val title: String,
)

/**
 * Host-owned boundary for non-repeating content pack history and pack selection UI.
 *
 * Game modules never depend on storage directly; they read used item IDs or
 * ordinals and ask the host to record or reset cycles through this port.
 */
@Stable
interface ContentPackPort {
    fun used(pack: ContentPack): Set<String>

    fun usedOrdinals(pack: ContentPack): Set<Int> =
        used(pack).mapNotNull(pack::ordinal).toSet()

    suspend fun record(pack: ContentPack, itemId: String): Boolean

    suspend fun reset(pack: ContentPack): Boolean

    @Composable
    fun PackSelector(
        choices: List<ContentPackOption>,
        selectedPackId: String,
        enabled: Boolean,
        onSelect: (ContentPack) -> Unit,
    )
}

/**
 * Host-owned facade over the validated case catalog (wrapping [CaseRepository]).
 *
 * Every loaded case passes through the game's [PayloadValidator] before it
 * becomes a [ValidatedCase].
 */
@Stable
interface CaseCatalogPort {
    suspend fun listCases(gameId: GameId): Result<List<CaseSummary>, DataError>

    suspend fun <TPayload> loadCase(
        caseId: CaseId,
        payloadValidator: PayloadValidator<TPayload>,
    ): Result<ValidatedCase<TPayload>, DataError>

    suspend fun <TPayload> refresh(
        gameId: GameId,
        payloadValidator: PayloadValidator<TPayload>,
    ): Result<Unit, DataError> = EmptyOk

    fun observeCacheUpdates(): Flow<CaseUpdate> = emptyFlow()
}

/** Adapts a shared [CaseRepository] to the SDK [CaseCatalogPort] boundary. */
fun CaseRepository.asCaseCatalogPort(): CaseCatalogPort = object : CaseCatalogPort {
    override suspend fun listCases(gameId: GameId): Result<List<CaseSummary>, DataError> =
        this@asCaseCatalogPort.listCases(gameId)

    override suspend fun <TPayload> loadCase(
        caseId: CaseId,
        payloadValidator: PayloadValidator<TPayload>,
    ): Result<ValidatedCase<TPayload>, DataError> =
        this@asCaseCatalogPort.loadCase(caseId, payloadValidator)

    override suspend fun <TPayload> refresh(
        gameId: GameId,
        payloadValidator: PayloadValidator<TPayload>,
    ): Result<Unit, DataError> =
        this@asCaseCatalogPort.refresh(gameId, payloadValidator)

    override fun observeCacheUpdates(): Flow<CaseUpdate> =
        this@asCaseCatalogPort.observeCacheUpdates()
}

/**
 * Platform and host capabilities injected into game plugins without exposing
 * DI, storage, transport, or session internals.
 */
@Stable
interface SdkHostServices {
    val clock: Clock
    fun randomLong(): Long
    fun randomId128(): String
    val visibility: StateFlow<GameVisibilityState>
    fun currentVisibility(): GameVisibilityState = visibility.value
    val contentPacks: ContentPackPort
    val caseCatalog: CaseCatalogPort
}
