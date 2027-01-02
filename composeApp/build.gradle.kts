import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

val parlorVersionFile = rootProject.layout.projectDirectory.file("config/parlor-version.xcconfig")
val parlorVersionValues = providers.fileContents(parlorVersionFile).asText.map { content ->
    content.lineSequence()
        .map(String::trim)
        .filter { line -> line.isNotEmpty() && !line.startsWith("//") }
        .associate { line ->
            val assignment = line.split('=', limit = 2)
            check(assignment.size == 2) { "Invalid Parlor version assignment: $line" }
            assignment[0].trim() to assignment[1].trim()
        }
}.get()
val parlorVersionName = requireNotNull(parlorVersionValues["PARLOR_VERSION_NAME"]) {
    "PARLOR_VERSION_NAME is missing from ${parlorVersionFile.asFile}"
}.also { version ->
    require(Regex("[0-9]+\\.[0-9]+\\.[0-9]+").matches(version)) {
        "PARLOR_VERSION_NAME must be a three-component semantic version"
    }
}
val parlorBuildNumber = requireNotNull(parlorVersionValues["PARLOR_BUILD_NUMBER"]) {
    "PARLOR_BUILD_NUMBER is missing from ${parlorVersionFile.asFile}"
}.toInt().also { buildNumber ->
    require(buildNumber > 0) { "PARLOR_BUILD_NUMBER must be positive" }
}
val generatedParlorVersionDirectory = layout.buildDirectory.dir(
    "generated/parlorVersion/commonMain/kotlin",
)
val generateParlorVersion by tasks.registering {
    description = "Generates the common runtime version from the package-version source of truth."
    inputs.file(parlorVersionFile)
    inputs.property("versionName", parlorVersionName)
    inputs.property("buildNumber", parlorBuildNumber)
    outputs.dir(generatedParlorVersionDirectory)
    doLast {
        val versionName = inputs.properties.getValue("versionName") as String
        val buildNumber = inputs.properties.getValue("buildNumber") as Int
        val output = File(
            outputs.files.singleFile,
            "com/parlor/app/build/ParlorBuildVersion.kt",
        )
        output.parentFile.mkdirs()
        output.writeText(
            """
            package com.parlor.app.build

            internal const val PARLOR_VERSION_NAME: String = "$versionName"
            internal const val PARLOR_BUILD_NUMBER: Int = $buildNumber
            """.trimIndent() + "\n",
        )
    }
}

// Unlike the shared/game library modules, the Android application cannot use
// `parlor.kmp.library`, whose convention selects JUnit 5. Apply the same test
// runtime policy here so common tests use the repository's verified JUnit 5
// artifacts on JVM/Android instead of silently resolving JUnit 4.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    useJUnitPlatform()
}

// Release signing material is intentionally external to the repository.
// Environment variables are preferred in CI; equivalent Gradle properties
// make local store builds possible without changing this file.
val releaseStoreFile = providers.environmentVariable("PARLOR_ANDROID_KEYSTORE_PATH")
    .orElse(providers.environmentVariable("MOBILE_RELEASE_ANDROID_KEYSTORE_PATH"))
    .orElse(providers.gradleProperty("parlor.android.signing.storeFile"))
    .orNull
val releaseStorePassword = providers.environmentVariable("PARLOR_ANDROID_KEYSTORE_PASSWORD")
    .orElse(providers.environmentVariable("MOBILE_RELEASE_ANDROID_KEYSTORE_PASSWORD"))
    .orElse(providers.gradleProperty("parlor.android.signing.storePassword"))
    .orNull
val releaseKeyAlias = providers.environmentVariable("PARLOR_ANDROID_KEY_ALIAS")
    .orElse(providers.environmentVariable("MOBILE_RELEASE_ANDROID_KEY_ALIAS"))
    .orElse(providers.gradleProperty("parlor.android.signing.keyAlias"))
    .orNull
val releaseKeyPassword = providers.environmentVariable("PARLOR_ANDROID_KEY_PASSWORD")
    .orElse(providers.environmentVariable("MOBILE_RELEASE_ANDROID_KEY_PASSWORD"))
    .orElse(providers.gradleProperty("parlor.android.signing.keyPassword"))
    .orNull
val releaseSigningConfigured = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
).all { !it.isNullOrBlank() }
val releaseSigningRequired = providers.environmentVariable("MOBILE_RELEASE_REQUIRE_SIGNING")
    .map { it.equals("true", ignoreCase = true) }
    .getOrElse(false)

check(!releaseSigningRequired || releaseSigningConfigured) {
    "MOBILE_RELEASE_REQUIRE_SIGNING=true, but Android release signing is not fully configured."
}

// White-box navigation tests need the unoptimized internal API. Keep them in
// a separate mandatory runtime lane instead of retaining test-only entry
// points (or disabling R8 optimization) in the actual Store artifact.
val androidRuntimeTestVariant = providers.gradleProperty("parlor.androidRuntimeTestVariant")
    .getOrElse("release")
require(androidRuntimeTestVariant in setOf("debug", "release")) {
    "parlor.androidRuntimeTestVariant must be debug or release"
}

val profileIosReleaseLink = providers.gradleProperty("parlor.profileIosReleaseLink").orNull == "true"

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
    }
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = false
            export(libs.nativra.ui)
            if (buildType == NativeBuildType.RELEASE) {
                if (profileIosReleaseLink && iosTarget.name == "iosSimulatorArm64") {
                    freeCompilerArgs += "-Xprofile-phases"
                }
                if (providers.gradleProperty("parlor.iosReleaseSmallBinary").orNull != "false") {
                    binaryOption("smallBinary", "true")
                }
                if (providers.gradleProperty("parlor.iosReleaseSkipRedundantInitElim").orNull != "false") {
                    freeCompilerArgs += "-Xdisable-phases=RemoveRedundantCallsToStaticInitializersPhase"
                }
            }
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateParlorVersion)
            dependencies {
                // Shared layers
                implementation(project(":shared:core"))
                implementation(project(":shared:engine"))
                implementation(project(":shared:design-system"))
                implementation(project(":shared:session"))
                implementation(project(":shared:content"))
                implementation(project(":shared:networking"))
                implementation(project(":shared:storage"))
                implementation(project(":shared:transport-p2p"))
                implementation(project(":shared:game-sdk"))

                // Game modules
                implementation(project(":game-modes:whodunit"))
                implementation(project(":game-modes:mafia"))
                implementation(project(":game-modes:last-light"))
                implementation(project(":game-modes:egyptian-dominoes"))
                implementation(project(":game-modes:ghamza"))
                implementation(project(":game-modes:word-impostor"))

                // Compose
                implementation(libs.compose.runtime)
                implementation(libs.compose.foundation)
                implementation(libs.compose.material3)
                implementation(libs.compose.ui)
                implementation(libs.compose.resources)
                api(libs.nativra.ui)
                implementation(libs.androidx.navigation3.runtime)
                implementation(libs.jetbrains.navigation3.ui)

                // Koin
                implementation(libs.koin.core)
                implementation(libs.koin.compose)

                // Kotlinx
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
            }
        }
        androidMain.dependencies {
            implementation(libs.koin.android)
            implementation(libs.androidx.activity.compose)
        }
        androidInstrumentedTest {
            kotlin.srcDir(
                if (androidRuntimeTestVariant == "debug") {
                    "src/androidNavigationRuntimeTest/kotlin"
                } else {
                    "src/androidReleaseRuntimeTest/kotlin"
                },
            )
        }
        androidInstrumentedTest.dependencies {
            // InstrumentationTestCase and the runner's public argument API are
            // supplied by the platform's android.test.runner shared library.
            // Compile against both matching SDK stubs; neither is packaged in
            // the application/test APK or added as a Maven dependency.
            compileOnly(
                files(
                    androidComponents.sdkComponents.sdkDirectory.map { sdkDirectory ->
                        val sdkVersion = libs.versions.android.compile.sdk.get()
                        val platformPath = listOf(
                            "platforms/android-$sdkVersion.0",
                            "platforms/android-$sdkVersion",
                        ).firstOrNull { sdkDirectory.dir(it).asFile.isDirectory }
                            ?: "platforms/android-$sdkVersion.0"
                        listOf(
                            sdkDirectory.file("$platformPath/optional/android.test.base.jar"),
                            sdkDirectory.file("$platformPath/optional/android.test.runner.jar"),
                        )
                    },
                ),
            )
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":shared:engine-testing"))
            implementation(project(":shared:networking-testing"))
            implementation(project(":shared:game-sdk-testing"))
        }
        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(libs.compose.ui.test)
            }
        }
    }
}

// Gradle forks the desktop test JVM. Explicit capture runs must write fresh evidence.
providers.systemProperty("parlor.visualReviewOutDir").orNull?.let { outputDirectory ->
    tasks.named<Test>("desktopTest") {
        systemProperty("parlor.visualReviewOutDir", outputDirectory)
        outputs.upToDateWhen { false }
        outputs.doNotCacheIf("Visual review writes to a caller-supplied directory") { true }
    }
}

// Desktop's locale source contract also reads non-JVM platform adapters and
// the iOS ownership helper. An iOS-only edit must invalidate its prior result.
tasks.named("desktopTest") {
    inputs.files(
        rootProject.fileTree("shared/design-system/src") {
            include("*Main/kotlin/com/parlor/designsystem/localization/*.kt")
        },
    )
        .withPropertyName("platformLocaleContractSources")
        .withPathSensitivity(org.gradle.api.tasks.PathSensitivity.RELATIVE)
    inputs.files(
        rootProject.file("iosApp/iosApp/ContentView.swift"),
        layout.projectDirectory.file("src/iosMain/kotlin/com/parlor/app/MainViewController.kt"),
    )
        .withPropertyName("iosKeyboardInsetContractSources")
        .withPathSensitivity(org.gradle.api.tasks.PathSensitivity.RELATIVE)
    inputs.files(
        layout.projectDirectory.file("build.gradle.kts"),
        layout.projectDirectory.file("src/androidMain/AndroidManifest.xml"),
        fileTree("src/androidMain/res") { include("**/strings.xml") },
        fileTree("src/androidDebug/res") { include("**/strings.xml") },
        rootProject.file("iosApp/Configuration/Config.xcconfig"),
        rootProject.file("iosApp/iosApp.xcodeproj/project.pbxproj"),
        rootProject.file("iosApp/iosApp/Info.plist"),
        rootProject.fileTree("iosApp/iosApp") { include("*.lproj/InfoPlist.strings") },
        rootProject.fileTree("iosApp/scripts") { include("copy_localized_metadata.sh") },
    )
        .withPropertyName("nativeApplicationNameContractSources")
        .withPathSensitivity(org.gradle.api.tasks.PathSensitivity.RELATIVE)
}

// Release Kotlin/Native LTO is memory intensive. With Gradle parallelism
// enabled, linking multiple Compose frameworks in one JVM can exhaust even the
// configured 6 GiB heap although every target links successfully in isolation.
// Keep compilation parallel, but serialize the two release link tasks
// that form the production Apple gate.
tasks.named("linkReleaseFrameworkIosSimulatorArm64") {
    mustRunAfter("linkReleaseFrameworkIosArm64")
}

android {
    namespace = "com.parlor.app"
    compileSdk = libs.versions.android.compile.sdk.get().toInt()

    defaultConfig {
        applicationId = "me.parlor.android"
        minSdk = libs.versions.android.min.sdk.get().toInt()
        targetSdk = libs.versions.android.target.sdk.get().toInt()
        versionCode = parlorBuildNumber
        versionName = parlorVersionName
        testInstrumentationRunner = "android.test.InstrumentationTestRunner"
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = rootProject.file(requireNotNull(releaseStoreFile))
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = true
            }
        }
    }

    buildTypes {
        getByName("debug") {
            // Local development installs beside the canonical Store app. Store
            // workflows reject this suffix and always archive the Release
            // identity configured below.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        getByName("release") {
            isDebuggable = false
            isJniDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            ndk {
                // Preserve native symbols for Play Console crash symbolication.
                debugSymbolLevel = "FULL"
            }
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        create("githubTest") {
            // Public GitHub prereleases are not Store candidates or local Debug.
            // Keep release code/shrinking/privacy, but isolate their application
            // and data. CI applies a disposable test signature AFTER building;
            // never inherit a real publisher key from initWith(release).
            initWith(getByName("release"))
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            signingConfig = null
            matchingFallbacks += "release"
        }
    }

    androidResources {
        localeFilters += listOf("en", "ar")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "DebugProbesKt.bin"
            excludes += "/META-INF/versions/9/previous-compilation-data.bin"
            excludes += "/kotlin-tooling-metadata.json"
        }
    }
    sourceSets {
        // Launcher branding only; Store resources and application IDs are unchanged.
        getByName("debug").res.srcDir("src/androidDebug/res")
        getByName("githubTest").res.srcDir("src/androidGithubTest/res")
        // KMP owns the androidInstrumentedTest hierarchy, while AGP's Java
        // compiler reads androidTest. Point it at the shared KMP layout so the
        // platform-only smoke test is packaged in the test APK.
        if (androidRuntimeTestVariant == "release") {
            getByName("androidTest").java.srcDir("src/androidInstrumentedTest/java")
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }

    // Exercise the same R8-shrunk variant that is submitted to the Store. CI
    // supplies an ephemeral, non-production signing key only for installation
    // on this disposable managed device; normal release builds remain unsigned.
    testBuildType = androidRuntimeTestVariant
    testOptions {
        managedDevices {
            localDevices {
                create("pixel2Api35") {
                    device = "Pixel 2"
                    apiLevel = 35
                    systemImageSource = "google"
                    require64Bit = true
                    testedAbi = "x86_64"
                }
                create("pixel2Api34") {
                    device = "Pixel 2"
                    apiLevel = 34
                    systemImageSource = "google"
                    require64Bit = true
                    testedAbi = "x86_64"
                }
            }
        }
    }

    // Case JSON lives inside the Whodunit module's Compose Multiplatform
    // resources, not in app-level Android assets. See game-modes/whodunit/.
}

// AGP 9 enables unit tests only for `testBuildType` by default; keep both
// debug and release unit-test suites wired for `productionAndroidCheck`.
androidComponents {
    beforeVariants(selector().withBuildType("debug")) { variantBuilder ->
        variantBuilder.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
    beforeVariants(selector().withBuildType("release")) { variantBuilder ->
        variantBuilder.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
}

val configuredStoreApplicationId = requireNotNull(android.defaultConfig.applicationId)
val configuredDebugApplicationIdSuffix = android.buildTypes.getByName("debug").applicationIdSuffix.orEmpty()
val configuredReleaseApplicationIdSuffix = android.buildTypes.getByName("release").applicationIdSuffix.orEmpty()
val configuredGithubTestBuildType = android.buildTypes.getByName("githubTest")

val verifyApplicationIdentities by tasks.registering {
    group = "verification"
    description = "Rejects Debug/Store Android identity drift before release automation runs."
    inputs.property("storeApplicationId", configuredStoreApplicationId)
    inputs.property("debugApplicationIdSuffix", configuredDebugApplicationIdSuffix)
    inputs.property("releaseApplicationIdSuffix", configuredReleaseApplicationIdSuffix)
    inputs.property("githubTestApplicationIdSuffix", configuredGithubTestBuildType.applicationIdSuffix.orEmpty())
    inputs.property("githubTestVersionNameSuffix", configuredGithubTestBuildType.versionNameSuffix.orEmpty())
    inputs.property("githubTestDebuggable", configuredGithubTestBuildType.isDebuggable)
    inputs.property("githubTestJniDebuggable", configuredGithubTestBuildType.isJniDebuggable)
    inputs.property("githubTestMinified", configuredGithubTestBuildType.isMinifyEnabled)
    inputs.property("githubTestShrinkResources", configuredGithubTestBuildType.isShrinkResources)
    inputs.property("githubTestHasSigningConfig", configuredGithubTestBuildType.signingConfig != null)
    doLast {
        check(inputs.properties.getValue("storeApplicationId") == "me.parlor.android") {
            "Android Store application ID changed from me.parlor.android."
        }
        check(inputs.properties.getValue("debugApplicationIdSuffix") == ".debug") {
            "Android Debug must use the isolated me.parlor.android.debug identity."
        }
        check(inputs.properties.getValue("releaseApplicationIdSuffix") == "") {
            "Android Release must not add a non-Store application-ID suffix."
        }
        check(inputs.properties.getValue("githubTestApplicationIdSuffix") == ".test" &&
            inputs.properties.getValue("githubTestVersionNameSuffix") == "-test"
        ) {
            "GitHub testing must use the isolated me.parlor.android.test identity and test version label."
        }
        check(inputs.properties.getValue("githubTestDebuggable") == false &&
            inputs.properties.getValue("githubTestJniDebuggable") == false &&
            inputs.properties.getValue("githubTestMinified") == true &&
            inputs.properties.getValue("githubTestShrinkResources") == true &&
            inputs.properties.getValue("githubTestHasSigningConfig") == false
        ) {
            "GitHub testing must retain release hardening and never inherit publisher/Debug signing."
        }
    }
}

// Repository metadata is an actual input to the pinned lint detector, not a
// warning waiver. Fetch live official indexes once before analysis so its short
// network-cache fallback cannot silently erase an accepted update advisory.
val releaseLintRepositoryInputs = layout.buildDirectory.dir("lint-repository-inputs")
val prepareReleaseLintRepositoryInputs by tasks.registering(Exec::class) {
    group = "verification"
    description = "Validates live Google Maven and Maven Central metadata before release lint."
    val root = rootProject.layout.projectDirectory
    inputs.files(
        root.file("scripts/ci/android_lint_repository.py"),
        root.file("config/android-lint-accepted-warnings.txt"),
        root.file("gradle/libs.versions.toml"),
        root.file("gradle.properties"),
    )
    outputs.dir(releaseLintRepositoryInputs)
    outputs.upToDateWhen { false }
    commandLine("python3", root.file("scripts/ci/android_lint_repository.py").asFile, root.asFile)
}

tasks.withType<com.android.build.gradle.internal.lint.AndroidLintAnalysisTask>().configureEach {
    if (name == "lintAnalyzeRelease") {
        dependsOn(prepareReleaseLintRepositoryInputs)
        inputs.files(releaseLintRepositoryInputs).withPathSensitivity(PathSensitivity.RELATIVE)
        val preparedIndexes = releaseLintRepositoryInputs.map { it.asFile }
        doFirst {
            check(lintTool.versionKey.get().startsWith("32.4.0")) { "Re-review pinned lint repository-cache API" }
            // Use AGP's version marker/initialization; do not forge one or rewrite
            // a report. Lint consumes precisely these newly fetched live bytes.
            val cache = lintTool.lintCacheDirectory.get().asFile.toPath()
            var ancestor: Path? = cache
            while (ancestor != null) {
                check(!Files.isSymbolicLink(ancestor)) { "Symlinked lint cache directory" }
                ancestor = ancestor.parent
            }
            lintTool.initializeLintCacheDir()
            val sources = preparedIndexes.get().toPath()
            val manifest = sources.resolve("cache-files.txt")
            check(!Files.isSymbolicLink(manifest)) { "Symlinked lint input manifest" }
            for (relative in Files.readAllLines(manifest)) {
                val destination = cache.resolve(relative).normalize()
                check(destination.startsWith(cache) && relative.endsWith(".xml")) { "Invalid lint cache index path" }
                val source = sources.resolve(relative).normalize()
                check(source.startsWith(sources) && Files.isRegularFile(source) && !Files.isSymbolicLink(source)) {
                    "Invalid lint input: ${source.fileName}"
                }
                check(!Files.isSymbolicLink(destination)) { "Symlinked lint cache index" }
                var parent: Path? = destination.parent
                while (parent != cache) {
                    check(parent != null && !Files.isSymbolicLink(parent)) { "Symlinked lint cache index directory" }
                    parent = parent.parent
                }
                Files.createDirectories(destination.parent)
                Files.copy(source, destination, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}

// The release target and pinned toolchain are deliberate compatibility
// choices. Lint's update advisories are reviewed in
// docs/ANDROID_LINT_TRIAGE.md; a new correctness/packaging warning must fail
// the release gate instead of being silently accepted.
val verifyReleaseLintWarnings by tasks.registering {
    group = "verification"
    description = "Fails if release lint reports an untriaged warning."
    dependsOn("lintRelease")
    val lintReport = layout.buildDirectory.file("reports/lint-results-release.xml")
    inputs.file(lintReport)
    val acceptedInventory = rootProject.layout.projectDirectory.file(
        "config/android-lint-accepted-warnings.txt",
    )
    inputs.file(acceptedInventory)
    doLast {
        val inputFiles = inputs.files.files.associateBy(File::getName)
        val report = checkNotNull(inputFiles["lint-results-release.xml"]) {
            "Release lint report was not registered as a task input"
        }
        val inventory = checkNotNull(inputFiles["android-lint-accepted-warnings.txt"]) {
            "Accepted lint inventory was not registered as a task input"
        }
        check(report.isFile) { "Missing release lint report: ${report.absolutePath}" }
        check(inventory.isFile) { "Missing accepted lint inventory: ${inventory.absolutePath}" }

        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        }
        val document = factory.newDocumentBuilder().parse(report)
        val repositoryRoot = checkNotNull(inventory.parentFile?.parentFile) {
            "Accepted lint inventory must live under <repository>/config"
        }.canonicalFile.toPath()
        val issues = document.getElementsByTagName("issue")
        val actual = buildList {
            for (index in 0 until issues.length) {
                val issue = issues.item(index)
                val id = issue.attributes.getNamedItem("id")?.nodeValue.orEmpty()
                val rawMessage = issue.attributes.getNamedItem("message")?.nodeValue.orEmpty()
                val message = if (rawMessage.startsWith("Newer version of lint available: ")) {
                    "Newer version of lint available"
                } else {
                    rawMessage.substringBefore(" is available:")
                }
                val location = issue.childNodes.let { children ->
                    (0 until children.length)
                        .map(children::item)
                        .firstOrNull { child -> child.nodeName == "location" }
                }
                check(location != null) { "Lint issue '$id' has no source location" }
                val source = File(
                    location.attributes.getNamedItem("file")?.nodeValue.orEmpty(),
                ).canonicalFile.toPath()
                check(source.startsWith(repositoryRoot)) {
                    "Lint issue '$id' points outside the repository: $source"
                }
                val relativeSource = repositoryRoot.relativize(source)
                    .toString()
                    .replace(File.separatorChar, '/')
                // Lint 9.4.0 can report the same version-catalog advisory as
                // either ID across otherwise identical forced runs. Preserve
                // the exact path, coordinate, and current version while
                // canonicalizing only those two equivalent detector IDs.
                val canonicalId = if (
                    relativeSource == "gradle/libs.versions.toml" &&
                    id in setOf("GradleDependency", "NewerVersionAvailable") &&
                    message.startsWith("A newer version of ") &&
                    " than " in message
                ) {
                    "DependencyUpdate"
                } else {
                    id
                }
                add("$canonicalId|$relativeSource|$message")
            }
        }.sorted()
        val expected = inventory.readLines()
            .map(String::trim)
            .filter { line -> line.isNotEmpty() && !line.startsWith('#') }
            .sorted()
        check(actual == expected) {
            val unexpected = actual.toMutableList().also { remaining ->
                expected.forEach(remaining::remove)
            }
            val missing = expected.toMutableList().also { remaining ->
                actual.forEach(remaining::remove)
            }
            "Release lint inventory changed. Unexpected: $unexpected; missing: $missing"
        }
    }
}

val mergedReleaseManifest = layout.buildDirectory.file(
    "intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml",
)
val verifyMergedReleaseManifest by tasks.registering {
    group = "verification"
    description = "Verifies the final merged release manifest against Parlor's mobile security policy."
    dependsOn("processReleaseManifest")
    inputs.file(mergedReleaseManifest)

    doLast {
        val manifest = inputs.files.singleFile
        check(manifest.isFile && manifest.length() > 0L) {
            "Missing merged release manifest: ${manifest.absolutePath}"
        }

        val androidNamespace = "http://schemas.android.com/apk/res/android"
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        }
        val document = factory.newDocumentBuilder().parse(manifest)
        val manifestElement = document.documentElement
        check(manifestElement.tagName == "manifest") { "Release artifact has no <manifest> root" }
        check(manifestElement.getAttribute("package") == "me.parlor.android") {
            "Unexpected release application ID: ${manifestElement.getAttribute("package")}"
        }

        val expectedPermissions = setOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.ACCESS_WIFI_STATE",
            "android.permission.CHANGE_WIFI_MULTICAST_STATE",
            "me.parlor.android.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )
        val permissionNodes = document.getElementsByTagName("uses-permission")
        val actualPermissions = buildSet {
            for (index in 0 until permissionNodes.length) {
                val element = permissionNodes.item(index) as org.w3c.dom.Element
                add(element.getAttributeNS(androidNamespace, "name"))
            }
        }
        check(actualPermissions == expectedPermissions) {
            "Merged release permissions changed. Expected $expectedPermissions, found $actualPermissions"
        }

        val application = checkNotNull(
            document.getElementsByTagName("application").item(0) as? org.w3c.dom.Element,
        ) { "Merged release manifest has no <application>" }
        check(application.getAttributeNS(androidNamespace, "allowBackup") == "false") {
            "Release application must disable Android backup"
        }
        check(application.getAttributeNS(androidNamespace, "usesCleartextTraffic") == "false") {
            "Release application must reject cleartext network traffic"
        }
        check(application.getAttributeNS(androidNamespace, "debuggable") != "true") {
            "Release application must not be debuggable"
        }
        check(application.getAttributeNS(androidNamespace, "testOnly") != "true") {
            "Release application must not be test-only"
        }

        val exportedComponents = buildSet {
            listOf("activity", "activity-alias", "service", "receiver", "provider")
                .forEach { tagName ->
                    val nodes = document.getElementsByTagName(tagName)
                    for (index in 0 until nodes.length) {
                        val element = nodes.item(index) as org.w3c.dom.Element
                        if (element.getAttributeNS(androidNamespace, "exported") == "true") {
                            add(
                                listOf(
                                    tagName,
                                    element.getAttributeNS(androidNamespace, "name"),
                                    element.getAttributeNS(androidNamespace, "permission"),
                                ).joinToString("|"),
                            )
                        }
                    }
                }
        }
        val expectedExportedComponents = setOf(
            "activity|com.parlor.app.MainActivity|",
            "receiver|androidx.profileinstaller.ProfileInstallReceiver|android.permission.DUMP",
        )
        check(exportedComponents == expectedExportedComponents) {
            "Merged release exported components changed. " +
                "Expected $expectedExportedComponents, found $exportedComponents"
        }
    }
}

val verifyReleaseSigning by tasks.registering {
    group = "verification"
    description = "Fails unless store-release Android signing is configured externally."
    // The task deliberately inspects process/environment credentials and a
    // filesystem path supplied by the protected release runner. It is an
    // external gate, not a cacheable build input.
    notCompatibleWithConfigurationCache(
        "Signing credentials and the keystore are external release-runner inputs",
    )
    doLast {
        check(releaseSigningConfigured) {
            """
            Android store signing is not configured. Set all of:
              MOBILE_RELEASE_ANDROID_KEYSTORE_PATH
              MOBILE_RELEASE_ANDROID_KEYSTORE_PASSWORD
              MOBILE_RELEASE_ANDROID_KEY_ALIAS
              MOBILE_RELEASE_ANDROID_KEY_PASSWORD
            The legacy PARLOR_ANDROID_* names and matching
            parlor.android.signing.* Gradle properties remain supported.
            """.trimIndent()
        }
        check(rootProject.file(requireNotNull(releaseStoreFile)).isFile) {
            "PARLOR_ANDROID_KEYSTORE_PATH does not identify a readable file."
        }
    }
}

// `bundleRelease` is intentionally an unsigned verification artifact when no
// external key is configured. Store delivery must use the explicit signing
// gate below; keeping the two artifacts separate lets CI exercise shrinking,
// packaging, and lint without ever inventing or checking in a key.
val verifyStoreRelease by tasks.registering {
    group = "verification"
    description = "Verifies external signing material before a store release."
    notCompatibleWithConfigurationCache(
        "The dependent signing gate uses external release-runner inputs",
    )
    dependsOn(verifyReleaseSigning, "bundleRelease")
}

/**
 * Architectural guard for FR-01: global shell dispatch must remain game-id
 * neutral. Concrete game names belong only in binding implementations and the
 * composition root where those bindings are registered.
 */
val verifyGameShellDispatch by tasks.registering {
    group = "verification"
    description = "Rejects game-specific branches in central shell dispatch files."
    val neutralShellPaths = listOf(
        "src/commonMain/kotlin/com/parlor/app/App.kt",
        "src/commonMain/kotlin/com/parlor/app/AppBackPolicy.kt",
        "src/commonMain/kotlin/com/parlor/app/LocalResumeRouter.kt",
        "src/commonMain/kotlin/com/parlor/app/shell/home/HomeScreen.kt",
    )
    val neutralShellSources = neutralShellPaths.map(::file)
    val multiplayerShellSources = fileTree(
        "src/commonMain/kotlin/com/parlor/app/shell/multiplayer",
    ).matching { include("**/*.kt") }
    val gameShellSupportSources = fileTree(
        "src/commonMain/kotlin/com/parlor/app/shell/game",
    ).matching {
        include("**/*.kt")
    }
    inputs.files(neutralShellSources, multiplayerShellSources, gameShellSupportSources)
    doLast {
        val forbidden = listOf(
            "whodunit", "mafia", "lastlight", "last-light", "com.parlor.games.",
            "domino", "egyptian-dominoes", "ghamza", "wordimpostor", "word-impostor",
        )
        inputs.files.files.filter { file -> file.isFile }.forEach { source ->
            val text = source.readText().lowercase()
            val found = forbidden.filter { token -> token in text }
            check(found.isEmpty()) {
                "Central shell file ${source.name} contains game-specific " +
                    "dispatch tokens: ${found.joinToString()}"
            }
        }
    }
}

// Compose Multiplatform resources for shell strings (Home, settings, etc.).
compose.resources {
    publicResClass = true
    packageOfResClass = "com.parlor.app.resources"
}

// The Linux-hosted macOS desktop packager (scripts/release/macos_desktop_linux.py) swaps the host's
// Skiko runtime for the strictly verified macOS one; resolving it here keeps it under dependency
// verification. The version is the reviewed notices pin that prepare_skiko already enforces.
val macosDesktopSkikoRuntime: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
}
val reviewedSkikoVersion: String = Regex("\"skiko\": \"([0-9.]+)\"")
    .find(
        providers
            .fileContents(rootProject.layout.projectDirectory.file("config/third-party-notices.json"))
            .asText
            .get(),
    )
    ?.groupValues
    ?.get(1)
    ?: error("config/third-party-notices.json lacks the reviewed Skiko version")
dependencies {
    listOf("macos-arm64", "macos-x64").forEach { target ->
        macosDesktopSkikoRuntime("org.jetbrains.skiko:skiko-awt-runtime-$target:$reviewedSkikoVersion")
    }
}
tasks.register("resolveMacosDesktopSkikoRuntime") {
    description = "Resolves the verified macOS Skiko runtimes for the Linux-hosted macOS desktop packager."
    val runtime: FileCollection = macosDesktopSkikoRuntime
    inputs.files(runtime)
    doLast {
        check(runtime.files.size == 2) { "Expected exactly the two reviewed macOS Skiko runtime JARs" }
    }
}

compose.desktop {
    application {
        mainClass = "com.parlor.app.MainKt"
        nativeDistributions {
            targetFormats(
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Dmg,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Deb,
            )
            packageName = "Parlor"
            packageVersion = parlorVersionName
            // Keep security providers and reflection-loaded modules in the self-contained JDK 21 image.
            // Desktop packages do not use Android's R8 configuration or a system Java installation.
            includeAllModules = true
            macOS {
                bundleID = "me.parlor.desktop"
                packageBuildVersion = parlorBuildNumber.toString()
                // Both the JDK 21 image and Skiko arm64 require macOS 11 or newer.
                minimumSystemVersion = "11.0"
                appCategory = "public.app-category.games"
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSLocalNetworkUsageDescription</key>
                        <string>Parlor uses your local network to host or join nearby game rooms over Wi-Fi.</string>
                        <key>NSBonjourServices</key><array><string>_p2pkit2._tcp</string></array>
                        <key>CFBundleLocalizations</key><array><string>en</string><string>ar</string></array>
                    """.trimIndent()
                }
            }
            windows {
                perUserInstall = true
                menuGroup = "Parlor"
                shortcut = true
                upgradeUuid = "fd36ca1f-9707-486a-8104-22b16cb475a6"
            }
            linux {
                packageName = "parlor"
                menuGroup = "Game"
            }
        }
    }
}
