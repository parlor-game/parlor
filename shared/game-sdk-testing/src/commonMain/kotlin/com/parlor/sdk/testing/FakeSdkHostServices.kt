package com.parlor.sdk.testing

import androidx.compose.runtime.Composable
import com.parlor.content.pack.ContentPack
import com.parlor.content.repository.CaseRepository
import com.parlor.content.repository.CaseUpdate
import com.parlor.content.schema.CaseEnvelope
import com.parlor.content.schema.CaseSummary
import com.parlor.content.validation.CaseValidator
import com.parlor.content.validation.PayloadValidator
import com.parlor.content.validation.ValidatedCase
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.random.RandomSource
import com.parlor.core.result.DataError
import com.parlor.core.result.EmptyOk
import com.parlor.core.result.Result
import com.parlor.core.result.mapError
import com.parlor.core.time.FakeClock
import com.parlor.sdk.codec.CanonicalJsonWireFormat
import com.parlor.sdk.host.CaseCatalogPort
import com.parlor.sdk.host.ContentPackOption
import com.parlor.sdk.host.ContentPackPort
import com.parlor.sdk.host.GameVisibilityState
import com.parlor.sdk.host.SdkHostServices
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/** In-memory [ContentPackPort] with deterministic cycling and optional fault injection. */
class FakeContentPackPort : ContentPackPort {
    private val usedByPack = linkedMapOf<String, LinkedHashSet<String>>()

    var failNextRecord: Boolean = false
    var failNextReset: Boolean = false

    override fun used(pack: ContentPack): Set<String> =
        usedByPack[packKey(pack)]?.toSet().orEmpty()

    override suspend fun record(pack: ContentPack, itemId: String): Boolean {
        if (failNextRecord) {
            failNextRecord = false
            return false
        }
        if (pack.ordinal(itemId) == null) return false
        val key = packKey(pack)
        val currentOrdinals = usedOrdinals(pack)
        val nextOrdinals = pack.record(currentOrdinals, itemId)
        val allItems = pack.available(emptySet())
        val updated = LinkedHashSet<String>()
        nextOrdinals.forEach { ordinal -> allItems.getOrNull(ordinal)?.let(updated::add) }
        usedByPack[key] = updated
        return true
    }

    override suspend fun reset(pack: ContentPack): Boolean {
        if (failNextReset) {
            failNextReset = false
            return false
        }
        usedByPack.remove(packKey(pack))
        return true
    }

    @Composable
    override fun PackSelector(
        choices: List<ContentPackOption>,
        selectedPackId: String,
        enabled: Boolean,
        onSelect: (ContentPack) -> Unit,
    ) = Unit

    private fun packKey(pack: ContentPack): String =
        "${pack.metadata.gameId.raw}:${pack.metadata.id}:${pack.metadata.version}"
}

/**
 * In-memory [CaseCatalogPort] for deterministic game tests.
 *
 * Delegates to [delegate] when supplied; otherwise serves configured
 * [summaries] and validates [envelopes] through [validator] if provided.
 */
class FakeCaseCatalogPort(
    private val delegate: CaseRepository? = null,
    summaries: Map<GameId, List<CaseSummary>> = emptyMap(),
    envelopes: Map<CaseId, CaseEnvelope> = emptyMap(),
    private val validator: CaseValidator? = null,
    private val json: Json = CanonicalJsonWireFormat.json,
) : CaseCatalogPort {
    private val mutableSummaries = summaries.mapValues { it.value.toMutableList() }.toMutableMap()
    private val mutableEnvelopes = envelopes.toMutableMap()
    private val cacheUpdates = MutableSharedFlow<CaseUpdate>(extraBufferCapacity = CACHE_UPDATE_BUFFER_CAPACITY)

    fun putSummary(gameId: GameId, summary: CaseSummary) {
        val list = mutableSummaries.getOrPut(gameId) { mutableListOf() }
        list.removeAll { it.caseId == summary.caseId }
        list += summary
    }

    fun putEnvelope(caseId: CaseId, envelope: CaseEnvelope) {
        mutableEnvelopes[caseId] = envelope
    }

    fun emitUpdate(update: CaseUpdate) {
        cacheUpdates.tryEmit(update)
    }

    override suspend fun listCases(gameId: GameId): Result<List<CaseSummary>, DataError> {
        if (delegate != null) return delegate.listCases(gameId)
        return Result.Success(mutableSummaries[gameId]?.toList().orEmpty())
    }

    override suspend fun <TPayload> loadCase(
        caseId: CaseId,
        payloadValidator: PayloadValidator<TPayload>,
    ): Result<ValidatedCase<TPayload>, DataError> {
        if (delegate != null) return delegate.loadCase(caseId, payloadValidator)
        val envelope = mutableEnvelopes[caseId] ?: return Result.Failure(DataError.NotFound)
        val activeValidator = validator ?: return Result.Failure(DataError.NotFound)
        val raw = json.encodeToString(CaseEnvelope.serializer(), envelope)
        return activeValidator.validate(raw, payloadValidator).mapError { DataError.CorruptedData }
    }

    override suspend fun <TPayload> refresh(
        gameId: GameId,
        payloadValidator: PayloadValidator<TPayload>,
    ): Result<Unit, DataError> = delegate?.refresh(gameId, payloadValidator) ?: EmptyOk

    override fun observeCacheUpdates(): Flow<CaseUpdate> =
        delegate?.observeCacheUpdates() ?: cacheUpdates.asSharedFlow()

    private companion object {
        const val CACHE_UPDATE_BUFFER_CAPACITY: Int = 16
    }
}

/** Deterministic [SdkHostServices] fake with controllable clock, RNG, visibility, and content ports. */
class FakeSdkHostServices(
    initialSeed: Long = DEFAULT_SEED,
    initialTime: Instant = Instant.fromEpochMilliseconds(DEFAULT_EPOCH_MILLIS),
    override val contentPacks: FakeContentPackPort = FakeContentPackPort(),
    override val caseCatalog: FakeCaseCatalogPort = FakeCaseCatalogPort(),
    initialVisibility: GameVisibilityState = GameVisibilityState(
        isForeground = true,
        privateContentCovered = false,
        privacyEpoch = INITIAL_PRIVACY_EPOCH,
    ),
) : SdkHostServices {
    override val clock: FakeClock = FakeClock(initialTime)
    private val random: RandomSource = RandomSource.seeded(initialSeed)
    private val visibilityState = MutableStateFlow(initialVisibility)

    override val visibility: StateFlow<GameVisibilityState> = visibilityState.asStateFlow()

    override fun randomLong(): Long = random.nextLong()

    override fun randomId128(): String = buildString(ID_128_HEX_LENGTH) {
        appendHexLong(random.nextLong())
        appendHexLong(random.nextLong())
    }

    fun setForeground(isForeground: Boolean) {
        val current = visibilityState.value
        val nextEpoch = if (!isForeground) current.privacyEpoch + 1L else current.privacyEpoch
        visibilityState.value = current.copy(
            isForeground = isForeground,
            privateContentCovered = !isForeground || current.privateContentCovered,
            privacyEpoch = nextEpoch,
        )
    }

    fun setPrivateContentCovered(covered: Boolean) {
        val current = visibilityState.value
        val nextEpoch = if (covered) current.privacyEpoch + 1L else current.privacyEpoch
        visibilityState.value = current.copy(
            privateContentCovered = covered,
            privacyEpoch = nextEpoch,
        )
    }

    fun bumpPrivacyEpoch() {
        val current = visibilityState.value
        visibilityState.value = current.copy(privacyEpoch = current.privacyEpoch + 1L)
    }

    private fun StringBuilder.appendHexLong(value: Long) {
        for (index in HEX_DIGITS_PER_LONG - 1 downTo 0) {
            val nibble = ((value ushr (index * BITS_PER_NIBBLE)) and NIBBLE_MASK).toInt()
            append(HEX_DIGITS[nibble])
        }
    }

    companion object {
        const val DEFAULT_SEED: Long = 0x5EED_1234L
        const val DEFAULT_EPOCH_MILLIS: Long = 1_700_000_000_000L
        private const val INITIAL_PRIVACY_EPOCH: Long = 0L
        private const val HEX_DIGITS_PER_LONG: Int = 16
        private const val ID_128_HEX_LENGTH: Int = 32
        private const val BITS_PER_NIBBLE: Int = 4
        private const val NIBBLE_MASK: Long = 0xFL
        private const val HEX_DIGITS: String = "0123456789abcdef"
    }
}
