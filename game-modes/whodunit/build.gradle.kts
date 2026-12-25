plugins {
    id("parlor.kmp.compose.library")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":shared:game-sdk"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.resources)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(project(":shared:game-sdk-testing"))
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.turbine)
            implementation(libs.assertk)
            implementation(libs.koin.test)
            implementation(libs.bundles.ktor.json.client)
            implementation(libs.ktor.client.mock)
        }
        desktopTest.dependencies {
            implementation(project(":shared:game-sdk-testing"))
            implementation(project(":shared:content-testing"))
            implementation(compose.desktop.currentOs)
            implementation(libs.compose.ui.test)
        }
    }
}

// Compose Multiplatform resources — bundled case JSON lives once under
// commonMain/composeResources/files/cases/<id>.json and is loaded uniformly
// across Android/iOS/Desktop via `Res.readBytes(...)`. The generated `Res`
// accessor is exposed at this package so call sites read cleanly.
compose.resources {
    publicResClass = true
    packageOfResClass = "com.parlor.games.whodunit.resources"
}
