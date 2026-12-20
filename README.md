# Panadoro Self-hosted

A self-hosted edition of [Panadoro](https://github.com/ADH787/panadoro) — the
habit tracker, task list and tagged focus timer — with its own backend. Nothing
in this edition talks to Firebase: your data lives in a single SQLite file on a
server you run.

This repository is separate from the cloud Panadoro repository on purpose.
It contains:

- **`android/`** — the Panadoro Android source tree. The `selfhosted` flavor
  builds **Panadoro Self-hosted** (`com.panadoro.app.selfhosted`), which
  installs beside the cloud app with its own icon label, data and settings.
- **`server/`** — a single-file Python 3 sync server (standard library only):
  email/password accounts, PBKDF2 password hashing, rotating hashed tokens,
  conflict-safe private sync snapshots, an opt-in public Ranks mirror, SQLite
  storage, health endpoint, Docker / Compose / systemd support and an
  environment-variable settings list.

## 2.2.3 highlights

- **Floating timer bubble.** Settings → Alerts → Floating timer bubble keeps a draggable, edge-snapping chat-head timer over other apps, and a bubbles-icon button beside the moon button in the Focus card turns it on or off. It only shows after you leave Panadoro. Collapsed it shows just the countdown inside a wavy, themed progress ring; tapping opens a pill with play/pause and skip, double-tapping opens Panadoro, and dragging to the bottom-center X dismisses it. The ring flattens when paused.
- **Session totals count correctly.** Finished sessions now anchor their recorded running time to the interval ending at completion instead of the old timer creation timestamp, so a timer that sat Ready or paused across days no longer dilutes today's total. Already-saved sessions are corrected on read, keeping Recent sessions, Today, Stats and Ranks in step.
- Build version is 2.2.3-selfhosted (versionCode 44).

## 2.2.2 highlights

- The Focus reset button now resets the whole focus cycle: from any focus session, short break, long break or later cycle it returns to the first focus session (cycle 0) on the same tag, paused at full duration.
- Build version is 2.2.2 (versionCode 43).

## 2.2.1 highlights

- Focus reset behaviour was finalized in 2.2.2: reset returns to the first focus of the cycle.
- Background completion alarms now use a foreground ring service and separate alarm/vibrate/quiet notification channels so they ring and vibrate on normal mode, vibrate on vibrate mode and stay quiet on silent mode even when the app is in the background.
- Build version was 2.2.1 (versionCode 42).
- The web app has a cleaner flat borderless UI at a larger comfortable scale, All time stats and ranks, expandable habit heatmaps, and persisted local-only login.

## Download

Get the latest APK from the **Releases** page:

**https://github.com/ADH787/panadoro-selfhosted/releases/latest**

The asset is named `panadoro-2.2.3-selfhosted.apk` (versionCode 44,
application id `com.panadoro.app.selfhosted`).

## 1. Run the server

Python 3.9+ is the only requirement:

```bash
cd server
python3 panadoro_server.py
# listening on http://0.0.0.0:8787, data in ./data/panadoro.db
```

Or with Docker Compose:

```bash
cd server
cp .env.example .env      # edit port, registration, data dir…
docker compose up -d --build
```

Or with systemd: install `server/panadoro-server.service`.

For anything beyond a trusted LAN, put it behind HTTPS (Caddy, nginx, Traefik).
See [`server/README.md`](server/README.md) for every environment setting and
the full API reference.

## 2. Connect the Android app

1. Install `panadoro-2.2.3-selfhosted.apk`.
2. On the first screen enter your **Server URL** — for example
   `http://192.168.1.20:8787` or `https://panadoro.example.com` — and tap the
   sync icon to test it (`Connected · v1.0.0`).
3. Create an account (or sign in) and your local data syncs to your server.
   Repeat on other devices with the same server URL and account.

### Settings in the self-hosted edition

Everything from Panadoro is here — themes (System / Light / Dark / Panadoro),
DynaPuff or system font, colour profiles, tab visibility, week start, alarm
sound, Do Not Disturb while focusing, always-on display, collapsible Settings
sections, backup/import/reset, resizable widgets with transparency dial, Stats
card/tag reordering and expandable graphs — plus a **Self-hosted server**
section with:

- **Server URL** and **Save & test** (checks `/api/v1/health`, shows server
  version and whether sign-ups are open)
- Plain-HTTP warning when the URL is not HTTPS
- **Allow self-signed certificates** for a private HTTPS certificate
- Sync status card, last sync time and **Sync now**
- Account sign in / create account / sign out and display name
- **Live sync** toggle and **Background check** interval (5–300 seconds)

### Server settings (environment variables)

`PANADORO_HOST`, `PANADORO_PORT`, `PANADORO_DATA_DIR`,
`PANADORO_ALLOW_REGISTRATION`, `PANADORO_TOKEN_TTL`, `PANADORO_REFRESH_TTL`,
`PANADORO_MAX_BODY_BYTES`, `PANADORO_PUBLIC_URL`,
`PANADORO_AUTH_RATE_LIMIT`. Defaults and details are in
[`server/.env.example`](server/.env.example) and
[`server/README.md`](server/README.md).

## Build from source

```bash
cd android
JAVA_HOME=/path/to/jdk17+ ./gradlew :app:assembleSelfhostedRelease
# APK: app/build/outputs/apk/selfhosted/release/app-selfhosted-release.apk
```

The `firebase` flavor still exists in the shared source, but this repository
and its releases are for the self-hosted edition.

## What's new in 2.2.0

- Self-hosted Android flavor + bundled Panadoro server (accounts, sync,
  leaderboard, Docker/systemd docs and all server env settings).
- In-app server settings: URL, connection test, self-signed TLS trust, sync
  interval, account and live sync.
- DynaPuff display font replaces Titan One; Tomato colour profile removed.
- Stats: lazy fast-loading list, memoized aggregates, live drag-preview card
  reordering with settling animation, individually draggable tag cards with
  saved order, collapsible per-tag graphs, per-habit expandable heatmaps, and
  vertical scrolling over rhythm charts (horizontal pan + pinch zoom still work).
- Focus: Panadoro play button matches its neighbours; wavy ring hides the
  straight track/outline behind it; smoother per-second ticking.
- Material You sign-in backdrop and collapsible Settings sections with fixed
  icons.
- Widgets remade from scratch: responsive/resizable layouts, working quick
  actions, transparency slider in Settings, and a native Chronometer countdown
  that ticks every second on the launcher while a timer runs.
- Completion alarm follows the ringer mode: rings when normal, only vibrates
  in vibrate mode, silent when silenced.

## License

GPL-3.0-only, matching Panadoro. See [`LICENSE`](LICENSE).
