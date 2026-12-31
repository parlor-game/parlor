# Dependency and license review

## Policy

Runtime and build dependencies are pinned in `gradle/libs.versions.toml`.
Production must resolve from declared repositories; `mavenLocal()` and
developer-home auto-detection are prohibited. Dependency upgrades require a
separate reviewed change with release notes, compatibility tests, and all
production gates.

Useful resolved-graph receipts:

```bash
./gradlew :composeApp:dependencies --configuration desktopRuntimeClasspath
./gradlew :composeApp:dependencies --configuration releaseRuntimeClasspath
./gradlew :shared:transport-p2p:dependencies
```

Attach these outputs to each release candidate. Review transitive as well as
direct dependencies for known advisories, abandoned components, duplicate
versions, unexpected repositories, and platform-specific native binaries.

## Current direct families

The version catalog currently declares Kotlin/Kotlinx, Compose Multiplatform,
Nativra, Navigation 3, AndroidX, Android Gradle Plugin, Koin, Ktor, P2pKit,
QRCode-Kotlin, Detekt, Konsist, Turbine, and AssertK. JVM test tasks use JUnit
Platform through the Gradle test convention rather than a catalog alias.
Presence in the catalog does not prove a library is packaged; the resolved
release graphs are authoritative.

The published P2pKit 0.9.2 release (`io.github.p2pkit:p2p-core:0.9.2` and
`io.github.p2pkit:p2p-transport-lan:0.9.2`) declares the Apache-2.0 license. Its
Maven Central POMs, Gradle module metadata, selected Android/JVM/iOS artifacts,
SHA-256 values, source tag reference, and resolution graph were inspected on
2026-12-31. `0.9.2` migrates coordinates from `io.github.apdelrahman1911` to
`io.github.p2pkit`, ships native Android LAN socket support
(`libp2pkit_lan_sockets.so` across `arm64-v8a`, `armeabi-v7a`, `x86`, and
`x86_64`, allowlisted in `scripts/verification/android_release_artifacts.py`),
and builds against Kotlin 2.4.20 and `kotlinx.serialization` 1.11.0. Strict
Gradle dependency verification and `P2pKitMavenProvenanceContractTest` pin the
reviewed bytes. The exact evidence, coordinated `secure-v2` wire-compatibility
note, and trust boundary are in `P2PKIT_MAVEN_PROVENANCE.md`.

### Android analyzer compatibility boundary

Parlor builds with Gradle 9.7.1 and AGP 9.4.0 (`compileSdk = 37`,
`targetSdk = 36`, `minSdk = 26`). `gradle.properties` explicitly pins Android
Lint 9.4.0 and R8 9.4.38, and `settings.gradle.kts` applies the R8 override
before Android plugins are resolved so both analyzers remain explicitly bound
to Kotlin 2.4.20 metadata and Compose Multiplatform 1.12.0. Strict offline
release lint, minification, and AAB generation must pass, and
`AndroidReleaseLintContractTest` binds the Kotlin version and analyzer pins so
neither side can drift silently.

Do not regenerate `gradle/verification-metadata.xml` as a mechanical response
to a failure. Determine why the graph or bytes changed, review the new input,
and update the explicit P2pKit checksum contract only as part of an approved
dependency change.

## Resolved-input evidence and remaining legal gates

The opt-in exporter and renderer in
[`DEPENDENCY_INVENTORY.md`](DEPENDENCY_INVENTORY.md) now produce four resolved-input
CycloneDX 1.6 SBOMs and an automated, source-attributed transitive-license report.
The 2026-09-07 campaign resolved 456 Maven coordinates, researched 459 POMs
(including three inherited parents), and validated all four SBOMs against the
official schema. No license declaration remained unresolved in that run. This
is evidence for its recorded source/artifact set, not a permanent pass for later
dependency changes or a final-binary SBOM.

POM declarations do not cover every embedded native component or supply legal
approval. Skiko/Skia native archives and Kotlin/Native runtime notices therefore
require separate exact-input inspection. Preserve publisher notices already
inside Android artifacts rather than claiming none exist.

Before shipping:

1. obtain the owner's final product/source distribution-license decision;
2. regenerate source-bound Android/iOS input inventories for the candidate;
3. review transitive and embedded-native license terms, required attributions,
   custom/patent terms, and product/content rights;
4. verify the applicable exact notices in the final distributed artifacts;
5. retain final-binary/package inspection separately from input-graph evidence;
   and
6. archive the reports, tool/version, and independent review with the release.

Do not manually copy license names from memory into a release notice. The
notice must be generated from the exact resolved artifact set and then
reviewed.


## QRCode-Kotlin

Room invites use `io.github.g0dkar:qrcode-kotlin:4.5.0` to encode standard
QR matrices locally. The shared UI uses the raw matrix only. The Maven
Central variants for Android, Desktop JVM, iOS arm64, and iOS simulator arm64
declare only Kotlin stdlib 2.1.21, which resolves to the
project's existing stdlib. SHA-256 pins cover the publication metadata and
applicable binaries. The [v4.5.0 MIT license](https://github.com/g0dkar/qrcode-kotlin/blob/v4.5.0/LICENSE)
ships in the exact-byte verified app notice supplement. The encoder does not receive any
game state beyond the invite displayed by the host.
