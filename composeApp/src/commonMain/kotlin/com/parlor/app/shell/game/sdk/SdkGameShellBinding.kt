package com.parlor.app.shell.game.sdk

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.parlor.app.shell.game.GameCatalogPresentation
import com.parlor.app.shell.game.GameEntryMode
import com.parlor.app.shell.game.GameShellBackRequest
import com.parlor.app.shell.game.GameShellBinding
import com.parlor.app.shell.game.GameShellCapabilities
import com.parlor.app.shell.game.GameShellLaunch
import com.parlor.app.shell.game.GameShellMultiplayerContract
import com.parlor.app.shell.game.InvalidGameRouteFallback
import com.parlor.app.shell.game.PartyGameShell
import com.parlor.app.shell.game.multiplayer.MultiplayerGameSpec
import com.parlor.app.shell.game.multiplayer.MultiplayerShellContent
import com.parlor.app.shell.game.multiplayer.PartyMatchContent
import com.parlor.core.ids.SessionId
import com.parlor.designsystem.theme.ParlorAccentScope
import com.parlor.engine.action.GameAction
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.event.GameEvent
import com.parlor.engine.state.GameState
import com.parlor.networking.protocol.SessionEndReason
import com.parlor.sdk.host.SdkHostServices
import com.parlor.sdk.local.LocalGameFeature
import com.parlor.sdk.module.GameCatalogDescriptor
import com.parlor.sdk.module.GameEntryCapability
import com.parlor.sdk.module.ParlorGamePlugin
import com.parlor.session.PlayMode
import com.parlor.session.multidevice.ProcessMultiplayerSession

/**
 * Unified, game-neutral shell binding for any [ParlorGamePlugin].
 *
 * Bridges catalog presentation, capabilities, multiplayer room orchestration,
 * party matches, and local pass-and-play/solo hosting without any game-specific
 * branches in the host shell.
 */
internal class SdkGameShellBinding<S : GameState, A : GameAction, E : GameEvent>(
    val plugin: ParlorGamePlugin<S, A, E>,
    private val hostServices: SdkHostServices,
) : GameShellBinding, PartyGameShell {
    override val definition: GameDefinition<S, A, E> = plugin.definition

    override val capabilities: GameShellCapabilities = GameShellCapabilities(
        plugin.capabilities.mapTo(linkedSetOf(), GameEntryCapability::toGameEntryMode),
    )

    override val multiplayerContract: GameShellMultiplayerContract? = plugin.multiplayer?.let { feature ->
        GameShellMultiplayerContract(
            gameId = plugin.definition.id,
            gameVersion = plugin.protocolVersion,
            supportedPlayerCounts = feature.supportedPlayerCounts,
        )
    }

    internal val multiplayerSpec: MultiplayerGameSpec<S, A, E>? = plugin.multiplayer?.let { feature ->
        PluginMultiplayerSpec(
            plugin = plugin,
            feature = feature,
            partyFeature = plugin.party,
            host = hostServices,
        )
    }

    internal fun requireMultiplayerSpec(): MultiplayerGameSpec<S, A, E> =
        requireNotNull(multiplayerSpec) { "Plugin '${definition.id.raw}' does not expose multiplayer" }

    @Composable
    override fun catalogPresentation(): GameCatalogPresentation =
        plugin.catalogDescriptor().toCatalogPresentation()

    @Composable
    override fun PartyRules(playerCount: Int) {
        plugin.party?.RulesPreview(playerCount = playerCount, host = hostServices)
    }

    @Composable
    override fun PartyMatch(
        session: ProcessMultiplayerSession,
        onEndHostMatch: (SessionEndReason) -> Unit,
        onReturnToParty: () -> Unit,
        onHostStarted: suspend () -> Unit,
        modifier: Modifier,
        busy: Boolean,
    ) {
        val spec = multiplayerSpec
        if (spec == null) {
            InvalidGameRouteFallback(onReturnToParty)
        } else {
            ParlorAccentScope(plugin.accent) {
                PartyMatchContent(spec, session, onEndHostMatch, onReturnToParty, onHostStarted, modifier, busy)
            }
        }
    }

    @Composable
    override fun Content(
        launch: GameShellLaunch,
        onExit: () -> Unit,
        backRequest: GameShellBackRequest,
        modifier: Modifier,
    ) {
        require(launch.gameId == definition.id) { "SDK binding received another game" }
        ParlorAccentScope(plugin.accent) {
            val spec = multiplayerSpec
            val localFeature = plugin.local
            if (spec == null && localFeature == null) {
                InvalidGameRouteFallback(onExit)
                return@ParlorAccentScope
            }
            val descriptor = plugin.catalogDescriptor()
            val presentation = remember(descriptor) { descriptor.toCatalogPresentation() }
            val localContent = remember(localFeature) {
                localFeature?.let { local ->
                    createLocalHostContent(local)
                }
            }
            when {
                spec != null -> MultiplayerShellContent(
                    spec = spec,
                    launch = launch,
                    capabilities = capabilities,
                    presentation = presentation,
                    onExit = onExit,
                    backRequest = backRequest,
                    modifier = modifier,
                    localContent = localContent,
                )
                localFeature != null -> SdkLocalOnlyShellContent(
                    plugin = plugin,
                    localFeature = localFeature,
                    hostServices = hostServices,
                    launch = launch,
                    capabilities = capabilities,
                    presentation = presentation,
                    onExit = onExit,
                    backRequest = backRequest,
                    modifier = modifier,
                )
                else -> InvalidGameRouteFallback(onExit)
            }
        }
    }

    private fun createLocalHostContent(
        local: LocalGameFeature<S, A, E>,
    ): @Composable (SessionId?, PlayMode, Long, () -> Unit, Modifier) -> Unit =
        { resumeSessionId, playMode, activeBack, leaveLocal, localModifier ->
            SdkLocalGameHost(
                plugin = plugin,
                localFeature = local,
                hostServices = hostServices,
                resumeSessionId = resumeSessionId,
                playMode = playMode,
                backRequestId = activeBack,
                onExit = leaveLocal,
                modifier = localModifier,
            )
        }
}

internal fun GameEntryCapability.toGameEntryMode(): GameEntryMode = when (this) {
    GameEntryCapability.Solo -> GameEntryMode.Solo
    GameEntryCapability.PassAndPlay -> GameEntryMode.PassAndPlay
    GameEntryCapability.Host -> GameEntryMode.Host
    GameEntryCapability.Join -> GameEntryMode.Join
}

internal fun GameCatalogDescriptor.toCatalogPresentation(): GameCatalogPresentation =
    GameCatalogPresentation(
        title = title,
        subtitle = subtitle,
        tagline = tagline,
        openLabel = openLabel,
        openContentDescription = openContentDescription,
        kicker = kicker ?: title,
        genre = genre,
        accent = accent,
        artwork = artwork,
    )
