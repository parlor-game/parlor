package com.parlor.sdk.testing

import com.parlor.core.ids.PlayerId
import com.parlor.core.serialization.MAX_JSON_NESTING_DEPTH
import com.parlor.core.text.DisplayNamePolicy
import com.parlor.engine.action.GameAction
import com.parlor.engine.projection.ProjectionPolicy
import com.parlor.engine.state.GameState
import com.parlor.engine.state.GameStateContainer
import com.parlor.engine.state.Player
import com.parlor.sdk.codec.GameWireCodec
import com.parlor.sdk.codec.SdkWireBounds
import com.parlor.sdk.rules.RosterPolicy
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Reusable security and invariant verifier for Parlor game plugins.
 *
 * Every game test suite can invoke these assertions to verify canonical wire
 * fail-closed behavior, projection redaction, display-name scalar boundaries,
 * and roster admission bounds without duplicating negative-case harnesses.
 */
object GameSdkContractVerifier {
    private val versionFieldRegex = Regex("""("(?:schemaVersion|version)":)(\d+)""")
    private const val DEEP_NESTING_LEVELS: Int = MAX_JSON_NESTING_DEPTH + 6
    private const val VERSION_BUMP: Int = 99
    private const val MIN_VALID_PLAYERS: Int = 1
    private const val MIN_DUPLICATE_ROSTER_SIZE: Int = 2

    fun <S : GameState, A : GameAction> assertWireCodecRoundTripAndFailClosed(
        codec: GameWireCodec<S, A>,
        sampleAction: A,
        canonicalState: S,
        playerId: PlayerId,
        otherPlayerId: PlayerId,
        maxCommandBytes: Int = SdkWireBounds.MAX_PROTOCOL_COMMAND_BYTES,
        maxProjectionBytes: Int = SdkWireBounds.MAX_PROTOCOL_SNAPSHOT_BYTES,
    ) {
        require(playerId != otherPlayerId) { "Distinct player IDs are required to verify recipient checks" }

        val actionBytes = codec.encodeAction(sampleAction)
        assertEquals(sampleAction, codec.decodeAction(actionBytes), "Action wire round-trip failed")

        val publicBytes = codec.encodePublic(canonicalState)
        val publicState = codec.decodePublic(publicBytes)
        assertTrue(
            publicBytes.contentEquals(codec.encodePublic(publicState)),
            "Public projection round-trip was not canonical",
        )

        val privateBytes = codec.encodePrivate(canonicalState, playerId)
        val playerState = codec.decodePlayer(publicState, privateBytes, playerId)
        assertTrue(
            privateBytes.contentEquals(codec.encodePrivate(playerState, playerId)),
            "Private projection round-trip was not canonical",
        )

        assertFails("Private projection must reject mismatched recipient") {
            codec.decodePlayer(publicState, privateBytes, otherPlayerId)
        }

        assertRejectsInvalidPayloads(
            label = "action",
            validBytes = actionBytes,
            maxBytes = maxCommandBytes,
            decode = codec::decodeAction,
        )
        assertRejectsInvalidPayloads(
            label = "public projection",
            validBytes = publicBytes,
            maxBytes = maxProjectionBytes,
            decode = codec::decodePublic,
        )
        assertRejectsInvalidPayloads(
            label = "private projection",
            validBytes = privateBytes,
            maxBytes = maxProjectionBytes,
            decode = { bytes -> codec.decodePlayer(publicState, bytes, playerId) },
        )
    }

    fun <S : GameState, A : GameAction> assertProjectionRedaction(
        projectionPolicy: ProjectionPolicy<S>,
        codec: GameWireCodec<S, A>,
        canonicalState: S,
        secretOwner: PlayerId,
        otherPlayer: PlayerId,
        secretSentinels: Collection<String>,
    ) {
        validateRedactionInputs(secretOwner, otherPlayer, secretSentinels)
        val canonicalText = canonicalState.toString()
        val containerText = (canonicalState as? GameStateContainer<*, *, *>)?.let {
            "${it.privatePerPlayer}\n${it.hostOnly}"
        }.orEmpty()
        val ownerStateText = projectionPolicy.toPlayer(canonicalState, secretOwner).state.toString()
        val publicStateText = projectionPolicy.toPublic(canonicalState).state.toString()
        val otherStateText = projectionPolicy.toPlayer(canonicalState, otherPlayer).state.toString()
        val ownerWire = codec.encodePrivate(canonicalState, secretOwner).decodeToString()
        val publicWire = codec.encodePublic(canonicalState).decodeToString()
        val otherWire = codec.encodePrivate(canonicalState, otherPlayer).decodeToString()
        assertTrue(ownerWire.isNotEmpty())
        secretSentinels.forEach { sentinel ->
            val presentInCanonicalOrPrivate = sentinel in canonicalText ||
                sentinel in containerText ||
                sentinel in ownerStateText ||
                sentinel in ownerWire ||
                appearsInAnyPlayerPrivateProjection(projectionPolicy, canonicalState, secretOwner, sentinel)
            assertTrue(
                presentInCanonicalOrPrivate,
                "Secret sentinel '$sentinel' did not appear in canonical state or any player's private projection",
            )
            assertFalse(sentinel in publicStateText, "Public projection leaked secret sentinel '$sentinel'")
            assertFalse(sentinel in otherStateText, "Other player's projection leaked secret sentinel '$sentinel'")
            assertFalse(sentinel in publicWire, "Public wire payload leaked secret sentinel '$sentinel'")
            assertFalse(sentinel in otherWire, "Other player's private wire payload leaked '$sentinel'")
        }
    }

    fun <S : GameState> assertProjectionRedaction(
        projectionPolicy: ProjectionPolicy<S>,
        canonicalState: S,
        secretOwner: PlayerId,
        otherPlayer: PlayerId,
        secretSentinels: Collection<String>,
    ) {
        validateRedactionInputs(secretOwner, otherPlayer, secretSentinels)
        val canonicalText = canonicalState.toString()
        val containerText = (canonicalState as? GameStateContainer<*, *, *>)?.let {
            "${it.privatePerPlayer}\n${it.hostOnly}"
        }.orEmpty()
        val ownerStateText = projectionPolicy.toPlayer(canonicalState, secretOwner).state.toString()
        val publicStateText = projectionPolicy.toPublic(canonicalState).state.toString()
        val otherStateText = projectionPolicy.toPlayer(canonicalState, otherPlayer).state.toString()
        secretSentinels.forEach { sentinel ->
            val presentInCanonicalOrPrivate = sentinel in canonicalText ||
                sentinel in containerText ||
                sentinel in ownerStateText ||
                appearsInAnyPlayerPrivateProjection(projectionPolicy, canonicalState, secretOwner, sentinel)
            assertTrue(
                presentInCanonicalOrPrivate,
                "Secret sentinel '$sentinel' did not appear in canonical state or any player's private projection",
            )
            assertFalse(sentinel in publicStateText, "Public projection leaked secret sentinel '$sentinel'")
            assertFalse(sentinel in otherStateText, "Other player's projection leaked secret sentinel '$sentinel'")
        }
    }

    private fun validateRedactionInputs(
        secretOwner: PlayerId,
        otherPlayer: PlayerId,
        secretSentinels: Collection<String>,
    ) {
        require(secretOwner != otherPlayer) { "Distinct players are required for redaction verification" }
        require(secretSentinels.isNotEmpty() && secretSentinels.all { it.isNotBlank() }) {
            "Provide at least one non-blank secret sentinel"
        }
    }

    private fun <S : GameState> appearsInAnyPlayerPrivateProjection(
        projectionPolicy: ProjectionPolicy<S>,
        canonicalState: S,
        alreadyCheckedOwner: PlayerId,
        sentinel: String,
    ): Boolean = canonicalState.players.any { player ->
        player.id != alreadyCheckedOwner &&
            sentinel in projectionPolicy.toPlayer(canonicalState, player.id).state.toString()
    }

    fun assertDisplayScalarBoundaries(
        validator: (String) -> Boolean = RosterPolicy::isValidDisplayName,
    ) {
        val validNames = listOf(
            "A",
            "Alice",
            "نور",
            "Player 1",
            "A".repeat(DisplayNamePolicy.MAX_DISPLAY_NAME_LENGTH),
            "Alex 🎯",
        )
        validNames.forEach { name ->
            assertTrue(validator(name), "Expected valid display name to be accepted: '$name'")
        }

        val invalidNames = listOf(
            "",
            "   ",
            " Alice",
            "Alice ",
            "A".repeat(DisplayNamePolicy.MAX_DISPLAY_NAME_LENGTH + 1),
            "Alice\nBob",
            "Alice\tBob",
            "Alice\u0000Bob",
            "Alice\u007FBob",
            "Alice\u202EBob",
            "Alice\u200BBob",
            "Alice\u2066Bob",
            "Alice\uFEFFBob",
            "Alice\uD800Bob",
            "Alice\uDC00Bob",
            "Alice\uDB40\uDC01Bob",
        )
        invalidNames.forEach { name ->
            assertFalse(validator(name), "Expected unsafe display name to be rejected")
        }
    }

    fun assertRosterBounds(
        supportedCounts: IntRange,
        isValidRoster: (List<Player>) -> Boolean = { RosterPolicy.isValidRoster(it, supportedCounts) },
    ) {
        require(!supportedCounts.isEmpty() && supportedCounts.first >= MIN_VALID_PLAYERS) {
            "Supported player counts must be non-empty and positive"
        }

        val minPlayers = syntheticPlayers(supportedCounts.first)
        val maxPlayers = syntheticPlayers(supportedCounts.last)
        assertTrue(isValidRoster(minPlayers), "Minimum roster size ${supportedCounts.first} must be valid")
        assertTrue(isValidRoster(maxPlayers), "Maximum roster size ${supportedCounts.last} must be valid")

        assertFalse(isValidRoster(emptyList()), "Empty roster must be rejected")
        assertFalse(
            isValidRoster(syntheticPlayers(supportedCounts.first - 1)),
            "Below-minimum roster must be rejected",
        )
        assertFalse(
            isValidRoster(syntheticPlayers(supportedCounts.last + 1)),
            "Above-maximum roster must be rejected",
        )

        assertFalse(
            isValidRoster(
                minPlayers.mapIndexed { index, player ->
                    if (index == 0) player.copy(seat = index + 1) else player
                },
            ),
            "Out-of-order seat index must be rejected",
        )

        val longId = PlayerId("p".repeat(RosterPolicy.MAX_PLAYER_ID_LENGTH + 1))
        assertFalse(
            isValidRoster(minPlayers.mapIndexed { index, player -> if (index == 0) player.copy(id = longId) else player }),
            "Oversized PlayerId must be rejected",
        )
        assertFalse(
            isValidRoster(
                minPlayers.mapIndexed { index, player ->
                    if (index == 0) player.copy(id = PlayerId("bad\u202Eid")) else player
                },
            ),
            "Unsafe PlayerId scalar must be rejected",
        )
        assertFalse(
            isValidRoster(
                minPlayers.mapIndexed { index, player ->
                    if (index == 0) player.copy(displayName = " Player 0") else player
                },
            ),
            "Untrimmed display name must be rejected",
        )

        if (supportedCounts.last >= MIN_DUPLICATE_ROSTER_SIZE) {
            val base = syntheticPlayers(maxOf(supportedCounts.first, MIN_DUPLICATE_ROSTER_SIZE))
            assertFalse(
                isValidRoster(
                    base.mapIndexed { index, player ->
                        if (index == 1) player.copy(id = base[0].id) else player
                    },
                ),
                "Duplicate PlayerId must be rejected",
            )
            assertFalse(
                isValidRoster(
                    base.mapIndexed { index, player ->
                        if (index == 1) player.copy(displayName = base[0].displayName) else player
                    },
                ),
                "Duplicate display name must be rejected",
            )
        }
    }

    private fun assertRejectsInvalidPayloads(
        label: String,
        validBytes: ByteArray,
        maxBytes: Int,
        decode: (ByteArray) -> Any?,
    ) {
        assertFails("$label decoder must reject empty payloads") {
            decode(ByteArray(0))
        }
        assertFails("$label decoder must reject non-canonical trailing whitespace") {
            decode(validBytes + " ".encodeToByteArray())
        }
        assertFails("$label decoder must reject unknown JSON fields") {
            decode(injectUnknownJsonField(validBytes))
        }
        assertFails("$label decoder must reject mismatched schema versions") {
            decode(mutateSchemaVersion(validBytes))
        }
        assertFails("$label decoder must reject deeply nested JSON") {
            decode(deeplyNestedJsonBytes())
        }
        assertFails("$label decoder must reject payloads exceeding $maxBytes bytes") {
            decode(ByteArray(maxBytes + 1) { ' '.code.toByte() })
        }
    }

    private fun injectUnknownJsonField(validJsonBytes: ByteArray): ByteArray {
        val text = validJsonBytes.decodeToString()
        require(text.startsWith("{") && text.endsWith("}")) { "Expected JSON object envelope" }
        val mutated = if (text == "{}") {
            """{"__sdkUnknownField__":1}"""
        } else {
            text.dropLast(1) + ""","__sdkUnknownField__":1}"""
        }
        return mutated.encodeToByteArray()
    }

    private fun mutateSchemaVersion(validJsonBytes: ByteArray): ByteArray {
        val text = validJsonBytes.decodeToString()
        val match = versionFieldRegex.find(text)
        requireNotNull(match) { "Expected a schemaVersion or version field in wire envelope" }
        val bumped = match.groupValues[2].toInt() + VERSION_BUMP
        return text.replaceRange(match.range, "${match.groupValues[1]}$bumped").encodeToByteArray()
    }

    private fun deeplyNestedJsonBytes(): ByteArray =
        ("{".repeat(DEEP_NESTING_LEVELS) + "}".repeat(DEEP_NESTING_LEVELS)).encodeToByteArray()

    private fun syntheticPlayers(count: Int): List<Player> =
        List(count) { seat -> Player(PlayerId("seat-$seat"), "Player $seat", seat) }
}
