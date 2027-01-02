import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    id("parlor.kmp.library")
    alias(libs.plugins.kotlin.serialization)
}

// Architecture tests inspect declared build files and Main Kotlin inputs, not
// arbitrary copies below the checkout. FileTrees retain compiler include/exclude
// patterns and include newly created source; the index is never a Git-only list.
gradle.projectsEvaluated {
    val checkout = rootProject.projectDir
    val buildFiles = rootProject.allprojects.map { it.path to it.buildFile }
    val mainSources = rootProject.allprojects.flatMap { candidate ->
        candidate.extensions.findByType(KotlinMultiplatformExtension::class.java)
            ?.sourceSets?.filter { it.name.endsWith("Main") }
            ?.map { candidate.path to it.kotlin.asFileTree.matching { include("**/*.kt") } }
            .orEmpty()
    }
    val index = layout.buildDirectory.file("source-contracts/declared-inputs.bin")
    val export = tasks.register("exportArchitectureContractInputs") {
        inputs.files(buildFiles.map { it.second }, mainSources.map { it.second })
            .withPropertyName("declaredArchitectureInputs")
        inputs.property("projectPaths", buildFiles.map { it.first })
        outputs.file(index)
        doLast {
            val digest = MessageDigest.getInstance("SHA-256")
            val records = (
                buildFiles.filter { it.second.isFile }.map { Triple('B', it.first, it.second) } +
                    mainSources.flatMap { (owner, sources) -> sources.files.map { Triple('S', owner, it) } }
                ).map { (kind, owner, file) ->
                Triple(kind, owner, file.relativeTo(checkout).invariantSeparatorsPath) to file
            }.distinctBy { it.first }
                .sortedWith(compareBy({ it.first.first }, { it.first.second }, { it.first.third }))
            check(records.size in 1..20_000) { "Declared architecture input count exceeds bound" }
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { stream ->
                stream.writeInt(0x50535243)
                stream.writeInt(2)
                stream.writeInt(records.size)
                records.forEach { (key, file) ->
                    val (kind, owner, relative) = key
                    stream.writeChar(kind.code)
                    stream.writeUTF(owner)
                    stream.writeUTF(relative)
                    val hash = digest.digest(file.readBytes())
                    check(hash.size == 32) { "Unexpected SHA-256 digest length" }
                    stream.write(hash)
                }
            }
            check(bytes.size() <= 1_048_576) { "Declared architecture input bytes exceed bound" }
            val output = index.get().asFile
            check(output.parentFile.isDirectory || output.parentFile.mkdirs())
            output.writeBytes(bytes.toByteArray())
        }
    }
    tasks.named<Test>("desktopTest") {
        dependsOn(export)
        inputs.file(index).withPropertyName("declaredArchitectureIndex")
        systemProperty("parlor.contract.sourceIndex", index.get().asFile.absolutePath)
    }
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":shared:core"))
            api(project(":shared:networking"))
            implementation(project(":shared:storage"))
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.p2pkit.core)
            implementation(libs.p2pkit.transport.lan)
            implementation(libs.koin.core)
        }
        // Koin Android exposes androidContext() which we need for
        // AndroidKitFactory's lan(Context) call.
        androidMain.dependencies {
            implementation(libs.koin.android)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.assertk)
        }
    }
}

// Desktop contract tests inspect repository-owned documentation and platform
// configuration outside this module's source sets. Declare those files as
// inputs so Gradle cannot reuse a stale PASS after a runbook, manifest, plist,
// coordinate, or checksum changes.
tasks.named("desktopTest") {
    inputs.files(
        rootProject.file("README.md"),
        rootProject.file("CLAUDE.md"),
        rootProject.file("docs/archives/history/ARCHITECTURE.md"),
        rootProject.file("build.gradle.kts"),
        rootProject.file(".github/workflows/production-verification.yml"),
        rootProject.fileTree("scripts/apple-linux") {
            include("*.sh", "*.py")
        },
        rootProject.file("iosApp/iosApp.xcodeproj/project.pbxproj"),
        rootProject.file("iosApp/iosApp.xcodeproj/xcshareddata/xcschemes/iosApp.xcscheme"),
        rootProject.file("iosApp/iosAppUITests/IOSAppLaunchUITests.swift"),
        rootProject.file("docs/archives/history/whodunit-game-design.md"),
        rootProject.file("settings.gradle.kts"),
        rootProject.file("build-logic/settings.gradle.kts"),
        rootProject.fileTree("build-logic/convention/src/main/kotlin") {
            include("**/*.kt", "**/*.kts")
        },
        rootProject.file("gradle.properties"),
        rootProject.file("scripts/ci/android_lint_repository.py"),
        rootProject.file("scripts/release/normalize_embedded_apple_framework.sh"),
        rootProject.file("config/android-lint-accepted-warnings.txt"),
        rootProject.file("build-logic/convention/build.gradle.kts"),
        rootProject.allprojects.map { it.buildFile }.filter { it.exists() },
        rootProject.fileTree("game-modes/mafia/src") {
            include("**/*.kt", "**/*.xml")
        },
        rootProject.fileTree("game-modes/whodunit/src") {
            include("**/*.kt", "**/*.xml")
        },
        rootProject.file("shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/ParlorIconButton.kt"),
        rootProject.file("shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/ScreenHeader.kt"),
        rootProject.file("shared/design-system/src/commonMain/kotlin/com/parlor/designsystem/components/ParlorBottomTabBar.kt"),
        rootProject.file("composeApp/src/commonMain/kotlin/com/parlor/app/App.kt"),
        rootProject.file("composeApp/src/commonMain/kotlin/com/parlor/app/AppNavigationHost.kt"),
        rootProject.file("composeApp/src/commonMain/kotlin/com/parlor/app/di/ContentModule.kt"),
        rootProject.file("composeApp/src/commonMain/kotlin/com/parlor/app/shell/home/HomeScreen.kt"),
        rootProject.file("composeApp/src/commonMain/kotlin/com/parlor/app/shell/home/HomeCatalogScrollState.kt"),
        rootProject.file("composeApp/src/commonMain/kotlin/com/parlor/app/shell/playmode/PlayModePickerScreen.kt"),
        rootProject.file("composeApp/src/desktopTest/kotlin/com/parlor/app/shell/home/HomeCatalogRestorationTest.kt"),
        rootProject.file("composeApp/src/desktopTest/kotlin/com/parlor/app/shell/home/HomeCatalogColdRestorationTest.kt"),
        rootProject.fileTree("shared/session/src/commonMain") {
            include("**/*.kt")
        },
        rootProject.fileTree("shared/networking-testing/src/commonMain") {
            include("**/*.kt")
        },
        rootProject.fileTree("shared/engine/src/commonMain") {
            include("**/*.kt")
        },
        rootProject.fileTree("shared/engine-testing/src/commonTest") {
            include("**/*.kt")
        },
        rootProject.fileTree("composeApp/src/commonMain/kotlin/com/parlor/app/shell/game") {
            include("**/*.kt")
        },
        rootProject.fileTree("composeApp/src/commonTest/kotlin/com/parlor/app/shell/game") {
            include("**/*.kt")
        },
        rootProject.fileTree("composeApp/src/desktopTest/kotlin/com/parlor/app/shell/game") {
            include("**/*.kt")
        },
        rootProject.file("gradle/libs.versions.toml"),
        rootProject.file("gradle/wrapper/gradle-wrapper.properties"),
        rootProject.file("gradle/verification-metadata.xml"),
        rootProject.file("composeApp/src/androidMain/AndroidManifest.xml"),
        rootProject.file("composeApp/build.gradle.kts"),
        rootProject.fileTree("composeApp/src/androidMain/res") {
            include("**/*")
        },
        rootProject.fileTree("composeApp/src/commonMain/composeResources") {
            include("**/*.xml")
        },
        rootProject.file("composeApp/src/androidMain/res/xml/backup_rules.xml"),
        rootProject.file("composeApp/src/androidMain/res/xml/data_extraction_rules.xml"),
        rootProject.file("iosApp/iosApp/Info.plist"),
        rootProject.file("iosApp/Configuration/Config.xcconfig"),
        rootProject.file("config/parlor-version.xcconfig"),
        rootProject.fileTree("docs") {
            include("**/*.md")
        },
    )
        .withPropertyName("repositoryContractFiles")
        .withPathSensitivity(org.gradle.api.tasks.PathSensitivity.RELATIVE)
}
