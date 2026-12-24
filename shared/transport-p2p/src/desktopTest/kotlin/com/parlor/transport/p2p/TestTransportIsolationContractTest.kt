package com.parlor.transport.p2p

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TestTransportIsolationContractTest {
    private val repositoryRoot: File = findRepositoryRoot()
    private val declaredInputs: List<DeclaredContractInput> by lazy {
        val index = requireNotNull(System.getProperty("parlor.contract.sourceIndex")) {
            "Run source architecture contracts through the repository Gradle wrapper"
        }
        readDeclaredContractInputs(repositoryRoot, File(index))
    }

    @Test
    fun `transport adapter does not depend on the session implementation`() {
        val buildFile = repositoryRoot.resolve("shared/transport-p2p/build.gradle.kts")

        assertFalse("project(\":shared:session\")" in buildFile.readText())
    }

    @Test
    fun `in-memory room fake is isolated from shipping source sets`() {
        val oldProductionFake = repositoryRoot.resolve(
            "shared/session/src/commonMain/kotlin/com/parlor/session/multidevice/" +
                "InMemoryRoomTransport.kt",
        )
        val isolatedFake = repositoryRoot.resolve(
            "shared/networking-testing/src/commonMain/kotlin/com/parlor/networking/testing/" +
                "InMemoryRoomBus.kt",
        )
        assertFalse(oldProductionFake.exists())
        assertTrue(isolatedFake.isFile)

        val shippingHits = declaredInputs.asSequence()
            .filter { it.kind == 'S' && it.module != ":shared:networking-testing" }
            .map { it.file }
            .filter { file ->
                val text = file.readText()
                "com.parlor.networking.testing" in text || "InMemoryRoomBus" in text
            }
            .map { it.relativeTo(repositoryRoot).invariantSeparatorsPath }
            .toList()
        assertEquals(emptyList(), shippingHits)
    }

    @Test
    fun `only test source sets depend on networking test support`() {
        val coordinate = "project(\":shared:networking-testing\")"
        val consumers = declaredInputs.asSequence()
            .filter { it.kind == 'B' }
            .map { it.file }
            .filter { coordinate in it.readText() }
            .toList()

        assertEquals(
            setOf(
                "composeApp/build.gradle.kts",
                "shared/session/build.gradle.kts",
            ),
            consumers.map { it.relativeTo(repositoryRoot).invariantSeparatorsPath }.toSet(),
        )
        consumers.forEach { buildFile ->
            assertTrue(
                networkingFixtureDependenciesAreTestOnly(buildFile.readText()),
                "${buildFile.relativeTo(repositoryRoot)} must keep the fake test-only",
            )
        }
    }

    @Test
    fun `game sdk testkit is isolated from shipping source sets`() {
        val shippingHits = declaredInputs.asSequence()
            .filter { it.kind == 'S' && it.module != ":shared:game-sdk-testing" }
            .map { it.file }
            .filter { file -> "com.parlor.sdk.testing" in file.readText() }
            .map { it.relativeTo(repositoryRoot).invariantSeparatorsPath }
            .toList()
        assertEquals(emptyList(), shippingHits)

        val coordinate = "project(\":shared:game-sdk-testing\")"
        val consumers = declaredInputs.asSequence()
            .filter { it.kind == 'B' }
            .map { it.file }
            .filter { coordinate in it.readText() }
            .toList()
        assertTrue(consumers.isNotEmpty(), "Expected at least one test consumer of :shared:game-sdk-testing")
        consumers.forEach { buildFile ->
            assertTrue(
                gameSdkFixtureDependenciesAreTestOnly(buildFile.readText()),
                "${buildFile.relativeTo(repositoryRoot)} must keep :shared:game-sdk-testing test-only",
            )
        }
    }

    @Test
    fun `fixture dependency guard rejects shipping declarations after a test block`() {
        val coordinate = "project(\":shared:networking-testing\")"
        val testBlock = "commonTest.dependencies { implementation($coordinate) }"
        assertTrue(networkingFixtureDependenciesAreTestOnly(testBlock))
        listOf("commonMain", "androidMain", "iosMain", "desktopMain").forEach { sourceSet ->
            val shippingBlock = "$sourceSet.dependencies { implementation($coordinate) }"
            assertFalse(networkingFixtureDependenciesAreTestOnly(shippingBlock))
            assertFalse(networkingFixtureDependenciesAreTestOnly("$testBlock\n$shippingBlock"))
            assertFalse(networkingFixtureDependenciesAreTestOnly("$shippingBlock\n$testBlock"))
        }
        assertFalse(networkingFixtureDependenciesAreTestOnly("$testBlock\nimplementation($coordinate)"))
        assertFalse(networkingFixtureDependenciesAreTestOnly("commonTest.dependencies {}"))
    }

    @Test
    fun `game sdk testkit dependency guard rejects shipping declarations`() {
        val coordinate = "project(\":shared:game-sdk-testing\")"
        val commonTestBlock = "commonTest.dependencies { implementation($coordinate) }"
        val desktopTestBlock = "desktopTest.dependencies { implementation($coordinate) }"
        assertTrue(gameSdkFixtureDependenciesAreTestOnly(commonTestBlock))
        assertTrue(gameSdkFixtureDependenciesAreTestOnly(desktopTestBlock))
        assertTrue(gameSdkFixtureDependenciesAreTestOnly("$commonTestBlock\n$desktopTestBlock"))
        listOf("commonMain", "androidMain", "iosMain", "desktopMain").forEach { sourceSet ->
            val shippingBlock = "$sourceSet.dependencies { implementation($coordinate) }"
            assertFalse(gameSdkFixtureDependenciesAreTestOnly(shippingBlock))
            assertFalse(gameSdkFixtureDependenciesAreTestOnly("$commonTestBlock\n$shippingBlock"))
            assertFalse(gameSdkFixtureDependenciesAreTestOnly("$shippingBlock\n$desktopTestBlock"))
        }
        assertFalse(gameSdkFixtureDependenciesAreTestOnly("$commonTestBlock\nimplementation($coordinate)"))
        assertFalse(gameSdkFixtureDependenciesAreTestOnly("commonTest.dependencies {}"))
    }

    private fun networkingFixtureDependenciesAreTestOnly(text: String): Boolean =
        fixtureDependenciesAreTestOnly(
            text = text,
            coordinate = "project(\":shared:networking-testing\")",
            allowedBlockPattern = """\bcommonTest\.dependencies\s*\{[^{}]*}""",
        )

    private fun gameSdkFixtureDependenciesAreTestOnly(text: String): Boolean =
        fixtureDependenciesAreTestOnly(
            text = text,
            coordinate = "project(\":shared:game-sdk-testing\")",
            allowedBlockPattern = """\b(?:commonTest|desktopTest)\.dependencies\s*\{[^{}]*}""",
        )

    private fun fixtureDependenciesAreTestOnly(
        text: String,
        coordinate: String,
        allowedBlockPattern: String,
    ): Boolean {
        // The reviewed declarations use flat dependency blocks. Refuse a new
        // shape instead of accidentally accepting dependencies after a closing
        // brace, and inspect every occurrence rather than only the first one.
        val blocks = Regex(allowedBlockPattern)
            .findAll(text).map { it.range }.toList()
        val dependencies = Regex(Regex.escape(coordinate))
            .findAll(text).map { it.range }.toList()
        return dependencies.isNotEmpty() && dependencies.all { dependency ->
            blocks.any { block -> dependency.first > block.first && dependency.last < block.last }
        }
    }

    @Test
    fun `terminal lifecycle ownership cleanup never uses the lossy signal queue`() {
        val source = repositoryRoot.resolve(
            "shared/transport-p2p/src/commonMain/kotlin/com/parlor/transport/p2p/" +
                "P2pKitRoomTransport.kt",
        ).readText()

        // Background/foreground callbacks are advisory and may be conflated,
        // but removing a closed room is terminal ownership state. Keeping this
        // assertion source-level is deliberate: it would have failed for the
        // former RoomClosed event even when a fast test consumer happened to
        // drain the bounded channel before it overflowed.
        assertFalse("data class RoomClosed" in source)
        assertFalse("trySend(AppLifecycleEvent.RoomClosed" in source)
        assertTrue("private suspend fun roomClosed(registrationId: String)" in source)
        assertTrue("private val onClosed: suspend () -> Unit" in source)
    }

    private fun findRepositoryRoot(): File {
        var candidate = File(System.getProperty("user.dir")).absoluteFile
        repeat(8) {
            if (
                File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "shared").isDirectory
            ) {
                return candidate
            }
            candidate = candidate.parentFile ?: return@repeat
        }
        error("Unable to locate repository root")
    }
}
