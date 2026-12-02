<!-- parlor-p13-api34-terminal:45820776839:1 -->

### API 34 timing on the Android critical path

The green main baseline reported emulator boot complete **2.674s** after loading the snapshot. The instrumentation driver started at **05:23:58.222Z** and Gradle announced 35 tests at **05:29:49.226Z**, a **351.004s** gap. All 35 tests finished at 05:31:27.727Z. This places most of the delay after boot and APK installation in the managed run. [Exact baseline job 139702101993](https://github.com/parlor-game/parlor/actions/runs/45758316904/job/139702101993)

The scoped cold diagnostic on `527c4efa6781eba8033cb04adb90c793d7a8bb93` built the unmodified Debug app and full instrumentation APK with strict dependency verification in **3m45s**. A fresh API 34 emulator provisioned and reached boot readiness in **39.810s**, and both APKs installed in **3.525s**. The instrumentation invocation reached its existing 300-second boundary and produced no terminal roster result. The GitHub artifact preserves the verified source, APK hashes, emulator log, and supervisor receipt. Process cleanup passed and the failed AVD was retained. [Cold diagnostic job 139912145402](https://github.com/parlor-game/parlor/actions/runs/45820776839/job/139912145402) · [SHA-256-verified artifact 15116814847](https://github.com/parlor-game/parlor/actions/runs/45820776839/artifacts/15116814847)

The next [scoped run 45822816912](https://github.com/parlor-game/parlor/actions/runs/45822816912) is on exact source `74cc4c571e6f8a6049f8b50d3e7bb302551b5ca9`, tree `3c6c7609ca5b5e18e203cff77121931b1a1a81b3`. It runs the same installed APK test roster with raw per-test output and retains partial output on command failure. A nine-minute bound applies only to this experiment because the measured managed instrumentation interval was 7m29s. The production invocation, Android timeouts, device image, app source, and test assertions stay in force. The first cold run has no qualified result or demonstrated speedup.

<!-- parlor-p13-api34-trace-terminal:45822816912:1 -->

### API 34 trace settlement

The [traced job 139919167186](https://github.com/parlor-game/parlor/actions/runs/45822816912/job/139919167186) passed in **15m41s**. GitHub's numeric run record and the SHA-256-verified archive agree on exact candidate `74cc4c571e6f8a6049f8b50d3e7bb302551b5ca9` and tree `3c6c7609ca5b5e18e203cff77121931b1a1a81b3`. Raw instrumentation records **35/35 passed**, with the exact method set from the protected managed-device baseline and no duplicates, extras, missing tests, or nonpassing statuses. The terminal instrumentation code was successful, process cleanup passed, and the isolated AVD was retired. [Trace and cleanup artifact 15119297473](https://github.com/parlor-game/parlor/actions/runs/45822816912/artifacts/15119297473)

Fresh provisioning and boot took **46.453s** and both installs took **4.291s**. The instrumentation command took **530.059s**. Its runner reported **126.141s** for the test suite, leaving **403.918s** outside that reported duration. The extra time persists on a direct `adb` invocation with a cold emulator. The trace does not assign all that time to a specific Android operation. The cold experiment did not reduce the measured bottleneck, so the protected managed-device gate stays in use. This settles the cold-boot experiment. The 20–30 minute Production target remains open.

[Single-archive manifest](https://github.com/parlor-game/parlor/blob/1063dd5797b2e4fe5172fe901997321267bf8767/branches-with-api34-instrumentation-trace.tsv) preserves the exact trace and Party Night tips. The 20 live refs are reachable from protected main or this archive. No branch was deleted in this continuation.
