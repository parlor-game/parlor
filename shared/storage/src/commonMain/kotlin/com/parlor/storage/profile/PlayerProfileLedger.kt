package com.parlor.storage.profile

import com.parlor.core.ids.GameId
import com.parlor.core.text.DisplayNamePolicy
import kotlinx.serialization.Serializable

@Serializable
enum class MatchStanding { Win, Loss, NoWinner, Unknown }

@Serializable
data class MatchParticipant(val displayName: String, val standing: MatchStanding) {
    init {
        require(displayName == DisplayNamePolicy.normalizeDisplayName(displayName))
        require(DisplayNamePolicy.isValidDisplayName(displayName))
    }
}

/** A closed schema containing only public labels, outcomes and local seat attribution by index. */
@Serializable
data class MatchHistoryRecord(
    val completionId: String,
    val gameId: GameId,
    val participants: List<MatchParticipant>,
    val localSeatIndex: Int?,
) {
    init {
        require(completionId.isCompletionId(MATCH_PREFIX))
        gameId.requireCanonical()
        require(participants.size in 1..MAX_PARTICIPANTS)
        require(localSeatIndex == null || localSeatIndex in participants.indices)
    }

    internal val localParticipant: MatchParticipant? get() = localSeatIndex?.let(participants::get)
    val localStanding: MatchStanding? get() = localParticipant?.standing
}

@Serializable
data class GameStatistics(val matchesPlayed: Int = 0, val wins: Int = 0) {
    init { require(wins in 0..matchesPlayed && matchesPlayed <= MAX_RECEIPTS) }
}

@Serializable
data class PlayerStatistics(
    val byGame: Map<GameId, GameStatistics> = emptyMap(),
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val partyNights: Int = 0,
) {
    val matchesPlayed: Int get() = byGame.values.sumOf { it.matchesPlayed }
    val wins: Int get() = byGame.values.sumOf { it.wins }

    init {
        require(byGame.size <= MAX_GAMES && byGame.keys.all { GameId.isCanonical(it.raw) })
        require(matchesPlayed <= MAX_RECEIPTS && currentStreak in 0..bestStreak && bestStreak <= wins)
        require(partyNights in 0..MAX_RECEIPTS)
    }

    internal fun withMatch(record: MatchHistoryRecord): PlayerStatistics {
        val game = byGame[record.gameId] ?: GameStatistics()
        val won = record.localStanding == MatchStanding.Win
        val streak = when (record.localStanding) {
            MatchStanding.Win -> currentStreak + 1
            MatchStanding.Loss -> 0
            else -> currentStreak
        }
        return copy(
            byGame = byGame + (record.gameId to GameStatistics(game.matchesPlayed + 1, game.wins + if (won) 1 else 0)),
            currentStreak = streak,
            bestStreak = maxOf(bestStreak, streak),
        )
    }
}

enum class AchievementId(val target: Int) { FirstMatch(1), FirstWin(1), ThreeWinStreak(3), FirstPartyNight(1) }

data class AchievementProgress(val id: AchievementId, val current: Int) {
    val unlocked: Boolean get() = current >= id.target
}

data class LocalLeaderboardEntry(val displayName: String, val matchesPlayed: Int, val wins: Int)

enum class ProfileHistoryStatus { Ready, Unavailable, Full }

data class PlayerProfileLedger(
    val statistics: PlayerStatistics = PlayerStatistics(),
    val recentMatches: List<MatchHistoryRecord> = emptyList(),
    val status: ProfileHistoryStatus = ProfileHistoryStatus.Ready,
) {
    val achievements: List<AchievementProgress> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        AchievementId.entries.map { id ->
            val current = when (id) {
                AchievementId.FirstMatch -> statistics.matchesPlayed
                AchievementId.FirstWin -> statistics.wins
                AchievementId.ThreeWinStreak -> statistics.bestStreak
                AchievementId.FirstPartyNight -> statistics.partyNights
            }
            AchievementProgress(id, minOf(current, id.target))
        }
    }

    val leaderboard: List<LocalLeaderboardEntry> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        recentMatches.flatMap { match ->
            match.participants.filterIndexed { index, _ -> index != match.localSeatIndex }
                .groupBy(MatchParticipant::displayName)
                .map { (name, seats) -> name to seats.any { it.standing == MatchStanding.Win } }
        }.groupBy({ it.first }, { it.second }).map { (name, wins) ->
            LocalLeaderboardEntry(name, wins.size, wins.count { it })
        }.sortedWith(
            compareByDescending<LocalLeaderboardEntry> { it.wins }
                .thenByDescending { it.matchesPlayed }.thenBy { it.displayName },
        )
    }
}

internal const val MATCH_PREFIX = "match:"
internal const val NIGHT_PREFIX = "night:"
internal const val MAX_RECEIPTS = 8_192
internal const val MAX_HISTORY = 64
private const val MAX_PARTICIPANTS = 32
private const val MAX_GAMES = 64
private const val MAX_COMPLETION_ID_LENGTH = 128

internal fun String.isCompletionId(prefix: String): Boolean =
    startsWith(prefix) && length in (prefix.length + 1)..MAX_COMPLETION_ID_LENGTH &&
        all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_-:." }
