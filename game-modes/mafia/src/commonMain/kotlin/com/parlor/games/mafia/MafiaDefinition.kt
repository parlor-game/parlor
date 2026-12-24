package com.parlor.games.mafia

import com.parlor.core.ids.PlayerId
import com.parlor.engine.definition.CompletedOutcome
import com.parlor.engine.definition.standingsFor
import com.parlor.games.mafia.domain.state.partyMatchWinners
import com.parlor.core.localization.UiText
import com.parlor.core.time.DurationRange
import com.parlor.engine.definition.GameDefinition
import com.parlor.engine.definition.GameMetadata
import com.parlor.engine.definition.GameMode
import com.parlor.engine.projection.ProjectionPolicy
import com.parlor.engine.reducer.GameReducer
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.snapshot.SnapshotCodec
import com.parlor.games.mafia.domain.action.MafiaAction
import com.parlor.games.mafia.domain.event.MafiaEvent
import com.parlor.games.mafia.domain.modes.ClassicMode
import com.parlor.games.mafia.domain.phase.MafiaPhase
import com.parlor.games.mafia.domain.projection.MafiaProjectionPolicy
import com.parlor.games.mafia.domain.reducer.MafiaReducer
import com.parlor.games.mafia.domain.rules.MafiaSessionRules
import com.parlor.games.mafia.domain.settings.MafiaSettingsPresets
import com.parlor.games.mafia.domain.settings.MafiaSettings
import com.parlor.games.mafia.domain.state.MafiaHostOnly
import com.parlor.games.mafia.domain.state.MafiaPublic
import com.parlor.games.mafia.domain.state.MafiaState
import com.parlor.games.mafia.domain.state.PublicPlayerSlot
import com.parlor.games.mafia.snapshot.MafiaSnapshotCodec
import com.parlor.sdk.codec.CanonicalJsonWireFormat
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.minutes

class MafiaDefinition(
    private val json: Json = CanonicalJsonWireFormat.json,
) : GameDefinition<MafiaState, MafiaAction, MafiaEvent> {

    override val id = MafiaIds.GameId

    override val metadata = GameMetadata(
        displayName = UiText.Literal("Mafia"),
        tagline = UiText.Literal("Hidden roles, day-night cycle. Find the Mafia before they find you."),
        estimatedDuration = DurationRange(15.minutes, 45.minutes),
        themeOverlayId = "midnight-noir",
    )

    override val supportedModes: List<GameMode> = listOf(ClassicMode)
    override val supportedPlayerCounts: IntRange =
        MafiaSettings.MIN_PLAYERS..MafiaSettings.MAX_PLAYERS

    override fun createInitialState(config: SessionConfig): MafiaState {
        val players = config.players.toList()
        MafiaSessionRules.requireValidConfig(config.copy(players = players))
        val preset = MafiaSettingsPresets.forPlayerCount(players.size)
        val roster = players.map { p ->
            PublicPlayerSlot(playerId = p.id, displayName = p.displayName, seat = p.seat)
        }
        return MafiaState(
            public = MafiaPublic(
                settings = preset,
                day = 0,
                roster = roster,
            ),
            privatePerPlayer = emptyMap(),
            hostOnly = MafiaHostOnly(
                fullRoleMap = emptyMap(),
                randomSeed = config.randomSeed,
            ),
            phase = MafiaPhase.Setup,
            players = players,
        )
    }

    override fun reducer(): GameReducer<MafiaState, MafiaAction, MafiaEvent> = MafiaReducer
    override fun projectionPolicy(): ProjectionPolicy<MafiaState> = MafiaProjectionPolicy
    override fun completedOutcome(state: MafiaState, localSeat: PlayerId?): CompletedOutcome? {
        val winners = state.partyMatchWinners() ?: return null
        return CompletedOutcome(winsBySeat = winners.standingsFor(state.players.map { it.id }))
    }

    override fun snapshotCodec(): SnapshotCodec<MafiaState> = MafiaSnapshotCodec(json)
}
