package com.parlor.engine.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.verify.assertEmpty
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GameDomainPurityTest {
    @Test
    fun gameDomainsDoNotImportRoomOrSessionAdapters() {
        val games = discoverGameModules(findRepositoryRoot())

        games.forEach { game ->
            val domainFiles = Konsist.scopeFromModule("game-modes/$game").files.filter {
                val path = it.path.replace('\\', '/')
                "/src/commonMain/" in path && "/domain/" in path
            }
            assertTrue(domainFiles.isNotEmpty(), "No production domain sources found for $game")
            domainFiles.flatMap { it.imports }
                .filter { imported -> FORBIDDEN_DOMAIN_IMPORTS.any { imported.name.startsWith(it) } }
                .assertEmpty(
                    additionalMessage = "$game domain imports a room, storage, session, or Compose adapter.",
                )
        }
    }

    @Test
    fun gameModulesRespectGameSdkModuleBoundary() {
        val repoRoot = findRepositoryRoot()
        val games = discoverGameModules(repoRoot)

        games.forEach { game ->
            val commonMainFiles = Konsist.scopeFromModule("game-modes/$game").files.filter {
                "/src/commonMain/" in it.path.replace('\\', '/')
            }
            assertTrue(commonMainFiles.isNotEmpty(), "No commonMain sources found for $game")
            commonMainFiles.flatMap { it.imports }
                .filter { imported -> FORBIDDEN_HOST_IMPORTS.any { imported.name.startsWith(it) } }
                .assertEmpty(
                    additionalMessage = "$game commonMain bypasses :shared:game-sdk and imports a host runtime adapter.",
                )

            val platformSources = FORBIDDEN_PLATFORM_SOURCE_SETS.flatMap { sourceSet ->
                val sourceDir = File(repoRoot, "game-modes/$game/src/$sourceSet")
                if (!sourceDir.exists()) {
                    emptyList()
                } else {
                    sourceDir.walkTopDown()
                        .filter { it.isFile && it.extension == "kt" }
                        .map { it.relativeTo(repoRoot).invariantSeparatorsPath }
                        .toList()
                }
            }
            assertEquals(
                emptyList(),
                platformSources,
                "$game must not declare platform Kotlin sources; hardware services belong in shared modules.",
            )

            val buildFile = File(repoRoot, "game-modes/$game/build.gradle.kts")
            val buildText = buildFile.readText()
            assertTrue(
                "project(\":shared:game-sdk\")" in buildText,
                "$game build.gradle.kts must depend on project(\":shared:game-sdk\")",
            )
            FORBIDDEN_GAME_GRADLE_DEPENDENCIES.forEach { forbiddenModule ->
                assertFalse(
                    "project(\"$forbiddenModule\")" in buildText,
                    "$game build.gradle.kts must not depend on $forbiddenModule",
                )
            }
        }
    }

    @Test
    fun gameSdkDoesNotImportHostRuntimeAdapters() {
        val sdkFiles = Konsist.scopeFromModule("shared/game-sdk").files.filter {
            "/src/commonMain/" in it.path.replace('\\', '/')
        }
        assertTrue(sdkFiles.isNotEmpty(), "No commonMain sources found for shared/game-sdk")
        sdkFiles.flatMap { it.imports }
            .filter { imported -> FORBIDDEN_HOST_IMPORTS.any { imported.name.startsWith(it) } }
            .assertEmpty(
                additionalMessage = "shared/game-sdk commonMain imports a forbidden host runtime adapter.",
            )
    }

    private fun discoverGameModules(repoRoot: File): List<String> {
        val games = File(repoRoot, "game-modes")
            .listFiles { file -> file.isDirectory && File(file, "build.gradle.kts").isFile }
            ?.map { it.name }
            ?.sorted()
            .orEmpty()
        assertTrue(games.isNotEmpty(), "No game modules discovered under game-modes/")
        return games
    }

    private fun findRepositoryRoot(): File {
        var candidate = File(System.getProperty("user.dir")).absoluteFile
        repeat(MAX_REPO_ROOT_DEPTH) {
            if (
                File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "game-modes").isDirectory
            ) {
                return candidate
            }
            candidate = candidate.parentFile ?: return@repeat
        }
        error("Unable to locate repository root")
    }

    private companion object {
        const val MAX_REPO_ROOT_DEPTH = 8
        val FORBIDDEN_HOST_IMPORTS = listOf(
            "com.parlor.networking.",
            "com.parlor.session.",
            "com.parlor.storage.",
            "com.parlor.transport.",
            "dev.p2pkit.",
            "org.koin.compose.",
        )
        val FORBIDDEN_DOMAIN_IMPORTS = FORBIDDEN_HOST_IMPORTS + "androidx.compose."
        val FORBIDDEN_PLATFORM_SOURCE_SETS = listOf("androidMain", "iosMain", "desktopMain", "appleMain", "jvmMain")
        val FORBIDDEN_GAME_GRADLE_DEPENDENCIES = listOf(
            ":shared:session",
            ":shared:networking",
            ":shared:storage",
            ":shared:transport-p2p",
            ":shared:networking-testing",
        )
    }
}
