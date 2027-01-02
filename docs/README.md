# Documentation

[Project status](PROJECT_STATUS.md) records the integrated checkpoint, actual
qualification evidence and remaining work. Source, tests and build wiring take
precedence over prose; archived plans are not current requirements.

## Architecture and development

- [Production architecture](PRODUCTION_ARCHITECTURE.md)
- [Game SDK architecture](GAME_SDK_ARCHITECTURE.md)
- [Accepted architecture decisions](adr/)
- [Adding a game](HOW_TO_ADD_A_GAME.md)
- [Last Light rules and integration map](LAST_LIGHT_INTEGRATION.md)
- [Egyptian Dominoes, Ghamza and Word Impostor](THREE_GAMES_INTEGRATION.md)
- [Smart LAN lobby plan](planning/SMART_LOBBY.md) — historical implementation
  plan (superseded by the merged protocol 4.3/5.2 runtime and
  [ADR-0003](adr/0003-game-room-and-party-boundaries.md); not a live behavior
  contract).
- [iOS setup](IOS_SETUP.md)
- [Pre-release compatibility](PRE_RELEASE_COMPATIBILITY.md)
- [Mafia rules](MAFIA_RULES.md) and [Whodunit discussion timing](WHODUNIT_DISCUSSION_TIMING.md)
- [Content schema](CONTENT_SCHEMA.md), [content review](CONTENT_REVIEW.md) and
  [Whodunit testing-content decisions](WHODUNIT_TEST_CONTENT.md)

## Verification and release

- [Changelog](../CHANGELOG.md)
- [Release gates](RELEASE_GATES.md), [runbook](RELEASE_RUNBOOK.md) and
  [automation](RELEASE_AUTOMATION.md)
- [Store identifiers and GitHub credential setup](STORE_GITHUB_SETUP.md)
- [Android/Desktop GitHub distribution, credentials and publication gates](GITHUB_DISTRIBUTION.md)
- [GitHub test releases](GITHUB_TEST_RELEASES.md)
- [Physical multiplayer matrix](P2P_MANUAL_TEST.md),
  [experience playtest](MULTIPLAYER_PLAYTEST.md) and
  [accessibility checklist](ACCESSIBILITY_AUDIT.md)
- [Android lint triage](ANDROID_LINT_TRIAGE.md)
- [Dependency review](DEPENDENCY_REVIEW.md),
  [resolved inventory](DEPENDENCY_INVENTORY.md) and
  [P2pKit Maven provenance](P2PKIT_MAVEN_PROVENANCE.md)
- [Privacy/compliance](PRIVACY_AND_COMPLIANCE.md),
  [third-party notices](THIRD_PARTY_NOTICES.md) and
  [Store metadata draft](STORE_METADATA.md)
- [Mobile Release Kit shadow migration](release/MOBILE_RELEASE_KIT_MIGRATION.md)
  — publication remains blocked, not enabled by the migration.

## Evidence and archives

- [October production overhaul qualification](audits/2026-10-26-OVERHAUL-QUALIFICATION.md)
  — merged changes, exact-source checks, execution boundaries and remaining gates.
- [Mechanical inventory and independent-review evidence](review/README.md)
  — inventory freshness is not a source-review or runtime attestation.
- [Historical plans, handoffs, audits and WebUI concept](archives/README.md)
  — retained references, not the shipping UI or a new readiness certificate.
- [Project status and verification evidence](PROJECT_STATUS.md)
  — use exact source/run bindings; do not combine unrelated historical passes.
