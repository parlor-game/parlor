# P2pKit 0.9.2 Maven provenance receipt

Receipt date: 2026-12-31.

This is the current release-input receipt for the P2pKit artifacts executed by
Parlor. It distinguishes the published dependency from any local P2pKit
checkout, which is useful for source review but is not part of Parlor's build.

## Resolution contract

Parlor pins these roots in `gradle/libs.versions.toml`:

```text
io.github.p2pkit:p2p-core:0.9.2
io.github.p2pkit:p2p-transport-lan:0.9.2
```

`settings.gradle.kts` declares Google, Maven Central, and the JetBrains Compose
repository. It declares no `mavenLocal()`, sibling P2pKit composite build, or
developer-home repository. The only `includeBuild` is Parlor's own
`build-logic`. Dependency insight for Android, JVM, and iOS selects the exact
`0.9.2` platform variants. The optional P2pKit provisioning and RPC modules are
not in the resolved graph or checksum allowlist.

Gradle's strict dependency verification is checked in at
`gradle/verification-metadata.xml`. It covers all artifacts exercised by
`productionCheck`, `productionAppleCheck`, and the repository-wide `allTests`
suite. A missing artifact or changed byte sequence fails resolution. Updating
the generated file is not routine formatting: it requires reviewing the graph,
the publisher, release notes, POM/license, and changed checksums, then updating
`P2pKitMavenProvenanceContractTest` deliberately.

## Published metadata and source reference

The root POMs currently served by Maven Central declare:

- Maven namespace: `io.github.p2pkit` (migrated from `io.github.apdelrahman1911` in `0.8.0-rc16`);
- project URL and SCM: `https://github.com/p2pKit/P2pKit`;
- organization: `P2pkit` (`https://github.com/p2pKit`);
- license: Apache License 2.0; and
- publisher/developer: `Apdelrahman1911` / `Abdelrahman`.

The immutable annotated release tag `v0.9.2` (tag object
`b0ec32da6f4c5742dfa89363459676102cc2fbc6`) peels to commit
`be43395471a7b9983379c11658070949e7ff1f4e` (tree
`f4696d777d63a16fab21d7672d1217c34b9857ba`). The Maven Central Portal deployment
is `833a3ae0-8c79-4bd4-8a6f-1967720aab26` (`PUBLISHED` `2026-12-28T22:02:21Z`,
bundle SHA-256 `24f270a0d7a2089121f76a4f15cd605d068dae7c49ef94b9c71154034e6a4b2e`).

Compared to the prior `0.7.0-rc3` baseline, `0.9.2`:

- preserves all `dev.p2pkit.*` Kotlin package names and Parlor's existing
  `P2pKit` / `P2pSession` / `lan()` API usage;
- builds against Kotlin `2.4.20`, `kotlinx-coroutines` `1.11.0`,
  `kotlinx-serialization` `1.11.0`, `kotlinx-io` `0.9.1`,
  `dev.whyoleg.cryptography` `0.6.0`, and Bouncy Castle `bcprov-jdk18on`
  `1.85.2` (identical MIT license bytes to `1.85`);
- introduces pipelined `-1 RTT` `secure-v2` handshakes, unconditional Noise
  Rev. 34 §11.3 periodic `Rekey()` every 65,536 records per direction,
  platform CSPRNG `MessageId.random`, iOS CryptoKit slice-based AEAD
  acceleration, embedded JmDNS `3.6.3-p2pkit.410.9`, and zero-enumeration
  `OrganizationLan` hot-path I/O with an O(1) background watchdog.

Coordinated `secure-v2` upgrade note: `0.9.x` peers require `0.9.x` on both
sides for `secure-v2` interoperability and fail closed without plaintext
downgrade against pre-`0.9.0` peers. Parlor does not treat this dependency
upgrade as physical-device evidence; real physical-device verification rows
remain external release gates.

## Selected runtime artifact checksums

Each SHA-256 below was independently computed from the downloaded Maven Central
bytes and matched the published Gradle module metadata on `2026-12-31`.

| Variant/artifact | SHA-256 |
|---|---|
| `p2p-core-0.9.2.module` | `fdcd68a0da74576b9dbbacc0b91a713b11ed9f76a20d22595033b2f436caf671` |
| `p2p-transport-lan-0.9.2.module` | `f0e4633f5e419ffafe4da1cfb5f4414a7afe8d5e711fc4e34e94967f681edafa` |
| Android `p2p-core.aar` | `ffe1a5713adc03971cf320495593cdfad8fd0b0bb72f416a62d181f6187cef14` |
| Android `p2p-transport-lan.aar` | `e8bbc36d56d4f721f6b57ae42b0e5bd8b02af4918c5bc0f2244c2063870bf19c` |
| JVM `p2p-core` JAR | `c71022a218f2d86ac57f38724506eb0d6debc165e9909f6fca8bceff8a94626a` |
| JVM `p2p-transport-lan` JAR | `a8a5a23a62d71811fb8e2475ab801446de6d260b8f72670f61bf73c303ae95ca` |
| iOS arm64 `p2p-core` KLIB | `0aa97c9138b12df094b5fb3180a598d721940bad152bf87074654ca72431c44f` |
| iOS simulator arm64 `p2p-core` KLIB | `7dd3c0dc3dc9f5e86d686085d8fafe756949744632acac9f5d71c2242cedc8eb` |
| iOS x64 `p2p-core` KLIB | `e52544b9241ecec7513aaf26989f4e983423d55d33ce93b35fa82594be3c4c80` |
| iOS arm64 LAN KLIB | `153a44bc7c7ff9f41d056f314e8befb8d925790afb90106b07a101d57c999c56` |
| iOS arm64 LAN cinterop KLIB | `23a81e826cbd6dfc6ee76091535e0b2ba7fa7d3d2cddb9f51c8feed004a3e524` |
| iOS simulator arm64 LAN KLIB | `04eb94c1a9a4baa1b4d07bf625f55f4516146c75f1d502986f038d523db99e3e` |
| iOS simulator arm64 LAN cinterop KLIB | `85fa510c5858777a54b90a773f39903f5f0d4247a08e60668e1d579ad3545033` |
| iOS x64 LAN KLIB | `e6209200165b5e0520fa63feb631bce98bb9d1fd962b246aa79c31548c1ddb1e` |
| iOS x64 LAN cinterop KLIB | `f66bbd1f2c4636cb46cbd3a34699490e3c56b778d0fdad6cbd2dd3208a6308c1` |

## Commands in this receipt

```bash
./gradlew :shared:transport-p2p:dependencyInsight \
  --dependency p2p --configuration desktopRuntimeClasspath
./gradlew :composeApp:dependencyInsight \
  --dependency p2p --configuration releaseRuntimeClasspath
./gradlew :shared:transport-p2p:dependencyInsight \
  --dependency p2p --configuration iosArm64CompileKlibraries
./gradlew productionCheck allTests --dependency-verification=strict \
  --no-daemon --stacktrace --console=plain
```

## Remaining provenance and legal gates

- Approve the publisher fingerprint through a trusted channel.
- Generate an Android and Apple release SBOM from the final resolved graphs.
- Review all transitive licenses and advisories and generate third-party
  notices from those exact graphs.
- Archive Central metadata/checksum/signature evidence and full dependency
  graphs with the signed release SHA.
- Prefer a new immutable P2pKit version for any upstream code change. Never
  replace published bytes under `0.9.2` or silently accept a checksum change.

Until those release-owner/legal receipts exist, checksum enforcement is PASS,
but the complete dependency/legal production gate remains UNVERIFIED.
