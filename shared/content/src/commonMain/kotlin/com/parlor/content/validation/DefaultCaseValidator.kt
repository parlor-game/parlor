package com.parlor.content.validation

import com.parlor.content.schema.CaseEnvelope
import com.parlor.content.schema.CaseSummary
import com.parlor.content.schema.toSummary
import com.parlor.core.ids.GameId
import com.parlor.core.result.Result
import com.parlor.core.result.ValidationError
import com.parlor.core.serialization.requireBoundedJsonNesting
import com.parlor.core.versioning.SemVer
import com.parlor.engine.registry.GameRegistry
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Strict envelope validator per docs/CONTENT_SCHEMA.md §2.3. Checks fire in
 * the documented order; first failure aborts and returns a typed error.
 */
class DefaultCaseValidator(
    private val json: Json,
    private val knownSchemaVersion: Int,
    private val installedAppVersion: SemVer,
    private val gameRegistry: GameRegistry,
) : CaseValidator {

    private val summaryValidator = CaseSummaryValidator(gameRegistry, installedAppVersion)

    override fun validateSummaries(
        requestedGameId: GameId,
        summaries: List<CaseSummary>,
    ): Result<List<CaseSummary>, ValidationError> =
        summaryValidator.validate(requestedGameId, summaries)

    override fun <TPayload> validate(
        rawJson: String,
        payloadValidator: PayloadValidator<TPayload>,
    ): Result<ValidatedCase<TPayload>, ValidationError> {
        // 1. Bounded nesting + parseable JSON.
        try {
            requireBoundedJsonNesting(rawJson)
        } catch (_: IllegalArgumentException) {
            return Result.Failure(ValidationError.MalformedJson)
        }
        val envelope: CaseEnvelope = try {
            json.decodeFromString(CaseEnvelope.serializer(), rawJson)
        } catch (_: SerializationException) {
            return Result.Failure(ValidationError.MalformedJson)
        } catch (e: IllegalArgumentException) {
            return Result.Failure(ValidationError.MalformedField("envelope", e.message ?: "invalid"))
        }

        return validateEnvelope(envelope, payloadValidator)
    }

    override fun <TPayload> validateEnvelope(
        envelope: CaseEnvelope,
        payloadValidator: PayloadValidator<TPayload>,
    ): Result<ValidatedCase<TPayload>, ValidationError> {
        // 2. Schema version known.
        if (envelope.schemaVersion > knownSchemaVersion) {
            return Result.Failure(ValidationError.UnsupportedSchema(envelope.schemaVersion))
        }
        if (envelope.schemaVersion < 1) {
            return Result.Failure(ValidationError.MalformedField("schemaVersion", "must be >= 1"))
        }

        // The compatibility field exists in schema v1, but this release has no
        // configured signing key or signature-verification algorithm. Treating
        // a non-null value as trusted metadata would create a false integrity
        // boundary for a future remote source. Fail closed until a versioned,
        // key-pinned verifier is deliberately introduced.
        if (envelope.signature != null) {
            return Result.Failure(
                ValidationError.MalformedField(
                    path = "signature",
                    reason = "unsupported by this app version",
                ),
            )
        }

        // 3. Minimum app version.
        if (envelope.minimumAppVersion > installedAppVersion) {
            return Result.Failure(
                ValidationError.AppUpdateRequired(envelope.minimumAppVersion.toString()),
            )
        }

        // 4. GameId registered. The envelope is untrusted; a blank value must
        // become a typed validation failure instead of escaping GameId's
        // constructor as an IllegalArgumentException.
        val gameId = try {
            GameId(envelope.gameId)
        } catch (_: IllegalArgumentException) {
            return Result.Failure(ValidationError.MalformedField("gameId", "blank"))
        }
        if (gameRegistry.byId(gameId) == null) {
            return Result.Failure(ValidationError.UnknownGame(envelope.gameId))
        }
        if (envelope.gameId != payloadValidator.gameId) {
            return Result.Failure(ValidationError.UnknownGame(envelope.gameId))
        }

        // 5. The full common envelope projection must satisfy exactly the same
        // shape, bounds, installed-game, and compatibility rules as an item
        // received from the list endpoint. This prevents direct fetches from
        // bypassing safe identifier and display-field limits.
        when (val summary = summaryValidator.validate(gameId, listOf(envelope.toSummary()))) {
            is Result.Success -> Unit
            is Result.Failure -> return Result.Failure(summary.error)
        }

        // 5.5 Metadata and payload structural bounds.
        envelope.metadata?.let { metadata ->
            validateMetadata(metadata)?.let { return Result.Failure(it) }
        }
        try {
            requireBoundedJsonNesting(envelope.payload)
        } catch (_: IllegalArgumentException) {
            return Result.Failure(ValidationError.MalformedJson)
        }

        // 6. Payload validation.
        return when (val payload = payloadValidator.validate(envelope)) {
            is Result.Success -> Result.Success(ValidatedCase(envelope, payload.data))
            is Result.Failure -> Result.Failure(payload.error)
        }
    }

    private fun validateMetadata(metadata: JsonElement): ValidationError? {
        try {
            requireBoundedJsonNesting(metadata, MAX_METADATA_NESTING_DEPTH)
        } catch (_: IllegalArgumentException) {
            return ValidationError.MalformedField("metadata", "nesting exceeds supported limit")
        }
        val queue = ArrayDeque<JsonElement>()
        queue.addLast(metadata)
        var nodeCount = 0
        var charCount = 0
        while (queue.isNotEmpty()) {
            nodeCount++
            if (nodeCount > MAX_METADATA_NODES) {
                return ValidationError.MalformedField("metadata", "exceeds maximum node count")
            }
            when (val node = queue.removeLast()) {
                is JsonObject -> {
                    for ((key, value) in node) {
                        charCount += key.length
                        if (charCount > MAX_METADATA_CHARS) {
                            return ValidationError.MalformedField("metadata", "exceeds maximum size")
                        }
                        if (!AuthoredTextPolicy.isSafeForDisplay(key)) {
                            return ValidationError.MalformedField("metadata", "contains unsafe characters")
                        }
                        queue.addLast(value)
                    }
                }
                is JsonArray -> node.forEach(queue::addLast)
                is JsonPrimitive -> {
                    val content = node.content
                    charCount += content.length
                    if (charCount > MAX_METADATA_CHARS) {
                        return ValidationError.MalformedField("metadata", "exceeds maximum size")
                    }
                    if (node.isString && !AuthoredTextPolicy.isSafeForDisplay(content)) {
                        return ValidationError.MalformedField("metadata", "contains unsafe characters")
                    }
                }
            }
        }
        return null
    }

    private companion object {
        const val MAX_METADATA_NESTING_DEPTH: Int = 8
        const val MAX_METADATA_NODES: Int = 128
        const val MAX_METADATA_CHARS: Int = 8_192
    }
}
