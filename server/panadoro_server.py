#!/usr/bin/env python3
"""Panadoro self-hosted sync server.

A single-file, standard-library server that replaces Firebase Auth, Firestore
and the leaderboard mirror for the Panadoro Self-hosted Android build:

    POST /api/v1/auth/register        {email, password}
    POST /api/v1/auth/login           {email, password}
    POST /api/v1/auth/refresh         {refreshToken}
    POST /api/v1/auth/logout          {refreshToken}
    GET  /api/v1/sync                 (Bearer access token)
    PUT  /api/v1/sync                 {payload, revision, updatedAt, baseUpdateTime}
    GET  /api/v1/leaderboard          (Bearer access token)
    GET  /api/v1/leaderboard/<uid>    (Bearer access token)
    PUT  /api/v1/leaderboard/<uid>    {entry, baseUpdateTime}  (own uid only)
    DELETE /api/v1/leaderboard/<uid>  ?baseUpdateTime=...      (own uid only)
    GET  /api/v1/health               -> {ok, version, allowRegistration}

Everything is configured with environment variables (or matching CLI flags):

    PANADORO_HOST                 bind address        (default 0.0.0.0)
    PANADORO_PORT                 listen port         (default 8787)
    PANADORO_DATA_DIR             SQLite + data dir   (default ./data)
    PANADORO_ALLOW_REGISTRATION   true/false          (default true)
    PANADORO_TOKEN_TTL            access token secs   (default 3600)
    PANADORO_REFRESH_TTL          refresh token secs  (default 2592000 = 30 days)
    PANADORO_MAX_BODY_BYTES       max request bytes   (default 8388608 = 8 MiB)
    PANADORO_PUBLIC_URL           optional public URL shown on the info page

Run it directly with `python3 panadoro_server.py` or through Docker / systemd.
"""
from __future__ import annotations

import argparse
import hashlib
import hmac
import json
import os
import re
import secrets
import sqlite3
import sys
import threading
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, unquote, urlparse

VERSION = "1.0.0"
SERVICE = "panadoro-selfhosted"
PBKDF2_ROUNDS = 200_000
EMAIL_RE = re.compile(r"^[^@\s]+@[^@\s]+\.[^@\s]+$")
MAX_PASSWORD_LEN = 512


class Config:
    def __init__(self) -> None:
        self.host = os.environ.get("PANADORO_HOST", "0.0.0.0")
        self.port = int(os.environ.get("PANADORO_PORT", "8787"))
        self.data_dir = os.environ.get("PANADORO_DATA_DIR", "./data")
        self.allow_registration = _env_bool("PANADORO_ALLOW_REGISTRATION", True)
        self.token_ttl = int(os.environ.get("PANADORO_TOKEN_TTL", "3600"))
        self.refresh_ttl = int(os.environ.get("PANADORO_REFRESH_TTL", str(30 * 24 * 3600)))
        self.max_body = int(os.environ.get("PANADORO_MAX_BODY_BYTES", str(8 * 1024 * 1024)))
        self.public_url = os.environ.get("PANADORO_PUBLIC_URL", "").rstrip("/")
        self.auth_attempts_per_5min = int(os.environ.get("PANADORO_AUTH_RATE_LIMIT", "40"))


def _env_bool(name: str, default: bool) -> bool:
    raw = os.environ.get(name)
    if raw is None:
        return default
    return raw.strip().lower() not in ("0", "false", "no", "off", "disabled")


CONFIG = Config()


class ApiError(Exception):
    def __init__(self, http_code: int, code: str, message: str) -> None:
        super().__init__(message)
        self.http_code = http_code
        self.code = code
        self.message = message


def _token_hash(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def _hash_password(password: str, salt: bytes) -> str:
    return hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, PBKDF2_ROUNDS).hex()


def _new_update_time(revision: int, updated_at: int) -> str:
    return f"{revision}:{updated_at}:{secrets.token_hex(6)}"


class Store:
    def __init__(self, data_dir: str) -> None:
        os.makedirs(data_dir, exist_ok=True)
        self.db_path = os.path.join(data_dir, "panadoro.db")
        self.lock = threading.RLock()
        self.conn = sqlite3.connect(self.db_path, check_same_thread=False, isolation_level=None)
        self.conn.row_factory = sqlite3.Row
        with self.lock:
            self.conn.execute("PRAGMA journal_mode=WAL")
            self.conn.execute("PRAGMA foreign_keys=ON")
            self.conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS users (
                    uid TEXT PRIMARY KEY,
                    email TEXT UNIQUE NOT NULL,
                    password_hash TEXT NOT NULL,
                    salt TEXT NOT NULL,
                    disabled INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL
                );
                CREATE TABLE IF NOT EXISTS tokens (
                    token_hash TEXT PRIMARY KEY,
                    user_id TEXT NOT NULL,
                    kind TEXT NOT NULL,
                    expires_at INTEGER NOT NULL,
                    created_at INTEGER NOT NULL
                );
                CREATE INDEX IF NOT EXISTS idx_tokens_user ON tokens(user_id);
                CREATE TABLE IF NOT EXISTS documents (
                    user_id TEXT PRIMARY KEY,
                    payload TEXT NOT NULL,
                    revision INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    update_time TEXT NOT NULL
                );
                CREATE TABLE IF NOT EXISTS leaderboard (
                    user_id TEXT PRIMARY KEY,
                    entry TEXT NOT NULL,
                    updated_at INTEGER NOT NULL,
                    update_time TEXT NOT NULL
                );
                """
            )

    def begin(self) -> None:
        self.conn.execute("BEGIN IMMEDIATE")

    def commit(self) -> None:
        self.conn.execute("COMMIT")

    def rollback(self) -> None:
        try:
            self.conn.execute("ROLLBACK")
        except sqlite3.Error:
            pass

    # ── Accounts & tokens ─────────────────────────────────────────────

    def create_user(self, email: str, password: str) -> dict:
        salt = secrets.token_bytes(16)
        password_hash = _hash_password(password, salt)
        uid = uuid.uuid4().hex
        now = int(time.time())
        with self.lock:
            self.begin()
            try:
                self.conn.execute(
                    "INSERT INTO users(uid, email, password_hash, salt, created_at) VALUES(?,?,?,?,?)",
                    (uid, email, password_hash, salt.hex(), now),
                )
                self.commit()
            except sqlite3.IntegrityError:
                self.rollback()
                raise ApiError(409, "EMAIL_EXISTS", "An account with this email already exists")
            except Exception:
                self.rollback()
                raise
        return {"uid": uid, "email": email}

    def verify_login(self, email: str, password: str) -> dict:
        with self.lock:
            row = self.conn.execute(
                "SELECT uid, email, password_hash, salt, disabled FROM users WHERE email=?",
                (email,),
            ).fetchone()
        if row is None:
            # Burn roughly the same time as a real verification to keep
            # account existence from leaking through timing.
            _hash_password(password, b"0" * 16)
            raise ApiError(401, "INVALID_LOGIN_CREDENTIALS", "Wrong email or password")
        candidate = _hash_password(password, bytes.fromhex(row["salt"]))
        if not hmac.compare_digest(candidate, row["password_hash"]):
            raise ApiError(401, "INVALID_LOGIN_CREDENTIALS", "Wrong email or password")
        if row["disabled"]:
            raise ApiError(403, "USER_DISABLED", "This account is disabled")
        return {"uid": row["uid"], "email": row["email"]}

    def issue_tokens(self, user: dict) -> dict:
        now = int(time.time())
        access = secrets.token_urlsafe(32)
        refresh = secrets.token_urlsafe(48)
        with self.lock:
            self.begin()
            try:
                self.conn.execute(
                    "DELETE FROM tokens WHERE expires_at < ?", (now,)
                )
                self.conn.execute(
                    "INSERT INTO tokens(token_hash, user_id, kind, expires_at, created_at) VALUES(?,?,?,?,?)",
                    (_token_hash(access), user["uid"], "access", now + CONFIG.token_ttl, now),
                )
                self.conn.execute(
                    "INSERT INTO tokens(token_hash, user_id, kind, expires_at, created_at) VALUES(?,?,?,?,?)",
                    (_token_hash(refresh), user["uid"], "refresh", now + CONFIG.refresh_ttl, now),
                )
                self.commit()
            except Exception:
                self.rollback()
                raise
        return {
            "uid": user["uid"],
            "email": user["email"],
            "idToken": access,
            "refreshToken": refresh,
            "expiresIn": CONFIG.token_ttl,
        }

    def user_for_token(self, token: str, kind: str = "access") -> dict:
        if not token:
            raise ApiError(401, "UNAUTHENTICATED", "Sign in first")
        now = int(time.time())
        with self.lock:
            row = self.conn.execute(
                """
                SELECT u.uid, u.email, u.disabled, t.expires_at
                FROM tokens t JOIN users u ON u.uid = t.user_id
                WHERE t.token_hash = ? AND t.kind = ?
                """,
                (_token_hash(token), kind),
            ).fetchone()
            if row is None or row["expires_at"] < now:
                code = "TOKEN_EXPIRED" if kind == "refresh" else "UNAUTHENTICATED"
                message = (
                    "Your session expired. Sign in again."
                    if kind == "refresh"
                    else "Session expired. Sign in again."
                )
                raise ApiError(401, code, message)
            if row["disabled"]:
                raise ApiError(403, "USER_DISABLED", "This account is disabled")
            return {"uid": row["uid"], "email": row["email"]}

    def rotate_refresh(self, refresh_token: str) -> dict:
        if not refresh_token:
            raise ApiError(400, "INVALID_REFRESH_TOKEN", "Missing refresh token")
        user = self.user_for_token(refresh_token, "refresh")
        with self.lock:
            self.begin()
            try:
                self.conn.execute(
                    "DELETE FROM tokens WHERE token_hash = ?",
                    (_token_hash(refresh_token),),
                )
                self.commit()
            except Exception:
                self.rollback()
                raise
        return self.issue_tokens(user)

    def revoke_refresh(self, refresh_token: str) -> None:
        if not refresh_token:
            return
        with self.lock:
            self.conn.execute(
                "DELETE FROM tokens WHERE token_hash = ? AND kind = 'refresh'",
                (_token_hash(refresh_token),),
            )

    # ── Private sync document ─────────────────────────────────────────

    def get_document(self, uid: str):
        with self.lock:
            return self.conn.execute(
                "SELECT payload, revision, updated_at, update_time FROM documents WHERE user_id=?",
                (uid,),
            ).fetchone()

    def put_document(self, uid: str, payload: str, revision: int, updated_at: int, base: str) -> dict:
        with self.lock:
            self.begin()
            try:
                existing = self.conn.execute(
                    "SELECT revision, update_time FROM documents WHERE user_id=?",
                    (uid,),
                ).fetchone()
                if existing is None:
                    if base:
                        self.rollback()
                        raise ApiError(409, "CONFLICT", "The document was removed on another device")
                    new_revision = max(1, revision)
                    new_updated = updated_at or int(time.time() * 1000)
                    new_update_time = _new_update_time(new_revision, new_updated)
                    self.conn.execute(
                        "INSERT INTO documents(user_id, payload, revision, updated_at, update_time) VALUES(?,?,?,?,?)",
                        (uid, payload, new_revision, new_updated, new_update_time),
                    )
                else:
                    if not base or not hmac.compare_digest(base, existing["update_time"]):
                        self.rollback()
                        raise ApiError(409, "CONFLICT", "The data changed on another device")
                    new_revision = max(revision, int(existing["revision"]) + 1)
                    new_updated = updated_at or int(time.time() * 1000)
                    new_update_time = _new_update_time(new_revision, new_updated)
                    self.conn.execute(
                        "UPDATE documents SET payload=?, revision=?, updated_at=?, update_time=? WHERE user_id=?",
                        (payload, new_revision, new_updated, new_update_time, uid),
                    )
                self.commit()
                return {
                    "revision": new_revision,
                    "updatedAt": new_updated,
                    "updateTime": new_update_time,
                }
            except ApiError:
                raise
            except Exception:
                self.rollback()
                raise

    # ── Public leaderboard mirror ─────────────────────────────────────

    def get_leaderboard_entry(self, uid: str):
        with self.lock:
            return self.conn.execute(
                "SELECT entry, update_time FROM leaderboard WHERE user_id=?",
                (uid,),
            ).fetchone()

    def list_leaderboard(self):
        with self.lock:
            rows = self.conn.execute(
                "SELECT user_id, entry FROM leaderboard ORDER BY updated_at DESC LIMIT 1000"
            ).fetchall()
        entries = []
        for row in rows:
            try:
                entry = json.loads(row["entry"])
            except Exception:
                continue
            if not isinstance(entry, dict):
                continue
            entry["uid"] = row["user_id"]
            entries.append(entry)
        return entries

    def put_leaderboard_entry(self, uid: str, entry: dict, base: str) -> dict:
        now = int(time.time() * 1000)
        with self.lock:
            self.begin()
            try:
                existing = self.conn.execute(
                    "SELECT update_time FROM leaderboard WHERE user_id=?",
                    (uid,),
                ).fetchone()
                if existing is None:
                    if base:
                        self.rollback()
                        raise ApiError(409, "CONFLICT", "The leaderboard entry changed on another device")
                    update_time = _new_update_time(1, now)
                    self.conn.execute(
                        "INSERT INTO leaderboard(user_id, entry, updated_at, update_time) VALUES(?,?,?,?)",
                        (uid, json.dumps(entry, separators=(",", ":")), now, update_time),
                    )
                else:
                    if not base or not hmac.compare_digest(base, existing["update_time"]):
                        self.rollback()
                        raise ApiError(409, "CONFLICT", "The leaderboard entry changed on another device")
                    update_time = _new_update_time(1, now)
                    self.conn.execute(
                        "UPDATE leaderboard SET entry=?, updated_at=?, update_time=? WHERE user_id=?",
                        (json.dumps(entry, separators=(",", ":")), now, update_time, uid),
                    )
                self.commit()
                return {"updateTime": update_time}
            except ApiError:
                raise
            except Exception:
                self.rollback()
                raise

    def delete_leaderboard_entry(self, uid: str, base: str) -> bool:
        with self.lock:
            self.begin()
            try:
                existing = self.conn.execute(
                    "SELECT update_time FROM leaderboard WHERE user_id=?",
                    (uid,),
                ).fetchone()
                if existing is None:
                    self.rollback()
                    return False
                if base and not hmac.compare_digest(base, existing["update_time"]):
                    self.rollback()
                    raise ApiError(409, "CONFLICT", "The leaderboard entry changed on another device")
                self.conn.execute("DELETE FROM leaderboard WHERE user_id=?", (uid,))
                self.commit()
                return True
            except ApiError:
                raise
            except Exception:
                self.rollback()
                raise


STORE: Store | None = None
_RATE_LOCK = threading.Lock()
_AUTH_ATTEMPTS: dict[str, list[float]] = {}


def _rate_limit(ip: str) -> None:
    limit = CONFIG.auth_attempts_per_5min
    if limit <= 0:
        return
    now = time.time()
    with _RATE_LOCK:
        bucket = [t for t in _AUTH_ATTEMPTS.get(ip, []) if now - t < 300]
        if len(bucket) >= limit:
            _AUTH_ATTEMPTS[ip] = bucket
            raise ApiError(429, "TOO_MANY_ATTEMPTS", "Too many attempts. Try again later")
        bucket.append(now)
        _AUTH_ATTEMPTS[ip] = bucket


INFO_HTML = """<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Panadoro self-hosted server</title>
<style>
body{font-family:system-ui,sans-serif;background:#0b1928;color:#fff0d8;margin:0;padding:40px 20px;line-height:1.5}
main{max-width:640px;margin:0 auto;background:#102338;border:2px solid #fff0d8;border-radius:20px;padding:28px}
code,kbd{background:#16304a;padding:2px 6px;border-radius:6px}
h1{margin-top:0} a{color:#ffb43a}
</style></head><body><main>
<h1>Panadoro self-hosted server</h1>
<p>Status: <strong>running</strong> · version {version}</p>
<p>Open <strong>Panadoro Self-hosted</strong> on Android, go to
<strong>Settings → Self-hosted server</strong> and enter this address:</p>
<p><code>{url}</code></p>
<p>Health check: <a href="/api/v1/health">/api/v1/health</a> ·
new accounts {registration}.</p>
<p>Data lives in <code>{data_dir}</code>. Back up that folder to keep every
account, sync snapshot and leaderboard row.</p>
</main></body></html>
"""


class Handler(BaseHTTPRequestHandler):
    server_version = f"PanadoroServer/{VERSION}"
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt: str, *args) -> None:  # noqa: A003
        sys.stderr.write("[%s] %s\n" % (time.strftime("%Y-%m-%d %H:%M:%S"), fmt % args))

    # ── Response helpers ──────────────────────────────────────────────

    def _cors(self) -> None:
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Headers", "Authorization, Content-Type, Accept")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")

    def _send(self, code: int, payload, extra_headers=None) -> None:
        if payload is None:
            body = b""
        elif isinstance(payload, (dict, list)):
            body = json.dumps(payload, separators=(",", ":")).encode("utf-8")
        elif isinstance(payload, str):
            body = payload.encode("utf-8")
        else:
            body = payload
        self.send_response(code)
        self._cors()
        if isinstance(payload, (dict, list)):
            self.send_header("Content-Type", "application/json; charset=utf-8")
        elif isinstance(payload, str):
            self.send_header("Content-Type", "text/html; charset=utf-8")
        else:
            self.send_header("Content-Type", "application/octet-stream")
        self.send_header("Content-Length", str(len(body)))
        if extra_headers:
            for key, value in extra_headers.items():
                self.send_header(key, value)
        self.end_headers()
        if body and self.command != "HEAD":
            self.wfile.write(body)

    def _error(self, error: ApiError) -> None:
        self._send(
            error.http_code,
            {"error": {"code": error.code, "message": error.message}},
        )

    def _read_json(self) -> dict:
        length_header = self.headers.get("Content-Length")
        if length_header is None:
            return {}
        try:
            length = int(length_header)
        except ValueError:
            raise ApiError(400, "BAD_REQUEST", "Invalid Content-Length")
        if length < 0 or length > CONFIG.max_body:
            raise ApiError(413, "PAYLOAD_TOO_LARGE", "Request is larger than the server allows")
        raw = self.rfile.read(length) if length else b""
        if not raw:
            return {}
        try:
            parsed = json.loads(raw.decode("utf-8"))
        except Exception:
            raise ApiError(400, "BAD_REQUEST", "Body must be JSON")
        if not isinstance(parsed, dict):
            raise ApiError(400, "BAD_REQUEST", "Body must be a JSON object")
        return parsed

    def _bearer(self) -> str:
        header = self.headers.get("Authorization", "")
        if not header.lower().startswith("bearer "):
            return ""
        return header.split(" ", 1)[1].strip()

    def _auth_user(self) -> dict:
        return STORE.user_for_token(self._bearer(), "access")

    # ── HTTP verbs ────────────────────────────────────────────────────

    def do_OPTIONS(self) -> None:  # noqa: N802
        self._send(204, None)

    def do_HEAD(self) -> None:  # noqa: N802
        self.do_GET()

    def do_GET(self) -> None:  # noqa: N802
        self._dispatch("GET")

    def do_POST(self) -> None:  # noqa: N802
        self._dispatch("POST")

    def do_PUT(self) -> None:  # noqa: N802
        self._dispatch("PUT")

    def do_DELETE(self) -> None:  # noqa: N802
        self._dispatch("DELETE")

    def _dispatch(self, method: str) -> None:
        try:
            parsed = urlparse(self.path)
            path = parsed.path.rstrip("/") or "/"
            query = parse_qs(parsed.query)
            if path == "/":
                url = CONFIG.public_url or f"http://{self.headers.get('Host', 'localhost:' + str(CONFIG.port))}"
                html = INFO_HTML.format(
                    version=VERSION,
                    url=url,
                    registration="are open" if CONFIG.allow_registration else "are closed by the admin",
                    data_dir=CONFIG.data_dir,
                )
                self._send(200, html)
                return
            if not path.startswith("/api/v1"):
                raise ApiError(404, "NOT_FOUND", "Not found")
            segments = [unquote(part) for part in path[len("/api/v1"):].split("/") if part]
            self._route(method, segments, query)
        except ApiError as error:
            self._error(error)
        except (BrokenPipeError, ConnectionResetError):
            pass
        except Exception as error:  # pragma: no cover - defensive last resort
            self.log_error("Unhandled error: %r", error)
            self._error(ApiError(500, "SERVER_ERROR", "The server hit an unexpected error"))

    def _route(self, method: str, segments: list[str], query: dict) -> None:
        if not segments:
            raise ApiError(404, "NOT_FOUND", "Not found")
        head = segments[0]

        if head == "health" and method == "GET":
            self._send(
                200,
                {
                    "ok": True,
                    "service": SERVICE,
                    "version": VERSION,
                    "allowRegistration": CONFIG.allow_registration,
                },
            )
            return

        if head == "auth" and len(segments) == 2 and method == "POST":
            action = segments[1]
            ip = self.client_address[0] if self.client_address else "?"
            if action in ("register", "login", "refresh"):
                _rate_limit(ip)
            body = self._read_json()
            if action == "register":
                self._register(body)
            elif action == "login":
                self._login(body)
            elif action == "refresh":
                self._refresh(body)
            elif action == "logout":
                STORE.revoke_refresh(str(body.get("refreshToken", "")))
                self._send(200, {"ok": True})
            else:
                raise ApiError(404, "NOT_FOUND", "Unknown auth action")
            return

        if head == "sync" and len(segments) == 1:
            if method == "GET":
                user = self._auth_user()
                row = STORE.get_document(user["uid"])
                if row is None:
                    raise ApiError(404, "NOT_FOUND", "No data for this account yet")
                self._send(
                    200,
                    {
                        "payload": row["payload"],
                        "revision": row["revision"],
                        "updatedAt": row["updated_at"],
                        "updateTime": row["update_time"],
                    },
                )
                return
            if method == "PUT":
                user = self._auth_user()
                body = self._read_json()
                payload = body.get("payload")
                if not isinstance(payload, str) or not payload.strip():
                    raise ApiError(400, "BAD_REQUEST", "payload must be a non-empty string")
                if len(payload.encode("utf-8")) > CONFIG.max_body:
                    raise ApiError(413, "PAYLOAD_TOO_LARGE", "Sync snapshot is too large")
                try:
                    revision = int(body.get("revision", 1))
                    updated_at = int(body.get("updatedAt", int(time.time() * 1000)))
                except (TypeError, ValueError):
                    raise ApiError(400, "BAD_REQUEST", "revision and updatedAt must be numbers")
                base = str(body.get("baseUpdateTime", "") or "")
                result = STORE.put_document(user["uid"], payload, revision, updated_at, base)
                self._send(200, result)
                return
            raise ApiError(405, "METHOD_NOT_ALLOWED", "Method not allowed")

        if head == "leaderboard":
            if len(segments) == 1 and method == "GET":
                self._auth_user()
                self._send(200, {"entries": STORE.list_leaderboard()})
                return
            if len(segments) == 2:
                uid = segments[1]
                if method == "GET":
                    self._auth_user()
                    row = STORE.get_leaderboard_entry(uid)
                    if row is None:
                        raise ApiError(404, "NOT_FOUND", "No leaderboard entry")
                    try:
                        entry = json.loads(row["entry"])
                    except Exception:
                        entry = {}
                    if not isinstance(entry, dict):
                        entry = {}
                    entry["uid"] = uid
                    entry["updateTime"] = row["update_time"]
                    self._send(200, entry)
                    return
                if method == "PUT":
                    user = self._auth_user()
                    if user["uid"] != uid:
                        raise ApiError(403, "FORBIDDEN", "You can only publish your own entry")
                    body = self._read_json()
                    entry = body.get("entry")
                    if not isinstance(entry, dict):
                        raise ApiError(400, "BAD_REQUEST", "entry must be a JSON object")
                    tags = entry.get("tags")
                    if isinstance(tags, list) and len(tags) == 0:
                        raise ApiError(400, "BAD_REQUEST", "An entry needs at least one public tag")
                    raw = json.dumps(entry, separators=(",", ":"))
                    if len(raw.encode("utf-8")) > 512 * 1024:
                        raise ApiError(413, "PAYLOAD_TOO_LARGE", "Leaderboard entry is too large")
                    base = str(body.get("baseUpdateTime", "") or "")
                    result = STORE.put_leaderboard_entry(uid, entry, base)
                    self._send(200, result)
                    return
                if method == "DELETE":
                    user = self._auth_user()
                    if user["uid"] != uid:
                        raise ApiError(403, "FORBIDDEN", "You can only remove your own entry")
                    base = (query.get("baseUpdateTime") or [""])[0]
                    deleted = STORE.delete_leaderboard_entry(uid, base)
                    self._send(200, {"ok": True, "deleted": deleted})
                    return
            raise ApiError(405, "METHOD_NOT_ALLOWED", "Method not allowed")

        raise ApiError(404, "NOT_FOUND", "Not found")

    # ── Auth handlers ─────────────────────────────────────────────────

    def _register(self, body: dict) -> None:
        if not CONFIG.allow_registration:
            raise ApiError(403, "REGISTRATION_CLOSED", "Registration is disabled on this server")
        email = str(body.get("email", "")).strip().lower()
        password = str(body.get("password", ""))
        if not EMAIL_RE.match(email):
            raise ApiError(400, "INVALID_EMAIL", "That email address is not valid")
        if len(password) < 6:
            raise ApiError(400, "WEAK_PASSWORD", "Use at least 6 characters")
        if len(password) > MAX_PASSWORD_LEN:
            raise ApiError(400, "WEAK_PASSWORD", "That password is too long")
        user = STORE.create_user(email, password)
        self._send(201, STORE.issue_tokens(user))

    def _login(self, body: dict) -> None:
        email = str(body.get("email", "")).strip().lower()
        password = str(body.get("password", ""))
        if not email or not password:
            raise ApiError(400, "INVALID_LOGIN_CREDENTIALS", "Enter an email and password")
        user = STORE.verify_login(email, password)
        self._send(200, STORE.issue_tokens(user))

    def _refresh(self, body: dict) -> None:
        refresh = str(body.get("refreshToken", ""))
        tokens = STORE.rotate_refresh(refresh)
        self._send(200, tokens)


def main() -> None:
    global STORE, CONFIG
    parser = argparse.ArgumentParser(description="Panadoro self-hosted sync server")
    parser.add_argument("--host", default=None, help="bind address (PANADORO_HOST)")
    parser.add_argument("--port", type=int, default=None, help="listen port (PANADORO_PORT)")
    parser.add_argument("--data-dir", default=None, help="data directory (PANADORO_DATA_DIR)")
    parser.add_argument("--no-registration", action="store_true", help="close public sign-ups")
    args = parser.parse_args()
    if args.host is not None:
        CONFIG.host = args.host
    if args.port is not None:
        CONFIG.port = args.port
    if args.data_dir is not None:
        CONFIG.data_dir = args.data_dir
    if args.no_registration:
        CONFIG.allow_registration = False
    STORE = Store(CONFIG.data_dir)
    server = ThreadingHTTPServer((CONFIG.host, CONFIG.port), Handler)
    server.daemon_threads = True
    print(
        f"Panadoro self-hosted server {VERSION} listening on http://{CONFIG.host}:{CONFIG.port} "
        f"(data: {os.path.abspath(CONFIG.data_dir)}, registration: "
        f"{'open' if CONFIG.allow_registration else 'closed'})",
        flush=True,
    )
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nStopping…", flush=True)
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
