package com.parlor.app.shell.results

import com.parlor.core.ids.CaseId
import com.parlor.core.ids.CharacterId
import com.parlor.core.ids.ClueId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.engine.state.Player
import com.parlor.games.dominoes.domain.DominoCompetition
import com.parlor.games.dominoes.domain.DominoHostOnly
import com.parlor.games.dominoes.domain.DominoPhase
import com.parlor.games.dominoes.domain.DominoPrivate
import com.parlor.games.dominoes.domain.DominoPublic
import com.parlor.games.dominoes.domain.DominoRoundResult
import com.parlor.games.dominoes.domain.DominoSettings
import com.parlor.games.dominoes.domain.DominoState
import com.parlor.games.dominoes.domain.DominoTile
import com.parlor.games.ghamza.domain.GhamzaHostOnly
import com.parlor.games.ghamza.domain.GhamzaPhase
import com.parlor.games.ghamza.domain.GhamzaPrivate
import com.parlor.games.ghamza.domain.GhamzaPublic
import com.parlor.games.ghamza.domain.GhamzaResult
import com.parlor.games.ghamza.domain.GhamzaRole
import com.parlor.games.ghamza.domain.GhamzaSettings
import com.parlor.games.ghamza.domain.GhamzaState
import com.parlor.games.lastlight.domain.model.AvailableActions
import com.parlor.games.lastlight.domain.model.Card
import com.parlor.games.lastlight.domain.model.CardRank
import com.parlor.games.lastlight.domain.model.GamePhase
import com.parlor.games.lastlight.domain.model.GameView
import com.parlor.games.lastlight.domain.model.PlayerView
import com.parlor.games.mafia.domain.phase.MafiaPhase
import com.parlor.games.mafia.domain.settings.MafiaRoleCounts
import com.parlor.games.mafia.domain.settings.MafiaSettings
import com.parlor.games.mafia.domain.state.MafiaHostOnly
import com.parlor.games.mafia.domain.state.MafiaPrivate
import com.parlor.games.mafia.domain.state.MafiaPublic
import com.parlor.games.mafia.domain.state.MafiaState
import com.parlor.games.mafia.domain.state.PublicPlayerSlot
import com.parlor.games.mafia.domain.state.Role
import com.parlor.games.mafia.domain.state.Team
import com.parlor.games.whodunit.domain.event.Verdict
import com.parlor.games.whodunit.domain.phase.WhodunitPhase
import com.parlor.games.whodunit.domain.state.PlayerRole
import com.parlor.games.whodunit.domain.state.RevealedClue
import com.parlor.games.whodunit.domain.state.WhodunitHostOnly
import com.parlor.games.whodunit.domain.state.WhodunitPrivate
import com.parlor.games.whodunit.domain.state.WhodunitPublic
import com.parlor.games.whodunit.domain.state.WhodunitState
import com.parlor.games.wordimpostor.domain.WordImpostorHostOnly
import com.parlor.games.wordimpostor.domain.WordImpostorPhase
import com.parlor.games.wordimpostor.domain.WordImpostorPrivate
import com.parlor.games.wordimpostor.domain.WordImpostorPublic
import com.parlor.games.wordimpostor.domain.WordImpostorSettings
import com.parlor.games.wordimpostor.domain.WordImpostorState
import com.parlor.games.wordimpostor.domain.WordRole
import com.parlor.games.wordimpostor.domain.WordRoundResult
import com.parlor.networking.protocol.GameProtocolRef
import com.parlor.networking.protocol.PublicPartyMatchScore
import com.parlor.networking.protocol.PublicPartyPlaylist
import com.parlor.networking.protocol.PublicPartyScoredSeat

internal object MatchResultFixtures {
    const val SOLUTION = "locked library"
    const val CLUE = "the blue scarf"
    const val SECRET_WORD = "guava"
    const val CARD_ID = "hidden crown"
    const val ROOM_CODE = "ABCDEF"
    const val JOIN_URI = "parlor://join/ABCDEF"
    const val IPV4 = "192.0.2.37"
    const val IPV6 = "2001:db8::37"
    const val CREDENTIAL = "token=Qh13F7k987h8FvrUQ"
    val players = listOf(ROOM_CODE, JOIN_URI, IPV4, IPV6, CREDENTIAL, "Guest").mapIndexed { index, name ->
        Player(PlayerId("private-peer-$index"), name, index)
    }
    val first = players.first().id
    val second = players[1].id
    val third = players[2].id

    fun whodunit(): WhodunitState {
        val character = CharacterId(SOLUTION)
        return WhodunitState(
            WhodunitPublic(
                CaseId("story"), ModeId("standard"), players,
                revealedClues = listOf(RevealedClue(ClueId("clue"), CLUE, 1)),
                verdict = Verdict.PlayersWin(SOLUTION),
            ),
            mapOf(first to WhodunitPrivate(PlayerRole.Killer, character)),
            WhodunitHostOnly(first, character, 517, mapOf(first to character), emptyList()),
            WhodunitPhase.PostGame,
            players,
        )
    }

    fun mafia() = MafiaState(
        MafiaPublic(
            MafiaSettings(MafiaRoleCounts(mafia = 1, detective = 1, doctor = 1)),
            roster = players.map {
                val role = when (it.id) {
                    first -> Role.Mafia
                    second -> Role.Detective
                    third -> Role.Doctor
                    else -> Role.Civilian
                }
                PublicPlayerSlot(it.id, it.displayName, it.seat, revealedRole = role)
            },
            winner = Team.Town,
        ),
        mapOf(second to MafiaPrivate(Role.Detective, Team.Town)),
        MafiaHostOnly(mapOf(second to Role.Detective), 517),
        MafiaPhase.PostGame,
        players,
    )

    fun lastLight() = GameView(
        viewerId = first.raw,
        phase = GamePhase.FINISHED,
        roundNumber = 4,
        tableRank = CardRank.STAR,
        players = players.map { PlayerView(it.id.raw, it.displayName, 1, 0, false) },
        yourHand = listOf(Card(CARD_ID, CardRank.CROWN)),
        turnPlayerId = null,
        latestClaim = null,
        forcedChallenge = false,
        availableActions = AvailableActions(),
        roundOutcome = null,
        winnerId = third.raw,
    )

    fun wordImpostor() = WordImpostorState(
        WordImpostorPublic(
            settings = WordImpostorSettings(), round = 3, token = 817, ready = emptySet(),
            interactions = emptyList(), questionIndex = 0, voted = emptySet(), voteCounts = null,
            guessCount = 1,
            scores = players.associate { it.id to (mapOf(first to 7, second to 3, third to 7)[it.id] ?: 0) },
            result = WordRoundResult(SECRET_WORD, setOf(second), emptySet(), emptySet(), emptyMap(), emptyMap()),
        ),
        mapOf(first to WordImpostorPrivate(role = WordRole.Ordinary, wordId = SECRET_WORD)),
        WordImpostorHostOnly(wordId = SECRET_WORD, impostors = setOf(second)),
        WordImpostorPhase.MatchResult,
        players,
    )

    fun ghamza() = GhamzaState(
        GhamzaPublic(
            GhamzaSettings(), round = 3, token = 817, ready = emptySet(), reports = emptyMap(),
            recentReports = emptyList(), finalGuesser = second, result = GhamzaResult(first, second, third, first),
        ),
        mapOf(first to GhamzaPrivate(GhamzaRole.Winker)),
        GhamzaHostOnly(winker = first),
        GhamzaPhase.MatchResult,
        players,
    )

    fun dominoes() = DominoState(
        DominoPublic(
            settings = DominoSettings(competition = DominoCompetition.Teams), round = 4, token = 817, move = 0, turn = null, chain = emptyList(),
            handCounts = emptyMap(), stockCount = 0, consecutivePasses = 0, scores = mapOf(first to 101, second to 11),
            result = DominoRoundResult(first, false, mapOf(first to 0, second to 8, third to 10, players[3].id to 7), 15),
            matchWinners = setOf(first, third),
        ),
        mapOf(first to DominoPrivate(hand = listOf(DominoTile(5, 6)))),
        DominoHostOnly(stock = listOf(DominoTile(6, 6))),
        DominoPhase.MatchResult,
        players.take(4),
    )

    fun party(): PublicPartyPlaylist {
        val matches = listOf("word-impostor", "ghamza", "egyptian-dominoes").map(::GameId)
        val ids = matches.mapIndexed { index, _ -> SessionId("private-party-match-$index") }
        val firstMatch = PublicPartyMatchScore(ids.first(), listOf(
            PublicPartyScoredSeat(first, ROOM_CODE, won = true),
            PublicPartyScoredSeat(second, "Secret Guava", won = true),
        ))
        val lastMatch = PublicPartyMatchScore(ids.last(), listOf(
            PublicPartyScoredSeat(second, "New name", won = false),
            PublicPartyScoredSeat(third, "Hidden clue", won = true),
        ))
        return PublicPartyPlaylist(matches.map { GameProtocolRef(it, 1) }, ids, listOf(firstMatch, lastMatch))
    }
}
