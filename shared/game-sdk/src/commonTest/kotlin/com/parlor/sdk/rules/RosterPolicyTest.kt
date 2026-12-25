package com.parlor.sdk.rules

import com.parlor.core.ids.PlayerId
import com.parlor.core.text.DisplayNamePolicy
import com.parlor.engine.state.Player
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RosterPolicyTest {
    private fun validPlayers(count: Int): List<Player> =
        List(count) { seat -> Player(PlayerId("seat-$seat"), "Player $seat", seat) }

    @Test
    fun acceptsValidRostersAtBounds() {
        assertTrue(RosterPolicy.isValidRoster(validPlayers(3), 3..6))
        assertTrue(RosterPolicy.isValidRoster(validPlayers(6), 3..6))
    }

    @Test
    fun rejectsOutOfRangeSizesDuplicateIdsDuplicateNamesAndBadSeats() {
        assertFalse(RosterPolicy.isValidRoster(validPlayers(2), 3..6))
        assertFalse(RosterPolicy.isValidRoster(validPlayers(7), 3..6))

        val duplicateId = listOf(
            Player(PlayerId("dup"), "Alice", 0),
            Player(PlayerId("dup"), "Bob", 1),
            Player(PlayerId("p3"), "Cara", 2),
        )
        assertFalse(RosterPolicy.isValidRoster(duplicateId, 3..6))

        val duplicateName = listOf(
            Player(PlayerId("p1"), "Alice", 0),
            Player(PlayerId("p2"), "Alice", 1),
            Player(PlayerId("p3"), "Cara", 2),
        )
        assertFalse(RosterPolicy.isValidRoster(duplicateName, 3..6))

        val badSeat = listOf(
            Player(PlayerId("p1"), "Alice", 0),
            Player(PlayerId("p2"), "Bob", 2),
            Player(PlayerId("p3"), "Cara", 1),
        )
        assertFalse(RosterPolicy.isValidRoster(badSeat, 3..6))
    }

    @Test
    fun validatesPlayerIdAndDisplayNameScalars() {
        assertTrue(RosterPolicy.isValidPlayerId(PlayerId("a".repeat(RosterPolicy.MAX_PLAYER_ID_LENGTH))))
        assertFalse(RosterPolicy.isValidPlayerId(PlayerId("a".repeat(RosterPolicy.MAX_PLAYER_ID_LENGTH + 1))))
        assertFalse(RosterPolicy.isValidPlayerId(PlayerId("bad\nid")))
        assertFalse(RosterPolicy.isValidPlayerId(PlayerId("bad\u202Eid")))

        assertTrue(RosterPolicy.isValidDisplayName("نور"))
        assertTrue(RosterPolicy.isValidDisplayName("A".repeat(DisplayNamePolicy.MAX_DISPLAY_NAME_LENGTH)))
        assertFalse(RosterPolicy.isValidDisplayName(" Alice"))
        assertFalse(RosterPolicy.isValidDisplayName("Alice "))
        assertFalse(RosterPolicy.isValidDisplayName("A".repeat(DisplayNamePolicy.MAX_DISPLAY_NAME_LENGTH + 1)))
        assertFalse(RosterPolicy.isValidDisplayName("Alice\u202EBob"))
        assertFalse(RosterPolicy.isValidDisplayName("Alice\uD800Bob"))
    }
}
