# Changelog

All notable changes to Parlor are documented in this file. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and release versions
are sourced from [`config/parlor-version.xcconfig`](config/parlor-version.xcconfig).

## [Unreleased] — 1.0.0 Pre-Release Candidate (Build `1`)

> **Release gate status:** Automated desktop, Android (Lint/R8/AAB/instrumentation),
> and iOS (`x86sim` + Release arm64 framework) verification passes on `main`.
> Store publication remains intentionally blocked (`store_identity_ownership: blocked`
> in `config/release-policy.json`) pending Store identity verification (`#230`),
> physical passcode-locked iPhone keybag verification (`#258`), and physical-device
> multiplayer/accessibility sign-offs (`#182`, `#251`, `#252`, `#253`, `#259`,
> `#260`, `#350`, `#357`).

### Added

- **Six offline party games** built as pure `commonMain` plugins over `:shared:game-sdk`:
  - **Whodunit** — bundled English and Arabic murder-mystery stories with Classic Vote
    and Elimination modes (Solo, Pass & Play, and same-LAN multiplayer).
  - **Mafia** — host-authoritative social deduction with private night actions,
    discussion, and voting (Pass & Play and same-LAN multiplayer).
  - **Last Light** — fast card-bluffing table for 2–6 players (Pass & Play and
    same-LAN multiplayer).
  - **Egyptian Dominoes** — double-six domino table for 2–4 players over same-LAN
    multiplayer.
  - **Ghamza** — private roles, wink reports, and final guesses for 3–12 players
    over same-LAN multiplayer.
  - **Word Impostor** — bilingual offline topic packs, questions, voting, and word
    guesses for 3–12 players over same-LAN multiplayer.
- **Stable Game SDK (`:shared:game-sdk` & `:shared:game-sdk-testing`):**
  Clean separation between game modules (UI + rules/codecs) and host shell
  (networking, session lifecycle, room/party orchestration, encrypted snapshot
  persistence, and platform services).
- **Same-LAN Party Play & Smart Lobby:** Host-authoritative rooms over P2pKit with
  six-character room codes, local QR invitations (`parlor://join`), explicit host
  approval, reconnect grace window, pinned rejoin credentials, and multi-game
  Party Night progression.
- **Full English (LTR) & Arabic (RTL) localization** with bundled typography
  (Plus Jakarta Sans, IBM Plex Sans Arabic, Fraunces, Manrope), Light/Dark/System
  themes, and reduced-motion + 200% font-scale accessibility support.
- **At-rest protection:** Encrypted, authenticated local snapshots and rejoin
  credentials backed by Android Keystore (`noBackupFilesDir`, `allowBackup=false`),
  iOS Keychain + `Complete` Data Protection (backup-excluded), and owner-only
  Desktop storage.

### Changed

- **Upgraded P2pKit to `0.9.2` (`io.github.p2pkit:p2p-core` & `p2p-transport-lan`):**
  Migrated from `io.github.apdelrahman1911:*:0.7.0-rc3` to `io.github.p2pkit:*:0.9.2`
  with independently verified SHA-256 checksums, updated Bouncy Castle `1.85.2`
  third-party notice provenance, and Android AAB native-library allowlisting for
  `libp2pkit_lan_sockets.so` (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`).
  - **Coordinated upgrade note:** P2pKit `0.9.2` requires peers in a LAN room to
    run matching `secure-v2` wire-compatible builds; mixed `0.7.0-rc3` and `0.9.2`
    rooms are unsupported.
- **Nativra Clubhouse UI redesign:** Pure `#000000` dark and `#FFFFFF` light
  canvases, mango-gold primary and deep-teal secondary actions, full-bleed game
  cover cards, unified edge-to-edge safe-area chrome on iOS and Android, dedicated
  Party Room tab with live local-network room discovery, rounded text inputs, and
  consistent back/header spacing across all six games.
- **Modernized toolchain:** Gradle `9.7.1`, AGP `9.4.0` (`compileSdk = 37`,
  `targetSdk = 36`, `minSdk = 26`), Lint `9.4.0`, R8 `9.4.38`, Kotlin `2.4.20`,
  Compose Multiplatform `1.12.0`, Nativra `1.0.0`, `ios-linux/darwinkit v1.2.5`,
  and `ui-test-actions v5.9.0`.
- **Store identities isolated:** Release IDs pinned to `me.parlor.android` and
  `me.parlor.ios`, with `.debug` suffixes (`me.parlor.android.debug` /
  `me.parlor.ios.debug`) for side-by-side development installs.

### Removed

- Pruned orphaned drawable cover assets (`~265.5 KB`), unused design-system/shell/
  game declarations and unused EN/AR string resources, obsolete
  `scripts/apple-linux/process-inventory.py`, and 17 merged/obsolete remote git
  branches.
- Deduplicated `CaseEnvelope.toSummary()`, `SystemBarScrims`, iOS secure random
  generation, and Android Keystore/atomic-write helpers.
