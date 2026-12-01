#!/usr/bin/env python3
"""Video chat app API. Bound to localhost; nginx terminates TLS.

All deployment settings come from environment variables (see api/.env.example).
"""

import base64
import hashlib
import html
import hmac
import json
import os
import re
import secrets
import socket
import sqlite3
import struct
import threading
import time
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

DB_PATH = os.environ.get("APP_DB", "/var/lib/chatapp/chatapp.db")
HOST = os.environ.get("APP_HOST", "127.0.0.1")
PORT = int(os.environ.get("APP_PORT", "5080"))
APP_NAME = os.environ.get("APP_NAME", "Video Chat")
# Public domain of this server, without scheme (used for CORS and TURN).
PUBLIC_DOMAIN = os.environ.get("APP_DOMAIN", "example.com")
# Android applicationId / iOS bundle id. In-app product ids are "<bundle>.coins.500" etc.
APP_BUNDLE_ID = os.environ.get("APP_BUNDLE_ID", "com.example.videochat")
TURN_USERNAME = os.environ.get("TURN_USERNAME", "chatapp")
TURN_KEY_PATH = os.environ.get("TURN_KEY_PATH", os.path.join(os.path.dirname(DB_PATH), "turn.key"))
# Message translation: "off", "google" (Cloud Translation API v2) or "libretranslate".
TRANSLATE_PROVIDER = os.environ.get("TRANSLATE_PROVIDER", "off").strip().lower()
TRANSLATE_API_KEY = os.environ.get("TRANSLATE_API_KEY", "")
TRANSLATE_URL = os.environ.get("TRANSLATE_URL", "https://libretranslate.com").rstrip("/")
USER_AGENT = APP_NAME.replace(" ", "") + "/1.0"
PBKDF2_ROUNDS = 210_000
SESSION_TTL = 30 * 24 * 3600
LOCK_SECONDS = 15 * 60
MAX_FAILS = 8
LOCK = threading.Lock()
SIGNAL_COND = threading.Condition()
SIGNAL_SEQ = [0]


def wake_signals():
    with SIGNAL_COND:
        SIGNAL_SEQ[0] += 1
        SIGNAL_COND.notify_all()


HITS = {}
DUMMY_SALT = "ab" * 16
DUMMY_HASH = hashlib.pbkdf2_hmac(
    "sha256", b"chatapp-dummy-password", bytes.fromhex(DUMMY_SALT), PBKDF2_ROUNDS
).hex()
TRANSLATE_LANGS = {
    "tr", "en", "de", "ar", "es", "ru", "fr", "pt", "it", "pl",
    "sv", "nl", "ja", "ko", "zh", "hi", "id", "uk", "el", "ro",
    "cs", "hu", "da", "fi", "no", "he", "th", "vi",
}


STATE_LANGS = {"TR", "EN", "DE", "AR", "ES", "RU", "FR", "PT", "IT", "PL"}
STATE_GENDERS = {"ALL", "MEN", "WOMEN"}
FREE_PROFILES = 15
FREE_MESSAGES = 5
WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
PRESENCE_LOCK = threading.Lock()
PRESENCE = {}
LIVE_TICK = {}
COUNTRY_RANKS = []
COUNTRY_RANKS_AT = 0.0
HOST_EARN_SECONDS = 6
HOST_EARN_COINS = 1
RING_SECONDS = 40
LIVE_MAX_SECONDS = 90 * 60
STORY_TTL = 24 * 3600
STORY_CAP = 5
STORY_BYTES = 350_000
COIN_TRY = 0.50
USD_TRY_FALLBACK = 50.60
FX_TTL = 15 * 60
FX_LOCK = threading.Lock()
FX = {"usdTry": USD_TRY_FALLBACK, "at": 0.0, "busy": False}


def _sane_usd_try(value):
    try:
        rate = float(str(value).replace(",", ".").strip())
    except (TypeError, ValueError):
        return None
    if 25.0 < rate < 200.0:
        return rate
    return None


def _fx_get(url, timeout=5):
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return response.read()


def fetch_usd_try():
    try:
        data = json.loads(_fx_get("https://open.er-api.com/v6/latest/USD"))
        rate = _sane_usd_try((data.get("rates") or {}).get("TRY"))
        if rate:
            return rate
    except Exception:
        pass
    try:
        data = json.loads(
            _fx_get("https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/usd.min.json")
        )
        rate = _sane_usd_try((data.get("usd") or {}).get("try"))
        if rate:
            return rate
    except Exception:
        pass
    try:
        root = ET.fromstring(_fx_get("https://www.tcmb.gov.tr/kurlar/today.xml"))
        for node in root.findall("Currency"):
            code = (node.get("Kod") or node.get("CurrencyCode") or "").upper()
            if code != "USD":
                continue
            rate = _sane_usd_try(node.findtext("ForexSelling") or node.findtext("BanknoteSelling"))
            if rate:
                return rate
    except Exception:
        pass
    return None


def refresh_usd_try():
    rate = fetch_usd_try()
    with FX_LOCK:
        if rate:
            FX["usdTry"] = rate
            FX["at"] = time.time()
        elif FX["at"] == 0:
            FX["at"] = time.time()
        FX["busy"] = False


def usd_try_rate():
    now = time.time()
    with FX_LOCK:
        stale = now - FX["at"] > FX_TTL
        if stale and not FX["busy"]:
            FX["busy"] = True
            threading.Thread(target=refresh_usd_try, daemon=True).start()
        return FX["usdTry"]


def coin_usd():
    rate = usd_try_rate()
    if rate <= 0:
        rate = USD_TRY_FALLBACK
    return COIN_TRY / rate


def clip(value, limit):
    return str(value or "")[:limit]


REPORT_REASONS = {"reason_nudity", "reason_harass", "reason_fake", "reason_spam", "reason_other"}
REPORT_LABELS = {
    "reason_nudity": "Uygunsuz içerik",
    "reason_harass": "Taciz",
    "reason_fake": "Sahte profil",
    "reason_spam": "Spam",
    "reason_other": "Diğer",
}
ADMIN_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "adminpanel")


def admin_key():
    path = os.path.join(os.path.dirname(DB_PATH), "admin.key")
    if not os.path.exists(path):
        with open(path, "w", encoding="utf-8") as handle:
            handle.write(secrets.token_urlsafe(24))
        try:
            os.chmod(path, 0o600)
        except OSError:
            pass
    with open(path, encoding="utf-8") as handle:
        return handle.read().strip()


def day_key(value):
    text = str(value or "")[:10]
    if len(text) != 10 or text[4] != "-" or text[7] != "-":
        return ""
    if not (text[:4].isdigit() and text[5:7].isdigit() and text[8:].isdigit()):
        return ""
    return text


def clean_state(data):
    if not isinstance(data, dict):
        return None
    lang = str(data.get("lang", "TR")).upper()
    if lang not in STATE_LANGS:
        lang = "EN"
    gender = str(data.get("gender", "ALL")).upper()
    if gender not in STATE_GENDERS:
        gender = "ALL"
    try:
        coins = int(data.get("coins", 120))
    except (TypeError, ValueError):
        coins = 120
    try:
        streak = int(data.get("streak", 0))
    except (TypeError, ValueError):
        streak = 0
    blocked = []
    for item in data.get("blocked") or []:
        name = clip(item, 40).strip()
        if name and name not in blocked and len(blocked) < 200:
            blocked.append(name)
    chats = []
    for thread in data.get("chats") or []:
        if not isinstance(thread, dict) or len(chats) >= 40:
            continue
        messages = []
        for message in thread.get("messages") or []:
            if not isinstance(message, dict) or len(messages) >= 80:
                continue
            messages.append({
                "id": clip(message.get("id", ""), 40),
                "mine": bool(message.get("mine")),
                "text": clip(message.get("text", ""), 400),
                "translation": clip(message.get("translation", ""), 400),
            })
        person_id = clip(thread.get("id", ""), 40).strip()
        if not person_id:
            continue
        chats.append({
            "id": person_id,
            "stamp": clip(thread.get("stamp", "now"), 24),
            "title": clip(thread.get("title", ""), 40),
            "messages": messages,
        })
    transactions = []
    for tx in data.get("transactions") or []:
        if not isinstance(tx, dict) or len(transactions) >= 80:
            continue
        try:
            amount = int(tx.get("amount", 0))
        except (TypeError, ValueError):
            amount = 0
        transactions.append({
            "kind": clip(tx.get("kind", ""), 20),
            "detail": clip(tx.get("detail", ""), 40),
            "amount": max(-1_000_000, min(amount, 1_000_000)),
            "ref": clip(tx.get("ref", ""), 24),
        })
    reports = []
    for report in data.get("reports") or []:
        if not isinstance(report, dict) or len(reports) >= 40:
            continue
        try:
            at = int(report.get("at", 0))
        except (TypeError, ValueError):
            at = 0
        reports.append({
            "name": clip(report.get("name", ""), 40),
            "reason": clip(report.get("reason", ""), 40),
            "at": at,
        })
    return {
        "onboarded": bool(data.get("onboarded")),
        "lang": lang,
        "coins": max(0, min(coins, 1_000_000)),
        "vip": bool(data.get("vip")),
        "verified": bool(data.get("verified")),
        "gender": gender,
        "country": clip(data.get("country", "global"), 12) or "global",
        "spoken": clip(data.get("spoken", "tr"), 8) or "tr",
        "streak": max(0, min(streak, 7)),
        "claimedToday": bool(data.get("claimedToday")),
        "claimedOn": day_key(data.get("claimedOn")),
        "blocked": blocked,
        "chats": [],
        "transactions": transactions,
        "reports": reports,
    }


def app_lang(db, user_id):
    saved = db.execute("SELECT payload FROM user_state WHERE user_id = ?", (user_id,)).fetchone()
    lang = "TR"
    if saved is not None:
        try:
            lang = str(json.loads(saved["payload"]).get("lang") or "TR").upper()
        except (TypeError, json.JSONDecodeError):
            lang = "TR"
    if lang not in STATE_LANGS:
        lang = "EN"
    return lang.lower()


def render_for_lang(text, lang):
    target = str(lang or "en").lower()
    if target not in TRANSLATE_LANGS:
        target = "en"
    try:
        rendered = upstream_translate(text, target)
    except Exception:
        return text
    if not rendered or not rendered[0]:
        return text
    out = str(rendered[0]).strip()
    return out or text


def upstream_translate(text, target):
    """Translate text with the provider set in TRANSLATE_PROVIDER.

    Returns (translated_text, detected_source_language) or None when
    translation is off or the provider gave no answer.
    """
    if TRANSLATE_PROVIDER == "google":
        if not TRANSLATE_API_KEY:
            return None
        body = urllib.parse.urlencode({"q": text, "target": target, "format": "text"}).encode("utf-8")
        request = urllib.request.Request(
            "https://translation.googleapis.com/language/translate_v2?key=" + urllib.parse.quote(TRANSLATE_API_KEY),
            data=body,
            headers={"User-Agent": USER_AGENT, "Content-Type": "application/x-www-form-urlencoded"},
        )
        with urllib.request.urlopen(request, timeout=8) as response:
            payload = json.loads(response.read().decode("utf-8"))
        items = (payload.get("data") or {}).get("translations") or []
        if not items or not items[0].get("translatedText"):
            return None
        return html.unescape(items[0]["translatedText"]).strip(), str(items[0].get("detectedSourceLanguage") or "")[:8]
    if TRANSLATE_PROVIDER == "libretranslate":
        fields = {"q": text, "source": "auto", "target": target, "format": "text"}
        if TRANSLATE_API_KEY:
            fields["api_key"] = TRANSLATE_API_KEY
        request = urllib.request.Request(
            TRANSLATE_URL + "/translate",
            data=json.dumps(fields).encode("utf-8"),
            headers={"User-Agent": USER_AGENT, "Content-Type": "application/json"},
        )
        with urllib.request.urlopen(request, timeout=8) as response:
            payload = json.loads(response.read().decode("utf-8"))
        translated = str(payload.get("translatedText") or "").strip()
        if not translated:
            return None
        detected = payload.get("detectedLanguage") or {}
        return translated, str(detected.get("language") or "")[:8]
    return None


# City names: GeoNames cities15000 (CC-BY) plus Turkey's 81 provinces.
with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "places.json"), encoding="utf-8") as _places:
    PLACES = {code: set(names) for code, names in json.load(_places).items()}

PAGE = """<!doctype html>
<html lang="en">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>__APP_NAME__</title>
<body style="margin:0;min-height:100vh;display:grid;place-items:center;background:#0B0F1A;color:#F4F6FB;font-family:Inter,system-ui,sans-serif">
<main style="text-align:center;padding:24px">
<h1 style="margin:0;font-size:40px;letter-spacing:-0.03em">__APP_NAME__</h1>
<p style="color:#9AA3B8;font-size:16px">1:1 live video chat</p>
</main>
</body>
</html>
""".replace("__APP_NAME__", html.escape(APP_NAME))


def connect():
    db = sqlite3.connect(DB_PATH, timeout=8)
    db.row_factory = sqlite3.Row
    db.execute("PRAGMA journal_mode=WAL")
    return db


def setup():
    os.makedirs(os.path.dirname(DB_PATH), exist_ok=True)
    with LOCK, connect() as db:
        db.executescript(
            """
            CREATE TABLE IF NOT EXISTS users (
                id TEXT PRIMARY KEY,
                email TEXT UNIQUE NOT NULL,
                name TEXT NOT NULL,
                city TEXT NOT NULL DEFAULT '',
                age INTEGER NOT NULL,
                pass_hash TEXT NOT NULL,
                pass_salt TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS sessions (
                token_hash TEXT PRIMARY KEY,
                user_id TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS login_guard (
                email TEXT NOT NULL,
                ip TEXT NOT NULL,
                fails INTEGER NOT NULL,
                locked_until INTEGER NOT NULL,
                PRIMARY KEY (email, ip)
            );
            CREATE TABLE IF NOT EXISTS user_state (
                user_id TEXT PRIMARY KEY,
                payload TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS user_photo (
                user_id TEXT PRIMARY KEY,
                image BLOB NOT NULL,
                updated_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS moderation_reports (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                reporter_id TEXT NOT NULL,
                target_id TEXT NOT NULL,
                target_name TEXT NOT NULL,
                reason TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS live_queue (
                user_id TEXT PRIMARY KEY,
                gender TEXT NOT NULL,
                country TEXT NOT NULL,
                want_gender TEXT NOT NULL,
                want_country TEXT NOT NULL,
                blocked TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS live_calls (
                id TEXT PRIMARY KEY,
                offer_id TEXT NOT NULL,
                answer_id TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                ended_at INTEGER
            );
            CREATE TABLE IF NOT EXISTS live_signals (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                call_id TEXT NOT NULL,
                from_user TEXT NOT NULL,
                kind TEXT NOT NULL,
                payload TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS wallet (
                user_id TEXT PRIMARY KEY,
                coins INTEGER NOT NULL,
                streak INTEGER NOT NULL,
                claimed_on TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                sender_id TEXT NOT NULL,
                recipient_id TEXT NOT NULL,
                body TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS likes (
                from_id TEXT NOT NULL,
                to_id TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                PRIMARY KEY (from_id, to_id)
            );
            CREATE INDEX IF NOT EXISTS likes_to ON likes (to_id, created_at DESC);
            CREATE TABLE IF NOT EXISTS visits (
                from_id TEXT NOT NULL,
                to_id TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                PRIMARY KEY (from_id, to_id)
            );
            CREATE INDEX IF NOT EXISTS visits_to ON visits (to_id, created_at DESC);
            CREATE TABLE IF NOT EXISTS admin_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                kind TEXT NOT NULL,
                user_id TEXT NOT NULL,
                detail TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS admin_events_at ON admin_events (created_at DESC);
            CREATE INDEX IF NOT EXISTS messages_from ON messages (sender_id);
            CREATE TABLE IF NOT EXISTS message_i18n (
                message_id INTEGER NOT NULL,
                lang TEXT NOT NULL,
                body TEXT NOT NULL,
                PRIMARY KEY (message_id, lang)
            );
            CREATE TABLE IF NOT EXISTS stories (
                id TEXT PRIMARY KEY,
                user_id TEXT NOT NULL,
                image BLOB NOT NULL,
                created_at INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS stories_user ON stories (user_id, created_at DESC);
            CREATE INDEX IF NOT EXISTS stories_at ON stories (created_at DESC);
            CREATE TABLE IF NOT EXISTS story_likes (
                story_id TEXT NOT NULL,
                user_id TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                PRIMARY KEY (story_id, user_id)
            );
            CREATE TABLE IF NOT EXISTS story_views (
                story_id TEXT NOT NULL,
                user_id TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                PRIMARY KEY (story_id, user_id)
            );
            """
        )
        cols = {row["name"] for row in db.execute("PRAGMA table_info(users)")}
        if "gender" not in cols:
            db.execute("ALTER TABLE users ADD COLUMN gender TEXT NOT NULL DEFAULT ''")
        if "country" not in cols:
            db.execute("ALTER TABLE users ADD COLUMN country TEXT NOT NULL DEFAULT ''")
        if "bio" not in cols:
            db.execute("ALTER TABLE users ADD COLUMN bio TEXT NOT NULL DEFAULT ''")
        if "club" not in cols:
            db.execute("ALTER TABLE users ADD COLUMN club INTEGER NOT NULL DEFAULT 0")
            for saved in db.execute("SELECT user_id, payload FROM user_state"):
                try:
                    if json.loads(saved["payload"]).get("vip"):
                        db.execute("UPDATE users SET club = 1 WHERE id = ?", (saved["user_id"],))
                except (TypeError, json.JSONDecodeError):
                    pass
        cols = {row["name"] for row in db.execute("PRAGMA table_info(users)")}
        if "username" not in cols:
            db.execute("ALTER TABLE users ADD COLUMN username TEXT NOT NULL DEFAULT ''")
        for item in db.execute("SELECT id, name, username FROM users"):
            if item["username"]:
                continue
            handle = unique_username(db, item["name"] or "user", item["id"])
            db.execute("UPDATE users SET username = ? WHERE id = ?", (handle, item["id"]))
        db.execute("CREATE UNIQUE INDEX IF NOT EXISTS users_username ON users (username)")
        cols = {row["name"] for row in db.execute("PRAGMA table_info(users)")}
        if "banned" not in cols:
            db.execute("ALTER TABLE users ADD COLUMN banned INTEGER NOT NULL DEFAULT 0")
        cols = {row["name"] for row in db.execute("PRAGMA table_info(users)")}
        if "host" not in cols:
            db.execute("ALTER TABLE users ADD COLUMN host INTEGER NOT NULL DEFAULT 0")
        cols = {row["name"] for row in db.execute("PRAGMA table_info(users)")}
        if "host_pending" not in cols:
            db.execute("ALTER TABLE users ADD COLUMN host_pending INTEGER NOT NULL DEFAULT 0")
        if "host_applied_at" not in cols:
            db.execute("ALTER TABLE users ADD COLUMN host_applied_at INTEGER NOT NULL DEFAULT 0")
        wallet_cols = {row["name"] for row in db.execute("PRAGMA table_info(wallet)")}
        if "host_earned" not in wallet_cols:
            db.execute("ALTER TABLE wallet ADD COLUMN host_earned INTEGER NOT NULL DEFAULT 0")
        cols = {row["name"] for row in db.execute("PRAGMA table_info(users)")}
        if "club_until" not in cols:
            db.execute("ALTER TABLE users ADD COLUMN club_until INTEGER NOT NULL DEFAULT 0")
        db.execute(
            """
            CREATE TABLE IF NOT EXISTS iap_apple (
                transaction_id TEXT PRIMARY KEY,
                original_id TEXT NOT NULL DEFAULT '',
                user_id TEXT NOT NULL,
                product_id TEXT NOT NULL,
                coins INTEGER NOT NULL DEFAULT 0,
                club INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """
        )
        if db.execute("SELECT 1 FROM admin_events WHERE kind = 'report' LIMIT 1").fetchone() is None:
            for item in db.execute(
                "SELECT reporter_id, target_id, target_name, reason, created_at FROM moderation_reports"
            ):
                db.execute(
                    "INSERT INTO admin_events (kind, user_id, detail, created_at) VALUES (?, ?, ?, ?)",
                    (
                        "report",
                        item["reporter_id"],
                        "%s → %s (%s)"
                        % (
                            REPORT_LABELS.get(item["reason"], item["reason"]),
                            item["target_name"],
                            item["target_id"],
                        ),
                        item["created_at"],
                    ),
                )
        live_cols = {row["name"] for row in db.execute("PRAGMA table_info(live_calls)")}
        if "accepted_at" not in live_cols:
            db.execute("ALTER TABLE live_calls ADD COLUMN accepted_at INTEGER")
            db.execute("UPDATE live_calls SET accepted_at = created_at WHERE accepted_at IS NULL AND ended_at IS NULL")
    try:
        os.chmod(os.path.dirname(DB_PATH), 0o700)
        if os.path.exists(DB_PATH):
            os.chmod(DB_PATH, 0o600)
    except OSError:
        pass
    admin_key()
    threading.Thread(target=refresh_usd_try, daemon=True).start()


def hash_password(password, salt_hex):
    digest = hashlib.pbkdf2_hmac(
        "sha256", password.encode("utf-8"), bytes.fromhex(salt_hex), PBKDF2_ROUNDS
    )
    return digest.hex()


def token_hash(token):
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def password_matches(password, row):
    salt = row["pass_salt"] if row is not None else DUMMY_SALT
    expected = row["pass_hash"] if row is not None else DUMMY_HASH
    actual = hash_password(password, salt)
    return row is not None and hmac.compare_digest(actual, expected)


def strong_password(password):
    return isinstance(password, str) and 6 <= len(password) <= 128


def valid_email(email):
    if not isinstance(email, str) or not 5 <= len(email) <= 120:
        return False
    if any(ch.isspace() for ch in email) or any(ord(ch) < 32 or ord(ch) > 126 for ch in email):
        return False
    parts = email.split("@")
    return len(parts) == 2 and parts[0] and "." in parts[1] and ".." not in email


def limited(ip, bucket, limit, window):
    now = time.time()
    key = (ip, bucket)
    with LOCK:
        hits = [stamp for stamp in HITS.get(key, []) if now - stamp < window]
        if len(hits) >= limit:
            HITS[key] = hits
            return True
        hits.append(now)
        HITS[key] = hits
        return False


USERNAME_RE = re.compile(r"^[a-z0-9_]{3,20}$")
USERNAME_MAP = str.maketrans({
    "ç": "c", "ğ": "g", "ı": "i", "ö": "o", "ş": "s", "ü": "u",
    "Ç": "c", "Ğ": "g", "İ": "i", "Ö": "o", "Ş": "s", "Ü": "u",
})


def normalize_username(value):
    text = str(value or "").strip().lstrip("@").translate(USERNAME_MAP).lower()
    out = []
    for ch in text:
        if ch.isalnum() or ch == "_":
            out.append(ch)
        elif ch in " -." and out and out[-1] != "_":
            out.append("_")
    return "".join(out).strip("_")[:20]


def valid_username(value):
    return bool(USERNAME_RE.fullmatch(value or ""))


def username_of(row):
    keys = row.keys()
    if "username" not in keys:
        return ""
    return str(row["username"] or "")


def username_taken(db, username, user_id=None):
    row = db.execute("SELECT id FROM users WHERE lower(username) = ?", (username,)).fetchone()
    return row is not None and row["id"] != user_id


def unique_username(db, seed, user_id=None):
    base = normalize_username(seed) or "user"
    if len(base) < 3:
        base = (base + "user")[:3]
    n = 0
    candidate = base[:20]
    while username_taken(db, candidate, user_id):
        n += 1
        suffix = str(n)
        candidate = base[: max(3, 20 - len(suffix))] + suffix
    return candidate


def public_user(row):
    return {
        "id": row["id"],
        "name": row["name"],
        "email": row["email"],
        "age": row["age"],
        "city": row["city"],
        "country": row["country"] if "country" in row.keys() else "",
        "gender": row["gender"] if "gender" in row.keys() else "",
        "bio": row["bio"] if "bio" in row.keys() else "",
        "username": username_of(row),
    }


def profile_place(country, city):
    country = str(country or "").strip().upper()
    city = str(city or "").strip()
    if country and country not in PLACES:
        return None
    if city and (not country or city not in PLACES.get(country, ())):
        return None
    return country, city


def new_id(db):
    while True:
        value = secrets.token_hex(3)
        if db.execute("SELECT 1 FROM users WHERE id = ?", (value,)).fetchone() is None:
            return value


def issue(db, user_id):
    now = int(time.time())
    db.execute("DELETE FROM sessions WHERE created_at < ?", (now - SESSION_TTL,))
    db.execute("DELETE FROM sessions WHERE user_id = ?", (user_id,))
    token = secrets.token_urlsafe(32)
    db.execute(
        "INSERT INTO sessions (token_hash, user_id, created_at) VALUES (?, ?, ?)",
        (token_hash(token), user_id, now),
    )
    return token


def user_from_token(db, header):
    if not header or not header.startswith("Bearer "):
        return None
    raw = header.removeprefix("Bearer ").strip()
    if not raw or len(raw) > 256:
        return None
    row = db.execute(
        """
        SELECT users.*, sessions.created_at AS session_at, sessions.token_hash AS th
        FROM sessions
        JOIN users ON users.id = sessions.user_id
        WHERE sessions.token_hash = ?
        """,
        (token_hash(raw),),
    ).fetchone()
    if row is None:
        return None
    if int(row["session_at"]) + SESSION_TTL < int(time.time()):
        db.execute("DELETE FROM sessions WHERE token_hash = ?", (row["th"],))
        return None
    if user_banned(row):
        db.execute("DELETE FROM sessions WHERE user_id = ?", (row["id"],))
        return None
    return row


def user_banned(row):
    if row is None or "banned" not in row.keys():
        return False
    try:
        return int(row["banned"] or 0) == 1
    except (TypeError, ValueError):
        return False


def add_admin_event(db, kind, user_id, detail=""):
    db.execute(
        "INSERT INTO admin_events (kind, user_id, detail, created_at) VALUES (?, ?, ?, ?)",
        (kind, clip(user_id, 40), clip(detail, 400), int(time.time())),
    )


def kick_user(db, user_id):
    now = int(time.time())
    db.execute("DELETE FROM sessions WHERE user_id = ?", (user_id,))
    db.execute("DELETE FROM live_queue WHERE user_id = ?", (user_id,))
    db.execute(
        "UPDATE live_calls SET ended_at = ? WHERE ended_at IS NULL AND (offer_id = ? OR answer_id = ?)",
        (now, user_id, user_id),
    )


def admin_key_ok(given):
    key = admin_key()
    given = str(given or "")
    return bool(key) and len(given) == len(key) and hmac.compare_digest(given, key)


def guard_locked(db, email, ip):
    row = db.execute(
        "SELECT locked_until FROM login_guard WHERE email = ? AND ip = ?",
        (email, ip),
    ).fetchone()
    return row is not None and int(row["locked_until"]) > int(time.time())


def mark_fail(db, email, ip):
    now = int(time.time())
    row = db.execute(
        "SELECT fails FROM login_guard WHERE email = ? AND ip = ?",
        (email, ip),
    ).fetchone()
    fails = (int(row["fails"]) if row else 0) + 1
    locked_until = now + LOCK_SECONDS if fails >= MAX_FAILS else 0
    if fails >= MAX_FAILS:
        fails = 0
    db.execute(
        """
        INSERT INTO login_guard (email, ip, fails, locked_until) VALUES (?, ?, ?, ?)
        ON CONFLICT(email, ip) DO UPDATE SET fails = excluded.fails, locked_until = excluded.locked_until
        """,
        (email, ip, fails, locked_until),
    )


def mark_ok(db, email, ip):
    db.execute("DELETE FROM login_guard WHERE email = ? AND ip = ?", (email, ip))


def live_blocked(raw):
    try:
        data = json.loads(raw or "[]")
    except json.JSONDecodeError:
        return set()
    if not isinstance(data, list):
        return set()
    return {clip(item, 40) for item in data if isinstance(item, str) and item.strip()}


def live_gender_ok(want, theirs):
    want = (want or "ALL").upper()
    if want == "ALL":
        return True
    if want == "MEN":
        return theirs == "men"
    if want == "WOMEN":
        return theirs == "women"
    return False


def live_country_ok(want, theirs):
    want = (want or "GLOBAL").upper()
    if want in ("", "GLOBAL"):
        return True
    return want == (theirs or "").upper()


def expire_stale_calls(db, now=None):
    now = int(now or time.time())
    rows = db.execute(
        """
        SELECT id, offer_id, answer_id FROM live_calls
        WHERE ended_at IS NULL AND (
            (accepted_at IS NULL AND created_at < ?)
            OR created_at < ?
        )
        """,
        (now - RING_SECONDS, now - LIVE_MAX_SECONDS),
    ).fetchall()
    stale = []
    for call in rows:
        db.execute("UPDATE live_calls SET ended_at = ? WHERE id = ? AND ended_at IS NULL", (now, call["id"]))
        stale.append(call)
    return stale


def live_occupied_ids(db):
    now = int(time.time())
    busy = set()
    for call in db.execute(
        "SELECT offer_id, answer_id, accepted_at, created_at FROM live_calls WHERE ended_at IS NULL"
    ):
        accepted = call["accepted_at"]
        created = int(call["created_at"] or 0)
        if accepted is not None or created >= now - RING_SECONDS:
            busy.add(call["offer_id"])
            busy.add(call["answer_id"])
    return busy


def live_busy(db, now, extra=()):
    busy = live_occupied_ids(db)
    busy.update(extra)
    for item in db.execute("SELECT user_id FROM live_queue WHERE updated_at >= ?", (now - 20,)):
        busy.add(item["user_id"])
    return busy


def pick_presence(user_id, want_gender, want_country, blocked, busy):
    mine = set(blocked)
    with PRESENCE_LOCK:
        candidates = [item for item in PRESENCE.values() if item.alive and item.user_id != user_id]
    best = None
    best_seen = -1.0
    for item in candidates:
        uid = item.user_id
        if uid in busy or uid in mine:
            continue
        gender = (item.profile.get("gender") or "").strip().lower()
        country = (item.profile.get("country") or "").strip().upper()
        if not live_gender_ok(want_gender, gender):
            continue
        if not live_country_ok(want_country, country):
            continue
        if item.seen >= best_seen:
            best = item
            best_seen = item.seen
    return best


def live_notify_ring(offer_id, answer_id, call_id):
    with PRESENCE_LOCK:
        offer = PRESENCE.get(offer_id)
        answer = PRESENCE.get(answer_id)
    if offer is not None:
        offer.send_text(json.dumps({
            "type": "ringing", "call": call_id, "peer": answer.profile if answer else {},
        }, ensure_ascii=False))
    if answer is not None:
        answer.send_text(json.dumps({
            "type": "incoming", "call": call_id, "peer": offer.profile if offer else {},
        }, ensure_ascii=False))
    return answer is not None


DAILY_REWARDS = (5, 5, 10, 10, 15, 15, 20)


def istanbul_day(offset=0):
    return time.strftime("%Y-%m-%d", time.gmtime(time.time() + 3 * 3600 - offset * 86400))


def ensure_wallet(db, user_id):
    row = db.execute("SELECT * FROM wallet WHERE user_id = ?", (user_id,)).fetchone()
    if row is not None:
        return row
    coins = 120
    streak = 0
    claimed_on = ""
    saved = db.execute("SELECT payload FROM user_state WHERE user_id = ?", (user_id,)).fetchone()
    if saved is not None:
        try:
            payload = json.loads(saved["payload"])
        except (TypeError, json.JSONDecodeError):
            payload = {}
        if isinstance(payload, dict):
            try:
                coins = int(payload.get("coins", 120))
            except (TypeError, ValueError):
                coins = 120
            try:
                streak = int(payload.get("streak", 0))
            except (TypeError, ValueError):
                streak = 0
            claimed_on = day_key(payload.get("claimedOn"))
            if not claimed_on and payload.get("claimedToday"):
                claimed_on = istanbul_day()
    coins = max(0, min(coins, 1_000_000))
    streak = max(0, min(streak, 7))
    db.execute(
        "INSERT INTO wallet (user_id, coins, streak, claimed_on) VALUES (?, ?, ?, ?)",
        (user_id, coins, streak, claimed_on),
    )
    return db.execute("SELECT * FROM wallet WHERE user_id = ?", (user_id,)).fetchone()


def is_club(db, user_id):
    row = db.execute("SELECT club, club_until FROM users WHERE id = ?", (user_id,)).fetchone()
    if not row or not row["club"]:
        return False
    until = 0
    try:
        until = int(row["club_until"] or 0)
    except (KeyError, TypeError, ValueError):
        until = 0
    if until > 0:
        return until > int(time.time())
    return True


def is_host(db, user_id):
    row = db.execute("SELECT host FROM users WHERE id = ?", (user_id,)).fetchone()
    return bool(row and "host" in row.keys() and row["host"])


def is_host_pending(db, user_id):
    row = db.execute("SELECT host_pending FROM users WHERE id = ?", (user_id,)).fetchone()
    return bool(row and "host_pending" in row.keys() and row["host_pending"])


def host_earned_of(row):
    if row is None or "host_earned" not in row.keys():
        return 0
    try:
        return max(0, int(row["host_earned"] or 0))
    except (TypeError, ValueError):
        return 0


def wallet_view(db, user_id):
    row = ensure_wallet(db, user_id)
    today = istanbul_day()
    profiles = db.execute("SELECT COUNT(*) AS n FROM visits WHERE from_id = ?", (user_id,)).fetchone()["n"]
    messages = db.execute("SELECT COUNT(*) AS n FROM messages WHERE sender_id = ?", (user_id,)).fetchone()["n"]
    return {
        "coins": int(row["coins"]),
        "streak": int(row["streak"]),
        "claimedToday": (row["claimed_on"] or "") == today,
        "claimedOn": row["claimed_on"] or "",
        "vip": is_club(db, user_id),
        "host": is_host(db, user_id),
        "hostPending": is_host_pending(db, user_id),
        "hostEarned": host_earned_of(row),
        "tryPerCoin": COIN_TRY,
        "usdPerCoin": coin_usd(),
        "usdTry": usd_try_rate(),
        "profiles_used": int(profiles),
        "messages_used": int(messages),
    }


def claim_daily(db, user_id):
    row = ensure_wallet(db, user_id)
    today = istanbul_day()
    yesterday = istanbul_day(1)
    claimed_on = row["claimed_on"] or ""
    streak = int(row["streak"])
    coins = int(row["coins"])
    if claimed_on == today or streak >= 7:
        view = wallet_view(db, user_id)
        view["reward"] = 0
        return view
    streak = streak + 1 if claimed_on == yesterday else 1
    reward = DAILY_REWARDS[streak - 1]
    updated = db.execute(
        """
        UPDATE wallet
        SET coins = coins + ?, streak = ?, claimed_on = ?
        WHERE user_id = ? AND claimed_on != ?
        """,
        (reward, streak, today, user_id, today),
    )
    view = wallet_view(db, user_id)
    view["reward"] = reward if updated.rowcount == 1 else 0
    return view


SPEND_COSTS = (15, 20)
GIFT_COSTS = {
    "rose": 10,
    "coffee": 25,
    "teddy": 50,
    "surprise": 80,
    "diamond": 150,
    "crown": 300,
    "choco": 20,
    "balloon": 15,
    "star": 100,
}


def spend_delta_ok(delta):
    if delta == 0:
        return True
    if delta < 0 or delta > 2000:
        return False
    possible = {0}
    for _ in range(16):
        grown = set(possible)
        for have in possible:
            for cost in SPEND_COSTS:
                if have + cost <= delta:
                    grown.add(have + cost)
        if delta in grown:
            return True
        if grown == possible:
            return False
        possible = grown
    return False


IAP_PRODUCTS = {
    APP_BUNDLE_ID + ".coins.500": {"coins": 500, "club": False},
    APP_BUNDLE_ID + ".coins.1500": {"coins": 1500, "club": False},
    APP_BUNDLE_ID + ".club.week1000": {"coins": 1000, "club": True},
    APP_BUNDLE_ID + ".club.week2000": {"coins": 2000, "club": True},
}
IAP_BUNDLES = {APP_BUNDLE_ID}
APPLE_ROOT_G3 = b"""-----BEGIN CERTIFICATE-----
MIICQzCCAcmgAwIBAgIILcX8iNLFS5UwCgYIKoZIzj0EAwMwZzEbMBkGA1UEAwwS
QXBwbGUgUm9vdCBDQSAtIEczMSYwJAYDVQQLDB1BcHBsZSBDZXJ0aWZpY2F0aW9u
IEF1dGhvcml0eTETMBEGA1UECgwKQXBwbGUgSW5jLjELMAkGA1UEBhMCVVMwHhcN
MTQwNDMwMTgxOTA2WhcNMzkwNDMwMTgxOTA2WjBnMRswGQYDVQQDDBJBcHBsZSBS
b290IENBIC0gRzMxJjAkBgNVBAsMHUFwcGxlIENlcnRpZmljYXRpb24gQXV0aG9y
aXR5MRMwEQYDVQQKDApBcHBsZSBJbmMuMQswCQYDVQQGEwJVUzB2MBAGByqGSM49
AgEGBSuBBAAiA2IABJjpLz1AcqTtkyJygRMc3RCV8cWjTnHcFBbZDuWmBSp3ZHtf
TjjTuxxEtX/1H7YyYl3J6YRbTzBPEVoA/VhYDKX1DyxNB0cTddqXl5dvMVztK517
IDvYuVTZXpmkOlEKMaNCMEAwHQYDVR0OBBYEFLuw3qFYM4iapIqZ3r6966/ayySr
MA8GA1UdEwEB/wQFMAMBAf8wDgYDVR0PAQH/BAQDAgEGMAoGCCqGSM49BAMDA2gA
MGUCMQCD6cHEFl4aXTQY2e3v9GwOAEZLuN+yRhHFD/3meoyhpmvOwgPUnPWTxnS4
at+qIxUCMG1mihDK1A3UT82NQz60imOlM27jbdoXt2QfyFMm+YhidDkLF1vLUagM
6BgD56KyKA==
-----END CERTIFICATE-----
"""


def _b64url(raw):
    pad = "=" * (-len(raw) % 4)
    return base64.urlsafe_b64decode(raw + pad)


def verify_apple_jws(token):
    try:
        from cryptography import x509
        from cryptography.hazmat.primitives import hashes
        from cryptography.hazmat.primitives.asymmetric import ec, padding
        from cryptography.hazmat.primitives.asymmetric.utils import encode_dss_signature
        from cryptography.hazmat.backends import default_backend
        from cryptography.exceptions import InvalidSignature
    except ImportError:
        return None
    parts = str(token or "").split(".")
    if len(parts) != 3:
        return None
    try:
        header = json.loads(_b64url(parts[0]))
        payload = json.loads(_b64url(parts[1]))
        signature = _b64url(parts[2])
        chain = header.get("x5c") or []
        if not chain:
            return None
        certs = [x509.load_der_x509_certificate(base64.b64decode(item), default_backend()) for item in chain]
        root = x509.load_pem_x509_certificate(APPLE_ROOT_G3, default_backend())
        parents = certs[1:] + [root]
        for child, parent in zip(certs, parents):
            key = parent.public_key()
            try:
                key.verify(child.signature, child.tbs_certificate_bytes, ec.ECDSA(child.signature_hash_algorithm))
            except Exception:
                try:
                    key.verify(
                        child.signature,
                        child.tbs_certificate_bytes,
                        padding.PKCS1v15(),
                        child.signature_hash_algorithm,
                    )
                except Exception:
                    return None
        leaf_key = certs[0].public_key()
        signed = (parts[0] + "." + parts[1]).encode("ascii")
        if len(signature) != 64:
            return None
        der = encode_dss_signature(int.from_bytes(signature[:32], "big"), int.from_bytes(signature[32:], "big"))
        try:
            leaf_key.verify(der, signed, ec.ECDSA(hashes.SHA256()))
        except InvalidSignature:
            return None
    except Exception:
        return None
    if payload.get("bundleId") not in IAP_BUNDLES:
        return None
    if payload.get("productId") not in IAP_PRODUCTS:
        return None
    return payload


def apply_wallet(db, user_id, cleaned):
    row = ensure_wallet(db, user_id)
    coins = int(row["coins"])
    try:
        client_coins = int(cleaned.get("coins", coins))
    except (TypeError, ValueError):
        client_coins = coins
    if not is_host(db, user_id) and 0 <= client_coins < coins and spend_delta_ok(coins - client_coins):
        coins = client_coins
        db.execute("UPDATE wallet SET coins = ? WHERE user_id = ?", (coins, user_id))
    view = wallet_view(db, user_id)
    cleaned["coins"] = view["coins"]
    cleaned["streak"] = view["streak"]
    cleaned["claimedToday"] = view["claimedToday"]
    cleaned["claimedOn"] = view["claimedOn"]
    cleaned["host"] = view["host"]
    cleaned["hostPending"] = view["hostPending"]
    cleaned["hostEarned"] = view["hostEarned"]
    return cleaned


def ice_servers():
    servers = [{"urls": ["stun:stun.l.google.com:19302"]}]
    try:
        with open(TURN_KEY_PATH, "r", encoding="utf-8") as handle:
            secret = handle.read().strip()
    except OSError:
        secret = ""
    if secret and len(secret) <= 80:
        servers.append({
            "urls": [
                f"turn:{PUBLIC_DOMAIN}:3478?transport=udp",
                f"turn:{PUBLIC_DOMAIN}:3478?transport=tcp",
            ],
            "username": TURN_USERNAME,
            "credential": secret,
        })
    return servers


def brief_user(row):
    keys = row.keys()
    return {
        "id": row["id"],
        "name": row["name"],
        "age": int(row["age"] or 0),
        "city": row["city"] or "",
        "country": row["country"] if "country" in keys and row["country"] else "",
        "gender": row["gender"] if "gender" in keys else "",
        "bio": row["bio"] if "bio" in keys and row["bio"] else "",
        "username": username_of(row),
    }


def purge_stories(db):
    cutoff = int(time.time()) - STORY_TTL
    ids = [row["id"] for row in db.execute("SELECT id FROM stories WHERE created_at < ?", (cutoff,))]
    if not ids:
        return
    marks = ",".join("?" * len(ids))
    db.execute("DELETE FROM story_likes WHERE story_id IN (%s)" % marks, ids)
    db.execute("DELETE FROM story_views WHERE story_id IN (%s)" % marks, ids)
    db.execute("DELETE FROM stories WHERE id IN (%s)" % marks, ids)


def new_story_id(db):
    while True:
        value = secrets.token_hex(8)
        if db.execute("SELECT 1 FROM stories WHERE id = ?", (value,)).fetchone() is None:
            return value


def story_key(path, tail=None):
    parts = path.split("/")
    if tail is None:
        if len(parts) != 4:
            return ""
        return peer_id(parts[3])
    if len(parts) != 5 or parts[4] != tail:
        return ""
    return peer_id(parts[3])


def drop_story(db, story_id):
    db.execute("DELETE FROM story_likes WHERE story_id = ?", (story_id,))
    db.execute("DELETE FROM story_views WHERE story_id = ?", (story_id,))
    db.execute("DELETE FROM stories WHERE id = ?", (story_id,))


def peer_id(value):
    text = clip(value, 40).strip()
    if len(text) < 2 or not all(ch.isalnum() or ch in "-_" for ch in text):
        return ""
    return text


def live_peer(db, user_id):
    row = db.execute(
        "SELECT id, name, age, city, country, gender FROM users WHERE id = ?",
        (user_id,),
    ).fetchone()
    if row is None:
        return {"id": user_id, "name": "", "age": 0, "city": "", "country": "", "gender": ""}
    return {
        "id": row["id"],
        "name": row["name"],
        "age": row["age"],
        "city": row["city"],
        "country": row["country"] or "",
        "gender": row["gender"] or "",
    }


class PresenceConn:
    def __init__(self, handler, row, photo=False):
        self.handler = handler
        self.user_id = row["id"]
        keys = row.keys()
        created = 0
        if "created_at" in keys:
            try:
                created = int(row["created_at"] or 0)
            except (TypeError, ValueError):
                created = 0
        self.profile = {
            "id": row["id"],
            "name": row["name"],
            "age": int(row["age"] or 0),
            "gender": row["gender"] if "gender" in keys else "",
            "city": row["city"] or "",
            "country": row["country"] if "country" in keys and row["country"] else "",
            "photo": bool(photo),
            "fresh": bool(created and (time.time() - created) < 7 * 86400),
            "username": username_of(row),
        }
        self.write_lock = threading.Lock()
        self.alive = True
        self.seen = time.time()

    def send_text(self, text):
        return self.send_opcode(1, text.encode("utf-8"))

    def send_opcode(self, opcode, payload):
        if not self.alive:
            return False
        frame = bytearray([0x80 | (opcode & 0x0F)])
        size = len(payload)
        if size < 126:
            frame.append(size)
        elif size < 65536:
            frame.append(126)
            frame.extend(struct.pack("!H", size))
        else:
            frame.append(127)
            frame.extend(struct.pack("!Q", size))
        frame.extend(payload)
        try:
            with self.write_lock:
                self.handler.wfile.write(frame)
                self.handler.wfile.flush()
            return True
        except (ConnectionError, OSError, TimeoutError):
            self.alive = False
            return False

    def close(self):
        self.alive = False
        try:
            self.handler.connection.shutdown(socket.SHUT_RDWR)
        except OSError:
            pass


def country_ranks():
    global COUNTRY_RANKS, COUNTRY_RANKS_AT
    now = time.time()
    if COUNTRY_RANKS and now - COUNTRY_RANKS_AT < 45:
        return COUNTRY_RANKS
    with LOCK, connect() as db:
        rows = db.execute(
            """
            SELECT upper(trim(country)) AS c, COUNT(*) AS n
            FROM users
            WHERE country IS NOT NULL AND length(trim(country)) = 2
            GROUP BY c
            ORDER BY n DESC, c ASC
            """
        ).fetchall()
    ranks = []
    seen = set()
    for row in rows:
        code = (row["c"] or "").strip().upper()
        if len(code) != 2 or not code.isalpha() or code in seen:
            continue
        seen.add(code)
        ranks.append({"code": code, "n": int(row["n"] or 0)})
    COUNTRY_RANKS = ranks
    COUNTRY_RANKS_AT = now
    return ranks


PRESENCE_GRACE = 10


def presence_visible(item):
    if item.alive:
        return True
    left = getattr(item, "left_at", 0)
    return bool(left) and time.time() - left < PRESENCE_GRACE


def presence_snapshot(user_id=None):
    with PRESENCE_LOCK:
        current = [item for item in PRESENCE.values() if presence_visible(item)]
    others = [item.profile for item in current if item.user_id != user_id]
    return {
        "people": others,
        "countries": country_ranks(),
        "online": [item.user_id for item in current],
    }


def presence_broadcast():
    with PRESENCE_LOCK:
        current = list(PRESENCE.values())
    ranks = country_ranks()
    for conn in current:
        if not conn.alive:
            continue
        others = [item.profile for item in current if item.user_id != conn.user_id and presence_visible(item)]
        packed = json.dumps({"type": "active", "people": others, "countries": ranks}, ensure_ascii=False)
        if not conn.send_text(packed):
            presence_drop_conn(conn)


def presence_join(conn):
    with PRESENCE_LOCK:
        old = PRESENCE.get(conn.user_id)
        PRESENCE[conn.user_id] = conn
    if old is not None and old is not conn:
        old.close()
    presence_broadcast()
    presence_inbox(conn)


def presence_inbox(conn):
    with LOCK, connect() as db:
        rows = db.execute(
            """
            SELECT id, sender_id, recipient_id, body, created_at FROM messages
            WHERE sender_id = ? OR recipient_id = ?
            ORDER BY id DESC LIMIT 400
            """,
            (conn.user_id, conn.user_id),
        ).fetchall()
        lang = app_lang(db, conn.user_id)
        peers = []
        seen = set()
        for row in rows:
            peer = row["recipient_id"] if row["sender_id"] == conn.user_id else row["sender_id"]
            if peer not in seen:
                seen.add(peer)
                peers.append(peer)
        names = {}
        if peers:
            marks = ",".join("?" for _ in peers)
            for user in db.execute(
                f"SELECT id, name, age FROM users WHERE id IN ({marks})",
                tuple(peers),
            ):
                names[user["id"]] = user
        i18n = {}
        ids = [row["id"] for row in rows]
        if ids:
            marks = ",".join("?" for _ in ids)
            for item in db.execute(
                f"SELECT message_id, body FROM message_i18n WHERE lang = ? AND message_id IN ({marks})",
                (lang, *ids),
            ):
                i18n[item["message_id"]] = item["body"]
    pending = []
    extra = {}
    need = []
    for row in rows:
        if row["sender_id"] == conn.user_id or row["id"] in i18n:
            continue
        need.append(row)
        if len(need) >= 30:
            break
    for row in need:
        rendered = render_for_lang(row["body"], lang)
        if rendered != row["body"]:
            extra[row["id"]] = rendered
            pending.append((row["id"], lang, rendered))
    threads = {}
    for row in reversed(rows):
        peer = row["recipient_id"] if row["sender_id"] == conn.user_id else row["sender_id"]
        mine = row["sender_id"] == conn.user_id
        text = row["body"]
        original = ""
        if not mine:
            cached = extra.get(row["id"]) or i18n.get(row["id"])
            if cached and cached != row["body"]:
                original = row["body"]
                text = cached
        item = {
            "id": str(row["id"]),
            "mine": mine,
            "text": text,
            "at": row["created_at"],
        }
        if original:
            item["original"] = original
        threads.setdefault(peer, []).append(item)
    if pending:
        with LOCK, connect() as db:
            db.executemany(
                "INSERT OR REPLACE INTO message_i18n (message_id, lang, body) VALUES (?, ?, ?)",
                pending,
            )
    payload = []
    for peer in peers:
        info = names.get(peer)
        payload.append({
            "id": peer,
            "title": info["name"] if info else "",
            "age": int(info["age"]) if info else 0,
            "messages": threads.get(peer, [])[-80:],
        })
    conn.send_text(json.dumps({"type": "inbox", "threads": payload}, ensure_ascii=False))


def presence_expire(conn):
    removed = False
    with PRESENCE_LOCK:
        if PRESENCE.get(conn.user_id) is conn and not conn.alive:
            del PRESENCE[conn.user_id]
            removed = True
    if removed:
        presence_broadcast()


def presence_send(user_id, payload):
    blob = json.dumps(payload, ensure_ascii=False)
    with PRESENCE_LOCK:
        conn = PRESENCE.get(user_id)
    if conn is not None and conn.alive:
        conn.send_text(blob)


def push_wallet(user_id, extra=None):
    with LOCK, connect() as db:
        view = wallet_view(db, user_id)
    payload = {"type": "wallet"}
    payload.update(view)
    if extra:
        payload.update(extra)
    presence_send(user_id, payload)


def presence_leave(conn):
    with PRESENCE_LOCK:
        current = PRESENCE.get(conn.user_id) is conn
    conn.alive = False
    if current and not getattr(conn, "left_at", 0):
        conn.left_at = time.time()
        timer = threading.Timer(PRESENCE_GRACE + 0.5, presence_expire, (conn,))
        timer.daemon = True
        timer.start()


def presence_drop(user_id):
    with PRESENCE_LOCK:
        conn = PRESENCE.pop(user_id, None)
    if conn is not None:
        conn.close()
        presence_broadcast()


def presence_drop_conn(conn):
    conn.close()
    presence_leave(conn)


def presence_sweep():
    while True:
        time.sleep(15)
        now = time.time()
        with PRESENCE_LOCK:
            current = list(PRESENCE.values())
        for conn in current:
            if now - conn.seen > 180:
                presence_drop_conn(conn)
                continue
            if not conn.send_opcode(9, b""):
                presence_drop_conn(conn)
        with LOCK, connect() as db:
            stale = expire_stale_calls(db, int(now))
        for call in stale:
            with PRESENCE_LOCK:
                offer = PRESENCE.get(call["offer_id"])
                answer = PRESENCE.get(call["answer_id"])
            packed = json.dumps({"type": "rejected", "call": call["id"]})
            if offer is not None:
                offer.send_text(packed)
            if answer is not None:
                answer.send_text(packed)


def live_match(db, call, user_id):
    other = call["answer_id"] if call["offer_id"] == user_id else call["offer_id"]
    role = "offer" if call["offer_id"] == user_id else "answer"
    return {
        "status": "matched",
        "callId": call["id"],
        "role": role,
        "peer": live_peer(db, other),
        "ice": ice_servers(),
    }


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        return

    def client_ip(self):
        peer = self.client_address[0]
        if peer in ("127.0.0.1", "::1"):
            forwarded = (self.headers.get("X-Real-IP") or "").strip()
            if forwarded and len(forwarded) <= 64 and " " not in forwarded:
                return forwarded
        return peer

    def do_OPTIONS(self):
        self._send(204, b"", "text/plain")

    def do_HEAD(self):
        path = self.path.split("?", 1)[0]
        if path == "/":
            self._send(200, b"", "text/html; charset=utf-8", length=len(PAGE.encode("utf-8")))
            return
        if path == "/v1/health":
            body = json.dumps({"ok": True, "service": "chatapp"}).encode("utf-8")
            self._send(200, b"", "application/json; charset=utf-8", length=len(body))
            return
        self._send(404, b"", "application/json; charset=utf-8", length=0)

    def do_GET(self):
        path = self.path.split("?", 1)[0]
        if path == "/v1/ws":
            self._ws()
            return
        if path.startswith("/v1/live/"):
            self._live_get(path)
            return
        if path in ("/adminpanel", "/adminpanel/"):
            self._admin_file("index.html", "text/html; charset=utf-8")
            return
        if path == "/adminpanel/app.js":
            self._admin_file("app.js", "application/javascript; charset=utf-8")
            return
        if path == "/v1/admin":
            self._redirect("/adminpanel/")
            return
        photo = (
            path == "/v1/me/photo"
            or path == "/v1/presence"
            or (path.startswith("/v1/people/") and path.endswith("/photo"))
            or (path.startswith("/v1/stories/") and path.endswith("/photo"))
        )
        admin = path.startswith("/v1/admin")
        if not photo and not admin and limited(self.client_ip(), "read", 60, 60):
            self._json(429, {"error": "auth_rate"})
            return
        if path == "/":
            self._send(200, PAGE.encode("utf-8"), "text/html; charset=utf-8")
            return
        if path == "/v1/health":
            self._json(200, {"ok": True, "service": "chatapp"})
            return
        if path == "/v1/me":
            self._me()
            return
        if path == "/v1/me/photo":
            self._photo_get()
            return
        if path.startswith("/v1/people/") and path.endswith("/photo"):
            self._people_photo(path)
            return
        if path == "/v1/state":
            self._state_get()
            return
        if path == "/v1/presence":
            self._presence_get()
            return
        if path == "/v1/likes":
            self._likes_get()
            return
        if path == "/v1/visits":
            self._visits_get()
            return
        if path == "/v1/admin/reports":
            self._admin_reports()
            return
        if path == "/v1/admin/panel":
            self._admin_panel()
            return
        if path == "/v1/stories":
            self._stories_get()
            return
        if path.startswith("/v1/stories/") and path.endswith("/photo"):
            self._story_photo(path)
            return
        self._json(404, {"error": "not_found"})

    def do_POST(self):
        path = self.path.split("?", 1)[0]
        if path.startswith("/v1/live/"):
            self._live_post(path)
            return
        if path == "/v1/auth/register":
            self._register()
            return
        if path == "/v1/auth/login":
            self._login()
            return
        if path == "/v1/auth/logout":
            self._logout()
            return
        if path == "/v1/translate":
            self._translate()
            return
        if path == "/v1/state":
            self._state_put()
            return
        if path == "/v1/reports":
            self._report_post()
            return
        if path == "/v1/clientlog":
            self._clientlog_post()
            return
        if path == "/v1/daily":
            self._daily()
            return
        if path == "/v1/likes":
            self._likes_post()
            return
        if path == "/v1/visits":
            self._visits_post()
            return
        if path == "/v1/club":
            self._club_post()
            return
        if path == "/v1/iap/apple":
            self._iap_apple()
            return
        if path == "/v1/host":
            self._host_post()
            return
        if path == "/v1/admin/ban":
            self._admin_ban()
            return
        if path == "/v1/admin/host":
            self._admin_host()
            return
        if path == "/v1/stories":
            self._story_post()
            return
        if path.startswith("/v1/stories/") and path.endswith("/like"):
            self._story_like(path)
            return
        if path.startswith("/v1/stories/") and path.endswith("/view"):
            self._story_view(path)
            return
        self._json(404, {"error": "not_found"})

    def do_PUT(self):
        path = self.path.split("?", 1)[0]
        if path == "/v1/me/photo":
            self._photo_put()
            return
        if path == "/v1/me":
            self._me_put()
            return
        self._json(404, {"error": "not_found"})

    def do_DELETE(self):
        if self.path.split("?", 1)[0] == "/v1/me":
            self._delete()
            return
        self._json(404, {"error": "not_found"})

    def _state_get(self):
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            saved = db.execute("SELECT payload FROM user_state WHERE user_id = ?", (row["id"],)).fetchone()
            view = wallet_view(db, row["id"])
        if saved is None:
            self._json(200, {"state": None, "wallet": view})
            return
        try:
            payload = json.loads(saved["payload"])
        except json.JSONDecodeError:
            payload = None
        if isinstance(payload, dict):
            payload.update(view)
        self._json(200, {"state": payload, "wallet": view})

    def _presence_get(self):
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
        if row is None:
            self._json(401, {"error": "unauthorized"})
            return
        snap = presence_snapshot(row["id"])
        self._json(200, {"type": "active", "people": snap["people"], "countries": snap["countries"]})

    def _state_put(self):
        if limited(self.client_ip(), "state", 40, 60):
            self._json(429, {"error": "auth_rate"})
            return
        data = self._body(65536)
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        cleaned = clean_state(data.get("state", data))
        if cleaned is None:
            self._json(400, {"error": "auth_fields"})
            return
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            cleaned["vip"] = is_club(db, row["id"])
            cleaned["host"] = is_host(db, row["id"])
            cleaned["hostPending"] = is_host_pending(db, row["id"])
            cleaned = apply_wallet(db, row["id"], cleaned)
            payload = json.dumps(cleaned, ensure_ascii=False, separators=(",", ":"))
            db.execute(
                """
                INSERT INTO user_state (user_id, payload, updated_at) VALUES (?, ?, ?)
                ON CONFLICT(user_id) DO UPDATE SET payload = excluded.payload, updated_at = excluded.updated_at
                """,
                (row["id"], payload, int(time.time())),
            )
            view = wallet_view(db, row["id"])
        self._json(200, {"ok": True, "wallet": view})

    def _clientlog_post(self):
        if limited(self.client_ip(), "clientlog", 12, 60):
            self._json(429, {"error": "auth_rate"})
            return
        data = self._body(98304)
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        text = str(data.get("log", ""))[-80000:]
        platform = re.sub(r"[^a-z]", "", str(data.get("platform", "app")).lower())[:12] or "app"
        if not text.strip():
            self._json(200, {"ok": True})
            return
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
        if row is None:
            self._json(401, {"error": "unauthorized"})
            return
        folder = os.path.join(os.path.dirname(DB_PATH), "clientlogs")
        os.makedirs(folder, mode=0o700, exist_ok=True)
        path = os.path.join(folder, "%s-%s.log" % (platform, row["id"]))
        try:
            if os.path.exists(path) and os.path.getsize(path) > 400000:
                os.remove(path)
            with open(path, "a", encoding="utf-8") as handle:
                handle.write("\n==== %s ====\n%s\n" % (time.strftime("%Y-%m-%d %H:%M:%S"), text))
            os.chmod(path, 0o600)
        except OSError:
            self._json(500, {"error": "server"})
            return
        self._json(200, {"ok": True})

    def _report_post(self):
        if limited(self.client_ip(), "report", 8, 60):
            self._json(429, {"error": "auth_rate"})
            return
        data = self._body()
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        target = clip(data.get("target"), 40).strip()
        name = clip(data.get("name"), 40).strip()
        reason = str(data.get("reason", ""))
        if not target or target == "support" or reason not in REPORT_REASONS:
            self._json(400, {"error": "auth_fields"})
            return
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            db.execute(
                """
                INSERT INTO moderation_reports (reporter_id, target_id, target_name, reason, created_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                (row["id"], target, name or target, reason, int(time.time())),
            )
            add_admin_event(
                db,
                "report",
                row["id"],
                "%s → %s (%s)" % (REPORT_LABELS.get(reason, reason), name or target, target),
            )
        self._json(200, {"ok": True})

    def _likes_get(self):
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            received = db.execute("SELECT COUNT(*) AS n FROM likes WHERE to_id = ?", (row["id"],)).fetchone()["n"]
            liked = [item["to_id"] for item in db.execute("SELECT to_id FROM likes WHERE from_id = ?", (row["id"],))]
            club = is_club(db, row["id"])
            people = []
            if club:
                people = [
                    brief_user(item)
                    for item in db.execute(
                        """
                        SELECT u.id, u.name, u.age, u.city, u.country, u.gender, u.bio
                        FROM likes l JOIN users u ON u.id = l.from_id
                        WHERE l.to_id = ?
                        ORDER BY l.created_at DESC
                        LIMIT 50
                        """,
                        (row["id"],),
                    )
                ]
        self._json(200, {"received": received, "liked": liked, "people": people})

    def _likes_post(self):
        if limited(self.client_ip(), "like", 40, 60):
            self._json(429, {"error": "auth_rate"})
            return
        data = self._body()
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        to_id = clip(data.get("to"), 40).strip()
        if len(to_id) < 2 or not all(ch.isalnum() or ch in "-_" for ch in to_id):
            self._json(400, {"error": "auth_fields"})
            return
        notify = None
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            if to_id == row["id"]:
                self._json(400, {"error": "auth_fields"})
                return
            if db.execute("SELECT 1 FROM users WHERE id = ?", (to_id,)).fetchone() is None:
                self._json(404, {"error": "not_found"})
                return
            existing = db.execute(
                "SELECT 1 FROM likes WHERE from_id = ? AND to_id = ?",
                (row["id"], to_id),
            ).fetchone()
            if existing:
                db.execute("DELETE FROM likes WHERE from_id = ? AND to_id = ?", (row["id"], to_id))
                liked = False
            else:
                db.execute(
                    "INSERT INTO likes (from_id, to_id, created_at) VALUES (?, ?, ?)",
                    (row["id"], to_id, int(time.time())),
                )
                liked = True
                count = db.execute("SELECT COUNT(*) AS n FROM likes WHERE to_id = ?", (to_id,)).fetchone()["n"]
                notify = (to_id, brief_user(row), count)
        if notify is not None:
            peer_id, profile, count = notify
            with PRESENCE_LOCK:
                other = PRESENCE.get(peer_id)
            if other is not None:
                other.send_text(json.dumps({"type": "liked", "from": profile, "count": count}, ensure_ascii=False))
        self._json(200, {"liked": liked, "to": to_id})

    def _visits_get(self):
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            received = db.execute("SELECT COUNT(*) AS n FROM visits WHERE to_id = ?", (row["id"],)).fetchone()["n"]
            visited = [item["to_id"] for item in db.execute("SELECT to_id FROM visits WHERE from_id = ?", (row["id"],))]
            used = len(visited)
            messages = db.execute("SELECT COUNT(*) AS n FROM messages WHERE sender_id = ?", (row["id"],)).fetchone()["n"]
            people = [
                brief_user(item)
                for item in db.execute(
                    """
                    SELECT u.id, u.name, u.age, u.city, u.country, u.gender, u.bio
                    FROM visits v JOIN users u ON u.id = v.from_id
                    WHERE v.to_id = ?
                    ORDER BY v.created_at DESC
                    LIMIT 50
                    """,
                    (row["id"],),
                )
            ]
        self._json(
            200,
            {
                "received": received,
                "visited": visited,
                "people": people,
                "profiles_used": used,
                "messages_used": int(messages),
            },
        )

    def _visits_post(self):
        if limited(self.client_ip(), "visit", 40, 60):
            self._json(429, {"error": "auth_rate"})
            return
        data = self._body()
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        to_id = peer_id(data.get("to"))
        if not to_id:
            self._json(400, {"error": "auth_fields"})
            return
        notify = None
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            if to_id == row["id"]:
                self._json(400, {"error": "auth_fields"})
                return
            target = db.execute("SELECT * FROM users WHERE id = ?", (to_id,)).fetchone()
            if target is None:
                self._json(404, {"error": "not_found"})
                return
            existing = db.execute(
                "SELECT 1 FROM visits WHERE from_id = ? AND to_id = ?",
                (row["id"], to_id),
            ).fetchone()
            used = db.execute("SELECT COUNT(*) AS n FROM visits WHERE from_id = ?", (row["id"],)).fetchone()["n"]
            club = is_club(db, row["id"])
            if existing is None and not club and used >= FREE_PROFILES:
                self._json(403, {"error": "club_profiles", "used": used, "max": FREE_PROFILES})
                return
            now = int(time.time())
            if existing:
                db.execute(
                    "UPDATE visits SET created_at = ? WHERE from_id = ? AND to_id = ?",
                    (now, row["id"], to_id),
                )
            else:
                db.execute(
                    "INSERT INTO visits (from_id, to_id, created_at) VALUES (?, ?, ?)",
                    (row["id"], to_id, now),
                )
                used += 1
            count = db.execute("SELECT COUNT(*) AS n FROM visits WHERE to_id = ?", (to_id,)).fetchone()["n"]
            notify = (to_id, brief_user(row), count)
            profile = brief_user(target)
        if notify is not None:
            peer, viewer, count = notify
            with PRESENCE_LOCK:
                other = PRESENCE.get(peer)
            if other is not None:
                other.send_text(json.dumps({"type": "visit", "from": viewer, "count": count}, ensure_ascii=False))
        self._json(200, {"ok": True, "to": to_id, "used": used, "profile": profile})

    def _club_post(self):
        self._json(403, {"error": "iap_required"})

    def _iap_apple(self):
        if limited(self.client_ip(), "iap", 20, 60):
            self._json(429, {"error": "auth_rate"})
            return
        data = self._body(64 * 1024)
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        signed = clip(data.get("transaction", ""), 16_000)
        payload = verify_apple_jws(signed)
        if payload is None:
            self._json(400, {"error": "iap_invalid"})
            return
        product_id = str(payload.get("productId") or "")
        grant = IAP_PRODUCTS.get(product_id)
        if grant is None:
            self._json(400, {"error": "iap_product"})
            return
        if payload.get("revocationDate"):
            self._json(400, {"error": "iap_revoked"})
            return
        tx_id = str(payload.get("transactionId") or "")
        original = str(payload.get("originalTransactionId") or tx_id)
        if not tx_id:
            self._json(400, {"error": "iap_invalid"})
            return
        expires = 0
        try:
            expires = int(payload.get("expiresDate") or 0) // 1000
        except (TypeError, ValueError):
            expires = 0
        now = int(time.time())
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            seen = db.execute("SELECT user_id FROM iap_apple WHERE transaction_id = ?", (tx_id,)).fetchone()
            if seen is not None:
                view = wallet_view(db, row["id"])
                self._json(200, {"ok": True, "duplicate": True, "wallet": view})
                return
            ensure_wallet(db, row["id"])
            coins = int(grant["coins"])
            if coins:
                db.execute("UPDATE wallet SET coins = coins + ? WHERE user_id = ?", (coins, row["id"]))
            if grant["club"]:
                until = expires if expires > now else now + 8 * 24 * 3600
                db.execute(
                    "UPDATE users SET club = 1, club_until = MAX(club_until, ?) WHERE id = ?",
                    (until, row["id"]),
                )
            db.execute(
                """
                INSERT INTO iap_apple (transaction_id, original_id, user_id, product_id, coins, club, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                (tx_id, original, row["id"], product_id, coins, 1 if grant["club"] else 0, now),
            )
            view = wallet_view(db, row["id"])
        self._json(200, {"ok": True, "duplicate": False, "wallet": view})

    def _host_post(self):
        if limited(self.client_ip(), "host", 8, 60):
            self._json(429, {"error": "auth_rate"})
            return
        data = self._body()
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        on = bool(data.get("on"))
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            approved = is_host(db, row["id"])
            pending = is_host_pending(db, row["id"])
            if on:
                if not approved and not pending:
                    gender = ((row["gender"] if "gender" in row.keys() else "") or "").strip().lower()
                    if gender != "women":
                        self._json(403, {"error": "host_women"})
                        return
                    db.execute(
                        "UPDATE users SET host = 0, host_pending = 1, host_applied_at = ? WHERE id = ?",
                        (int(time.time()), row["id"]),
                    )
                    add_admin_event(db, "host_apply", row["id"], row["name"] or "")
            elif pending and not approved:
                db.execute(
                    "UPDATE users SET host_pending = 0 WHERE id = ?",
                    (row["id"],),
                )
                add_admin_event(db, "host_cancel", row["id"], row["name"] or "")
            view = wallet_view(db, row["id"])
        self._json(200, {"ok": True, "host": view["host"], "hostPending": view["hostPending"], "wallet": view})

    def _admin_reports(self):
        if not admin_key_ok(self.headers.get("X-Admin-Key")):
            self._json(401, {"error": "unauthorized"})
            return
        with LOCK, connect() as db:
            rows = db.execute(
                """
                SELECT id, reporter_id, target_id, target_name, reason, created_at
                FROM moderation_reports ORDER BY id DESC LIMIT 200
                """
            ).fetchall()
        self._json(200, {"reports": [dict(row) for row in rows]})

    def _admin_panel(self):
        if not admin_key_ok(self.headers.get("X-Admin-Key")):
            self._json(401, {"error": "unauthorized"})
            return
        with LOCK, connect() as db:
            events = db.execute(
                """
                SELECT e.id, e.kind, e.user_id, e.detail, e.created_at,
                       u.name AS user_name, u.username, u.email
                FROM admin_events e
                LEFT JOIN users u ON u.id = e.user_id
                ORDER BY e.id DESC LIMIT 300
                """
            ).fetchall()
            users = db.execute(
                """
                SELECT id, email, name, username, city, country, age, gender,
                       created_at, banned, club, host, host_pending, host_applied_at
                FROM users ORDER BY created_at DESC LIMIT 500
                """
            ).fetchall()
            reports = db.execute(
                """
                SELECT r.id, r.reporter_id, r.target_id, r.target_name, r.reason, r.created_at,
                       ru.name AS reporter_name, ru.username AS reporter_username
                FROM moderation_reports r
                LEFT JOIN users ru ON ru.id = r.reporter_id
                ORDER BY r.id DESC LIMIT 200
                """
            ).fetchall()
        snap = presence_snapshot()
        self._json(
            200,
            {
                "events": [dict(row) for row in events],
                "users": [dict(row) for row in users],
                "reports": [dict(row) for row in reports],
                "online": snap["online"],
            },
        )

    def _admin_ban(self):
        if not admin_key_ok(self.headers.get("X-Admin-Key")):
            self._json(401, {"error": "unauthorized"})
            return
        data = self._body()
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        user_id = clip(data.get("id"), 40).strip()
        on = bool(data.get("on"))
        if len(user_id) < 2:
            self._json(400, {"error": "auth_fields"})
            return
        with LOCK, connect() as db:
            row = db.execute("SELECT id, name FROM users WHERE id = ?", (user_id,)).fetchone()
            if row is None:
                self._json(404, {"error": "not_found"})
                return
            db.execute("UPDATE users SET banned = ? WHERE id = ?", (1 if on else 0, user_id))
            if on:
                kick_user(db, user_id)
            add_admin_event(db, "ban" if on else "unban", user_id, row["name"] or "")
        if on:
            presence_drop(user_id)
            wake_signals()
        self._json(200, {"ok": True, "banned": on})

    def _admin_host(self):
        if not admin_key_ok(self.headers.get("X-Admin-Key")):
            self._json(401, {"error": "unauthorized"})
            return
        data = self._body()
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        user_id = clip(data.get("id"), 40).strip()
        on = bool(data.get("on"))
        if len(user_id) < 2:
            self._json(400, {"error": "auth_fields"})
            return
        with LOCK, connect() as db:
            row = db.execute("SELECT id, name, host, host_pending FROM users WHERE id = ?", (user_id,)).fetchone()
            if row is None:
                self._json(404, {"error": "not_found"})
                return
            if on:
                db.execute(
                    "UPDATE users SET host = 1, host_pending = 0 WHERE id = ?",
                    (user_id,),
                )
                add_admin_event(db, "host_approve", user_id, row["name"] or "")
            else:
                was = bool(row["host"]) if "host" in row.keys() else False
                db.execute(
                    "UPDATE users SET host = 0, host_pending = 0 WHERE id = ?",
                    (user_id,),
                )
                add_admin_event(db, "host_revoke" if was else "host_reject", user_id, row["name"] or "")
        self._json(200, {"ok": True, "host": on})

    def _admin_file(self, name, content_type):
        path = os.path.join(ADMIN_DIR, name)
        if os.path.commonpath([os.path.abspath(path), os.path.abspath(ADMIN_DIR)]) != os.path.abspath(ADMIN_DIR):
            self._json(404, {"error": "not_found"})
            return
        try:
            with open(path, "rb") as handle:
                body = handle.read()
        except OSError:
            self._json(404, {"error": "not_found"})
            return
        self._send(200, body, content_type)

    def _redirect(self, url):
        self.send_response(302)
        self.send_header("Location", url)
        self.send_header("Cache-Control", "no-store")
        self.end_headers()

    def _people_photo(self, path):
        parts = path.split("/")
        if len(parts) != 5:
            self._json(404, {"error": "not_found"})
            return
        user_id = clip(parts[3], 40).strip()
        if len(user_id) < 2 or not all(ch.isalnum() or ch in "-_" for ch in user_id):
            self._json(400, {"error": "auth_fields"})
            return
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            saved = db.execute("SELECT image FROM user_photo WHERE user_id = ?", (user_id,)).fetchone()
        if saved is None or not saved["image"]:
            self._json(404, {"error": "not_found"})
            return
        self._send(200, bytes(saved["image"]), "image/jpeg")

    def _photo_get(self):
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            saved = db.execute("SELECT image FROM user_photo WHERE user_id = ?", (row["id"],)).fetchone()
        if saved is None or not saved["image"]:
            self._json(404, {"error": "not_found"})
            return
        self._send(200, bytes(saved["image"]), "image/jpeg")

    def _photo_put(self):
        if limited(self.client_ip(), "photo", 6, 60):
            self._json(429, {"error": "auth_rate"})
            return
        raw = self._raw(350_000, "image/jpeg")
        if raw is None or not raw.startswith(b"\xff\xd8\xff"):
            self._json(400, {"error": "auth_fields"})
            return
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            db.execute(
                """
                INSERT INTO user_photo (user_id, image, updated_at) VALUES (?, ?, ?)
                ON CONFLICT(user_id) DO UPDATE SET image = excluded.image, updated_at = excluded.updated_at
                """,
                (row["id"], raw, int(time.time())),
            )
            user_id = row["id"]
        with PRESENCE_LOCK:
            conn = PRESENCE.get(user_id)
            if conn is not None:
                conn.profile["photo"] = True
        presence_broadcast()
        self._json(200, {"ok": True})

    def _stories_get(self):
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            purge_stories(db)
            cutoff = int(time.time()) - STORY_TTL
            items = db.execute(
                """
                SELECT s.id, s.user_id, s.created_at, u.name,
                       (SELECT COUNT(*) FROM story_likes WHERE story_id = s.id) AS likes,
                       EXISTS(SELECT 1 FROM story_likes WHERE story_id = s.id AND user_id = ?) AS liked,
                       EXISTS(SELECT 1 FROM story_views WHERE story_id = s.id AND user_id = ?) AS seen
                FROM stories s
                JOIN users u ON u.id = s.user_id
                WHERE s.created_at >= ? AND IFNULL(u.banned, 0) = 0
                ORDER BY s.created_at ASC
                LIMIT 200
                """,
                (row["id"], row["id"], cutoff),
            ).fetchall()
            me = row["id"]
        stories = [
            {
                "id": item["id"],
                "userId": item["user_id"],
                "name": item["name"],
                "createdAt": int(item["created_at"] or 0),
                "likes": int(item["likes"] or 0),
                "liked": bool(item["liked"]),
                "seen": bool(item["seen"]) or item["user_id"] == me,
                "mine": item["user_id"] == me,
            }
            for item in items
        ]
        self._json(200, {"stories": stories})

    def _story_photo(self, path):
        sid = story_key(path, "photo")
        if not sid:
            self._json(404, {"error": "not_found"})
            return
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            saved = db.execute(
                "SELECT image, created_at FROM stories WHERE id = ?",
                (sid,),
            ).fetchone()
        if saved is None or not saved["image"]:
            self._json(404, {"error": "not_found"})
            return
        if int(saved["created_at"] or 0) < int(time.time()) - STORY_TTL:
            self._json(404, {"error": "not_found"})
            return
        self._send(200, bytes(saved["image"]), "image/jpeg")

    def _story_post(self):
        if limited(self.client_ip(), "story", 6, 60):
            self._json(429, {"error": "auth_rate"})
            return
        raw = self._raw(STORY_BYTES, "image/jpeg")
        if raw is None or not raw.startswith(b"\xff\xd8\xff"):
            self._json(400, {"error": "auth_fields"})
            return
        now = int(time.time())
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            purge_stories(db)
            sid = new_story_id(db)
            db.execute(
                "INSERT INTO stories (id, user_id, image, created_at) VALUES (?, ?, ?, ?)",
                (sid, row["id"], raw, now),
            )
            extra = db.execute(
                "SELECT id FROM stories WHERE user_id = ? ORDER BY created_at DESC",
                (row["id"],),
            ).fetchall()
            for item in extra[STORY_CAP:]:
                drop_story(db, item["id"])
        self._json(200, {"ok": True, "id": sid, "createdAt": now})

    def _story_like(self, path):
        if limited(self.client_ip(), "story_like", 40, 60):
            self._json(429, {"error": "auth_rate"})
            return
        sid = story_key(path, "like")
        if not sid:
            self._json(404, {"error": "not_found"})
            return
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            story = db.execute(
                "SELECT id, created_at FROM stories WHERE id = ?",
                (sid,),
            ).fetchone()
            if story is None or int(story["created_at"] or 0) < int(time.time()) - STORY_TTL:
                self._json(404, {"error": "not_found"})
                return
            existing = db.execute(
                "SELECT 1 FROM story_likes WHERE story_id = ? AND user_id = ?",
                (sid, row["id"]),
            ).fetchone()
            if existing:
                db.execute(
                    "DELETE FROM story_likes WHERE story_id = ? AND user_id = ?",
                    (sid, row["id"]),
                )
                liked = False
            else:
                db.execute(
                    "INSERT INTO story_likes (story_id, user_id, created_at) VALUES (?, ?, ?)",
                    (sid, row["id"], int(time.time())),
                )
                liked = True
            count = db.execute(
                "SELECT COUNT(*) AS n FROM story_likes WHERE story_id = ?",
                (sid,),
            ).fetchone()["n"]
        self._json(200, {"liked": liked, "likes": int(count), "id": sid})

    def _story_view(self, path):
        sid = story_key(path, "view")
        if not sid:
            self._json(404, {"error": "not_found"})
            return
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            story = db.execute(
                "SELECT id, created_at FROM stories WHERE id = ?",
                (sid,),
            ).fetchone()
            if story is None or int(story["created_at"] or 0) < int(time.time()) - STORY_TTL:
                self._json(404, {"error": "not_found"})
                return
            db.execute(
                """
                INSERT OR IGNORE INTO story_views (story_id, user_id, created_at)
                VALUES (?, ?, ?)
                """,
                (sid, row["id"], int(time.time())),
            )
        self._json(200, {"ok": True})

    def _raw(self, limit, content_type):
        ctype = (self.headers.get("Content-Type") or "").split(";", 1)[0].strip().lower()
        if ctype != content_type:
            return None
        try:
            length = int(self.headers.get("Content-Length", "0") or "0")
        except ValueError:
            return None
        if length < 32 or length > limit:
            return None
        raw = self.rfile.read(length)
        return raw if len(raw) == length else None

    def _body(self, limit=4096):
        ctype = (self.headers.get("Content-Type") or "").lower()
        if "application/json" not in ctype:
            return None
        try:
            length = int(self.headers.get("Content-Length", "0") or "0")
        except ValueError:
            return None
        if length < 0 or length > limit:
            return None
        raw = self.rfile.read(length) if length else b""
        try:
            data = json.loads(raw.decode("utf-8") or "{}")
        except (UnicodeDecodeError, json.JSONDecodeError):
            return None
        return data if isinstance(data, dict) else None

    def _register(self):
        if limited(self.client_ip(), "auth", 8, 600):
            self._json(429, {"error": "auth_rate"})
            return
        data = self._body()
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        name = str(data.get("name", "")).strip()
        email = str(data.get("email", "")).strip().lower()
        password = str(data.get("password", ""))
        country = str(data.get("country", "")).strip().upper()
        city = str(data.get("city", "")).strip()
        gender = str(data.get("gender", "")).strip()
        try:
            age = int(data.get("age", 0))
        except (TypeError, ValueError):
            age = 0
        if not 2 <= len(name) <= 40:
            self._json(400, {"error": "auth_name_len"})
            return
        if not valid_email(email) or not strong_password(password):
            self._json(400, {"error": "auth_account"})
            return
        placed = profile_place(country, city)
        if placed is None:
            self._json(400, {"error": "auth_need_place"})
            return
        country, city = placed
        bio = clip(data.get("bio", ""), 280).strip()
        if gender not in ("women", "men", "other"):
            self._json(400, {"error": "auth_need_gender"})
            return
        if age < 18 or age > 99:
            self._json(400, {"error": "auth_age_min"})
            return
        salt = secrets.token_hex(16)
        digest = hash_password(password, salt)
        with LOCK, connect() as db:
            if db.execute("SELECT 1 FROM users WHERE email = ?", (email,)).fetchone():
                self._json(409, {"error": "auth_taken"})
                return
            user_id = new_id(db)
            handle = unique_username(db, name, user_id)
            db.execute(
                """
                INSERT INTO users (id, email, name, username, country, city, age, gender, bio, pass_hash, pass_salt, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (user_id, email, name, handle, country, city, age, gender, bio, digest, salt, int(time.time())),
            )
            token = issue(db, user_id)
            ensure_wallet(db, user_id)
            add_admin_event(db, "register", user_id, "%s · %s · @%s" % (name, email, handle))
            row = db.execute("SELECT * FROM users WHERE id = ?", (user_id,)).fetchone()
        self._json(200, {"token": token, "user": public_user(row)})

    def _login(self):
        ip = self.client_ip()
        if limited(ip, "auth", 8, 600):
            self._json(429, {"error": "auth_rate"})
            return
        data = self._body()
        if data is None:
            self._json(400, {"error": "auth_bad"})
            return
        email = str(data.get("email", "")).strip().lower()
        password = str(data.get("password", ""))
        if len(email) > 120 or len(password) > 128:
            self._json(401, {"error": "auth_bad"})
            return
        with LOCK, connect() as db:
            if guard_locked(db, email, ip):
                self._json(429, {"error": "auth_locked"})
                return
            row = db.execute("SELECT * FROM users WHERE email = ?", (email,)).fetchone()
            if not password_matches(password, row):
                mark_fail(db, email, ip)
                self._json(401, {"error": "auth_bad"})
                return
            if user_banned(row):
                self._json(403, {"error": "auth_banned"})
                return
            mark_ok(db, email, ip)
            token = issue(db, row["id"])
            add_admin_event(db, "login", row["id"], email)
        presence_drop(row["id"])
        self._json(200, {"token": token, "user": public_user(row)})

    def _logout(self):
        header = self.headers.get("Authorization")
        user_id = None
        with LOCK, connect() as db:
            row = user_from_token(db, header)
            if row is not None:
                user_id = row["id"]
                add_admin_event(db, "logout", row["id"], row["name"] or "")
                db.execute("DELETE FROM sessions WHERE token_hash = ?", (row["th"],))
        if user_id:
            presence_drop(user_id)
        self._json(200, {"ok": True})

    def _me(self):
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
        if row is None:
            self._json(401, {"error": "unauthorized"})
            return
        self._json(200, {"user": public_user(row)})

    def _me_put(self):
        if limited(self.client_ip(), "profile", 20, 60):
            self._json(429, {"error": "auth_rate"})
            return
        data = self._body()
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            country = row["country"] if "country" in row.keys() else ""
            city = row["city"] or ""
            bio = row["bio"] if "bio" in row.keys() else ""
            handle = username_of(row)
            if "country" in data or "city" in data:
                placed = profile_place(data.get("country", country), data.get("city", city))
                if placed is None:
                    self._json(400, {"error": "auth_need_place"})
                    return
                country, city = placed
            if "bio" in data:
                bio = clip(data.get("bio", ""), 280).strip()
            if "username" in data:
                handle = normalize_username(data.get("username", ""))
                if not valid_username(handle):
                    self._json(400, {"error": "auth_username_len"})
                    return
                if username_taken(db, handle, row["id"]):
                    self._json(409, {"error": "auth_username_taken"})
                    return
            db.execute(
                "UPDATE users SET country = ?, city = ?, bio = ?, username = ? WHERE id = ?",
                (country, city, bio, handle, row["id"]),
            )
            row = db.execute("SELECT * FROM users WHERE id = ?", (row["id"],)).fetchone()
        self._json(200, {"user": public_user(row)})

    def _delete(self):
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            db.execute("DELETE FROM sessions WHERE user_id = ?", (row["id"],))
            db.execute("DELETE FROM login_guard WHERE email = ?", (row["email"],))
            db.execute("DELETE FROM user_state WHERE user_id = ?", (row["id"],))
            db.execute("DELETE FROM user_photo WHERE user_id = ?", (row["id"],))
            now = int(time.time())
            db.execute(
                "UPDATE live_calls SET ended_at = ? WHERE ended_at IS NULL AND (offer_id = ? OR answer_id = ?)",
                (now, row["id"], row["id"]),
            )
            db.execute("DELETE FROM live_queue WHERE user_id = ?", (row["id"],))
            db.execute(
                """
                DELETE FROM message_i18n WHERE message_id IN (
                    SELECT id FROM messages WHERE sender_id = ? OR recipient_id = ?
                )
                """,
                (row["id"], row["id"]),
            )
            db.execute("DELETE FROM messages WHERE sender_id = ? OR recipient_id = ?", (row["id"], row["id"]))
            db.execute("DELETE FROM wallet WHERE user_id = ?", (row["id"],))
            db.execute("DELETE FROM likes WHERE from_id = ? OR to_id = ?", (row["id"], row["id"]))
            db.execute("DELETE FROM visits WHERE from_id = ? OR to_id = ?", (row["id"], row["id"]))
            db.execute("DELETE FROM users WHERE id = ?", (row["id"],))
            user_id = row["id"]
        presence_drop(user_id)
        self._json(200, {"ok": True})

    def _translate(self):
        if limited(self.client_ip(), "translate", 20, 60):
            self._json(429, {"error": "auth_rate"})
            return
        data = self._body()
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        text = str(data.get("text", "")).strip()
        target = str(data.get("target", "")).strip().lower()
        if not text or len(text) > 400 or target not in TRANSLATE_LANGS:
            self._json(400, {"error": "auth_fields"})
            return
        with LOCK, connect() as db:
            if user_from_token(db, self.headers.get("Authorization")) is None:
                self._json(401, {"error": "unauthorized"})
                return
        try:
            rendered = upstream_translate(text, target)
        except Exception:
            self._json(502, {"error": "auth_offline"})
            return
        if rendered is None:
            self._json(502, {"error": "auth_offline"})
            return
        self._json(200, {"text": rendered[0], "source": rendered[1]})

    def _live_user(self):
        if limited(self.client_ip(), "live", 400, 60):
            self._json(429, {"error": "auth_rate"})
            return None
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
        if row is None:
            self._json(401, {"error": "unauthorized"})
            return None
        return row

    def _live_get(self, path):
        row = self._live_user()
        if row is None:
            return
        if path == "/v1/live/signals":
            self._live_signals(row)
            return
        self._json(404, {"error": "not_found"})

    def _live_post(self, path):
        row = self._live_user()
        if row is None:
            return
        if path == "/v1/live/join":
            self._live_join(row)
            return
        if path == "/v1/live/signal":
            self._live_signal(row)
            return
        if path == "/v1/live/leave":
            self._live_leave(row)
            return
        if path == "/v1/live/tick":
            self._live_tick(row)
            return
        self._json(404, {"error": "not_found"})

    def _live_join(self, row):
        data = self._body(8192) or {}
        want_gender = str(data.get("wantGender", "ALL")).upper()
        if want_gender not in ("ALL", "MEN", "WOMEN"):
            want_gender = "ALL"
        want_country = clip(data.get("wantCountry", "global"), 12).upper() or "GLOBAL"
        gender = (row["gender"] or "").strip().lower()
        if gender not in ("women", "men", "other"):
            gender = str(data.get("gender", "")).strip().lower()
        if gender not in ("women", "men", "other"):
            gender = "other"
        country = clip(row["country"] or data.get("country", ""), 8).upper()
        blocked = []
        for item in data.get("blocked") or []:
            name = clip(item, 40).strip()
            if name and name not in blocked and len(blocked) < 200:
                blocked.append(name)
        now = int(time.time())
        with LOCK, connect() as db:
            db.execute("DELETE FROM live_queue WHERE updated_at < ?", (now - 20,))
            db.execute("DELETE FROM live_signals WHERE created_at < ?", (now - 3600,))
            open_call = db.execute(
                """
                SELECT * FROM live_calls
                WHERE ended_at IS NULL AND accepted_at IS NOT NULL AND created_at > ?
                  AND (offer_id = ? OR answer_id = ?)
                ORDER BY created_at DESC LIMIT 1
                """,
                (now - 120, row["id"], row["id"]),
            ).fetchone()
            if open_call is not None:
                self._json(200, live_match(db, open_call, row["id"]))
                return
            ringing = db.execute(
                """
                SELECT * FROM live_calls
                WHERE ended_at IS NULL AND accepted_at IS NULL AND offer_id = ? AND created_at > ?
                ORDER BY created_at DESC LIMIT 1
                """,
                (row["id"], now - 20),
            ).fetchone()
            if ringing is not None:
                self._json(200, {"status": "waiting"})
                return
            db.execute(
                """
                UPDATE live_calls SET ended_at = ?
                WHERE ended_at IS NULL AND accepted_at IS NULL AND offer_id = ? AND created_at <= ?
                """,
                (now, row["id"], now - 20),
            )
            db.execute(
                """
                INSERT INTO live_queue (user_id, gender, country, want_gender, want_country, blocked, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(user_id) DO UPDATE SET
                    gender = excluded.gender,
                    country = excluded.country,
                    want_gender = excluded.want_gender,
                    want_country = excluded.want_country,
                    blocked = excluded.blocked,
                    updated_at = excluded.updated_at
                """,
                (row["id"], gender, country, want_gender, want_country, json.dumps(blocked), now),
            )
            mine = set(blocked)
            partner = None
            for candidate in db.execute(
                "SELECT * FROM live_queue WHERE user_id != ? AND updated_at >= ? ORDER BY updated_at",
                (row["id"], now - 20),
            ):
                theirs = live_blocked(candidate["blocked"])
                if candidate["user_id"] in mine or row["id"] in theirs:
                    continue
                if not live_gender_ok(want_gender, candidate["gender"]):
                    continue
                if not live_gender_ok(candidate["want_gender"], gender):
                    continue
                if not live_country_ok(want_country, candidate["country"]):
                    continue
                if not live_country_ok(candidate["want_country"], country):
                    continue
                partner = candidate
                break
            if partner is not None:
                call_id = secrets.token_hex(8)
                db.execute(
                    """
                    INSERT INTO live_calls (id, offer_id, answer_id, created_at, ended_at, accepted_at)
                    VALUES (?, ?, ?, ?, NULL, ?)
                    """,
                    (call_id, partner["user_id"], row["id"], now, now),
                )
                db.execute(
                    "DELETE FROM live_queue WHERE user_id IN (?, ?)",
                    (partner["user_id"], row["id"]),
                )
                created = db.execute("SELECT * FROM live_calls WHERE id = ?", (call_id,)).fetchone()
                self._json(200, live_match(db, created, row["id"]))
                return
            busy = live_busy(db, now, (row["id"],))
        peer = pick_presence(row["id"], want_gender, want_country, blocked, busy)
        if peer is None:
            self._json(200, {"status": "waiting"})
            return
        call_id = secrets.token_hex(8)
        with LOCK, connect() as db:
            still_open = db.execute(
                """
                SELECT 1 FROM live_calls
                WHERE ended_at IS NULL AND created_at > ? AND (offer_id = ? OR answer_id = ?)
                LIMIT 1
                """,
                (now - 120, peer.user_id, peer.user_id),
            ).fetchone()
            if still_open is not None:
                self._json(200, {"status": "waiting"})
                return
            db.execute(
                """
                INSERT INTO live_calls (id, offer_id, answer_id, created_at, ended_at, accepted_at)
                VALUES (?, ?, ?, ?, NULL, NULL)
                """,
                (call_id, row["id"], peer.user_id, now),
            )
        if not live_notify_ring(row["id"], peer.user_id, call_id):
            with LOCK, connect() as db:
                db.execute(
                    "UPDATE live_calls SET ended_at = ? WHERE id = ? AND ended_at IS NULL",
                    (int(time.time()), call_id),
                )
        self._json(200, {"status": "waiting"})

    def _live_signals(self, row):
        parsed = urllib.parse.urlparse(self.path)
        query = urllib.parse.parse_qs(parsed.query)
        call_id = clip((query.get("call") or [""])[0], 40)
        try:
            after = int((query.get("after") or ["0"])[0])
        except ValueError:
            after = 0
        if after < 0:
            after = 0
        try:
            wait = float((query.get("wait") or ["0"])[0])
        except ValueError:
            wait = 0.0
        wait = max(0.0, min(wait, 8.0))
        deadline = time.time() + wait
        while True:
            with SIGNAL_COND:
                seen = SIGNAL_SEQ[0]
            with LOCK, connect() as db:
                call = db.execute("SELECT * FROM live_calls WHERE id = ?", (call_id,)).fetchone()
                if call is None or row["id"] not in (call["offer_id"], call["answer_id"]):
                    self._json(404, {"error": "not_found"})
                    return
                rows = db.execute(
                    """
                    SELECT id, kind, payload FROM live_signals
                    WHERE call_id = ? AND id > ? AND from_user != ?
                    ORDER BY id LIMIT 40
                    """,
                    (call_id, after, row["id"]),
                ).fetchall()
                ended = call["ended_at"] is not None
            left = deadline - time.time()
            if rows or ended or left <= 0:
                break
            with SIGNAL_COND:
                if SIGNAL_SEQ[0] == seen:
                    SIGNAL_COND.wait(timeout=min(0.25, left))
        self._json(200, {
            "ended": ended,
            "signals": [{"id": item["id"], "kind": item["kind"], "payload": item["payload"]} for item in rows],
        })

    def _live_signal(self, row):
        data = self._body(32768)
        if data is None:
            self._json(400, {"error": "auth_fields"})
            return
        call_id = clip(data.get("call", ""), 40)
        kind = str(data.get("kind", "")).strip().lower()
        payload = data.get("payload", "")
        if kind not in ("offer", "answer", "ice", "hangup", "gift") or not isinstance(payload, str) or len(payload) > 24000:
            self._json(400, {"error": "auth_fields"})
            return
        now = int(time.time())
        with LOCK, connect() as db:
            call = db.execute("SELECT * FROM live_calls WHERE id = ?", (call_id,)).fetchone()
            if call is None or call["ended_at"] is not None or row["id"] not in (call["offer_id"], call["answer_id"]):
                self._json(404, {"error": "not_found"})
                return
            if kind == "hangup":
                db.execute("UPDATE live_calls SET ended_at = ? WHERE id = ? AND ended_at IS NULL", (now, call_id))
            db.execute(
                "INSERT INTO live_signals (call_id, from_user, kind, payload, created_at) VALUES (?, ?, ?, ?, ?)",
                (call_id, row["id"], kind, payload, now),
            )
        wake_signals()
        self._json(200, {"ok": True})

    def _live_tick(self, row):
        if limited(self.client_ip(), "live_tick", 80, 60):
            self._json(429, {"error": "auth_rate"})
            return
        user_id = row["id"]
        now = time.time()
        with LOCK, connect() as db:
            active = db.execute(
                """
                SELECT 1 FROM live_calls
                WHERE ended_at IS NULL AND (offer_id = ? OR answer_id = ?)
                LIMIT 1
                """,
                (user_id, user_id),
            ).fetchone()
            wallet = ensure_wallet(db, user_id)
            coins = int(wallet["coins"])
            earned = host_earned_of(wallet)
            host = is_host(db, user_id)
            if active is None:
                LIVE_TICK.pop(user_id, None)
            elif host:
                last = LIVE_TICK.get(user_id)
                if last is None:
                    LIVE_TICK[user_id] = now
                else:
                    steps = int((now - last) // HOST_EARN_SECONDS)
                    if steps > 0:
                        gain = min(steps * HOST_EARN_COINS, max(0, 1_000_000 - coins))
                        if gain > 0:
                            db.execute(
                                "UPDATE wallet SET coins = coins + ?, host_earned = host_earned + ? WHERE user_id = ?",
                                (gain, gain, user_id),
                            )
                            coins += gain
                            earned += gain
                        LIVE_TICK[user_id] = last + steps * HOST_EARN_SECONDS
            elif coins > 0:
                last = LIVE_TICK.get(user_id, 0)
                if now - last >= 1.8:
                    LIVE_TICK[user_id] = now
                    db.execute(
                        "UPDATE wallet SET coins = coins - 1 WHERE user_id = ? AND coins > 0",
                        (user_id,),
                    )
                    coins = max(0, coins - 1)
        self._json(200, {"coins": coins, "empty": (not host) and coins <= 0, "host": host, "hostEarned": earned})

    def _live_leave(self, row):
        data = self._body(2048) or {}
        call_id = clip(data.get("call", ""), 40)
        now = int(time.time())
        others = []
        with LOCK, connect() as db:
            db.execute("DELETE FROM live_queue WHERE user_id = ?", (row["id"],))
            if call_id:
                rows = db.execute("SELECT * FROM live_calls WHERE id = ?", (call_id,)).fetchall()
            else:
                rows = db.execute(
                    "SELECT * FROM live_calls WHERE ended_at IS NULL AND (offer_id = ? OR answer_id = ?)",
                    (row["id"], row["id"]),
                ).fetchall()
            for call in rows:
                if row["id"] not in (call["offer_id"], call["answer_id"]):
                    continue
                if call["ended_at"] is None:
                    db.execute("UPDATE live_calls SET ended_at = ? WHERE id = ?", (now, call["id"]))
                    db.execute(
                        "INSERT INTO live_signals (call_id, from_user, kind, payload, created_at) VALUES (?, ?, 'hangup', '', ?)",
                        (call["id"], row["id"], now),
                    )
                    other_id = call["offer_id"] if row["id"] == call["answer_id"] else call["answer_id"]
                    others.append((other_id, call["id"]))
        LIVE_TICK.pop(row["id"], None)
        wake_signals()
        with PRESENCE_LOCK:
            targets = [(PRESENCE.get(oid), cid) for oid, cid in others]
        for other, cid in targets:
            if other is not None:
                other.send_text(json.dumps({"type": "rejected", "call": cid}))
        self._json(200, {"ok": True})

    def _ws(self):
        upgrade = (self.headers.get("Upgrade") or "").lower()
        key = (self.headers.get("Sec-WebSocket-Key") or "").strip()
        if upgrade != "websocket" or not key or len(key) > 128:
            self._json(400, {"error": "auth_fields"})
            return
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            photo = False
            if row is not None:
                photo = db.execute("SELECT 1 FROM user_photo WHERE user_id = ?", (row["id"],)).fetchone() is not None
        if row is None:
            self._json(401, {"error": "unauthorized"})
            return
        accept = base64.b64encode(hashlib.sha1((key + WS_GUID).encode("ascii")).digest()).decode("ascii")
        self.close_connection = False
        try:
            self.connection.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        except OSError:
            pass
        self.send_response(101, "Switching Protocols")
        self.send_header("Upgrade", "websocket")
        self.send_header("Connection", "Upgrade")
        self.send_header("Sec-WebSocket-Accept", accept)
        self.end_headers()
        try:
            self.wfile.flush()
        except OSError:
            self.close_connection = True
            return
        conn = PresenceConn(self, row, photo)
        presence_join(conn)
        try:
            self._ws_loop(conn)
        finally:
            presence_leave(conn)
            self.close_connection = True

    def _ws_loop(self, conn):
        try:
            while conn.alive:
                frame = self._ws_read()
                if frame is None:
                    break
                opcode, payload = frame
                conn.seen = time.time()
                if opcode == 8:
                    break
                if opcode == 9:
                    conn.send_opcode(10, payload)
                elif opcode == 1:
                    self._ws_text(conn, payload)
        except (ConnectionError, OSError, TimeoutError, ValueError):
            return

    def _ws_text(self, conn, payload):
        try:
            data = json.loads(payload.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError):
            return
        if not isinstance(data, dict):
            return
        kind = str(data.get("type", ""))
        if kind == "chat":
            self._ws_chat(conn, data)
        elif kind == "gift":
            self._ws_gift(conn, data)
        elif kind == "call":
            self._ws_call(conn, data)
        elif kind == "accept":
            self._ws_accept(conn, data)
        elif kind == "reject":
            self._ws_reject(conn, data)

    def _ws_chat(self, conn, data):
        peer = peer_id(data.get("to"))
        text = clip(data.get("text"), 400).strip()
        if not peer or peer == conn.user_id or not text:
            return
        now = int(time.time())
        from_lang = "en"
        to_lang = "en"
        with LOCK, connect() as db:
            if db.execute("SELECT 1 FROM users WHERE id = ?", (peer,)).fetchone() is None:
                return
            if not is_club(db, conn.user_id):
                sent = db.execute(
                    "SELECT COUNT(*) AS n FROM messages WHERE sender_id = ?",
                    (conn.user_id,),
                ).fetchone()["n"]
                if sent >= FREE_MESSAGES:
                    conn.send_text(json.dumps({"type": "club_messages"}))
                    return
            cursor = db.execute(
                "INSERT INTO messages (sender_id, recipient_id, body, created_at) VALUES (?, ?, ?, ?)",
                (conn.user_id, peer, text, now),
            )
            message_id = cursor.lastrowid
            from_lang = app_lang(db, conn.user_id)
            to_lang = app_lang(db, peer)
        delivered = text
        gift_note = text.startswith("::gift:") and text.endswith("::")
        if to_lang != from_lang and not gift_note:
            delivered = render_for_lang(text, to_lang)
            if delivered != text:
                with LOCK, connect() as db:
                    db.execute(
                        "INSERT OR REPLACE INTO message_i18n (message_id, lang, body) VALUES (?, ?, ?)",
                        (message_id, to_lang, delivered),
                    )
        event = {
            "type": "chat",
            "id": message_id,
            "from": conn.user_id,
            "to": peer,
            "name": conn.profile["name"],
            "text": text,
            "at": now,
        }
        conn.send_text(json.dumps({**event, "mine": True}, ensure_ascii=False))
        incoming = {**event, "mine": False, "text": delivered}
        if delivered != text:
            incoming["original"] = text
        with PRESENCE_LOCK:
            other = PRESENCE.get(peer)
        if other is not None:
            other.send_text(json.dumps(incoming, ensure_ascii=False))

    def _ws_gift(self, conn, data):
        peer = peer_id(data.get("to"))
        kind = str(data.get("kind", "rose")).strip().lower()
        if kind not in GIFT_COSTS:
            kind = "rose"
        cost = GIFT_COSTS[kind]
        call_peer = ""
        call_id = ""
        now = int(time.time())
        sender_coins = 0
        peer_coins = 0
        with LOCK, connect() as db:
            call = db.execute(
                """
                SELECT id, offer_id, answer_id FROM live_calls
                WHERE ended_at IS NULL AND (offer_id = ? OR answer_id = ?)
                ORDER BY created_at DESC LIMIT 1
                """,
                (conn.user_id, conn.user_id),
            ).fetchone()
            if call is not None:
                call_id = call["id"]
                call_peer = call["answer_id"] if call["offer_id"] == conn.user_id else call["offer_id"]
            credit_id = peer or call_peer
            if not credit_id or credit_id == conn.user_id:
                return
            if db.execute("SELECT 1 FROM users WHERE id = ?", (credit_id,)).fetchone() is None:
                return
            ensure_wallet(db, conn.user_id)
            ensure_wallet(db, credit_id)
            spent = db.execute(
                "UPDATE wallet SET coins = coins - ? WHERE user_id = ? AND coins >= ?",
                (cost, conn.user_id, cost),
            )
            if spent.rowcount != 1:
                view = wallet_view(db, conn.user_id)
                conn.send_text(json.dumps({"type": "need_coins", **view}, ensure_ascii=False))
                return
            db.execute(
                "UPDATE wallet SET coins = coins + ? WHERE user_id = ?",
                (cost, credit_id),
            )
            sender_coins = int(ensure_wallet(db, conn.user_id)["coins"])
            peer_coins = int(ensure_wallet(db, credit_id)["coins"])
            if call_id:
                db.execute(
                    "INSERT INTO live_signals (call_id, from_user, kind, payload, created_at) VALUES (?, ?, 'gift', ?, ?)",
                    (call_id, conn.user_id, kind, now),
                )
        wake_signals()
        event = {
            "type": "gift",
            "from": conn.user_id,
            "to": credit_id,
            "kind": kind,
            "cost": cost,
            "name": conn.profile["name"],
        }
        conn.send_text(json.dumps({**event, "mine": True, "coins": sender_coins}, ensure_ascii=False))
        presence_send(credit_id, {**event, "mine": False, "coins": peer_coins})
        if call_peer and call_peer != credit_id and call_peer != conn.user_id:
            presence_send(call_peer, {**event, "mine": False})
        push_wallet(conn.user_id)
        push_wallet(credit_id)

    def _ws_call(self, conn, data):
        peer_id = clip(data.get("to"), 40).strip()
        with PRESENCE_LOCK:
            peer = PRESENCE.get(peer_id)
        if peer is None or not peer.alive or peer_id == conn.user_id:
            conn.send_text(json.dumps({"type": "call_fail"}))
            return
        now = int(time.time())
        with LOCK, connect() as db:
            expire_stale_calls(db, now)
            occupied = live_occupied_ids(db)
            if peer_id in occupied or conn.user_id in occupied:
                conn.send_text(json.dumps({"type": "call_busy"}))
                return
            call_id = secrets.token_hex(8)
            db.execute(
                """
                INSERT INTO live_calls (id, offer_id, answer_id, created_at, ended_at, accepted_at)
                VALUES (?, ?, ?, ?, NULL, NULL)
                """,
                (call_id, conn.user_id, peer_id, now),
            )
        incoming = json.dumps({"type": "incoming", "call": call_id, "peer": conn.profile}, ensure_ascii=False)
        if not peer.send_text(incoming):
            with LOCK, connect() as db:
                db.execute(
                    "UPDATE live_calls SET ended_at = ? WHERE id = ? AND ended_at IS NULL",
                    (now, call_id),
                )
            presence_drop_conn(peer)
            conn.send_text(json.dumps({"type": "call_fail"}))
            return
        conn.send_text(json.dumps({"type": "ringing", "call": call_id, "peer": peer.profile}, ensure_ascii=False))

    def _ws_accept(self, conn, data):
        call_id = clip(data.get("call"), 40)
        with LOCK, connect() as db:
            call = db.execute("SELECT * FROM live_calls WHERE id = ?", (call_id,)).fetchone()
            if call is None or call["ended_at"] is not None or conn.user_id != call["answer_id"]:
                return
            db.execute(
                "UPDATE live_calls SET accepted_at = ? WHERE id = ? AND accepted_at IS NULL",
                (int(time.time()), call_id),
            )
            ice = ice_servers()
            offer = live_peer(db, call["offer_id"])
            answer = live_peer(db, call["answer_id"])
        with PRESENCE_LOCK:
            caller = PRESENCE.get(call["offer_id"])
            callee = PRESENCE.get(call["answer_id"])
        if caller is not None:
            caller.send_text(json.dumps({
                "type": "matched", "call": call_id, "role": "offer", "peer": answer, "ice": ice,
            }, ensure_ascii=False))
        if callee is not None:
            callee.send_text(json.dumps({
                "type": "matched", "call": call_id, "role": "answer", "peer": offer, "ice": ice,
            }, ensure_ascii=False))

    def _ws_reject(self, conn, data):
        call_id = clip(data.get("call"), 40)
        now = int(time.time())
        with LOCK, connect() as db:
            if call_id:
                call = db.execute("SELECT * FROM live_calls WHERE id = ?", (call_id,)).fetchone()
            else:
                call = db.execute(
                    """
                    SELECT * FROM live_calls
                    WHERE ended_at IS NULL AND (offer_id = ? OR answer_id = ?)
                    ORDER BY created_at DESC LIMIT 1
                    """,
                    (conn.user_id, conn.user_id),
                ).fetchone()
            if call is None or conn.user_id not in (call["offer_id"], call["answer_id"]):
                return
            db.execute("UPDATE live_calls SET ended_at = ? WHERE id = ? AND ended_at IS NULL", (now, call["id"]))
            db.execute(
                "INSERT INTO live_signals (call_id, from_user, kind, payload, created_at) VALUES (?, ?, 'hangup', '', ?)",
                (call["id"], conn.user_id, now),
            )
            other_id = call["offer_id"] if conn.user_id == call["answer_id"] else call["answer_id"]
            call_id = call["id"]
        wake_signals()
        with PRESENCE_LOCK:
            other = PRESENCE.get(other_id)
        if other is not None:
            other.send_text(json.dumps({"type": "rejected", "call": call_id}))

    def _daily(self):
        with LOCK, connect() as db:
            row = user_from_token(db, self.headers.get("Authorization"))
            if row is None:
                self._json(401, {"error": "unauthorized"})
                return
            view = claim_daily(db, row["id"])
        self._json(200, view)

    def _ws_read(self):
        head = self.rfile.read(2)
        if len(head) < 2:
            return None
        opcode = head[0] & 0x0F
        if head[1] & 0x80 == 0:
            return None
        length = head[1] & 0x7F
        if length == 126:
            extra = self.rfile.read(2)
            if len(extra) < 2:
                return None
            length = struct.unpack("!H", extra)[0]
        elif length == 127:
            extra = self.rfile.read(8)
            if len(extra) < 8:
                return None
            length = struct.unpack("!Q", extra)[0]
        if length > 65536:
            return None
        mask = self.rfile.read(4)
        if len(mask) < 4:
            return None
        data = self.rfile.read(length) if length else b""
        if len(data) != length:
            return None
        return opcode, bytes(byte ^ mask[index % 4] for index, byte in enumerate(data))

    def _json(self, status, payload):
        body = json.dumps(payload).encode("utf-8")
        self._send(status, body, "application/json; charset=utf-8")

    def _send(self, status, body, content_type, length=None):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body) if length is None else length))
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Access-Control-Allow-Origin", "https://" + PUBLIC_DOMAIN)
        self.send_header("Access-Control-Allow-Headers", "Authorization, Content-Type, X-Admin-Key")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")
        self.end_headers()
        if body:
            self.wfile.write(body)


if __name__ == "__main__":
    setup()
    threading.Thread(target=presence_sweep, daemon=True).start()
    ThreadingHTTPServer((HOST, PORT), Handler).serve_forever()
