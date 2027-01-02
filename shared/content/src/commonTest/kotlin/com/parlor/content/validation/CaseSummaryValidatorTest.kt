package com.parlor.content.validation

import com.parlor.content.schema.CaseSummary
import com.parlor.content.schema.IntRangePair
import com.parlor.core.ids.GameId
import com.parlor.core.result.Result
import com.parlor.core.result.ValidationError
import com.parlor.core.versioning.SemVer
import com.parlor.engine.registry.DefaultGameRegistry
import com.parlor.engine.testing.fakes.RoundRobinAnnounceGame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class CaseSummaryValidatorTest {
    private val valid = CaseSummary(
        caseId = "last-dinner",
        title = "The Last Dinner",
        subtitle = "A mystery",
        version = SemVer(1, 0, 0),
        gameId = "whodunit",
        supportedPlayerCounts = IntRangePair(4, 6),
        supportedModes = listOf("classic-vote"),
        language = "en",
        theme = "country-manor",
        estimatedDuration = IntRangePair(25, 35),
        minimumAppVersion = SemVer(1, 0, 0),
    )

    @Test
    fun shape_validation_rejects_path_traversal_and_duplicate_ids() {
        val path = valid.copy(caseId = "../secrets")
        assertIs<Result.Failure<ValidationError>>(
            CaseSummaryValidator.validateShape(GameId("whodunit"), listOf(path)),
        ).also { failure ->
            assertEquals(
                ValidationError.MalformedField("caseId", "invalid identifier"),
                failure.error,
            )
        }

        assertIs<Result.Failure<ValidationError>>(
            CaseSummaryValidator.validateShape(GameId("whodunit"), listOf(valid, valid.copy(caseId = valid.caseId))),
        ).also { failure ->
            assertEquals(
                ValidationError.MalformedField("caseId", "duplicate identifier"),
                failure.error,
            )
        }
    }

    @Test
    fun shape_validation_rejects_wrong_game_and_oversized_display_data() {
        val wrongGame = valid.copy(gameId = "mafia")
        val oversizedTitle = valid.copy(title = "x".repeat(81))

        assertEquals(
            Result.Failure(ValidationError.UnknownGame("mafia")),
            CaseSummaryValidator.validateShape(GameId("whodunit"), listOf(wrongGame)),
        )
        assertEquals(
            Result.Failure(ValidationError.MalformedField("title", "must be 1..80 characters")),
            CaseSummaryValidator.validateShape(GameId("whodunit"), listOf(oversizedTitle)),
        )
    }

    @Test
    fun shape_validation_rejects_control_and_format_characters_in_display_data() {
        val unsafeFields = listOf(
            valid.copy(title = "The Last\nDinner") to "title",
            valid.copy(title = "Mystery\uD83C") to "title",
            valid.copy(subtitle = "A \u202Emystery") to "subtitle",
            valid.copy(theme = "country\u200Bmanor") to "theme",
        )

        unsafeFields.forEach { (summary, field) ->
            assertIs<Result.Failure<ValidationError>>(
                CaseSummaryValidator.validateShape(GameId("whodunit"), listOf(summary)),
            ).also { failure ->
                assertEquals(field, (failure.error as ValidationError.MalformedField).path)
            }
        }

        assertIs<Result.Success<List<CaseSummary>>>(
            CaseSummaryValidator.validateShape(
                GameId("whodunit"),
                listOf(valid.copy(title = "Mystery 🎭")),
            ),
        )
    }

    @Test
    fun shape_validation_rejects_blank_subtitle_and_unsafe_cover_art_urls() {
        assertEquals(
            Result.Failure(ValidationError.MalformedField("subtitle", "must be 1..120 characters")),
            CaseSummaryValidator.validateShape(GameId("whodunit"), listOf(valid.copy(subtitle = "   "))),
        )

        assertIs<Result.Success<List<CaseSummary>>>(
            CaseSummaryValidator.validateShape(
                GameId("whodunit"),
                listOf(valid.copy(coverArtUrl = "https://cdn.parlor.me/cases/last-dinner.png")),
            ),
        )

        listOf(
            "http://cdn.parlor.me/art.png",
            "file:///etc/passwd",
            "javascript:alert(1)",
            "data:image/png;base64,abc",
            "https://",
            "https://user@evil.test/art.png",
            "https://cdn.parlor.me/art with space.png",
            "https://cdn.parlor.me/\u202Eart.png",
        ).forEach { badUrl ->
            val failure = assertIs<Result.Failure<ValidationError>>(
                CaseSummaryValidator.validateShape(GameId("whodunit"), listOf(valid.copy(coverArtUrl = badUrl))),
            )
            assertEquals("coverArtUrl", (failure.error as ValidationError.MalformedField).path)
        }
    }

    @Test
    fun definition_validation_checks_player_counts_modes_and_app_version() {
        val definition = RoundRobinAnnounceGame()
        val validator = CaseSummaryValidator(
            gameRegistry = DefaultGameRegistry(listOf(definition)),
            installedAppVersion = SemVer(1, 0, 0),
        )
        val ok = valid.copy(
            gameId = definition.id.raw,
            supportedPlayerCounts = IntRangePair(
                maxOf(definition.supportedPlayerCounts.first, 3),
                definition.supportedPlayerCounts.last,
            ),
            supportedModes = listOf(definition.supportedModes.first().id.raw),
        )

        assertIs<Result.Success<List<CaseSummary>>>(validator.validate(definition.id, listOf(ok)))
        assertEquals(
            Result.Failure(ValidationError.UnknownMode("unknown-mode")),
            validator.validate(definition.id, listOf(ok.copy(supportedModes = listOf("unknown-mode")))),
        )
        assertEquals(
            Result.Failure(ValidationError.AppUpdateRequired("2.0.0")),
            validator.validate(definition.id, listOf(ok.copy(minimumAppVersion = SemVer(2, 0, 0)))),
        )
    }
}
