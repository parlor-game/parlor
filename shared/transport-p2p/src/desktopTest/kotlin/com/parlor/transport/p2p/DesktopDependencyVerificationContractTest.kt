package com.parlor.transport.p2p

import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Keeps strict verification usable on every desktop host supported by this repository.
 *
 * Gradle records checksums only for artifacts resolved on the current host.
 * The workflow executes each host-selected graph; these exact checksum assertions
 * make an accidental metadata deletion fail on every CI runner as well.
 */
class DesktopDependencyVerificationContractTest {

    private val catalog: String by lazy {
        locateRepositoryRoot().resolve("gradle/libs.versions.toml").readText()
    }

    private val metadata: VerificationMetadataAssertions by lazy {
        VerificationMetadataAssertions(locateRepositoryRoot().resolve("gradle/verification-metadata.xml").readText())
    }

    @Test
    fun compose_desktop_and_skiko_runtime_cover_every_repository_supported_host() {
        assertTrue(
            "compose-multiplatform = \"$COMPOSE_VERSION\"" in catalog,
            "Host matrix must track the Compose version used by the build",
        )
        val variants = listOf(
            DesktopVariant(
                name = "linux-arm64",
                composePomSha256 = "7386d97f2327ca0863f0e93578421d989b8a467733ae70cea1143e76cfddb785",
                skikoJarSha256 = "2de2e59a628ff459c42fb51e636f6d10bcff1474ece1a3f97bddd2830f45a893",
                skikoPomSha256 = "89862b7a9208b11f09666b3bec04c9655a0ed0c2090e576bee7de7e96976d072",
            ),
            DesktopVariant(
                name = "linux-x64",
                composePomSha256 = "59c003015c284ffe2d05a2a5b0bd8011556174d004077a31aba9d7c79f60d281",
                skikoJarSha256 = "920c1cb033abfb79202f9f455fb86491bec5e45c156f186c0125b10fce97e093",
                skikoPomSha256 = "dade4c68646d59e7dad084e520afc84805b85676146851c44eaca2fc9cc48fa8",
            ),
            DesktopVariant(
                name = "macos-arm64",
                composePomSha256 = "35c5ad01a382bdcb13b8d3d2e8b66847a6318c1755cad5e486c132dc6b4cda91",
                skikoJarSha256 = "bd186dd6bf8736eb69be190107e1b3ab7bd2452ae917faaa516ef513217a5f33",
                skikoPomSha256 = "324cbf758371744c11c75087f785b5000432349604dda34e7c05255dfcc14469",
            ),
            DesktopVariant(
                name = "macos-x64",
                composePomSha256 = "f7b25d480c0b692d26f8d0ad996f4df1d4963ede96cf89c5087aca98f42a15c5",
                skikoJarSha256 = "64989da062646356d56a45fc5a2354624e9617260bea96b2d8f04b4080d14595",
                skikoPomSha256 = "3b951240d2ebfe665c1457075efbe2a3306ef19827d2bc0960b2e0b480ade644",
            ),
            DesktopVariant(
                name = "windows-x64",
                composePomSha256 = "e203ea2bb40825e0def410cd34d36918ba42e67acfa58a2d74d22d54948eb90e",
                skikoJarSha256 = "22a5e52c9fb4278f998785c5029d96f007c8eb8944f6eb0d3f4b06fb3775edcf",
                skikoPomSha256 = "4c3a64ad9d96614291c05d6ff7c74e4e6237d76aa593c630d2589c6db7fdd89a",
            ),
        )

        variants.forEach { variant ->
            metadata.assertArtifact(
                group = "org.jetbrains.compose.desktop",
                name = "desktop-jvm-${variant.name}",
                version = COMPOSE_VERSION,
                artifact = "desktop-jvm-${variant.name}-$COMPOSE_VERSION.pom",
                sha256 = variant.composePomSha256,
            )
            metadata.assertArtifact(
                group = "org.jetbrains.skiko",
                name = "skiko-awt-runtime-${variant.name}",
                version = SKIKO_VERSION,
                artifact = "skiko-awt-runtime-${variant.name}-$SKIKO_VERSION.jar",
                sha256 = variant.skikoJarSha256,
            )
            metadata.assertArtifact(
                group = "org.jetbrains.skiko",
                name = "skiko-awt-runtime-${variant.name}",
                version = SKIKO_VERSION,
                artifact = "skiko-awt-runtime-${variant.name}-$SKIKO_VERSION.pom",
                sha256 = variant.skikoPomSha256,
            )
        }
    }

    @Test
    fun kotlin_native_distributions_cover_every_supported_native_toolchain_host() {
        assertTrue(
            "kotlin = \"$KOTLIN_VERSION\"" in catalog,
            "Kotlin Native checksums must track the Kotlin version used by the build",
        )
        mapOf(
            "linux-x86_64.tar.gz" to
                "32d33c15c4da668a8d47a0ce2aea95be2c2cf8f5d1d65f6f4ed3697e4686dc7f",
            "macos-aarch64.tar.gz" to
                "b70d4fd2855fdb054fc9604beaa7de83c18d786454ae948de72a226e81f07dc8",
            "macos-x86_64.tar.gz" to
                "eecb7ecd392c092fca216602d468a49d4a820aaab480109d2c9ee104a9d97de3",
            "windows-x86_64.zip" to
                "00e1b0ae0ce135f20db90007208cec3dc7b8c33cd6f489bae84d790349f04d93",
        ).forEach { (hostArchive, sha256) ->
            metadata.assertArtifact(
                group = "org.jetbrains.kotlin",
                name = "kotlin-native-prebuilt",
                version = KOTLIN_VERSION,
                artifact = "kotlin-native-prebuilt-$KOTLIN_VERSION-$hostArchive",
                sha256 = sha256,
            )
        }
    }

    @Test
    fun android_aapt2_covers_every_supported_desktop_operating_system() {
        assertTrue(
            "agp = \"$AGP_VERSION\"" in catalog,
            "aapt2 checksums must track the Android Gradle Plugin version",
        )
        mapOf(
            "linux" to "f5bebd466ecf14d341fd465f2756a16d86052f29eb4532003d5ff7bcffd08de5",
            "osx" to "eb93ce9d0fa121333f12395b3ab30822c5cdb9155737f20d342fe71809757059",
            "windows" to "5fe3c8ee5c6b3f47efd1fced1d6418084037f54f13290816c5db717e6b5c92aa",
        ).forEach { (platform, sha256) ->
            metadata.assertArtifact(
                group = "com.android.tools.build",
                name = "aapt2",
                version = AAPT2_VERSION,
                artifact = "aapt2-$AAPT2_VERSION-$platform.jar",
                sha256 = sha256,
            )
        }
    }

    private fun locateRepositoryRoot(): File {
        val root = generateSequence(File(".").canonicalFile) { it.parentFile }
            .take(12)
            .firstOrNull { candidate ->
                candidate.resolve("settings.gradle.kts").isFile &&
                    candidate.resolve("gradle/verification-metadata.xml").isFile
            }
        return assertNotNull(root, "Could not locate repository root from ${File(".").absoluteFile}")
    }

    private data class DesktopVariant(
        val name: String,
        val composePomSha256: String,
        val skikoJarSha256: String,
        val skikoPomSha256: String,
    )

    private companion object {
        const val KOTLIN_VERSION = "2.4.20"
        const val COMPOSE_VERSION = "1.12.0"
        const val SKIKO_VERSION = "0.150.1"
        const val AGP_VERSION = "9.4.0"
        const val AAPT2_VERSION = "9.4.0-15978811"
    }
}
