@file:Suppress("UnstableApiUsage")

rootProject.name = "parlor"

pluginManagement {
    val parlorR8Version = providers.gradleProperty("parlor.android.r8.version").get()
    buildscript {
        repositories {
            google()
        }
        dependencies {
            classpath("com.android.tools:r8:$parlorR8Version")
        }
    }
    includeBuild("build-logic")
    repositories {
        google()
        // Google's Maven Central mirror avoids Maven Central HTTP 429 rate-limiting on hosted CI runners;
        // keep it ahead of gradlePluginPortal() for standard Maven Central artifacts while leaving
        // *.gradle.plugin marker POMs on gradlePluginPortal() so their pinned checksums match
        // gradle/verification-metadata.xml.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            content {
                excludeModuleByRegex(".*", ".*\\.gradle\\.plugin")
            }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

// Application
include(":composeApp")

// Shared platform modules
include(":shared:core")
include(":shared:design-system")
include(":shared:engine")
include(":shared:engine-testing")
include(":shared:game-sdk")
include(":shared:session")
include(":shared:content")
include(":shared:networking")
// Test fixtures are isolated from every shipping source-set dependency.
include(":shared:content-testing")
include(":shared:game-sdk-testing")
include(":shared:networking-testing")
include(":shared:storage")

// Multiplayer is a production feature, so the adapter is always part of the
// graph. Missing or incompatible P2pKit artifacts fail fast instead of
// producing a different, pass-and-play-only application.
include(":shared:transport-p2p")

// Game modules
include(":game-modes:whodunit")
include(":game-modes:mafia")
include(":game-modes:last-light")
include(":game-modes:egyptian-dominoes")
include(":game-modes:ghamza")
include(":game-modes:word-impostor")
