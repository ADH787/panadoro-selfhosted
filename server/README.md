# Panadoro self-hosted server

This small server is the entire backend for the **Panadoro Self-hosted**
Android build (`app/build/outputs/apk/selfhosted/release/`). It replaces
Firebase Auth, Firestore sync and the Ranks mirror with one SQLite file and a
JSON REST API, using only the Python 3 standard library.

## What it does

- Email/password accounts with PBKDF2-SHA256 password hashes.
- Rotating access + refresh tokens; refresh tokens are stored hashed.
- One private sync snapshot per account, with optimistic concurrency
  (`baseUpdateTime` → `409 Conflict` on a stale write) so multiple devices
  merge safely instead of overwriting each other.
- Opt-in public Ranks mirror with the same conflict guard; only tags the user
  marks public are ever stored there.
- `/api/v1/health`, a human-readable status page at `/`, optional rate limit on
  auth attempts and a switch to close registration.

## Run it

### Directly (Python 3.9+)

```bash
cd server
python3 panadoro_server.py
# or: PANADORO_PORT=9000 PANADORO_DATA_DIR=/srv/panadoro python3 panadoro_server.py
```

### Docker Compose

```bash
cd server
cp .env.example .env      # optional: edit port, registration, data path…
docker compose up -d --build
```

The data volume `panadoro-data` holds `/data/panadoro.db`. Back it up (or the
directory you gave `PANADORO_DATA_DIR`) to back up every account and snapshot.

### systemd

Copy `panadoro_server.py` to `/opt/panadoro-server/`, install
`panadoro-server.service`, and enable it:

```bash
sudo cp panadoro-server.service /etc/systemd/system/
sudo systemctl daemon-reload && sudo systemctl enable --now panadoro-server
```

Put any environment overrides in `/etc/panadoro-server.env` (see
`.env.example`).

### HTTPS

For anything beyond a trusted LAN, put the server behind a reverse proxy with a
TLS certificate (Caddy, nginx, Traefik). Caddy example:

```
panadoro.example.com {
    reverse_proxy 127.0.0.1:8787
}
```

Point the app at `https://panadoro.example.com`. If you use a private /
self-signed certificate instead, turn on **Allow self-signed certificates** in
the app's server settings.

## Settings

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `PANADORO_HOST` | `0.0.0.0` | Bind address |
| `PANADORO_PORT` | `8787` | Listen port |
| `PANADORO_DATA_DIR` | `./data` | Folder containing `panadoro.db` |
| `PANADORO_ALLOW_REGISTRATION` | `true` | Set `false` to close sign-ups |
| `PANADORO_TOKEN_TTL` | `3600` | Access token lifetime (seconds) |
| `PANADORO_REFRESH_TTL` | `2592000` | Refresh token lifetime (30 days) |
| `PANADORO_MAX_BODY_BYTES` | `8388608` | Max request / sync snapshot size |
| `PANADORO_PUBLIC_URL` | empty | URL shown on the info page |
| `PANADORO_AUTH_RATE_LIMIT` | `40` | Auth attempts per IP per 5 min (`0` = off) |

CLI equivalents: `--host`, `--port`, `--data-dir`, `--no-registration`.

## Connect the Android app

1. Install `panadoro-2.2.0-selfhosted.apk` (application id
   `com.panadoro.app.selfhosted`). It installs beside the cloud build.
2. On the first screen (or **Settings → Self-hosted server**), enter the server
   URL, e.g. `http://192.168.1.20:8787` or `https://panadoro.example.com`.
3. Tap the sync button next to the field (or **Save & test**) to check
   `/api/v1/health`.
4. Create an account or sign in. The first sync uploads your local store; other
   devices signed into the same account pull it.

Extra app settings in this build: server URL, self-signed certificate trust,
background check interval (5–300 s), live sync on/off, display name, public
tags for Ranks, plus every existing Panadoro setting (theme, widgets, backup,
alarm, etc.).

## API quick reference

All authenticated routes need `Authorization: Bearer <idToken>`.

| Method | Path | Notes |
| --- | --- | --- |
| `GET` | `/api/v1/health` | Public `{ok, service, version, allowRegistration}` |
| `POST` | `/api/v1/auth/register` | `{email, password}` → `{uid, email, idToken, refreshToken, expiresIn}` |
| `POST` | `/api/v1/auth/login` | `{email, password}` → tokens |
| `POST` | `/api/v1/auth/refresh` | `{refreshToken}` → rotated tokens |
| `POST` | `/api/v1/auth/logout` | `{refreshToken}` revokes it |
| `GET` | `/api/v1/sync` | `{payload, revision, updatedAt, updateTime}` or `404` |
| `PUT` | `/api/v1/sync` | `{payload, revision, updatedAt, baseUpdateTime}`; `409` when stale |
| `GET` | `/api/v1/leaderboard` | `{entries: [...]}` |
| `GET` | `/api/v1/leaderboard/<uid>` | Own/public entry + `updateTime` |
| `PUT` | `/api/v1/leaderboard/<uid>` | Own uid only; `{entry, baseUpdateTime}` |
| `DELETE` | `/api/v1/leaderboard/<uid>` | Own uid only; optional `?baseUpdateTime=` |

Errors are `{"error":{"code":"...","message":"..."}}`.

## Security notes

- The cloud Firebase build is untouched; this build never calls Firebase.
- Passwords are salted and stretched with PBKDF2 (200k rounds); tokens are
  stored as SHA-256 hashes so a leaked database does not expose live sessions.
- Plain HTTP is allowed for LAN use. Use HTTPS (reverse proxy) on the public
  internet; the app warns when the URL starts with `http://`.
- The server does not proxy anything else and serves no user-uploaded files.
