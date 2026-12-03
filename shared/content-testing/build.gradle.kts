plugins {
    id("parlor.kmp.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":shared:content"))
            api(libs.ktor.client.core)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}
