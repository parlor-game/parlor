package com.parlor.app.shell.game.sdk

import androidx.compose.runtime.Composable
import com.parlor.app.lifecycle.AppLifecycleCoordinator
import com.parlor.app.lifecycle.AppLifecyclePolicyState
import com.parlor.app.lifecycle.AppVisibility
import com.parlor.app.shell.content.ContentPackChoice
import com.parlor.app.shell.content.ContentPackSelector
import com.parlor.app.shell.content.tryRecord
import com.parlor.content.pack.ContentPack
import com.parlor.content.repository.CaseRepository
import com.parlor.core.security.ParlorRandomIds
import com.parlor.core.time.Clock
import com.parlor.core.time.SystemClock
import com.parlor.sdk.host.CaseCatalogPort
import com.parlor.sdk.host.ContentPackOption
import com.parlor.sdk.host.ContentPackPort
import com.parlor.sdk.host.GameVisibilityState
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.host.asCaseCatalogPort
import com.parlor.storage.content.ContentHistoryStore
import com.parlor.storage.settings.SettingsPersistenceException
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Production implementation of [SdkHostServices] wired at the composition root.
 *
 * [caseRepositoryProvider] and [lifecycleProvider] remain lazy so installing
 * plugins into the game shell registry never introduces a DI cycle with
 * content validation or requires platform transport hooks in pure unit tests.
 */
internal class SdkHostServicesImpl(
    override val clock: Clock = SystemClock,
    private val lifecycleProvider: () -> AppLifecycleCoordinator? = { null },
    private val history: ContentHistoryStore,
    private val caseRepositoryProvider: () -> CaseRepository,
) : SdkHostServices {
    private val fallbackVisibility = MutableStateFlow(
        GameVisibilityState(
            isForeground = true,
            privateContentCovered = false,
            privacyEpoch = 0L,
        ),
    )

    private val visibilityDelegate: StateFlow<GameVisibilityState> by lazy {
        lifecycleProvider()?.visibility?.let(::MappedVisibilityStateFlow)
            ?: fallbackVisibility.asStateFlow()
    }

    private val caseCatalogDelegate: CaseCatalogPort by lazy {
        caseRepositoryProvider().asCaseCatalogPort()
    }

    override val visibility: StateFlow<GameVisibilityState>
        get() = visibilityDelegate

    override val contentPacks: ContentPackPort = HistoryBackedContentPackPort(history)

    override val caseCatalog: CaseCatalogPort
        get() = caseCatalogDelegate

    override fun randomLong(): Long = ParlorRandomIds.randomLong()

    override fun randomId128(): String = ParlorRandomIds.id128()
}

private class MappedVisibilityStateFlow(
    private val source: StateFlow<AppLifecyclePolicyState>,
) : StateFlow<GameVisibilityState> {
    @Volatile
    private var cached: Pair<AppLifecyclePolicyState, GameVisibilityState>? = null

    override val replayCache: List<GameVisibilityState>
        get() = listOf(value)

    override val value: GameVisibilityState
        get() {
            val current = source.value
            val existing = cached
            if (existing != null && existing.first == current) return existing.second
            val mapped = current.toGameVisibilityState()
            cached = current to mapped
            return mapped
        }

    override suspend fun collect(collector: FlowCollector<GameVisibilityState>): Nothing {
        var emitted = false
        var lastValue: GameVisibilityState? = null
        source.collect { state ->
            val existing = cached
            val mapped = if (existing != null && existing.first == state) {
                existing.second
            } else {
                state.toGameVisibilityState().also { cached = state to it }
            }
            if (!emitted || mapped != lastValue) {
                emitted = true
                lastValue = mapped
                collector.emit(mapped)
            }
        }
    }
}

private fun AppLifecyclePolicyState.toGameVisibilityState(): GameVisibilityState =
    GameVisibilityState(
        isForeground = appVisibility != AppVisibility.Background,
        privateContentCovered = privateContentCovered,
        privacyEpoch = privacyEpoch,
    )

private class HistoryBackedContentPackPort(
    private val history: ContentHistoryStore,
) : ContentPackPort {
    override fun used(pack: ContentPack): Set<String> {
        val ordinals = history.used(pack)
        if (ordinals.isEmpty()) return emptySet()
        val allItems = pack.available(emptySet())
        return ordinals.mapNotNullTo(linkedSetOf()) { ordinal -> allItems.getOrNull(ordinal) }
    }

    override fun usedOrdinals(pack: ContentPack): Set<Int> = history.used(pack)

    override suspend fun record(pack: ContentPack, itemId: String): Boolean =
        history.tryRecord(pack, itemId)

    override suspend fun reset(pack: ContentPack): Boolean = try {
        history.reset(pack)
        true
    } catch (_: SettingsPersistenceException) {
        false
    }

    @Composable
    override fun PackSelector(
        choices: List<ContentPackOption>,
        selectedPackId: String,
        enabled: Boolean,
        onSelect: (ContentPack) -> Unit,
    ) {
        ContentPackSelector(
            choices = choices.map { option -> ContentPackChoice(option.pack, option.title) },
            selectedId = selectedPackId,
            history = history,
            enabled = enabled,
            onSelect = onSelect,
        )
    }
}
