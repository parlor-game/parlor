# Production CI performance lab

Target 20–30 minutes wall time, including runner queues. Production retains all three Apple Release architectures, both Apple gate joins, the Android package gate, 38 managed tests, 12 restart journeys, and source-bound evidence and cleanup. Native development can use targeted Debug tasks. Only real optimized Release links qualify Release performance.

## Evidence

- The first Production attempt at `30d57d7` measured **64m05s** for the ARM64 simulator Release wrapper job, **53m44s** for ARM64 device Release and **41m31s** for x64 simulator Release. Swift host acceptance started **15m05s** after the run started and then ran **36m06s**. Check the actual dependency graph before attributing any runner delay to a job dependency. [Production attempt 1](https://github.com/parlor-game/parlor/actions/runs/45940466368/attempts/1)
- Android installed runtime took **43m45s**. Its API 35 Release and API 34 Debug suites run serially, on separate supervised emulator lifecycles. The API 34 Debug app/test pair is also built by the parallel restart lane. API 35 Release Gradle execution alone took 24m53s. The API 34 portion used 3m33s for Debug APK assembly, 1m31s for device setup, and 10m25s for the managed suite. A common/package-only retry took **24m25s** and passed. That partial rerun is no full-workflow baseline. [Runtime job](https://github.com/parlor-game/parlor/actions/runs/45940466368/job/140313351903) · [Targeted retry](https://github.com/parlor-game/parlor/actions/runs/45940466368/job/140333302922)
- The exact-source simulator `smallBinary` trial reported **54m36s** Gradle, **58m44s** build/test, and **61m59s** for the job. Native compiler **47m35s** included **25m02s** eliminating redundant initializer calls. The final linker itself was about **4 seconds**. The phase graph is nested, so adding all rows would double-count. The isolated initializer-phase experiment passed one cold launch but still took **47m37s** overall. [Size trial](https://github.com/parlor-game/parlor/actions/runs/45923612465/artifacts/15168290340) · [Initializer trial](https://github.com/parlor-game/parlor/actions/runs/45908708353)
- The repository uses Kotlin **2.4.10**, Gradle **8.13**, AGP **8.13.2**, JDK **21**, and qualified Xcode **26.3 (17C529)**. Gradle already enables parallelism, task caching and configuration caching. CI shares verified Gradle dependency downloads and wrapper distributions. Native compiler caches, task outputs and configuration graphs need separate hit measurements and trust decisions. The Swift-facing dynamic Compose framework has no Gradle `export` declarations or `transitiveExport` setting. The Native executable still links the Compose and game dependency closure.

### Hosted comparison results

| Measurement | Baseline | Scoped result |
| --- | ---: | ---: |
| Android installed runtime, all 38 tests | 43m45s serial job | 22m08s from scoped workflow start to both parallel jobs complete |
| API 35 Release suite command | 24m53s | 7m15s, 3 tests |
| API 34 Debug build, setup and managed runtime | 15m29s | 17m49s, 35 tests |
| Same-image macOS Gradle task-graph feedback | 133.8s | 114.6s |

Both Android suites used the same exact dependency-cache key as the baseline. The run retained the same test IDs and passed the existing supervisor and cleanup checks. The two runners started together. The large difference in the API 35 command itself means this single scoped run cannot isolate the speedup from runner variability. Full Production timing also includes all other required producers and aggregates. Both macOS graph jobs hit the same exact dependency cache, with 20 seconds and 14 seconds around the restore step. Their timings include task-graph configuration only. [Android Release artifact](https://github.com/parlor-game/parlor/actions/runs/45950876790/artifacts/15177212272) · [Android navigation artifact](https://github.com/parlor-game/parlor/actions/runs/45950876790/artifacts/15177078292) · [macOS plans](https://github.com/parlor-game/parlor/actions/runs/45951330752)

## Ranked decisions

| Rank | Option | Impact / confidence | Effort / risk | Smallest useful validation and decision |
| --- | --- | --- | --- | --- |
| 1 | Exact single-target Release lab | High feedback value / high | Low / low | Hosted parser/contract smoke, then macOS task-graph plan. Perform one matched Release pair only after a hypothesis passes preflight. |
| 2 | Parallel API 35 Release and API 34 Debug installed suites | High for Android / high | Medium / medium | Give each existing managed suite its own hosted runner. Preserve AGP, Lavapipe, 3 + 35 tests, and cleanup. Compare wall time and emulator failures with the recorded serial job. |
| 3 | Build the Android Debug app and instrumentation APK pair once | Medium / medium | Medium / medium | The navigation lane's prebuild already makes its later package tasks up-to-date. The parallel restart lane builds the same variant independently. No documented AGP 8.13.2 Managed Device entry point for an externally built pair was found. Measure build, upload and wait together before adding a dependency to the critical path. Keep Release and Debug distinct. [Managed devices](https://developer.android.com/studio/test/managed-devices) · [Pinned TestOptions API](https://developer.android.com/reference/tools/gradle-api/8.13/com/android/build/api/dsl/TestOptions) |
| 4 | Kotlin/Native Release binary cache | Potentially high for warm Release / medium | High / high | Hold the 2.4.21 Release trial. Its paired plan passed individually, but runner images differed. More importantly, upstream says auto-built dependency caches use LLVM O1 and are linked as-is, with the fix first available in 2.5.0-Beta1. A separate thread-local codegen issue is open. Revisit when a compatible stable compiler contains the fix. Measure same-runner cold seed and warm link separately. For promotion, compare binary size, cold launch and representative runtime performance. [Plan](https://github.com/parlor-game/parlor/actions/runs/45951923348) · [Feature](https://youtrack.jetbrains.com/issue/KT-80373) · [O1 issue](https://youtrack.jetbrains.com/issue/KT-89013) · [Thread-local access](https://youtrack.jetbrains.com/issue/KT-89531) |
| 5 | Persist narrowly scoped Native toolchain data, then consider Apple build-once/test-many | Medium for repeat work / medium | Medium / medium | Separate immutable compiler/toolchain downloads from potentially executable Native build outputs. Measure seeding, restore, hit and transfer times. Xcode `build-for-testing` and `test-without-building` are useful within one exact simulator configuration. Check executable UUIDs, Xcode/runtime, architecture and .xctestrun paths. Keep device and x64 Release evidence separate. |
| 6 | Remote task cache, persistent macOS or larger runner | Potentially high warm benefit / low until measured | High / supply-chain or cost risk | Observe link task output cache eligibility and runner image/CPU first. Require trusted writers, read-only candidates, pinned compiler/SDK/target and qualified cache provenance. Compare a clean build against a warm restore. GitHub reports no registered repository runners and no larger-runner support for the organization. Diagnose CPU versus memory pressure before requesting a larger host. |
| 7 | Incremental Kotlin/Native, Gradle or Xcode upgrade | Primarily incremental or unproven / low for current cold path | Medium–high / medium | Native incremental is aimed at changed klibs. Do a source-edit incremental comparison separately. Gradle caches are already enabled. AGP 8.13 pins Gradle 8.13 minimum and does not by itself qualify a Gradle major upgrade. Newer Xcode changes the SDK/runner environment, and the observed bottleneck is in Kotlin, so keep Xcode pinned for the first comparison. |
| 8 | More LLVM flags, repeat `smallBinary`, change GC or rework exports | Low for the measured bottleneck / high rejection confidence | Variable / runtime risk | The linker takes seconds. `smallBinary` and changing CMS to PMCS did not improve the matching Parlor trials. The similar JetBrains 2.3.20 performance issue involved GC barriers and was fixed before our pin. There are no explicit framework exports to remove. Retain Production settings. [Upstream GC regression](https://youtrack.jetbrains.com/issue/KT-84412) · [Parlor PMCS trial](https://github.com/parlor-game/parlor/actions/runs/44716538115) |

References: [Kotlin/Native performance](https://kotlinlang.org/docs/native-improving-compilation-time.html), [binary options and availability](https://kotlinlang.org/docs/native-binary-options.html), [LLVM controls](https://kotlinlang.org/docs/native-llvm-passes.html), [framework exports](https://kotlinlang.org/docs/multiplatform/multiplatform-build-native-binaries.html), [Kotlin release history](https://kotlinlang.org/docs/releases.html), [Gradle build cache](https://docs.gradle.org/current/userguide/build_cache.html), [configuration cache](https://docs.gradle.org/current/userguide/configuration_cache.html), [AGP compatibility](https://developer.android.com/build/releases/agp-8-13-0-release-notes), [Xcode releases](https://developer.apple.com/documentation/xcode-release-notes), [Xcode build/test separation](https://developer.apple.com/library/archive/technotes/tn2339/_index.html), [Android managed devices](https://developer.android.com/studio/test/managed-devices), [GitHub runners](https://docs.github.com/en/actions/reference/runners/github-hosted-runners), [GitHub artifacts](https://docs.github.com/en/actions/concepts/workflows-and-actions/workflow-artifacts), [GitHub dependency caches](https://docs.github.com/en/actions/reference/workflows-and-actions/dependency-caching).

## Running a comparison

Dispatch **Native link lab** on a reviewed `perf/*` branch with a distinct full baseline SHA from its ancestry. Select `plan` first. The candidate is the branch's exact triggering commit. Both roles run the same simulator ARM64 Release target, sequentially on one ARM64 runner and verified Xcode build. This prevents a hosted-image rollout from invalidating two expensive links. Each role starts with an isolated checkout and its own Gradle and Kotlin/Native state. The same copy of the exact dependency-cache restore seeds both Gradle homes. Both modes report provenance, the restore window and hit status, Gradle wall time and task outcomes. Link mode additionally requires real optimized compilation and records Native phases, output architecture, checksum and size. The lab disables Gradle task output and configuration caches for paired measurements. Runtime acceptance is a separate job. [Gradle cache isolation](https://docs.gradle.org/current/userguide/dependency_caching.html) · [Kotlin/Native data directory](https://kotlinlang.org/docs/native-improving-compilation-time.html)

Checksum-verify the report artifact. It contains paired reports and `comparison.json`, reproducible with `python3 scripts/ci/native_link_lab.py compare BASELINE.json CANDIDATE.json`. Use Actions timestamps for queue, Xcode/toolchain setup and upload/cleanup. Treat a failed plan or skipped link as incomplete compiler evidence. Before qualifying a compiler change, run the Release wrapper and a cold-launch XCTest on the exact candidate, then validate the other two Release architectures. Promote only with measured savings and passing functional gates. Require a full protected PR and a separate full Production run after merge. Keep device and Store gates in place.

## Phase 1.3 findings, December 2, 2026

### Production baseline

Run `46321651485` started at 23:08:26 UTC and its last aggregate finished at 00:25:52, for **77m26s**. The numbers below use Actions step timestamps and the build logs from that attempt. Workflow lines refer to `396bc2cc3d367071fd9cb54f4be71fbef84c1468`. [Production run](https://github.com/parlor-game/parlor/actions/runs/46321651485)

| Lane | Observed time | Where the time went |
| --- | ---: | --- |
| Release simulator ARM64 + wrapper | 77m05s | Static analysis at lines 1413–1429 took 2m58s. The wrapper step at 1445–1478 took 72m21s, including 71m22s in Gradle. Xcode's Kotlin build phase calls `embedAndSignAppleFrameworkForXcode`, which invokes `linkReleaseFrameworkIosSimulatorArm64` once. Xcode reported 0.99s of Swift compilation. Setup, inspection, uploads and cleanup account for the remaining 1m46s. |
| Release device ARM64 | 63m02s | The strict Gradle link step at lines 1634–1647 took 61m34s. Checkout, exact dependency-cache restore, validation, inspection and custody account for 1m28s. |
| Release simulator x64 | 59m22s, plus a 16m52s queue | No `needs` on the job at lines 1722–1739. The Gradle link step at 1799–1812 took 57m47s. The first five macOS jobs started at 23:08:29–30, including the Intel Desktop producer at line 541. KMP runtime at lines 812–816 finished at 23:25:15 and x64 started three seconds later. This is consistent with GitHub Free's shared five-job macOS cap. Actions exposes timing here and does not expose the scheduler's admission decision. The workflow-level concurrency at lines 60–63 applies across runs of the same ref. |
| Swift host acceptance | 38m18s | The identity check at lines 1202–1218 took 8s. The Xcode step at lines 1220–1240 took 36m49s, including 15m51s in Gradle for the Debug framework, 15m47s for all 49 XCTest cases, and 5m11s for other Xcode/simulator work. The 11 UI journeys consumed 15m41s of XCTest time. The Arabic and English additional-game journeys alone totaled 7m12s. |
| KMP simulator and joins | 16m46s KMP runtime, 15–17s per join | `ios-kmp` runs the KMP simulator tests at 888–914. Swift and KMP runtime meet at 1313. All three Release jobs meet at 1890. The Android join at 381 finished 21m27s into the run. |

The simulator wrapper and x64 release jobs finished only 54s apart. Moving all 2m58s of analysis off the wrapper onto the existing device job would save about **54s** on this attempt with the same queue. Starting x64 immediately with today's job durations would give the wrapper sole control of the wall time. After accelerating Release, the measured Swift join creates a **38m40s** wall-time floor unless that lane also improves. [Simulator wrapper log](https://github.com/parlor-game/parlor/actions/runs/46321651485/job/141530906850) · [Swift host log](https://github.com/parlor-game/parlor/actions/runs/46321651485/job/141530906904) · [Actions limits](https://docs.github.com/en/actions/reference/limits)

### Kotlin 2.5.0 compatibility

| Component | Evidence and decision |
| --- | --- |
| Stable compiler and Gradle | JetBrains published stable 2.5.0 at 11:33:06 UTC. The release JAR SHA-256 is `2817131f1ce7490a06c3e015b1b0e71eb7bcc3b7d7f31f3f59e6ceef27422630`. Its `GradleCompatibilityCheck` bytecode raises a fatal diagnostic below **8.14**. Parlor pins **8.13**. The catalog-only Linux probe failed strict verification on the new multiplatform marker before it reached plugin application. The catalog experiment was reverted. [Release assets and changelog](https://github.com/JetBrains/kotlin/releases/tag/v2.5.0) · [KGP compatibility](https://kotlinlang.org/docs/gradle-configure-project.html) |
| Kotlin/Native and Xcode | Maven Central supplies the stable Apple Silicon archive. The stable tag assets omit a macOS Intel distribution and the expected Central and JetBrains download URLs returned 404. Production's Intel lane explicitly downloads the selected Native distribution (lines 587–590). That gate needs a publishable Intel distribution before the upgrade. The ARM64 archive still lists `ios_x64` as a target and lists only `ios_simulator_arm64` and `ios_arm64` among cacheable iOS targets on a macOS ARM64 host. Standard KGP cache selection therefore excludes the x64 Release lane on that host. The archive also references Xcode 26.4 toolchain build `17E192`, so exercise C interop and real wrapper/runtime against Parlor's qualified Xcode 26.3 `17C529`. [Native archive publications](https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-native-prebuilt/2.5.0/) |
| Compose and Navigation3 | Central metadata for pinned Compose 1.10.3 UI, foundation, runtime and resources has all three targets. Compose 1.11.0, 1.12.0 and 1.13.0 publish ARM64 device/simulator and omit x64 for those artifacts. Pinned JetBrains Navigation3 UI 1.0.0-alpha06 publishes x64. Sampled 1.1.0 omits it. A Kotlin 2.5.0 JVM smoke compile used the 2.5.0 Compose compiler plugin against both pinned publications. Keep the pins and verify Native compilation on Mac. [Compose UI 1.10.3](https://repo.maven.apache.org/maven2/org/jetbrains/compose/ui/ui/1.10.3/ui-1.10.3.module) · [Compose UI 1.11.0](https://repo.maven.apache.org/maven2/org/jetbrains/compose/ui/ui/1.11.0/ui-1.11.0.module) · [Navigation3 UI alpha06](https://repo.maven.apache.org/maven2/org/jetbrains/androidx/navigation3/navigation3-ui/1.0.0-alpha06/navigation3-ui-1.0.0-alpha06.module) |
| P2pKit 0.7.0-rc3 | Both Central publications expose `iosX64`, `iosArm64` and `iosSimulatorArm64` variants. Keep both on the same version. Current provenance covers their Kotlin 2.4 metadata. The JVM smoke compiled against both pinned JARs, including the public LAN DSL. Kotlin 2.5 C interop and framework linkage still require the three exact Release links. [Core metadata](https://repo.maven.apache.org/maven2/io/github/apdelrahman1911/p2p-core/0.7.0-rc3/p2p-core-0.7.0-rc3.module) · [LAN metadata](https://repo.maven.apache.org/maven2/io/github/apdelrahman1911/p2p-transport-lan/0.7.0-rc3/p2p-transport-lan-0.7.0-rc3.module) |
| Detekt and build logic | Detekt 1.23.7 embeds Kotlin 2.0.10. Parlor's convention uses plain authored-source tasks and separate type-aware tasks. The convention build compiles against KGP through `compileOnly(libs.kotlin.gradle.plugin)` using the wrapper's Kotlin DSL. Verify both `productionStaticAnalysis` and `productionAppleStaticAnalysis` after a wrapper upgrade as well as the focused plain `staticAnalysis`. [Detekt 1.23.7 catalog](https://github.com/detekt/detekt/blob/v1.23.7/gradle/libs.versions.toml) |
| Android analyzers | JetBrains lists AGP 8.13.2 in its supported range, but analyzer compatibility is separate. R8 9.1.41 accepted a minimal 2.5.0 classfile and reported that metadata 2.4.0 was its maximum. It renamed a method while leaving the old JVM signature in the metadata. R8 9.3.38 had the same diagnostic. Standalone R8 9.4.38 and 9.5.34 correctly wrote the renamed signature into the 2.5 metadata. 9.4.38 is a candidate to test with AGP 8.13.2. Lint 9.1.1 resolves analyzer 32.1.1. Its embedded Kotlin metadata reader accepted 2.4.0 and rejected 2.5.0. The 32.3.1 and 32.5.0 readers accepted 2.5.0 in the same probe. Test the 9.3.1 Lint override with `:composeApp:verifyReleaseLintWarnings` before selecting a pin. [Android Kotlin compatibility](https://developer.android.com/build/kotlin-support) · [Google R8 publications](https://dl.google.com/dl/android/maven2/com/android/tools/r8/maven-metadata.xml) |

The compiler switch is `-Pkotlin.native.binary.enableReleaseBinaryCache=true`, which KGP maps to `-Xbinary=enableReleaseBinaryCache=true`. The KGP switch is `-Pkotlin.internal.native.enableReleaseBinaryCache=true`. In the stable plugin it allows `-Xauto-cache-from=<Gradle user home>` when the target is cacheable and caching is enabled. The checksummed 2.5.0 Linux Native CLI built an auto-cached test dependency at LLVM O3 and skipped recompiling that dependency on a second optimized invocation. That confirms the KT-89013 fix on the CLI. The cold sample included toolchain downloads and provides no Parlor performance estimate. KT-89531, the duplicate thread-local access issue, was still submitted. Release caches remain experimental. [Kotlin Native build performance](https://kotlinlang.org/docs/native-improving-compilation-time.html) · [KT-80373](https://youtrack.jetbrains.com/issue/KT-80373) · [KT-89013](https://youtrack.jetbrains.com/issue/KT-89013) · [KT-89531](https://youtrack.jetbrains.com/issue/KT-89531)

Keep dependency verification strict. A future upgrade must verify the Kotlin plugin markers, the selected KGP/serialization/Compose compiler/plugin variants and their transitive build-tools, compiler, commonizer, standard library and test artifacts. It also needs checksums for each required Native host distribution and any approved analyzer changes. Review the resolved graph and compare new artifacts against publisher data before adding checksums for the exact new artifacts. The local lab prototype requires no verification metadata update.

### Ranked changes and benchmark sequence

1. **Treat Kotlin 2.5.0 as a lab candidate pending toolchain and Intel distribution compatibility.** A reviewed experiment needs a checksummed Gradle wrapper of at least 8.14 and proven analyzers. Once it passes strict Linux and macOS plans, use the opt-in `toolchain` comparison below with Release caches off on both sides. Both Gradle homes start empty. The report records both wrapper checksums, both versions, cold state and the common runner identity. The result measures the upgrade as a whole. Then use two exact 2.5.0 revisions differing only in the two cache flags and use `source` to measure the cold-cache effect. For the warm effect, re-run the cache-enabled link from a fresh checkout of its exact SHA with the same isolated Gradle and Konan homes. Preseed identical downloads for cache-off and cache-on measurements and report seed preparation and warm restore separately. Track Gradle wall time, phase logs, `-opt`, `-Xauto-cache-from`, cache contents, final architecture, bytes and checksum. Even a large ARM64 gain leaves the 59m22s x64 lane and its queue to solve separately. At the observed queue delay, x64 must finish in about 13 minutes to make the 30-minute target. With no queue, it still needs close to a 50% reduction.
2. **Profile and shorten Swift acceptance independently.** Collect Xcode timing and `.xcresult` durations with the same 49 cases and existing simulator ownership. Build the Debug app and tests once using the existing scheme/configuration, then benchmark `test-without-building` on the same pinned simulator runtime. Two balanced test shards have an ideal upper bound of about 8m saved from the measured XCTest phase before clone, transfer and contention overhead. A queue-free target still needs a further Debug build or simulator startup improvement to have margin under 30m. Test concurrent isolated simulators as a separate experiment with explicit ownership and an exact test-ID union, preserving all Arabic and English journeys, identity checks and source-bound cleanup. Keep the Production serial policy until that evidence passes.
3. **Run Apple static analysis on the existing device producer.** The device job completes and retires its optimized link, then runs `productionAppleStaticAnalysis` in a separate owned cycle. The Release join requires that cycle and its retained evidence along with all three Release links. See the timing projection below.
4. **Measure Native toolchain restores before persisting executable caches.** Production restores Gradle `modules-2` and wrapper archives in about 19–26s in the observed Apple jobs. The Gradle task and configuration caches in `gradle.properties:6–8` are local to each runner. The workflow does not restore `~/.konan`, Gradle task outputs or the project configuration graph. In this run the LLVM/libffi archive extraction messages span well under one second, so downloads alone are unlikely to move the critical path. A trusted-main-only toolchain restore with exact Kotlin/host/Xcode keys could help on slower network runs. For generated Native caches, require immutable trusted-main writes, read-only retrieval, an exact dependency/KLIB closure hash, host and target arch, Kotlin, Xcode/SDK, compiler flags, build mode and validation of restored files. Benchmark net restore time and hit rate before considering reuse.
5. **Remove redundant builds only when the artifact path preserves full checks.** KMP simulator test executables and the embedded Debug framework use different link products. Reuse verified dependencies or proven relocatable inputs, and keep the links distinct. Android navigation and restart assemble the same Debug app/test pair, but the Android join already finished at 21m27s and a new producer dependency could lengthen that path. Keep separate Android Release and Debug evidence. Native task outputs and Swift DerivedData require a separate provenance and relocatability review.

### P1.3 scheduling projection

All times are relative to the baseline workflow start. Five jobs started in the
first four seconds. Completing `ios-kmp` freed a slot at 16m49s and `ios-release-x64`
started three seconds later. GitHub publishes the shared five-job cap. These
timestamps do not reveal its admission policy. [Production run](https://github.com/parlor-game/parlor/actions/runs/46321651485) · [Actions limits](https://docs.github.com/en/actions/reference/limits#job-concurrency-limits-for-github-hosted-runners)

| macOS job | Start | Duration | Finish |
| --- | ---: | ---: | ---: |
| `desktop-macos-x64` | 0m04s | 18m28s | 18m32s |
| `ios-kmp` | 0m03s | 16m46s | 16m49s |
| `ios` | 0m03s | 38m18s | 38m21s |
| `ios-release-simulator` | 0m03s | 77m05s | 77m08s |
| `ios-release-device` | 0m03s | 63m02s | 63m05s |
| `ios-release-x64` | 16m52s | 59m22s | 76m14s |

The simulator lane gives up 2m58s of analysis and 7s of associated ownership
and finalization. Holding step costs constant, it finishes at 74m03s and the
device finishes around 66m10s. With the same queue and 18s end-to-end join
overhead, x64 governs a **76m32s** run, **54s** below the 77m26s baseline.
Advancing x64 by at least another 2m11s would bring the projection to
**74m21s**. These are schedule calculations. The simulator wrapper previously
reused some analysis-generated build outputs, including
build-logic compilation and generated resources. A fresh wrapper build can
recover part of that work, so hosted timing is needed to measure the actual gain.

- **Runner admission.** Workflow declaration order is insufficient to guarantee
  admission. Deferring Intel Desktop until KMP completes could make all three
  Release jobs eligible in the first wave, under the observed capacity. It
  would move the Intel finish from 18m32s to about 35m20s, delay the common
  aggregate, and couple independent jobs. KMP's 15m22s test step includes
  its 13m39s Gradle aggregate as well as required native-readiness controls.
  Its test executables and the Swift Debug framework are separate link products.
  The Intel Desktop step tests host-specific graphs and exercises the Intel
  Native distribution download.
- **Caches.** The ARM64 Apple jobs restored the reviewed Gradle dependency and
  wrapper cache in about 19–26s. The Intel Desktop restore took 45s and its
  LLVM archive download took about 14s. Saving that download alone would still
  leave Intel Desktop behind KMP in the baseline schedule. A future immutable
  archive trial would need exact architecture, Kotlin and toolchain keys,
  verified archive bytes and separate restore/download timing. Keep generated
  Native caches and Gradle task outputs out of this trial.
- **Swift acceptance.** Arabic and English additional-game journeys took
  232.434s and 200.065s. Each traverses Host and Join for three games, including
  fresh launches, catalog scrolling, accessibility queries, idle waits, text
  commit, and exact transition checks. The remaining 38 tests outside the 11
  journeys took about 6.5s. The Production runner creates one fresh simulator
  and lets Xcode start it. Its log has a 4m19s build-to-test gap without a
  boot/install breakdown. The readiness diagnostics use explicit boot and
  bootstatus in separate guarded paths. Production has no second boot command
  or fixed sleeps in the Swift journeys. Timeout logs describe bounds on
  condition waits. [Swift host log](https://github.com/parlor-game/parlor/actions/runs/46321651485/job/141530906904)
- **Swift lab design.** Compare one `build-for-testing` followed by one serial
  `test-without-building` against the existing `test` command on the same host
  and runtime. Record build, boot, install, test and cleanup separately. Then
  benchmark two method-level shards on two explicitly journaled fresh
  simulators, with Xcode parallel testing disabled for each invocation. Xcode
  automatically distributes whole classes and uses clones. The 11 long
  methods share one class, and the current cleanup rejects unjournaled clones.
  The observed method times can be partitioned into 473.5s and 473.8s including
  the 38 short cases. That gives an ideal 7m53.5s reduction before boot and
  contention, lowering the Swift join floor from 38m40s to about 30m47s, with
  zero full-run gain under the current Release timings. Retain both source-bound
  result bundles. Require the exact enumerated 49-ID union with every ID
  passing once and both simulator receipts before qualification. Exercise
  partial creation, a failed shard, cancellation and upload failure before
  considering a Production change. [Xcode test enumeration](https://developer.apple.com/documentation/xcode-release-notes/xcode-15-release-notes) · [Xcode simulator parallelization](https://developer.apple.com/documentation/xcode-release-notes/xcode-10-release-notes)

The dispatch commands below are for the reviewer after publishing a compatible experiment ref. Use plan before link on the same `macos-15` job definition and review the artifact before any qualification run.

```bash
baseline=396bc2cc3d367071fd9cb54f4be71fbef84c1468
experiment=perf/ci-kotlin-250-optimization
gh workflow run native-link-lab.yml --ref "$experiment" \
  -f baseline_sha="$baseline" -f comparison=toolchain -f mode=plan
gh workflow run native-link-lab.yml --ref "$experiment" \
  -f baseline_sha="$baseline" -f comparison=toolchain -f mode=link
```

For a local optimized link on that pinned Mac, use a fresh exact-SHA checkout for each measurement. To measure the warm link, carry the isolated homes to the second checkout while leaving its target outputs absent. Keep these flags scoped to the cache-enabled experiment.

```bash
export DEVELOPER_DIR=/Applications/Xcode_26.3.app/Contents/Developer
export GRADLE_USER_HOME="$lab_root/gradle"
./gradlew :composeApp:linkReleaseFrameworkIosSimulatorArm64 \
  --dependency-verification=strict --max-workers=3 --no-daemon \
  --no-build-cache --no-configuration-cache --profile --console=plain \
  -Pkonan.data.dir="$lab_root/konan" -Pparlor.profileIosReleaseLink=true \
  -Pkotlin.internal.compiler.arguments.log.level=warning \
  -Pkotlin.native.binary.enableReleaseBinaryCache=true \
  -Pkotlin.internal.native.enableReleaseBinaryCache=true
```

Before any Production change, validate the Android package, all three Apple Release binaries, unchanged suites, optimized framework size, Swift Release cold launch, and device runtime, including representative session and transport workloads. Keep the 20–30m target measured end to end, including the job queues and join receipts.

## Apple Debug cache and Swift shard lab

Dispatch **Apple Debug cache and Swift shard lab** from a `perf/*` branch. GitHub requires the dispatch workflow to exist on the default branch before it can be dispatched. The lab uses one Apple Silicon runner with Xcode 26.3 (17C529). It records the triggering source, runner image, Kotlin and Gradle inputs, logs, timings and simulator cleanup receipts in the benchmark artifact.

### Debug cache replay

Select `debug-cache-bench`. The lab provisions the verified Kotlin/Native toolchain and Gradle dependencies once. It then measures `productionIosSimulatorRuntimeTests` and `:composeApp:linkDebugFrameworkIosSimulatorArm64` in independent cold/warm pairs. Each leg starts from the same clean project path, the same dependency seed, and the same provisioned Native distribution and platform libraries. The cold leg has an empty third-party Debug cache. The warm leg copies and verifies the cold leg's two cache directories. Gradle task output and configuration caching are off in both legs. The artifact includes Gradle's task profiles, elapsed times, cache verification and copy time, and the number and SHA-256 of the cached files. This comparison measures generated-cache replay after toolchain provisioning. Hosted cold provisioning, cross-run transfer, and compressed archive restore need separate measurement.

KGP 2.4.10 passes `-Xauto-cache-from=<Gradle user home>` for eligible Debug links. This sets which KLIB inputs the compiler may cache. Gradle keeps the downloaded Native archive and published KLIBs under `~/.gradle/caches/modules-2/files-2.1/` and extracts the Native distribution artifact under `~/.gradle/caches/8.13/transforms/<transform-id>/transformed/`. The generated dependency cache lives with the installed compiler by default. [KGP 2.4.10 link options](https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-gradle-plugin/2.4.10/kotlin-gradle-plugin-2.4.10-sources.jar) · [Kotlin 2.4.10 cache layout](https://github.com/JetBrains/kotlin/blob/v2.4.10/kotlin-native/backend.native/compiler/ir/backend.native/src/org/jetbrains/kotlin/backend/konan/NativeSecondStageCompilationConfig.kt#L518-L585)

| Contents | Default path for Kotlin 2.4.10 on Apple Silicon |
| --- | --- |
| System Debug cache | `~/.konan/kotlin-native-prebuilt-macos-aarch64-2.4.10/klib/cache/ios_simulator_arm64-gSTATIC-system/` |
| Auto-built third-party Debug cache | `~/.konan/kotlin-native-prebuilt-macos-aarch64-2.4.10/klib/cache/ios_simulator_arm64-gSTATIC-user-pl/<library>/<KLIB-and-dependency-hash>/` |

The benchmark sets `KONAN_DATA_DIR` to a disposable directory. The cache key covers the runner OS and architecture, Kotlin version, Xcode build, target, and SHA-256 of the tracked Gradle scripts, catalog, dependency verification metadata, wrapper properties, root Gradle properties and convention plugin sources. The lab seals and verifies the exact file tree before replay, then checks that the warm link left the restored entries intact. GitHub Actions restores only the reviewed Gradle downloads. Generated KLIB cache bytes stay in scratch space for this run. Any future persistent writer must run on a trusted push to `main`. PR restores would need an exact key and a manifest authenticated independently of the cache payload.

In baseline run 46321651485, **Run all KMP iOS simulator runtime tests** began at 23:09:30 UTC. It ran `scripts/verification/ios-readiness` (458 tests, 99.083s) and the protection-application controls (36 tests, 0.200s) in a temporary directory before invoking Gradle at about 23:11:12. The other roughly 62 seconds from job start went to runner setup, checkout, JDK setup, Gradle dependency restore (about 15 seconds), resource ownership, and Xcode/SDK checks. These controls remain in the production lane. [Production baseline](https://github.com/parlor-game/parlor/actions/runs/46321651485/attempts/1)

### Swift host shards

Select `swift-shard-bench`. The lab builds once with `build-for-testing`, explicitly boots two fresh journaled simulators of the same device type and runtime, and enumerates the built tests using the generated `.xctestrun`. It retains the 49 baseline identifiers and assigns new enumerated XCTest methods an initial one-second weight. Each shard runs on its own device and writes its own result bundle, with Xcode parallel testing disabled and no retry options. Enumeration uses the first device, so its setup may differ from the second device's. The report gives separate build, boot, enumeration and concurrent test timings. It checks the test tree and summary from each result bundle against its assigned IDs and owned device UUID, then verifies the combined count for every enumerated ID. The in-process finalizer attempts cleanup of both profiles on success, failure or cancellation. The workflow finalizer rechecks the ownership journals and publishes the cleanup receipts.

| Shard | XCTest methods | UI journeys | Historical test time |
| --- | ---: | ---: | ---: |
| 1 | 27 | 5 | 473.671s |
| 2 | 22 | 6 | 473.670s |

The estimates come from the individual XCTest durations in the serial baseline. Simulator boot, enumeration, installation and concurrent runner contention are outside those estimates. [Swift baseline log](https://github.com/parlor-game/parlor/actions/runs/46321651485/job/141530906904)

## Phase 1.3 iOS Release tuning lab and promotion, December 3, 2026

After trimming 16 unused transitive iOS KLIBs (`82 -> 66`) in PR #376 (Production verification run [`46951941678`](https://github.com/parlor-game/parlor/actions/runs/46951941678)), `ios-release-tuning-lab.yml` and `apple-debug-and-swift-lab.yml` ran matched-runner measurements on `main` (`8d0c9ea8a`, `macos-15`, 7 GiB RAM, 3 vCPUs, Xcode 26.3 `17C529`, JDK 21):

| Run | Workflow / profile | Gradle Release link | Kotlin/Native `Compiler` | Peak Gradle+Konan RSS | `ComposeApp.framework` bytes | Release wrapper + XCTest smoke |
| --- | --- | ---: | ---: | ---: | ---: | --- |
| [`47007980701`](https://github.com/parlor-game/parlor/actions/runs/47007980701) | `baseline` (`-Xmx6g -XX:+UseParallelGC`, `-opt`) | 61m17s (`3677.248s`) | 55m12s (`3312.354s`, init-elim `2284.193s`) | 3745.7 MiB | 67,338,360 (64.22 MiB) | PASS |
| [`47007980701`](https://github.com/parlor-game/parlor/actions/runs/47007980701) | `g1gc-and-small-binary-and-skip-init-elim` (`-Xmx3584m -XX:+UseG1GC -XX:MinHeapFreeRatio=20 -XX:MaxHeapFreeRatio=20`, `-opt`, `-Xbinary=smallBinary=true`, `-Xdisable-phases=RemoveRedundantCallsToStaticInitializersPhase`) | **23m01s (`1381.102s`, −62.4%)** | **16m08s (`967.660s`, −70.8%)** | **2241.0 MiB (−40.2%)** | **59,403,112 (56.65 MiB, −11.8%)** | **PASS** |
| [`47007989425`](https://github.com/parlor-game/parlor/actions/runs/47007989425) | `baseline` | 44m06s (`2646.294s`) | 40m46s (`2445.744s`, init-elim `1440.145s`) | 3392.2 MiB | 67,338,360 (64.22 MiB) | PASS |
| [`47007989425`](https://github.com/parlor-game/parlor/actions/runs/47007989425) | `g1gc-3584m` alone (init-elim enabled) | FAIL at 8m20s (`500.212s`) | OOM in `RemoveRedundantCallsToStaticInitializersPhase` (`CallGraphBuilder.build`) | 2281.9 MiB | — | NOT_RUN |
| [`47008006911`](https://github.com/parlor-game/parlor/actions/runs/47008006911) | `apple-debug-and-swift-lab` (`swift-shard-bench`) | `build-for-testing` `1452.7s` (24m13s) | — | — | — | Dual-simulator boot starved `-enumerate-tests` (300s timeout); rejected on 7 GiB VMs |

### Root cause and promoted production settings

1. **Root cause:** `RemoveRedundantCallsToStaticInitializersPhase` built an unbounded reversed call graph that exhausted a 3.5 GiB heap (`47007989425`) and forced `-Xmx6g` on a 7 GiB `macos-15` VM into 1.6–1.8 GiB of active swap (`47007980701`), consuming 69% of the Kotlin/Native `Compiler` phase (`2284.2s` of `3312.4s`).
2. **Promoted settings:** `gradle.properties` now defaults to `org.gradle.jvmargs=-Xmx3584m -Dfile.encoding=UTF-8 -XX:+UseG1GC -XX:MinHeapFreeRatio=20 -XX:MaxHeapFreeRatio=20`, and `composeApp/build.gradle.kts` enables `-Xbinary=smallBinary=true` and `-Xdisable-phases=RemoveRedundantCallsToStaticInitializersPhase` for all three iOS Release frameworks (`iosArm64`, `iosSimulatorArm64`, `iosX64`) unless explicitly disabled via `-Pparlor.iosReleaseSmallBinary=false` / `-Pparlor.iosReleaseSkipRedundantInitElim=false` (which `ios-release-tuning-lab.yml` still passes for its `baseline` leg).
3. **Rejected approach:** Dual-simulator Swift XCTest sharding on 7 GiB `macos-15` VMs (`47008006911`) is not promoted because two booted simulators contend for RAM and stall test enumeration.
4. **CoreSimulator cold-boot guard:** `scripts/ci/owned_ci_simulator.py` now performs at most one bounded `launchctl kickstart -k` of the runner user's own `CoreSimulatorService` when initial `simctl list devices --json` times out on disposable `github-hosted` runners, preserving full timeout/recovery evidence and failing closed if the single retry also times out.
