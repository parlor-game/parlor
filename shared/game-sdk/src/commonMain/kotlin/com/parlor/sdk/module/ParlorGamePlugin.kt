package com.parlor.sdk.module

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.parlor.designsystem.icons.ParlorArtwork
import com.parlor.designsystem.theme.ParlorAccent
import com.parlor.engine.action.GameAction
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.event.GameEvent
import com.parlor.engine.state.GameState
import com.parlor.sdk.local.LocalGameFeature
import com.parlor.sdk.multiplayer.MultiplayerGameFeature
import com.parlor.sdk.multiplayer.PartyGameFeature

/** Entry modes advertised by a game plugin in the Parlor catalog. */
enum class GameEntryCapability {
    Solo,
    PassAndPlay,
    Host,
    Join,
}

/** Localized catalog presentation supplied by a game plugin. */
@Immutable
data class GameCatalogDescriptor(
    val title: String,
    val subtitle: String,
    val tagline: String,
    val openLabel: String,
    val openContentDescription: String,
    val genre: String,
    val kicker: String? = null,
    val accent: ParlorAccent = ParlorAccent.Amber,
    val artwork: ParlorArtwork = ParlorArtwork.Cards,
)

/**
 * Single registration contract for every Parlor game module.
 *
 * A game implements [ParlorGamePlugin] using only `:shared:game-sdk` and is
 * installed once at the application composition root.
 */
@Stable
interface ParlorGamePlugin<S : GameState, A : GameAction, E : GameEvent> {
    val definition: GameDefinition<S, A, E>
    val protocolVersion: Int
    val accent: ParlorAccent get() = ParlorAccent.Amber
    val multiplayer: MultiplayerGameFeature<S, A, E>? get() = null
    val local: LocalGameFeature<S, A, E>? get() = null
    val party: PartyGameFeature<S, A, E>? get() = multiplayer?.defaultPartyFeature()

    val capabilities: Set<GameEntryCapability>
        get() = when {
            local != null && multiplayer != null -> HYBRID_CAPABILITIES
            local != null -> LOCAL_CAPABILITIES
            multiplayer != null -> MULTIPLAYER_CAPABILITIES
            else -> EMPTY_CAPABILITIES
        }

    @Composable
    fun catalogDescriptor(): GameCatalogDescriptor
}

private val EMPTY_CAPABILITIES: Set<GameEntryCapability> = emptySet()
private val LOCAL_CAPABILITIES: Set<GameEntryCapability> = setOf(GameEntryCapability.PassAndPlay)
private val MULTIPLAYER_CAPABILITIES: Set<GameEntryCapability> = setOf(
    GameEntryCapability.Host,
    GameEntryCapability.Join,
)
private val HYBRID_CAPABILITIES: Set<GameEntryCapability> = setOf(
    GameEntryCapability.PassAndPlay,
    GameEntryCapability.Host,
    GameEntryCapability.Join,
)
