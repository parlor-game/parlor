# Parlor full context handover

Repository [parlor-game/parlor](https://github.com/parlor-game/parlor), GitHub repository ID 1247560518. Snapshot date 2026-12-02 UTC. This handover lives at the root of `archive/branches-2026-11-20`. Read it from that ref. Product development starts from protected `main`, never from the archive metadata tree. This is a continuation guide and evidence index for the Parlor project. The Ukkera POS, NativeCmpKit and Mobile Release Kit projects seen in T3 supervisor messages belong to separate assignments.

## Start here

1. Fetch protected `main` and the single archive. Confirm their tips and inspect current Production runs and open PRs before acting. The verified snapshot of `main` is `396bc2cc3d367071fd9cb54f4be71fbef84c1468`, tree `e22e0c524766a95228447428df284f8d1d757c25`.
2. **PR #374 is already merged and fully verified on the merged revision.** Disregard the old failure notification for head `728c0180`. [PR verification 46315865927](https://github.com/parlor-game/parlor/actions/runs/46315865927), [post-merge Production 46321651485](https://github.com/parlor-game/parlor/actions/runs/46321651485) and [merged iOS Dynamic Type 46321913424](https://github.com/parlor-game/parlor/actions/runs/46321913424) passed. The final PR head was `edd0c16226e10744976cf1d9f27ff22321360df0`. The remote feature branch was already deleted after explicit approval.
3. Use the [continuation plan](handover/CONTINUATION.md) to choose the next uncompleted item. Read [architecture and operating constraints](handover/ARCHITECTURE.md) before implementation. Read [work history and verification](handover/HISTORY.md) before repeating an experiment. Use [recovery and custody](handover/RECOVERY.md) to recover any retired branch, stash or dirty snapshot.
4. Separate verified code and hosted evidence from physical hardware, human-perception, account and Store gates. The scoped hosted #259/#350/#260 journeys were reconciled, while their physical acceptance remains open. The broader roadmap (#352–#354), the 20–30 minute CI target, the two six-iOS Whodunit rows and external release gates are still open.

## Snapshot inventory

| Remote branch | Purpose and snapshot |
|---|---|
| `main` | Protected development at `396bc2cc3d367071fd9cb54f4be71fbef84c1468`. |
| `release` | Production workflow ref at `bc6043c9d0acb9e9441e17b2be6bbb2fb094fbe3`. |
| `testing` | Candidate workflow ref at the same `bc6043c9d0acb9e9441e17b2be6bbb2fb094fbe3`. |
| `archive/branches-2026-11-20` | Single custody ref. Pre-handover tip `cb4674152a5c96c9bd8a17bf93be27c6d10db59f`. Its successor contains this document and the added snapshots. |

No Parlor remote tags, GitHub releases, open PRs or in-progress Actions runs were observed at baseline readback. Project version `1.0.0`, build `1`, is a source pin. Related repositories, public evidence and exact preservation mechanics are in [recovery and custody](handover/RECOVERY.md).

## Scope and decisions

The user asked for a releasable offline-first six-game platform, a modern shared mobile shell, approved per-game design fidelity, Smart Lobby, persistent Party Night, custom rules, content packs, profiles and results/sharing, with verified integration and reviewable changes. The working plan was organized into CI performance, architecture, native verification/features, branch custody and UX. Later clarification kept issue delivery moving while CI performance was blocked. [Execution issue #342](https://github.com/parlor-game/parlor/issues/342) is the durable plan and run ledger. Its historical body and tracked `docs/PROJECT_STATUS.md` include snapshots that predate later comments. Cross-check timestamps, source and HEAD before treating anything there as current.

Keep changes reversible. Use branch protection, strict dependency verification, exact source and artifact binding, and a separate protected-main run after each normal merge. Focus tests before full Production. Do not retry a known source defect unchanged or rerun unaffected producers solely because a single job failed. Distinguish artifact availability from verified artifact contents and hosted Simulator/Emulator results from hardware results. Do not force-push or delete refs without current, exact authorization, and do not recreate prior refs as permanent branches. Do not publish Store builds, enable Store workflows, register IDs, procure runners or disclose keys. User authorized durable handover preservation and pushes for this task, with no deletions.

The user originally authorized specialized Opus architecture and Neon UX design work, then a tightly scoped Sol 6.2 High worker for installed apps. Later steering required solo work by default, with exactly one Opus 5.5 High only if specifically needed for an exceptional task and authorized. Those earlier permissions are historical and do not authorize new workers today. [Agent history](handover/HISTORY.md#delegated-work-and-historical-roles).

## Definition of done

For engineering code, identify the relevant issue and acceptance criteria, test the exact candidate with the appropriate platform and route, verify required PR checks and all applicable producers, merge through normal protection, and verify the exact post-merge tree in an independent hosted run. Record scope and known gaps without closing separately tracked requirements. For native multiplayer, use genuine installed peers, approved topology, source-bound install receipts, appropriate lobby/admission/authority checks, matching game/score outcomes and owned-process cleanup. For Store and device privacy, require explicit positive proof under the intended account, signing environment, hardware and state.

For the handover itself, all accessible Parlor branch tips, worktree HEADs, four stashes and reviewed source edits must be fetchable from GitHub. Durable text, receipt data, exact source links and recovery instructions must remain usable when Actions artifacts expire. The [recovery audit](handover/RECOVERY.md) states the exclusions and conditions for deleting local copies. Never conclude that every historical raw recording or unrecoverable conversation item was backed up.

## Durable files

- [Actual remote refs at audit](handover/ledgers/remote-before.tsv), [worktrees](handover/ledgers/worktrees.tsv), [stashes](handover/ledgers/stashes.tsv), [edited worktree snapshots](handover/ledgers/dirty-snapshots.tsv), [main first-parent history](handover/ledgers/main-first-parent.tsv), [issue checkpoint](handover/ledgers/open-issue-checkpoint.tsv).
- [Hosted run ledger](handover/ledgers/hosted-runs.tsv), [latest Production jobs](handover/ledgers/production-46321651485-jobs.tsv), [PR artifacts](handover/ledgers/artifacts-46315865927.tsv), [main artifacts](handover/ledgers/artifacts-46321651485.tsv), [merged iOS artifacts](handover/ledgers/artifacts-46321913424.tsv).
- [Nov 30 branch ledger](branches-final-2026-11-30.tsv), [previous archive receipt](archive-receipt-2026-11-30.json), [exact-main iOS result](ios-live-dynamic-type-main-evidence-2026-11-30.json), [candidate iOS result](ios-live-dynamic-type-fix-evidence-2026-11-29.json).
- [48-row Smart Lobby matrix](handover/evidence/smart-lobby-48-row-matrix.csv), [route gaps](handover/evidence/smart-lobby-route-gaps.csv), [main Party/privacy case list](handover/evidence/production-case-readback.json). Original reports can contain legacy local path columns. GitHub run IDs and the preserved receipts remain useful after those paths disappear.

The original chat export supplied selected items out of 15,929 omitted historical items. Main’s first-parent ledger, source trees, archive manifests and curated tracker records recover project history more reliably than low-level tool replay. This document explicitly marks the limit of the recovered history.
