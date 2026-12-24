package com.parlor.sdk.module

import androidx.compose.runtime.Composable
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
interface ParlorGamePlugin<S : GameState, A : GameAction, E : GameEvent> {
    val definition: GameDefinition<S, A, E>
    val protocolVersion: Int
    val accent: ParlorAccent get() = ParlorAccent.Amber
    val multiplayer: MultiplayerGameFeature<S, A, E>? get() = null
    val local: LocalGameFeature<S, A, E>? get() = null
    val party: PartyGameFeature<S, A, E>? get() = multiplayer?.defaultPartyFeature()

    val capabilities: Set<GameEntryCapability>
        get() = buildSet {
            if (local != null) add(GameEntryCapability.PassAndPlay)
            if (multiplayer != null) {
                add(GameEntryCapability.Host)
                add(GameEntryCapability.Join)
            }
        }

    @Composable
    fun catalogDescriptor(): GameCatalogDescriptor
}
