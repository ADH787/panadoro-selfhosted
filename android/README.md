# Panadoro 2.2.0

Native Kotlin/Jetpack Compose build of the merged Panadoro habit tracker and
Tomato focus timer. The UI data model and Firebase wire format are compatible
with the quickshell app, so both clients stay in sync.

There are two editions built from this source tree:

| Edition | Flavor | Application id | Backend |
| --- | --- | --- | --- |
| Panadoro | `firebase` | `com.panadoro.app` | Firebase Auth + Firestore |
| Panadoro Self-hosted | `selfhosted` | `com.panadoro.app.selfhosted` | your own `server/panadoro_server.py` |

```bash
JAVA_HOME=/path/to/jdk ./gradlew :app:assembleFirebaseRelease
JAVA_HOME=/path/to/jdk ./gradlew :app:assembleSelfhostedRelease
# APKs: app/build/outputs/apk/{firebase,selfhosted}/release/
```

The self-hosted edition lives in its own repository:
**https://github.com/ADH787/panadoro-selfhosted** (source, server and APK).
The server is `server/panadoro_server.py` there; see `server/README.md`.

## What's new in 2.2.3

- **Floating timer bubble.** Settings → Alerts → Floating timer bubble keeps a
  draggable, chat-head style timer over other apps, and a bubbles-icon button
  beside the moon button in the Focus card turns it on or off. It only appears
  after you leave Panadoro. Collapsed, it shows only the countdown inside a
  circular wavy progress ring; tapping opens a compact pill with play/pause and
  skip, double-tapping opens Panadoro, and dragging it to the bottom-center X
  dismisses it and turns the option off. The bubble has no outline or shadow,
  follows the active theme, colour profile/Material You and tag accent, and
  flattens its ring when paused.
- **Session totals count correctly.** A finished phase's recorded running time
  is now attributed to the interval ending at its completion time instead of
  the old timer creation timestamp, so a timer that sat Ready or paused for
  days no longer spreads a 30-minute session across idle days. Already-saved
  sessions are corrected too, and Today / Stats / Ranks stay in step.
- Build version is 2.2.3 (versionCode 44).

## What's new in 2.2.2

- **Stats loads fast and scrolls smoothly.** The six cards now sit in a lazy
  list, every aggregate is computed once per store/range change, per-card
  staged entrance delays are gone, and the heatmap is one Canvas draw instead
  of ~90 composables. Heatmap and session splitting no longer re-scan every
  session for every day.
- **Stats card reordering has a live preview.** Long-press a handle, drag the
  card: it follows your finger while the cards it passes glide aside, and the
  card settles into its new slot on release. Each tag card inside
  "Consistency by tag" has its own handle and its own saved order.
- **Focus and consistency graphs collapse.** Every tag card has a
  Show/Hide graphs chip (rhythm + 12-week heatmap); every habit in Habit
  consistency has its own expandable 12-week heatmap. The drag handle no
  longer overlaps the "Consistency by tag" heading.
- **Rhythm charts cooperate with scrolling.** Vertical drags over a chart
  scroll the Stats page; horizontal drags pan the chart and two-finger
  pinches zoom it.
- **Focus stage fixes.** The Panadoro play button now uses the same ink rim
  and soft elevation as its two neighbours; while a timer runs the wavy track
  and ink outline follow the same wave as the progress arc, so no straight
  ring shows behind the squiggle. Ring paths are reused and the clock ticks
  once per second instead of four times.
- **DynaPuff is the app-wide display font** (variable weight 400–700),
  replacing Titan One, with the phone's system face still selectable. The
  "Tomato" colour-profile option is gone.
- **Material You sign-in.** The classic themes use a tonal Material You
  backdrop built from the live colour scheme (and a tonal card), while the
  Panadoro skin keeps its doodle sky. The logo animation no longer recomposes
  the whole form.
- **Collapsible Settings.** Every settings group is a tappable header with a
  one-line summary and chevron; Appearance, Tabs, Widgets, the server section
  and the rest open only when needed. The blank Tabs and App font icons were
  replaced with real glyphs.
- **Widgets rebuilt from scratch** with responsive layouts, real quick
  actions (habit check-off and +1 reps, task completion, timer start/pause/
  skip) and resize support (2×2 up to large tiles, `minResizeWidth/Height`
  70dp). New **Widget transparency** slider in Settings (0–100%).
  - The Focus widget shows a native `Chronometer` while running, so its
    countdown ticks every second on the launcher without per-second app wakeups.
- **Alarm follows the ringer mode.** Normal mode rings; vibrate mode only
  vibrates (foreground ring and background/fallback alarm alike); silent mode
  stays quiet. DND-while-focusing still lets the session alarm sound/vibrate.
- **Self-hosted edition + server.** A second build (`selfhosted` flavor)
  talks only to the bundled single-file Python server (SQLite, PBKDF2
  passwords, rotating hashed tokens, conflict-safe sync and leaderboard).
  Settings include server URL, Save & test, self-signed certificate trust,
  background sync interval, account sign-in/up/out, live sync, display name
  and the rest of the app's settings. See `server/README.md` and
  `server/.env.example` for Docker, systemd and every server setting.
- Build version is 2.2.0 (versionCode 41).

## What's new in 2.1.3

- Every visible line of text now carries a black marker outline in the
  Panadoro skin. The outline is sized from the type: small captions get a
  crisp 1.4 dp ink edge and the 44 sp headings get a bold 3.6 dp edge.
- The timer ring and its cycle dots now have the same black ink edge, so the
  progress bar reads as a drawn object instead of a coloured stroke.
- The top bar is a fading overlay now: the header keeps its old measured
  height, but its surface fades from the theme colour at the title down to
  transparent at the bottom, so page content scrolls underneath and emerges
  through the fade. The bar is 8 dp shorter than before and page top padding
  equals its measured height, so the first card starts exactly at the sharp
  bottom edge of the fade — no overlap, no pre-faded card at rest — while
  every type size is unchanged.
- The Habits and Tasks hero cards now show one quadrant of the slightly enlarged
  scalloped sticker in the top-left corner; it only spins, instead of drifting
  and breathing through the card.
- Classic System, Light and Dark themes still use plain Material text and
  keep their original progress rings.
- Build version is 2.1.3 (versionCode 29).

## What's new in 2.1.2

- The Material Symbols font is gone from the Panadoro skin. Every in-app
  glyph — the five tabs, settings gear, back arrow, add/check/delete, timer
  controls, focus/tag badges, status icons and all sixteen habit-picker
  choices — is now drawn by hand on the same 24-unit grid, with a black ink
  underlay and the theme's bright fills.
- Buttons and cards are real hand-cut silhouettes now: the fill, the clip and
  the ink/shadow are one shape. There is no separate white outline drawn over
  a Material rounded rectangle. Bright CTAs get the reference's thick dark
  rim and offset shadow; dark cards keep a single cream marker edge.
- The selected tab is a dark tomato pill with a cream hand-drawn edge; the
  top-bar gear/back buttons are tan stickers with black glyphs, matching the
  Focus reference. The three Focus controls are true circles with the same
  puffy shadow, and the timer ring floats on a soft shadow.
- Card, chip, field and sheet outlines were re-laid so the marker path follows
  the actual silhouette; the wobble no longer gets sliced off at corners.
- Build version is 2.1.2 (versionCode 28).

## What's new in 2.1.1

- The Panadoro theme now greets you with the tomato reading artwork as a
  hand-cut sticker on the splash and sign-in screens, matching the launcher
  icon instead of the generic flame badge.
- The resting navigation icons keep the theme's bright tomato-leaf colours:
  tangerine for Habits, green for Focus and lemon for Ranks.
- The palette chip that used to be called “Panadoro” under Color profile is
  now called “Tomato”, so there is only one Panadoro choice — the full skin.
  While the skin is active its font, palette and AMOLED controls are hidden
  because the skin owns those choices; switching back to System, Light or
  Dark brings them straight back.
- The classic System, Light and Dark themes are unchanged. Choose any of them
  under Appearance → Theme to leave the skin; the choice is saved immediately.
- Build version is 2.1.1 (versionCode 27).

## What's new in 2.1.0

- Appearance → Theme now has a fourth choice: **Panadoro**, the hand-drawn
  cartoon skin. It uses a deep-navy paper, tomato-red stage, tangerine buttons,
  cream ink, wobbling sticker outlines, marker headings, a hand-printed body
  face and a playful animated doodle background. Everything else — habits,
  tasks, focus, stats, ranks, sync and widgets — works exactly as before.
- Classic System, Light and Dark themes are untouched.

## What's new in 2.0.0

- The interface is quieter: page titles are centred and much larger, page
  subtitles and settings descriptions are gone, and the Tasks summary cards
  and Habits stats banner have been removed.
- Habits and Tasks share a hero card with only the main sentence and a
  progress ring. Its watermark shape drifts, spins and bounces inside the card.
- Tasks are one straight list — no filter rows. Finished tasks and habits stay
  in place and glide to the end instead of disappearing.
- The Stats rhythm chart fills its card horizontally and vertically and cannot
  zoom out past a full-width fit, so it never leaves a blank area. Daily hides
  the charts, and zero progress bars draw nothing at the start.
- Focus tags live behind a small expand arrow beside the active tag.
- Settings can hide any tab, including Habits. The last visible tab refuses to
  switch off, so the navigation bar never disappears completely.
- Settings rows use larger, consistently highlighted icons, and the Panadoro
  colour profile uses the exact orange, tomato red and stem green sampled from
  the app artwork.
- Titan One is the default app-wide display font; Appearance → App font can
  switch the whole app to the phone's system face.
- The supplied tomato-reading artwork is the launcher icon, fitted unchanged
  inside the adaptive-icon safe area, and the application id is
  `com.panadoro.app`.
- Build version is 2.0.0 (versionCode 25).

## What's new in 1.9.7

- Backup import opens in Downloads and reads through a fallback chain, so a
  provider that breaks its typed-asset stream no longer blocks a restore.
  Backup export retries a plain write mode when a provider rejects truncation.
- Stats now shares one range for every card: Daily, 7 days, 30 days and
  All time. The rhythm chart pans horizontally and pinches to zoom.
- "Do Not Disturb while focusing" now declares Android's
  `ACCESS_NOTIFICATION_POLICY`, so Panadoro appears in the system's DND access
  list. The toggle turns itself back off if the grant is missing, and its
  Material glyph is optically centred in the badge.
- Home-screen widgets respect Glance's ten-child Column limit, compose against
  the live store instead of a snapshot captured when the session opened, and
  coalesce updates instead of cancelling in-flight ones. Action taps update the
  pinned tile immediately, including when the timer stops and the service goes
  away.
- "Continue without an account" sits above the navigation bar on a 9:16
  screen, and the choice is persisted so cold starts go straight to the app.
  Signing in clears it; a deliberate sign-out brings the login screen back.
- The Stats range selector is text-only: Daily, 7 days, 30 days and All time.
- Build version is 1.9.7 (versionCode 24).

## What's new in 1.9.5

- Focus stats are midnight-accurate. A session that runs past midnight is
  split at every local midnight it crosses, and each day is credited with the
  part that actually happened on it: 23:50→00:20 now gives ten minutes to the
  first day and twenty to the next — in today's focus totals and session
  count, the streak, the rhythm chart, the heatmap, the time-of-day buckets
  and the Ranks day/week/month leaderboard totals.
- A paused session spreads its recorded focus seconds over its wall-clock span
  in proportion to each part's length, so the parts always add back up to
  exactly the session's recorded duration — paused time is never counted, and
  range totals clip to the days they cover instead of pulling in whole
  sessions that only partially overlap them.

## What's new in 1.9.4

- The navigation bar's label slot is driven by a single animated value, so the
  five slot widths always sum to exactly one slot: the bar's width is constant
  by construction, at rest and mid-animation alike.
- Navigation buttons centre their contents properly — a fixed-height Material
  Surface places content at the top, which put every icon and label high in its
  circle. The top-bar timer pill gets the same fix.
- The selected tab's name is measured with the exact style it renders in (the
  theme's letter-spacing included), so longer labels — Arabic especially — no
  longer clip.
- Swiping updates the header and the nav highlight mid-swipe via the pager's
  target page; pages cross-fade only (no zoom), and the label travel uses a
  plain tween.
- Animation budget: a running timer now only recomposes the top-bar pill and
  the focus clock instead of the whole shell, and the flame stat tile no
  longer runs an infinite animation while idle.

## What's new in 1.9.3

- Every icon sits dead-centre in its circle: the glyph renderer measures each
  paragraph at the font's true height and centres it — verified against
  rendered pixels — and a per-glyph offset table computed from the font's
  ink boxes fixes asymmetric glyphs like the play triangle, coffee cup and
  edit pen.
- The leaderboard display name is an account setting now: chosen at sign-up,
  edited in Settings, removed from the Ranks tab — and a stale client can no
  longer quietly revert the board to a fallback name (Android, web and
  Quickshell all carry the same guard).
- Ranks refreshes quietly when you arrive: no loading row, and a re-save of
  your name always wins back the board.
- The focus-split donut draws with round arc ends; the rhythm chart's bars
  are full capsules with a sliver of air between stacked tags.
- Navigation polish: the floating bar is drawn as a background so no shape
  ever clips the selected end-tab, it solves its size to always fit the
  screen, and the selected tab pops its name open with springy scaling.

## What's new in 1.9.2

- The Today tab is now **Habits** — same list, a name that fits it.
- Swipe left and right to move between tabs. The navigation bar follows the
  Tomato style: a tinted floating pill of icons where the tab you are on
  becomes a solid button and pops its name open, and the widening reflow
  carries the highlight between tabs.
- Every icon glyph sits dead-centre in its circle: settings, play and pause
  no longer lean against the edges.
- The top bar keeps a stable height, so the running-timer pill can never
  nudge the page up and down when a session starts or ends.
- List entrances play once per screen and stay played: scrolling back up no
  longer flickers rows back in.
- All hairline one-pixel borders are gone; the celebration card is a calm
  rounded silhouette instead of a stretched twelve-sided polygon.
- The timer's play/pause button bounces on every toggle and spins between
  its two glyphs.
- Settings leads with its own Language section (with a proper translate
  icon), and the Arabic translation now covers composite strings — plans,
  greetings, stats, ranks and settings copy — instead of only fixed labels.

## What's new in 1.9.1

- A full sign-in screen now appears when the app opens signed out. Accounts are
  optional — “Continue without an account” keeps the local-only experience.
- Sessions are permanent: the encrypted refresh token is used at launch and
  while the app runs. Only a revoked password or deleted account signs you out;
  a dropped network never does.
- A new **Ranks** tab with Today / Week / Month focus leaderboards. Every
  account is listed by its **combined focus time across all public tags**.
  Each focus tag is still independently public or private; only public tag
  names and focus seconds are published — never habits, tasks or notes.
- Leaderboard publishes are conflict-safe across devices: each client merges
  the current row, keeps larger period totals, adopts the newest name/tag
  preference, and writes with a Firestore `updateTime` precondition.
- Stats now gives every tag its own focus rhythm, with an animated chart, goal
  line, streak and daily target.
- Motion throughout: page and top-bar transitions, animated navigation, a
  spring FAB, animated charts, progress bars, chips, completions and a confetti
  celebration when every habit is done.
- The top-bar sync icon is gone; account and sync state live in Settings.

## What was new in 1.6

- Accounts replace sync keys. Sign in or create an account with an email and
  password; the same account on the desktop app shares one private document.
- Tokens refresh automatically and are encrypted with the Android keystore.
  Google sign-in can be added to the same account later by linking an email.
- Live sync pushes about half a second after an edit and checks every five
  seconds. Idle checks only read; they do not rewrite the document.
- Visible name is now Panadoro; the package id stays `com.gritnative.app` so
  updates keep your data.

## What was new in 1.5

- Firebase sync replaces GitHub Gists.

## What was new in 1.4

- A productivity widget suite with three focused home-screen surfaces: Habits,
  Tasks and Pomodoro.
- Each widget adapts from a compact 2×2 glance to a resizable 4×4 surface,
  with Material You dynamic colour and AMOLED-aware backgrounds.
- Check in habits, complete tasks and start/pause/skip the Pomodoro timer
  directly from the home screen.
- A new **Settings → Productivity widgets** hub with one-tap pin buttons, plus
  date, timezone and locale refresh handling for widgets left on the home screen.

The 1.3 improvements remain: the neutral adaptive icon, continuous countdown
ring, richer timer notification and alarm/notification fallback controls.

## Features

- Habits, Tasks, Focus, Stats and Ranks tabs with Material You dynamic colour.
- Habits with schedules, targets, categories, notes and 12-week heatmaps.
- Tasks with priorities, subtasks, due dates and tags.
- Focus timer with short/long breaks, per-tag plans, session history and stats.
- Foreground timer notification with a live countdown, percentage, cycle and
  progress bar, plus an exact-alarm fallback.
- High-importance completion alarm with vibration and a direct audio fallback.
- AMOLED theme, system/light/dark modes and Monday/Sunday week starts.
- Firebase sync using the same Firestore document as quickshell.
- Three adaptive productivity widgets with direct habit, task and timer actions.

## Widgets

Open **Settings → Productivity widgets** and tap **Add** next to a surface. You
can also long-press the home screen → **Widgets** and choose any entry under
Panadoro. Android groups widgets by app, so the in-app hub is the curated
productivity collection.

- **Habits** — progress, streaks and one-tap check-ins.
- **Tasks** — today's queue, overdue work and completion.
- **Pomodoro** — live countdown with pause, resume and skip.

Resize any widget to switch between its compact and larger layouts. The focus
tile refreshes its countdown once per minute while a session is running, and all
widgets refresh on date, timezone and locale changes.

## Build

Requirements: JDK 17 and an Android SDK with build-tools and API 37.

```sh
./gradlew :app:assembleRelease
```

The APK is written to:

```text
app/build/outputs/apk/release/app-release.apk
```

Install it with:

```sh
adb install -r app/build/outputs/apk/release/app-release.apk
```

The release build is signed with this machine's Android debug key so it can be
installed locally. It is **not** signed with a Play Store key.

Run the JVM tests with:

```sh
./gradlew :app:testDebugUnitTest
```

## Timer alerts

On Android 13+ Panadoro asks once for notification permission after the first
frame. If it was skipped or denied, open **Settings → Alerts** to enable
notifications and exact alarms. If a completion alarm cannot use the system
notification sound, Panadoro plays the phone's alarm tone directly; make sure the
alarm volume is up and Do Not Disturb allows alarms.

## Account setup

1. Sign in on the screen that opens at launch, or open **Settings → Firebase
   sync** later.
2. Create an account with an email and password, or sign in to the same account
   you use on the desktop app.

The app reads and writes the private document `panadora/{uid}` in the `default`
Firestore database, and the rules only allow the signed-in user to touch their
own document:

```json
{
  "fields": {
    "payload": { "stringValue": "{ ...Store... }" },
    "revision": { "integerValue": "12" },
    "updatedAt": { "integerValue": "1760000000000" }
  }
}
```

## Leaderboard

Open **Ranks** and use the switches under **Public tags**. Each public tag's
focus seconds are mirrored to `panadora_leaderboard/{uid}`, and the rank uses
the combined total of those public tags for today, this week and this month.
Any signed-in account can read the board; only the owner can write or delete
their entry. Turning every tag private removes the entry, and signing out
removes it too. Concurrent device writes merge instead of replacing each
other. The rules are deployed from `~/panadora/firestore.rules`.

Sync is a fetch, record-by-record merge and full-snapshot update guarded by the
document's `updateTime` (or `exists=false` for the first write), so a concurrent
change is re-pulled instead of overwritten. Every record has `updatedAt` and a
deletion tombstone, so edits from two devices are merged instead of overwriting
each other. The ID and refresh tokens are encrypted with an Android-keystore
AES/GCM key and are never stored in the APK.
