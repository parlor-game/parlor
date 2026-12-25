package com.parlor.games.whodunit.di

import com.parlor.content.datasource.BundledFallbackCaseDataSource
import com.parlor.content.validation.PayloadValidator
import com.parlor.games.whodunit.WhodunitDefinition
import com.parlor.games.whodunit.WhodunitGamePlugin
import com.parlor.games.whodunit.content.BundledWhodunitCases
import com.parlor.games.whodunit.content.WhodunitCase
import com.parlor.games.whodunit.content.WhodunitPayloadValidator
import com.parlor.games.whodunit.content.bundledWhodunitCaseIds
import com.parlor.games.whodunit.resources.Res
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * The Whodunit module's Koin contributions:
 *
 *  - `WhodunitDefinition` — the engine-level definition.
 *  - `WhodunitGamePlugin` — the self-contained SDK plugin installed at the
 *    application composition root.
 *  - `PayloadValidator<WhodunitCase>` — strict payload validation per
 *    docs/CONTENT_SCHEMA.md §3.5.
 *  - `BundledFallbackCaseDataSource` — bundled case JSON via Compose
 *    Multiplatform shared resources (`composeResources/files/cases/`).
 */
@OptIn(ExperimentalResourceApi::class)
val whodunitModule = module {
    single { WhodunitDefinition(get()) }

    single<PayloadValidator<WhodunitCase>>(qualifier = named("whodunit")) {
        WhodunitPayloadValidator(get())
    }

    single { WhodunitGamePlugin(get(), get(qualifier = named("whodunit"))) }

    single<BundledFallbackCaseDataSource> {
        BundledWhodunitCases(
            knownCaseIds = bundledWhodunitCaseIds,
            loadJson = { caseId ->
                try {
                    Res.readBytes("files/cases/$caseId.json")
                        .decodeToString(throwOnInvalidSequence = true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                    null
                }
            },
            json = get(),
        )
    }
}
