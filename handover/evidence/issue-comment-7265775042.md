Source: https://github.com/parlor-game/parlor/issues/342#issuecomment-7265775042

<!-- parlor-342-final-branch-cleanup:cb4674152:20261130 -->

Removed the confirmed merged remote branch with an exact-tip lease:
- `refs/heads/fix/ios-live-dynamic-type` at `edd0c16226e10744976cf1d9f27ff22321360df0` (merged into `main` via [PR #374](https://github.com/parlor-game/parlor/pull/374) at `396bc2cc3d367071fd9cb54f4be71fbef84c1468`)

The remote branch set on `origin` is now exactly four branches:
- `refs/heads/main` — `396bc2cc3d367071fd9cb54f4be71fbef84c1468` (tree `e22e0c524766a95228447428df284f8d1d757c25`, qualified by post-merge [Production verification 46321651485](https://github.com/parlor-game/parlor/actions/runs/46321651485) and exact-merged live iOS Dynamic Type [run 46321913424](https://github.com/parlor-game/parlor/actions/runs/46321913424))
- `refs/heads/release` — `bc6043c9d0acb9e9441e17b2be6bbb2fb094fbe3`
- `refs/heads/testing` — `bc6043c9d0acb9e9441e17b2be6bbb2fb094fbe3`
- `refs/heads/archive/branches-2026-11-20` — `cb4674152a5c96c9bd8a17bf93be27c6d10db59f`

All 47 local branch tips were audited against `origin/main` and `origin/archive/branches-2026-11-20`: 24 are reachable from `main`, 23 unmerged branches are consolidated in `archive/branches-2026-11-20`, and **0 are unaccounted for**. The final branch ledger and archive receipt are published at `cb4674152a5c96c9bd8a17bf93be27c6d10db59f` with no temporary workflows remaining on the archive tip:
- [Final branch ledger (`branches-final-2026-11-30.tsv`)](https://github.com/parlor-game/parlor/blob/cb4674152a5c96c9bd8a17bf93be27c6d10db59f/branches-final-2026-11-30.tsv)
- [Archive receipt (`archive-receipt-2026-11-30.json`)](https://github.com/parlor-game/parlor/blob/cb4674152a5c96c9bd8a17bf93be27c6d10db59f/archive-receipt-2026-11-30.json)
- [Merged live Dynamic Type receipt (`ios-live-dynamic-type-main-evidence-2026-11-30.json`)](https://github.com/parlor-game/parlor/blob/cb4674152a5c96c9bd8a17bf93be27c6d10db59f/ios-live-dynamic-type-main-evidence-2026-11-30.json)

Only genuine physical-device, human-sense, owner-account/Store, and hardware/infrastructure-bound items remain open across #259, #350, #260, #351, #357, #258, #230, and #342.
