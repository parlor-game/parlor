@file:Suppress("UnstableApiUsage")

pluginManagement {
    repositories {
        // Resolve Kotlin DSL and transitive Maven Central plugin artifacts via Google's mirror first,
        // leaving *.gradle.plugin marker POMs on gradlePluginPortal() to match pinned checksums in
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
