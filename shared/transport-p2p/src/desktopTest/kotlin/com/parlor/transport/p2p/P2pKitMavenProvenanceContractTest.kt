package com.parlor.transport.p2p

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Makes the reviewed P2pKit release bytes part of Parlor's executable build
 * contract. Updating P2pKit therefore requires an explicit provenance review,
 * not only a version-catalog edit or regenerated Gradle metadata.
 */
class P2pKitMavenProvenanceContractTest {

    private val repositoryRoot: File by lazy(::locateRepositoryRoot)

    @Test
    fun p2pkit_resolves_only_from_the_pinned_production_coordinates() {
        val settings = repositoryRoot.resolve("settings.gradle.kts").readText()
        val catalog = repositoryRoot.resolve("gradle/libs.versions.toml").readText()

        assertTrue("mavenCentral()" in settings)
        assertFalse("mavenLocal()" in settings)
        assertFalse("includeBuild(\"../P2pKit\")" in settings)
        assertFalse("includeBuild(\"../p2pkit\")" in settings)
        assertTrue("p2pkit = \"$P2PKIT_VERSION\"" in catalog)
        assertTrue(
            "module = \"io.github.p2pkit:p2p-core\"" in catalog,
        )
        assertTrue(
            "module = \"io.github.p2pkit:p2p-transport-lan\"" in catalog,
        )
    }

    @Test
    fun every_shipped_p2pkit_variant_matches_the_reviewed_sha256() {
        val metadata = repositoryRoot
            .resolve("gradle/verification-metadata.xml")
            .readText()

        assertTrue("<verify-metadata>true</verify-metadata>" in metadata)
        assertFalse("p2p-network-provisioning" in metadata)

        val verification = VerificationMetadataAssertions(metadata)
        expectedArtifacts.forEach { expected ->
            verification.assertArtifact(
                group = "io.github.p2pkit",
                name = expected.component,
                version = P2PKIT_VERSION,
                artifact = expected.artifact,
                sha256 = expected.sha256,
            )
        }
    }

    private fun locateRepositoryRoot(): File {
        val root = generateSequence(File(".").canonicalFile) { it.parentFile }
            .take(12)
            .firstOrNull { candidate ->
                File(candidate, "settings.gradle.kts").isFile &&
                    File(candidate, "gradle/verification-metadata.xml").isFile
            }
        return assertNotNull(
            root,
            "Could not locate the Parlor repository root from ${File(".").absoluteFile}",
        )
    }

    private data class ExpectedArtifact(
        val component: String,
        val artifact: String,
        val sha256: String,
    )

    private companion object {
        const val P2PKIT_VERSION = "0.9.2"

        val expectedArtifacts = listOf(
            ExpectedArtifact(
                component = "p2p-core",
                artifact = "p2p-core-$P2PKIT_VERSION.module",
                sha256 = "fdcd68a0da74576b9dbbacc0b91a713b11ed9f76a20d22595033b2f436caf671",
            ),
            ExpectedArtifact(
                component = "p2p-transport-lan",
                artifact = "p2p-transport-lan-$P2PKIT_VERSION.module",
                sha256 = "f0e4633f5e419ffafe4da1cfb5f4414a7afe8d5e711fc4e34e94967f681edafa",
            ),
            ExpectedArtifact(
                component = "p2p-core-android",
                artifact = "p2p-core.aar",
                sha256 = "ffe1a5713adc03971cf320495593cdfad8fd0b0bb72f416a62d181f6187cef14",
            ),
            ExpectedArtifact(
                component = "p2p-transport-lan-android",
                artifact = "p2p-transport-lan.aar",
                sha256 = "e8bbc36d56d4f721f6b57ae42b0e5bd8b02af4918c5bc0f2244c2063870bf19c",
            ),
            ExpectedArtifact(
                component = "p2p-core-jvm",
                artifact = "p2p-core-jvm-$P2PKIT_VERSION.jar",
                sha256 = "c71022a218f2d86ac57f38724506eb0d6debc165e9909f6fca8bceff8a94626a",
            ),
            ExpectedArtifact(
                component = "p2p-transport-lan-jvm",
                artifact = "p2p-transport-lan-jvm-$P2PKIT_VERSION.jar",
                sha256 = "a8a5a23a62d71811fb8e2475ab801446de6d260b8f72670f61bf73c303ae95ca",
            ),
            ExpectedArtifact(
                component = "p2p-core-iosarm64",
                artifact = "p2p-core-iosArm64Main-$P2PKIT_VERSION.klib",
                sha256 = "0aa97c9138b12df094b5fb3180a598d721940bad152bf87074654ca72431c44f",
            ),
            ExpectedArtifact(
                component = "p2p-core-iossimulatorarm64",
                artifact = "p2p-core-iosSimulatorArm64Main-$P2PKIT_VERSION.klib",
                sha256 = "7dd3c0dc3dc9f5e86d686085d8fafe756949744632acac9f5d71c2242cedc8eb",
            ),
            ExpectedArtifact(
                component = "p2p-transport-lan-iosarm64",
                artifact = "p2p-transport-lan-iosArm64Main-$P2PKIT_VERSION.klib",
                sha256 = "153a44bc7c7ff9f41d056f314e8befb8d925790afb90106b07a101d57c999c56",
            ),
            ExpectedArtifact(
                component = "p2p-transport-lan-iosarm64",
                artifact = "p2p-transport-lan-iosArm64Cinterop-p2pkit_nwMain-$P2PKIT_VERSION.klib",
                sha256 = "23a81e826cbd6dfc6ee76091535e0b2ba7fa7d3d2cddb9f51c8feed004a3e524",
            ),
            ExpectedArtifact(
                component = "p2p-transport-lan-iossimulatorarm64",
                artifact = "p2p-transport-lan-iosSimulatorArm64Main-$P2PKIT_VERSION.klib",
                sha256 = "04eb94c1a9a4baa1b4d07bf625f55f4516146c75f1d502986f038d523db99e3e",
            ),
            ExpectedArtifact(
                component = "p2p-transport-lan-iossimulatorarm64",
                artifact = "p2p-transport-lan-iosSimulatorArm64Cinterop-p2pkit_nwMain-$P2PKIT_VERSION.klib",
                sha256 = "85fa510c5858777a54b90a773f39903f5f0d4247a08e60668e1d579ad3545033",
            ),
        )
    }
}
