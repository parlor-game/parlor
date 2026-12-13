# Parlor mobile design · Round 2

[Open the offline gallery](previews-v2/index.html). Use the selector to switch screens. Scroll inside the phone to inspect the compact and large-type layouts. The PNG index below includes both ends of those stress states.

The catalog presents six illustrated boxes and a Party Night invitation. Selecting a box opens its supported play modes. Once the match begins, the illustration gives way to the object a player uses to make a decision: a dossier, target, claim, word card, café signal or domino chain. A single compact bar carries the context through play.

This revision supersedes Round 1 for dark appearance, the catalog composition, shell chrome, social surfaces and all six playing tables. The [Round 1 research and implementation plan](DESIGN_DIRECTION_V1.md) supplies the source audit, bundled font families, implementation ownership and device acceptance gates.

## Appearance and controls

**Dark mode uses a pure black canvas.** Set the system and app canvas to #000000. Use #121215 for navigation, #141417 for cards and input surfaces, #202025 for secondary fills, #2A2A32 for lower edges and #38383F for dividers. Primary reading ink is #F5F5F7 and supporting ink is #B6B6C0. Dark catalog cards keep their colors inside the cover illustration. The featured title bed, roster, header, toolbar controls and tab bar are neutral. Indigo moonlight and ember light belong to game objects.

| Text or control | Foreground | Background | Contrast |
|---|---|---|---:|
| Dark reading ink | #F5F5F7 | #000000 | 19.29:1 |
| Dark supporting ink on card | #B6B6C0 | #141417 | 9.14:1 |
| Dark shell action | #16151B | #EEEEFF | 15.82:1 |
| Light reading ink | #22281F | #F6F3E9 | 13.60:1 |
| Light supporting ink | #4E594E | #F6F3E9 | 6.61:1 |
| Whodunit action | #FFFBEE | #643D30 | 9.01:1 |
| Mafia night action | #2D2142 | #D3C2FF | 9.18:1 |
| Mafia day action | #FFFBEE | #6F4931 | 7.59:1 |
| Last Light challenge | #FFE6CD | #4E2C23 | 10.22:1 |
| Word Impostor action | #FFFBEE | #2448A2 | 8.04:1 |
| Ghamza report | #FFE498 | #872E39 | 6.78:1 |
| Egyptian Dominoes placement | #FFFBEE | #19553E | 8.42:1 |

Ratios use WCAG sRGB relative luminance on opaque surfaces. All listed text pairs meet AA at normal sizes. Use primary reading ink for light supporting text in increased contrast and #FFFFFF on the crimson Ghamza action for AAA. Selection uses an outline, a check and a text label wherever the state affects play.

* **Navigation.** Top-level destinations use their title once. Nested screens get a 48 dp circular back control, a concise context title and an in-game pause control where applicable. Bind back and pause to existing exit and concealment policies. Arabic directional icons mirror once through layout direction. Neutral objects, pips, numbers and pause bars retain their orientation.
* **Components.** The review icons are rounded paths rather than font characters. Implement them with existing image vectors or Compose Canvas. The visible mode, eye, edit, copy, share and reorder symbols accompany labels or localized semantics. A 16–24 dp glyph sits inside a 48 dp interactive target. Group decorative art and avatar shapes under their seat or game label.
* **Surfaces.** Use 16 dp card corners, 1 dp outlines and a 2 dp offset edge for selectable pieces. Dossiers have a tab, a paperclip and a ruled surface. Award and ticket geometry uses concentric circles, paths and clipped notches. Use cached Canvas paths and brushes at observation-independent sizes. Honor SystemReducedMotion for press, lift and state transitions.
* **Typography.** Continue the bundled Bricolage/Inter pairing for English and Noto Sans Arabic UI for Arabic. Use the Round 1 body and line-height scale. Keep card titles, player names and localized controls intrinsically measured. Reserve truncation for optional metadata that can be read in detail.

## Shell review decisions

| Screen | Round 2 treatment | Interaction contract for implementation |
|---|---|---|
| Game library | A split featured cover, prominent Party Night entry and two-column illustrated boxes. Each box shows supported player counts and a mode cue. The active recovery variant inserts the resume card ahead of the feature. | Use the registered binding’s advertised range and capabilities. Shipped Whodunit cases use six seats. Retain filters, feature browsing, recovery and remove-save actions. |
| Play mode | A sepia Whodunit cover identifies the selection. Three illustrated action rows explain one phone, hosting and joining. | Derive choices from capabilities. Keep the same-Wi-Fi requirement explicit at room entry. |
| Host / Join | Host code and demo QR share a raised invitation. Copy and Share invite sit below them. Incoming requests precede the roster. A docked start action explains the pending seat. Join keeps discovered rooms, code entry and admission status separate. | Copy only after an explicit tap. Keep invite generation and native sharing in the current invitation path. Presets and admission decisions stay host-owned. |
| Party Night | The lobby puts the room code, ready-seat summary, playlist order, presets and start action on one screen. Standings award gold to the leader. Rank badges, pips and numeric points retain ties. Match rows explicitly identify unscored games. | Offer reorder equivalents to dragging. Reuse the authoritative playlist, eligibility and scoring. In the standings fixture, a team win and two individual wins produce 2/1/1/0 points. |
| Profile and packs | Edit sits on the name card. Three compact stats and a two-badge achievement strip leave recent history visible. Pack selection and repeat history belong to the game’s rules. | Preserve guest, saved name, full history, reset, unavailable-history and exhausted-pack states. Seat-based wins and streaks use the existing statistics policy. |
| Private share preview | A notched Dominoes ticket uses the winning seats and score as its visual center. Privacy reassurance and the native share action sit outside the ticket. | The printed stripes are decorative. Export only the existing formatter’s localized, allowlisted public fields through the platform bridge. Never export a screen capture of the room or current table. |
| Settings | Appearance, language and accessibility form separate surfaces. Each language gets a full-width row. The selected label and check share one row. The motion preference has a Material-style 52 × 32 dp track and thumb. | Use M3 Switch with the existing preference and expose the entire row as one accessible toggle. The device reduced-motion setting always applies. |

## Playing tables

| Game | Decision in focus | State and privacy |
|---|---|---|
| Whodunit | The public evidence sheet anchors discussion. The timer and round remain visible above it. Suspects and My dossier sit beside one another. The accusation screen uses numbered files, one selected suspect, confirm and refusal. | Opening My dossier goes through the existing private-view gate. The selected suspect is local draft UI. Confirm invokes the existing vote action once. Preserve ties, refusal and reducer ownership. |
| Mafia | Night uses the neutral black shell, a compact indigo skyline and the Doctor instruction. The selected seat carries a violet border and check. Day uses parchment, a sun emblem and separate alive and eliminated groups. | Only the active authorized player sees a role or eligible targets. Preserve the neutral, named pass-and-play handoff. Eliminated seats cannot be selected. |
| Last Light | Six small flame positions show public fuse-test history. The last claim gets a physical Moon card and seat attribution. The hand appears as identical backs. Show my hand is a secondary control; Challenge Sam is an amber-edged decision with a consequence line. | Populate flame positions from public fuse tests. Keep every untested position identical. Reveal only the local hand and use the existing selection, pending and forced-challenge states. |
| Word Impostor | The secret card holds its pack, local role and word. One primary action acknowledges and covers it. Voting moves the target choice into player cards with a single docked confirmation. | The acknowledged action uses the existing ready-and-hide path. Preserve early concealment through back, lifecycle and the existing privacy controls. Keep the locked ballot pending until the host accepts it. |
| Ghamza | A narrow awning leaves the social prompt and life cups visible. A crimson-and-gold report action sits above a two-column seat grid. The spent life has an outline and the remaining count is written in text. | Enter the existing confirmation before spending a life. Present public statuses to the circle and keep hidden roles out of avatars and labels. |
| Egyptian Dominoes | Team scores and all four names sit above the baize. The A and B pills touch their corresponding chain ends. The selected 2–5 lifts from the hand. The bottom action repeats the tile and legal end. Hide sits on the hand heading. | Calculate end-pill placement from DominoChainLayout. For folded chains, place markers adjacent to their physical open endpoints and avoid pips. Preserve orientation in RTL. Keep local hand concealment, stock, legal placements, draw and pass behavior. |

## Compact, RTL and large text

At 393 × 852, the default English library fits the invitation and all six boxes. At 375 × 667 the grid scrolls within the safe area. At 200% text the catalog becomes a single column with a stacked feature. Keep the compact header and safe-area navigation outside the scroll container. Let large Arabic labels wrap inside the selected row while the check reserves its own inline-end width. A scrolled screen may show part of an earlier scroll item at the viewport edge; controls and text must never paint over the header.

The gallery contains separate 200% Arabic and 150% English settings views, plus start/end captures for the 200% Arabic library. Browser checks exercised horizontal overflow, viewport boundaries, selected-label/check alignment, RTL chevron transforms, scroll reachability and dark-canvas color. These checks cover the supplied fixtures. Compose implementation still needs actual device insets, OS font scaling, focus traversal, localized announcements, lifecycle concealment, and touch-target verification.

## Round 2 inspection index

Synthetic preview states use no live credentials or player data. The gallery is a screen selector with scrollable examples. In-screen controls depict intended Compose behavior. All PNGs use 3× density.

- [01-catalog-light](previews-v2/01-catalog-light.png)
- [02-catalog-dark](previews-v2/02-catalog-dark.png)
- [03-catalog-ar](previews-v2/03-catalog-ar.png)
- [04-catalog-compact](previews-v2/04-catalog-compact.png)
- [05-play-mode](previews-v2/05-play-mode.png)
- [06-host](previews-v2/06-host.png)
- [07-join](previews-v2/07-join.png)
- [08-party](previews-v2/08-party.png)
- [09-standings](previews-v2/09-standings.png)
- [10-profile](previews-v2/10-profile.png)
- [11-share](previews-v2/11-share.png)
- [12-settings](previews-v2/12-settings.png)
- [13-ar-200-end](previews-v2/13-ar-200-end.png)
- [13-ar-200](previews-v2/13-ar-200.png)
- [14-en-150-end](previews-v2/14-en-150-end.png)
- [14-en-150](previews-v2/14-en-150.png)
- [15-whodunit](previews-v2/15-whodunit.png)
- [16-accusation](previews-v2/16-accusation.png)
- [17-mafia-night](previews-v2/17-mafia-night.png)
- [18-mafia-day](previews-v2/18-mafia-day.png)
- [19-last-light](previews-v2/19-last-light.png)
- [20-word-reveal](previews-v2/20-word-reveal.png)
- [21-word-vote](previews-v2/21-word-vote.png)
- [22-ghamza](previews-v2/22-ghamza.png)
- [23-dominoes](previews-v2/23-dominoes.png)
- [24-handoff](previews-v2/24-handoff.png)
- [25-content-packs](previews-v2/25-content-packs.png)
- [26-catalog-resume](previews-v2/26-catalog-resume.png)
- [27-catalog-ar-200-end](previews-v2/27-catalog-ar-200-end.png)
- [27-catalog-ar-200](previews-v2/27-catalog-ar-200.png)
