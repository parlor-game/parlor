# Parlor · Design direction, round 1

**Design decision for review.** Give the library the character of a well-kept collection of boxed tabletop games. Let players recognize a game by its cover from across the table. Once seated, give the largest type and strongest contrast to the decision in front of the player. The same cream paper, forest ink, tab bar and type return when a match ends.

[Open the self-contained screen gallery](previews-v1/index.html). Choose a screen from the selector and scroll inside the phone. The PNG index at the end links to each 3× render. These are proposed views of fictional seats and matches. The QR encodes a demo label. The private word, targets and hand illustrate separate local viewpoints.

## What to learn from existing party games

| Product evidence | Design inference for Parlor |
|---|---|
| Plato gives individual games named entries and keeps the group together across games. [Official collection](https://platoapp.com/en) | Give each entry its own illustrated object. Keep names and genres in a consistent reading order. Party Night should keep its roster when a playlist changes games. |
| Wavelength describes the shared dial as the focus of a discussion between players. [Developer FAQ](https://www.wavelength.zone/app/faq) | Dedicate the center of a table to the thing everyone is reasoning about. For Dominoes that is the open chain. For Last Light it is the last public claim. Give Ghamza a short glanceable screen so eyes return to the room. |
| Jackbox opens a host lobby and lets other players use the code displayed on that screen. [Official walkthrough](https://www.jackboxgames.com/how-to-play/) | Put the code and QR on one invitation surface. Place admission and readiness below it. Keep same-Wi-Fi guidance visible at join time and preserve Parlor’s existing approval step. |
| Undercover passes a single phone around for name selection and secret reading, then ranks players after the round. [Publisher listing](https://apps.apple.com/us/app/undercover-word-party-game/id946882449) | Give the handoff its own composition with a recipient and one acknowledgment. Save the ceremonial treatment for the public outcome. Let the player inspect exactly what will be shared. |

These observations come from published product material. The illustration, palettes, button depth, typography and receipt treatment below are original proposals.

## Current checkout audit

| Source to revisit | Finding and change |
|---|---|
| Shared design system · ParlorMetrics, ParlorTypography, ParlorCard, LibrarySurface, CatalogArtworkBadge | Bricolage, Inter and Noto Sans Arabic already ship. Five elevations and several rim treatments offer many ways to emphasize a panel. Reserve a visible lower edge for things one can press or pick up. Separate reading sections with space and a rule. |
| FeaturedGames and HomeScreen | A featured heading, genre, range, play affordance, mode badges and catalog entries repeat competing information. CompactGameRow uses 12/15 sp details. Lead with the actual game's name on the cover and move compatibility filters next to the list. Promote an available resume tile above the feature. |
| PlayModePickerScreen, HostedGameLobby, PartyLobbyContent | Mode explanations and host controls are important but long. Party headings, per-player lines, pending requests and game options share the same scrolling axis. Separate invitation, seats and host-only decisions. Keep a pending admission actionable ahead of settings. |
| SettingsScreen, ProfileHistoryContent, ContentPackSelector | Repeated descriptions and choices take substantial vertical space. Present system/language as mutually exclusive choices. Render history and achievements in reading order after stats. Group repeat history with the selected pack. Keep reset confirmation and error feedback. |
| Whodunit · DossierCard, ClueCard, WaxSealReveal | The dossier and seal already communicate secrecy. Character details have several levels of content. Use the dossier edge for evidence and keep a private character dossier on its own surface. Public discussion should prioritize the clue and timer. |
| Mafia · MafiaTable, TargetPickerScreen, MafiaHandoffScreens | Several night roles share a target-picker pattern. An almost identical list can obscure whose action is pending. Put the local instruction above targets. Give night a skyline and day a quieter ballot. Keep selected, submitted and waiting visibly distinct. |
| Last Light · PublicGameTable, PrivateHand, GameplayScreen | Rank, latest claim, hand, challenge, help and action state all need space. Preserve existing compact and large-type paths. Compress the lantern into a small header on short devices and reserve the largest reading area for the actual claim. |
| Word Impostor · WordVisuals, WordImpostorTable, WordVoteAndResults | The emblem already shrinks at large scale. Repeated panels, pills and progress treatments reduce the contrast between a secret and an ordinary instruction. Give the word a single typeset card face and keep voting on a separate surface. |
| Ghamza · GhamzaVisuals, GhamzaTable, GhamzaReportFeed | Frame, status pill, panel and action dimensions closely resemble Word Impostor despite a different social rhythm. Use a café sign and emphasize remaining lives. Place the report feed after the main action. Preserve the life-loss confirmation. |
| Egyptian Dominoes · DominoBoard, DominoChainLayout, DominoHand, DominoTeams | The fitted board and end markers already encode the hard spatial problem. Fixed board space competes with seats and actions on short screens. Use a compact paired scoreboard, label ends outside dense pips and retain existing legal placement controls. |

These are source-level design findings. Existing contrast, bidi and restoration tests are valuable coverage. A device audit in the implementation batches will establish actual native clipping, screen-reader order and tap behavior.

## System v2

### Color and contrast

Use opaque text beds. Artwork can use tonal layers, line engravings and directional shadows. Text sits outside illustration detail. Ratios below use WCAG relative luminance in sRGB. Normal text requires 4.5:1 for AA and 7:1 for AAA. Preserve 3:1 for meaningful control boundaries and focus indicators. Hairline section dividers are decorative.

| Role | Light foreground / background | Ratio | Dark foreground / background | Ratio |
|---|---|---:|---|---:|
| Reading | #202821 / #F6F3E9 | 13.64 | #F5F3E8 / #151E1A | 15.31 |
| Supporting | #46574B / #F6F3E9 | 6.94 | #B4C6B7 / #222E26 | 7.87 |
| Primary button | #FFF8E7 / #204734 | 9.86 | #1A3121 / #D6EDAC | 11.01 |
| Error and destructive action | #792825 / #F6F3E9 | 8.83 | #FFC0B7 / #222E26 | 9.06 |
| Cover type, both themes | #FFF4D4 / #105842 | 7.67 | same | 7.67 |
| Domino table, both themes | #FFF1D0 / #124F3E | 8.47 | same | 8.47 |

Raised surfaces use #FFFDF5 and #222E26. Hairlines use #C7CABA and #49594C. Apply the reading color for essential metadata under increased contrast. Use the primary button fill for focus, a check and a label for ready/selected, and a clock plus text for pending. Disabled actions get a reason adjacent in supporting ink. Never use opacity on active text to suggest hierarchy.

### Type and space

| Role | Latin size / line height / weight | Arabic size / line height / weight |
|---|---|---|
| Library display | Bricolage Grotesque 39/43, 730 | Noto Sans Arabic UI 36/54, 700 |
| Section / game title | Bricolage 25/29, 700 | Noto 24/36, 700 |
| Row title | Bricolage 18/23, 650 | Noto 18/29, 650 |
| Body / action | Inter 16/24, 400 / 650 | Noto 16/26, 400 / 650 |
| Support / small label | Inter 14/21, 500 / 650 | Noto 14/23, 500 / 650 |
| Room code / score | JetBrains Mono 32/40 for codes, Bricolage 40/44 for scores | Keep the ASCII code isolated LTR. Use Noto 38/56 for localized scores. |

Use sp for text and dp for geometry. Treat 4, 8, 12, 16, 20, 24, 32 and 48 as spacing steps. Phone page inset 20, compact inset 16, content cap 600. Card radius 16, featured box 20, input and action 12, filter pill fully rounded. Primary action minimum 52 high. Secondary/actionable rows minimum 48. A 24 dp icon has a 48 dp hit region. Use 1 dp ink outlines and 2 dp focus strokes. Static text sits flat. Pressable objects have a 2–3 dp lower edge and move down 1 dp on press. Use Canvas roundRect, Path, arcs, circles, clipping and transforms. No runtime bitmap fetching or shader dependency.

Standard motion uses a 100 ms press and a 160 ms fade. Use existing ParlorMotion and SystemReducedMotion, including the app’s explicit reduce-motion preference. At reduced motion, switch states immediately and retain the change in text, border and semantics. Treat a vote or report as pending until authority acknowledges it.

## Screens, ownership and transitions

* **Games → selection → play mode.** Show active recovery first when available, then a single featured box, filters and all compatible catalog entries. Retain feature selection, resume/remove, saved scroll, unavailable modes and the Party Night entry. Show only capability-supported routes. GameShellBinding supplies titles, artwork, ranges, setup and content. The central shell consumes its presentation.
* **Host / Join → admitted seat → match.** Join shows nearby discovery, code entry, nickname and pending admission. Host sees code/QR, requests, ready states, rule presets and start eligibility. Keep expired request, incompatible rules, declined and reconnecting states inline. A peer can change its own readiness. Only the host starts or changes rules.
* **Party Night → playlist → standings.** Keep presets, ordering, compatibility, pending admissions, roster and readiness in the lobby. After each game, display completed/scored counts and each seat’s played count and points. Preserve ties and unscored results. Host advances or ends the playlist.
* **Games / Profile / Settings** remain the top-level tabs. Hide them in private play. Route exit, pause, back, leave confirmation and recovery through the existing session owners. Settings keeps all existing toggles. Profile preserves edit/clear name, streaks, history, local leaderboard and destructive reset confirmation.
* **Content packs** remain within the relevant game setup. Show language, count, selected state, repeat history and errors. Use the existing offline catalog and localized resources. A setting that affects play submits only through its current owner.
* **Results → share preview → system share sheet.** Show the exact localized fields produced by ShareCardFormatter. The decorative award can be drawn locally. Only its allowlisted public payload crosses PlatformShareBridge. Keep fallback, cancel and failed-share behavior. Names, role assignments, room codes, private hands and accusations stay out of the export.

## Game art and table contracts

All six covers use one cropped 320 × 190 illustration plane. Move the same silhouette into the game header. Use one light source above the table, opaque ink edges and a darker offset base. At thumbnail size, retain the silhouette and drop the finest engraving.

| Game | Ink field / accent | Art and interaction |
|---|---|---|
| Whodunit | #51392F / #F7CB8C | Offset evidence sheets and a brass lens. Show one public clue on ruled paper. A named, covered handoff precedes a private dossier or accusation. Retain abstention, ties and revotes. |
| Mafia | #302E55 / #C9B8FA | A cut-paper crescent and uneven roofs carry the night phase. A recipient-neutral card back works for every role. Reveal the doctor’s targets only to the authorized viewer. Day uses a plain ballot with a selected check. |
| Last Light | #502B29 / #FFAD62 | Lantern cage, concentric glow and a small flame. Latest claim and rank stay together. Hidden hand, selection, forced challenge, fuse outcome and final standings keep their current state transitions. |
| Word Impostor | #204BB7 / #B5DDFF | A tilted printer’s proof with a registration dot. The cover shows a neutral W. Only the revealed local card typesets the secret. Locking a ballot replaces it with the existing waiting state. |
| Ghamza | #8D3034 / #FFD88D | A café awning and a winking cup. Keep the social prompt and remaining lives above the fold. Report, confirm, eliminate and final guess retain separate states. Use the same neutral face on every public seat. |
| Egyptian Dominoes | #105842 / #D6F6A5 | Ivory tiles, inset center line, deep pips and a felt edge. Preserve orientation and end matching. Seats 1+3 and 2+4 share points. Render only local hand faces. In a four-seat default deal the stock is empty. Draw/pass availability comes from the existing action model. |

## Bilingual, compact and private layouts

Start the reading order at the logical start edge. Arabic uses zero tracking, extra line height and full shaping. Mirror back and disclosure affordances. Keep codes, pips and physical chain order stable. Isolate interpolated player names and room codes with the existing bidi helpers. Use actual translated labels and locale plurals. Give labels full width before reducing optional artwork.

At 375 × 667, shorten the feature art and use one scrolling column between safe areas. At 1.5× move trailing settings values below their labels; at 2× wrap choices and keep entire action labels readable. Move a sticky action into the scroll if it would obscure content or the IME. Put focus on the first actionable item after a route change. Group a seat’s name and state into one announcement. Hide decorative paths. Expose the domino chain as a linear description with labeled legal ends. Test large type with pending, error and longest-name fixtures.

Covered state must remove private composables and semantics before advancing recipients, on backgrounding and on restore. Restore a covered screen. Local private hands can be visible only after the existing reveal action. Screens here use mock data. Device screenshot and accessibility tests should use synthetic fixtures.

## Implementation after visual approval

| Batch | Change surface | Acceptance |
|---|---|---|
| 1. Foundation | Extend existing design-system tokens, font roles, press states and ink treatments. Map M3 roles in the existing theme. | Design-system desktop tests, contrast checks, EN/AR text-scale grid, device safe-area and screen-reader inspection. |
| 2. Shell | Home, play mode, Party Night, rooms, profile, packs, settings and share preview. Keep presentation data and dispatch in existing bindings. | Shell tests, verifyGameShellDispatch, same-LAN admission/recovery and public-only share fixtures. |
| 3. Private social tables | Whodunit, Mafia and Word Impostor. Land each game separately. | Module desktopTest, covered restoration, target eligibility, rejected-action and peer projection tests. |
| 4. Remaining tables | Last Light, Ghamza and Egyptian Dominoes. Reuse existing board geometry, feedback and game controllers. | Per-game desktopTest, blocked/forced actions, reduced motion, legal ends and private-hand checks. |
| 5. Device review | Compare approved designs with Android and iOS in light/dark, EN/AR, portrait compact and 200% text. | Verify TalkBack/VoiceOver traversal, native sharing and lifecycle privacy. Run existing production gates under their documented host/toolchain requirements. |

## Review renders

PNG dimensions are 1179 × 2556 for 393 × 852 viewports and 1125 × 2001 for 375 × 667. The stress pairs show the top and end of one scrollable screen. Browser layout verification covers these fixtures. Native Dynamic Type, font rasterization, OS insets, interaction and accessibility remain implementation checks.

- [01-catalog-light](previews-v1/01-catalog-light.png)
- [02-catalog-dark](previews-v1/02-catalog-dark.png)
- [03-catalog-ar](previews-v1/03-catalog-ar.png)
- [04-catalog-compact](previews-v1/04-catalog-compact.png)
- [05-play-mode](previews-v1/05-play-mode.png)
- [06-host](previews-v1/06-host.png)
- [07-join](previews-v1/07-join.png)
- [08-party](previews-v1/08-party.png)
- [09-standings](previews-v1/09-standings.png)
- [10-profile](previews-v1/10-profile.png)
- [11-share](previews-v1/11-share.png)
- [12-settings](previews-v1/12-settings.png)
- [13-ar-200-end](previews-v1/13-ar-200-end.png)
- [13-ar-200](previews-v1/13-ar-200.png)
- [14-en-150-end](previews-v1/14-en-150-end.png)
- [14-en-150](previews-v1/14-en-150.png)
- [15-whodunit](previews-v1/15-whodunit.png)
- [16-accusation](previews-v1/16-accusation.png)
- [17-mafia-night](previews-v1/17-mafia-night.png)
- [18-mafia-day](previews-v1/18-mafia-day.png)
- [19-last-light](previews-v1/19-last-light.png)
- [20-word-reveal](previews-v1/20-word-reveal.png)
- [21-word-vote](previews-v1/21-word-vote.png)
- [22-ghamza](previews-v1/22-ghamza.png)
- [23-dominoes](previews-v1/23-dominoes.png)
- [24-handoff](previews-v1/24-handoff.png)
- [25-content-packs](previews-v1/25-content-packs.png)
