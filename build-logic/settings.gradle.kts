@file:Suppress("UnstableApiUsage")

pluginManagement {
    repositories {
        // Resolve Kotlin DSL's Kotlin dependencies via Google's Maven Central mirror first, then upstream.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            content {
                includeGroup("org.jetbrains.kotlin")
            }
        }
        mavenCentral {
            content {
                includeGroup("org.jetbrains.kotlin")
            }
        }
        gradlePluginPortal()
    }
}

rootProject.name = "build-logic"

dependencyResolutionManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

include(":convention")
