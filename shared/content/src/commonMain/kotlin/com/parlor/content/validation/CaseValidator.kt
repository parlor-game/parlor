package com.parlor.content.validation

import com.parlor.content.schema.CaseEnvelope
import com.parlor.content.schema.CaseSummary
import com.parlor.core.ids.GameId
import com.parlor.core.result.Result
import com.parlor.core.result.ValidationError
import kotlinx.serialization.json.Json

/**
 * Strict, ordered validation boundary for every content source. Production
 * Kotlin models, validators, and tests own the executable contract; the
 * content-schema document explains that contract for authors.
 *
 * Per-module payload validation is delegated to [PayloadValidator] — the
 * envelope validator calls it once envelope rules pass.
 */
interface CaseValidator {
    fun <TPayload> validate(
        rawJson: String,
        payloadValidator: PayloadValidator<TPayload>,
    ): Result<ValidatedCase<TPayload>, ValidationError>

    /**
     * Validates an already-decoded [CaseEnvelope] without re-encoding it to raw
     * JSON. Custom implementations that only override [validate] automatically
     * fall back through the default serializer.
     */
    fun <TPayload> validateEnvelope(
        envelope: CaseEnvelope,
        payloadValidator: PayloadValidator<TPayload>,
    ): Result<ValidatedCase<TPayload>, ValidationError> =
        validate(CaseValidatorDefaults.json.encodeToString(CaseEnvelope.serializer(), envelope), payloadValidator)

    /** Validate the reduced list payload before it becomes a UI/cache model. */
    fun validateSummaries(
        requestedGameId: GameId,
        summaries: List<CaseSummary>,
    ): Result<List<CaseSummary>, ValidationError> =
        CaseSummaryValidator.validateShape(requestedGameId, summaries)
}

private object CaseValidatorDefaults {
    val json: Json = Json { encodeDefaults = true }
}

/**
 * Module-supplied payload validator. Whodunit's implementation lives in
 * :game-modes:whodunit and parses `envelope.payload` into a `WhodunitCase`.
 */
interface PayloadValidator<TPayload> {
    /** The `gameId` this payload validator handles. */
    val gameId: String

    /**
     * Parse and validate the envelope's `payload` according to the module's
     * payload schema. Returns the typed payload on success, a `ValidationError`
     * on failure.
     */
    fun validate(envelope: CaseEnvelope): Result<TPayload, ValidationError>
}
