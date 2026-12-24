package com.parlor.games.whodunit.content

import com.parlor.content.schema.CaseEnvelope
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.ids.ModeId
import com.parlor.core.ids.PlayerId
import com.parlor.core.ids.SessionId
import com.parlor.engine.state.Player
import com.parlor.games.whodunit.WhodunitIds
import com.parlor.games.whodunit.resources.Res
import com.parlor.sdk.multiplayer.GameStartOffer
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.jetbrains.compose.resources.ExperimentalResourceApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalResourceApi::class)
class WhodunitContentIdentityTest {
    private val json = Json { ignoreUnknownKeys = false }

    @Test
    fun canonical_digest_ignores_object_key_order_and_delivery_signature() = runTest {
        val original = loadEnvelope()
        val reorderedPayload = JsonObject(
            original.payload.jsonObject.entries.reversed()
                .associate { (key, value) -> key to value },
        )
        val equivalent = original.copy(
            payload = reorderedPayload,
            signature = "different-delivery-signature",
        )

        assertEquals(original.contentIdentity(), equivalent.contentIdentity())
    }

    @Test
    fun same_case_id_with_different_version_or_payload_is_rejected() = runTest {
        val original = loadEnvelope()
        val identity = original.contentIdentity()
        val offer = offer(identity)

        assertTrue(offer.matches(original))
        val differentVersion = original.version.copy(patch = original.version.patch + 1)
        assertFalse(offer.matches(original.copy(version = differentVersion)))

        val changedPayload = JsonObject(
            original.payload.jsonObject + ("publicIntro" to JsonPrimitive("Changed intro")),
        )
        assertFalse(offer.matches(original.copy(payload = changedPayload)))
    }

    private suspend fun loadEnvelope(): CaseEnvelope = json.decodeFromString(
        CaseEnvelope.serializer(),
        Res.readBytes("files/cases/last-dinner.json").decodeToString(),
    )

    private fun offer(identity: WhodunitContentIdentity) = GameStartOffer(
        gameId = GameId("whodunit"),
        gameVersion = WhodunitIds.VERSION,
        sessionId = SessionId("session-0123456789"),
        caseId = CaseId("last-dinner"),
        modeId = ModeId("classic-vote"),
        players = listOf(
            Player(PlayerId("p1"), "One", 0),
            Player(PlayerId("p2"), "Two", 1),
        ),
        hostPlayerId = PlayerId("p1"),
        selfPlayerId = PlayerId("p2"),
        contentIdentity = identity.toGameContentIdentity(),
    )
}
