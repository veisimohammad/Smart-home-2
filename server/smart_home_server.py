#!/usr/bin/env python3
"""
SMART HOME - Raspberry Pi 3 Model B+ Python asyncio WebSocket Server
Supports:
- 16-Channel GPIO Relay Control (RELAY_01 .. RELAY_16) with persistent relay_state.json recovery
- PBKDF2-HMAC-SHA256 Challenge-Response Authentication & Role-Based Access Control (Admin, User, Guest)
- Heartbeat (ping/pong), Status Sync, Master Batch Commands, Scene Execution, Security & Sensors
- Event Logging & Optional TLS (wss://)
"""

import asyncio
import contextlib
import base64
import hashlib
import json
import os
import secrets
import ssl
import time
import uuid
from datetime import datetime
from zoneinfo import ZoneInfo
from pathlib import Path
from typing import Any, Dict, List, Optional

import websockets

try:
    from gpiozero import OutputDevice  # Raspberry Pi GPIO
    GPIO_AVAILABLE = True
except ImportError:
    GPIO_AVAILABLE = False

DATA_DIR = Path(os.environ.get("SMARTHOME_DATA_DIR", "./data"))
STATE_FILE = DATA_DIR / "relay_state.json"
USERS_FILE = DATA_DIR / "users.json"
SCENES_FILE = DATA_DIR / "scenes.json"
LOGS_FILE = DATA_DIR / "event_logs.json"
RELAY_SCHEDULES_FILE = DATA_DIR / "relay_schedules.json"
SERVER_SETTINGS_FILE = DATA_DIR / "server_settings.json"
LOGIN_FAILURES_FILE = DATA_DIR / "login_failures.json"

# Safe default BCM mapping: excludes I2C (2/3), SPI (7-11), and UART (14/15).
DEFAULT_RELAY_GPIO_PINS: Dict[int, int] = {
    # First four channels keep the BCM pins already exercised on the user's Pi.
    1: 5, 2: 6, 3: 13, 4: 19,
    5: 4, 6: 17, 7: 27, 8: 22,
    9: 12, 10: 16, 11: 20, 12: 21,
    13: 23, 14: 24, 15: 25, 16: 26,
}
RESERVED_GPIO_PINS = {2, 3, 7, 8, 9, 10, 11, 14, 15}


def validate_relay_gpio_mapping(mapping: Dict[Any, Any]) -> Dict[int, int]:
    normalized = {int(channel): int(pin) for channel, pin in mapping.items()}
    if set(normalized) != set(range(1, 17)):
        raise ValueError("GPIO mapping must define relay channels 1 through 16 exactly.")
    pins = list(normalized.values())
    if len(set(pins)) != len(pins):
        raise ValueError("Each relay must use a unique BCM GPIO pin.")
    if any(pin < 4 or pin > 27 or pin in RESERVED_GPIO_PINS for pin in pins):
        raise ValueError("GPIO mapping uses a reserved or unsupported BCM pin (I2C/SPI/UART).")
    return normalized


def load_relay_gpio_mapping() -> Dict[int, int]:
    raw = os.environ.get("SMARTHOME_RELAY_GPIO_PINS", "").strip()
    if not raw:
        return validate_relay_gpio_mapping(DEFAULT_RELAY_GPIO_PINS)
    try:
        parsed = json.loads(raw)
        if not isinstance(parsed, dict):
            raise ValueError("SMARTHOME_RELAY_GPIO_PINS must be a JSON object.")
        return validate_relay_gpio_mapping(parsed)
    except (TypeError, ValueError) as exc:
        raise RuntimeError(f"Invalid SMARTHOME_RELAY_GPIO_PINS: {exc}") from exc


RELAY_GPIO_PINS = load_relay_gpio_mapping()
ACTIVE_LOW = True  # Verify relay input polarity before hardware deployment.
SERVER_MODE = os.environ.get("SMARTHOME_MODE", "simulation").strip().lower()
if SERVER_MODE not in {"simulation", "hardware"}:
    raise RuntimeError("SMARTHOME_MODE must be 'simulation' or 'hardware'")


PASSWORD_HASH_ITERATIONS = 600_000


def write_json_atomic(path: Path, payload: Any) -> None:
    """Replace a JSON file atomically so power loss cannot leave a partial document."""
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary_path = path.with_name(f".{path.name}.{uuid.uuid4().hex}.tmp")
    try:
        with temporary_path.open("w", encoding="utf-8") as handle:
            json.dump(payload, handle, ensure_ascii=False, indent=2)
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temporary_path, path)
    finally:
        if temporary_path.exists():
            temporary_path.unlink()


def pbkdf2_hex(password: str, salt_b64: str, iterations: int = PASSWORD_HASH_ITERATIONS) -> str:
    salt = base64.b64decode(salt_b64)
    dk = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, iterations, dklen=32)
    return dk.hex()


LEGACY_PASSWORD_ITERATIONS = 100_000


def user_iterations(user: Dict[str, Any]) -> int:
    """Accept only known, bounded work factors from persisted account records."""
    try:
        value = int(user.get("password_iterations") or LEGACY_PASSWORD_ITERATIONS)
    except (TypeError, ValueError):
        return LEGACY_PASSWORD_ITERATIONS
    return value if value in {LEGACY_PASSWORD_ITERATIONS, PASSWORD_HASH_ITERATIONS} else LEGACY_PASSWORD_ITERATIONS


def valid_password_material(password_hash: Any, salt_b64: Any) -> bool:
    if not isinstance(password_hash, str) or len(password_hash) != 64:
        return False
    if any(ch not in "0123456789abcdefABCDEF" for ch in password_hash):
        return False
    if not isinstance(salt_b64, str):
        return False
    try:
        return len(base64.b64decode(salt_b64, validate=True)) == 16
    except Exception:
        return False


VALID_SECURITY_ACTIONS = {"ARM_HOME", "ARM_AWAY", "DISARM", "ACK_ALARM"}


def normalize_security_action(action: Any) -> Optional[str]:
    normalized = str(action or "").strip().upper()
    return normalized if normalized in VALID_SECURITY_ACTIONS else None


def can_delete_scene(user: Dict[str, Any]) -> bool:
    return str(user.get("role") or "").lower() == "admin"


def schedule_is_due(now: datetime, scheduled_clock: Any, grace_seconds: int = 120) -> bool:
    """Allow a short catch-up window so a delayed scheduler tick is not silently lost."""
    try:
        scheduled_time = datetime.strptime(str(scheduled_clock), "%H:%M").time()
    except (TypeError, ValueError):
        return False
    scheduled_at = datetime.combine(now.date(), scheduled_time, tzinfo=now.tzinfo)
    lateness = (now - scheduled_at).total_seconds()
    return 0 <= lateness <= max(0, grace_seconds)


def build_tls_context(cert_file: Optional[str], key_file: Optional[str]) -> Optional[ssl.SSLContext]:
    if bool(cert_file) != bool(key_file):
        raise RuntimeError("TLS requires both SMARTHOME_TLS_CERT and SMARTHOME_TLS_KEY.")
    if not cert_file:
        return None
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(certfile=cert_file, keyfile=key_file)
    return context


class HardwareRelayDriver:
    """Relay driver with explicit simulation/hardware behavior."""
    def __init__(self) -> None:
        self.devices: Dict[int, Any] = {}
        self.mode = SERVER_MODE
        if self.mode == "hardware":
            if not GPIO_AVAILABLE:
                raise RuntimeError(
                    "Hardware mode requested but gpiozero/RPi GPIO is unavailable. "
                    "Install gpiozero and run on Raspberry Pi, or set SMARTHOME_MODE=simulation."
                )
            for ch, pin in RELAY_GPIO_PINS.items():
                self.devices[ch] = OutputDevice(pin, active_high=not ACTIVE_LOW, initial_value=False)

    @property
    def is_simulation(self) -> bool:
        return self.mode == "simulation"

    def apply(self, channel: int, turn_on: bool) -> bool:
        if channel not in range(1, 17):
            return False
        if self.is_simulation:
            return True
        device = self.devices.get(channel)
        if device is None:
            return False
        try:
            device.on() if turn_on else device.off()
            return True
        except Exception:
            return False


class SmartHomeServerState:
    def __init__(self) -> None:
        DATA_DIR.mkdir(parents=True, exist_ok=True)
        self.driver = HardwareRelayDriver()
        self.relay_operation_lock = asyncio.Lock()
        self.active_relay_count = 16
        self.relays: Dict[int, Dict[str, Any]] = {
            ch: {"channel": ch, "state": "OFF", "updated_at": int(time.time() * 1000)}
            for ch in range(1, 17)
        }
        self.security: Dict[str, Any] = {
            "mode": "disarmed",
            "active_alerts": [],
            "alert_history": [],
            "arm_home_sensor_ids": ["sen_door_1", "sen_win_1", "sen_water_1", "sen_smoke_1", "sen_fire_1"],
            "arm_away_sensor_ids": ["sen_door_1", "sen_win_1", "sen_water_1", "sen_smoke_1", "sen_fire_1"],
            "updated_by": "system",
            "updated_at": int(time.time() * 1000),
        }
        # Physical sensor and UPS drivers are not configured yet: expose unknown/offline.
        self.sensors: List[Dict[str, Any]] = [
            {"id": "sen_door_1", "name": "سنسور درب ورودی", "category": "door", "location": "ورودی اصلی", "value": None, "unit": "", "online": False, "alert": False, "updated_at": None},
            {"id": "sen_win_1", "name": "سنسور پنجره پذیرایی", "category": "window", "location": "پذیرایی", "value": None, "unit": "", "online": False, "alert": False, "updated_at": None},
            {"id": "sen_temp_1", "name": "دماسنج سالن", "category": "temperature", "location": "سالن اصلی", "value": None, "unit": "°C", "online": False, "alert": False, "updated_at": None},
            {"id": "sen_hum_1", "name": "رطوبت‌سنج سالن", "category": "humidity", "location": "سالن اصلی", "value": None, "unit": "%", "online": False, "alert": False, "updated_at": None},
            {"id": "sen_water_1", "name": "نشت آب آشپزخانه", "category": "water_leak", "location": "آشپزخانه", "value": None, "unit": "", "online": False, "alert": False, "updated_at": None},
            {"id": "sen_smoke_1", "name": "سنسور دود پارکینگ", "category": "smoke", "location": "پارکینگ", "value": None, "unit": "ppm", "online": False, "alert": False, "updated_at": None},
            {"id": "sen_fire_1", "name": "اعلام حریق موتورخانه", "category": "fire", "location": "موتورخانه", "value": None, "unit": "", "online": False, "alert": False, "updated_at": None},
        ]
        self.power: Dict[str, Any] = {
            "grid_online": None, "ups_supported": False, "ups_on_battery": None,
            "ups_battery_percent": None, "ups_load_percent": None,
            "voltage": None, "updated_at": None,
        }
        self.scenes: Dict[str, Dict[str, Any]] = {}
        self.relay_schedules: Dict[str, Dict[str, Any]] = {}
        self.users: Dict[str, Dict[str, Any]] = {}
        self.logs: List[Dict[str, Any]] = []
        self.clients: Dict[Any, Dict[str, Any]] = {}
        # Session tickets are deliberately memory-only: a server restart requires a fresh login.
        self.session_tokens: Dict[str, Dict[str, Any]] = {}
        self.login_failures: Dict[str, Dict[str, Any]] = {}
        self.load_persistent_state()

    def load_persistent_state(self) -> None:
        if SERVER_SETTINGS_FILE.exists():
            try:
                saved_settings = json.loads(SERVER_SETTINGS_FILE.read_text(encoding="utf-8"))
                self.active_relay_count = max(1, min(16, int(saved_settings.get("active_relay_count", 16))))
            except Exception:
                self.active_relay_count = 16

        if STATE_FILE.exists():
            saved = json.loads(STATE_FILE.read_text(encoding="utf-8"))
            for item in saved.get("relays", []):
                try:
                    ch = int(item["channel"])
                except (KeyError, TypeError, ValueError):
                    continue
                if ch not in self.relays:
                    continue
                if ch <= self.active_relay_count:
                    turn_on = item.get("state") == "ON"
                    if not self.driver.apply(ch, turn_on):
                        raise RuntimeError(f"Unable to safely restore relay channel {ch}; refusing server startup.")
                    self.relays[ch] = {
                        "channel": ch,
                        "state": "ON" if turn_on else "OFF",
                        "updated_at": int(item.get("updated_at") or time.time() * 1000),
                    }
                else:
                    if not self.driver.apply(ch, False):
                        raise RuntimeError(f"Unable to force inactive relay channel {ch} OFF; refusing server startup.")
                    self.relays[ch] = {
                        "channel": ch,
                        "state": "OFF",
                        "updated_at": int(time.time() * 1000),
                    }
            if "security" in saved:
                self.security = saved["security"]
            default_sensor_ids = ["sen_door_1", "sen_win_1", "sen_water_1", "sen_smoke_1", "sen_fire_1"]
            self.security.setdefault("arm_home_sensor_ids", default_sensor_ids)
            self.security.setdefault("arm_away_sensor_ids", default_sensor_ids)
            # Persist normalized relay states after loading security, so a later increase
            # in active channels cannot resurrect an old ON value from an inactive channel.
            self.save_persistent_state()
        else:
            self.save_persistent_state()

        if USERS_FILE.exists():
            self.users = json.loads(USERS_FILE.read_text(encoding="utf-8"))
            permissions_changed = False
            for user in self.users.values():
                if user.get("role") not in {"admin", "user", "guest"}:
                    user["role"] = "guest"
                    permissions_changed = True
                if user.get("role") == "guest":
                    for permission in ("can_control_relays", "can_execute_scenes", "can_manage_security", "can_manage_users"):
                        if user.get(permission) is not False:
                            user[permission] = False
                            permissions_changed = True
            if permissions_changed:
                write_json_atomic(USERS_FILE, self.users)
        else:
            admin_password = os.environ.get("SMARTHOME_ADMIN_PASS", "")
            if len(admin_password) < 12:
                raise RuntimeError(
                    "First-run setup requires SMARTHOME_ADMIN_PASS with at least 12 characters."
                )
            admin_salt = base64.b64encode(secrets.token_bytes(16)).decode("ascii")
            self.users = {
                "admin": {
                    "id": "usr_admin",
                    "username": "admin",
                    "display_name": "مدیر سیستم",
                    "role": "admin",
                    "salt": admin_salt,
                    "password_hash": pbkdf2_hex(admin_password, admin_salt),
                    "password_iterations": PASSWORD_HASH_ITERATIONS,
                    "can_control_relays": True,
                    "can_execute_scenes": True,
                    "can_manage_security": True,
                    "can_manage_users": True,
                    "is_active": True,
                    "last_login_at": None,
                }
            }
            write_json_atomic(USERS_FILE, self.users)

        if LOGIN_FAILURES_FILE.exists():
            try:
                loaded_failures = json.loads(LOGIN_FAILURES_FILE.read_text(encoding="utf-8"))
                if isinstance(loaded_failures, dict):
                    now = time.time()
                    for key, record in loaded_failures.items():
                        if not isinstance(record, dict):
                            continue
                        attempts = [
                            float(value) for value in record.get("attempts", [])
                            if now - float(value) < 300
                        ]
                        locked_until = float(record.get("locked_until", 0) or 0)
                        if attempts or locked_until > now:
                            self.login_failures[str(key)] = {
                                "attempts": attempts,
                                "locked_until": locked_until,
                            }
            except (OSError, ValueError, TypeError):
                self.login_failures = {}
        if LOGS_FILE.exists():
            self.logs = json.loads(LOGS_FILE.read_text(encoding="utf-8"))
        if SCENES_FILE.exists():
            loaded_scenes = json.loads(SCENES_FILE.read_text(encoding="utf-8"))
            if isinstance(loaded_scenes, dict):
                self.scenes = loaded_scenes
        if RELAY_SCHEDULES_FILE.exists():
            loaded_schedules = json.loads(RELAY_SCHEDULES_FILE.read_text(encoding="utf-8"))
            if isinstance(loaded_schedules, dict):
                self.relay_schedules = loaded_schedules

    def save_persistent_state(self) -> None:
        write_json_atomic(STATE_FILE, {"relays": list(self.relays.values()), "security": self.security})

    def save_server_settings(self) -> None:
        write_json_atomic(SERVER_SETTINGS_FILE, {"active_relay_count": self.active_relay_count})

    def save_scenes(self) -> None:
        write_json_atomic(SCENES_FILE, self.scenes)

    def save_relay_schedules(self) -> None:
        write_json_atomic(RELAY_SCHEDULES_FILE, self.relay_schedules)

    def append_log(self, event_type: str, title: str, details: str, actor: Optional[str] = None, channel: Optional[int] = None) -> Dict[str, Any]:
        entry = {
            "id": str(uuid.uuid4()),
            "timestamp": int(time.time() * 1000),
            "event_type": event_type,
            "title": title,
            "details": details,
            "actor": actor,
            "channel": channel,
        }
        self.logs.insert(0, entry)
        self.logs = self.logs[:500]
        write_json_atomic(LOGS_FILE, self.logs)
        return entry

    async def broadcast(self, payload: Dict[str, Any]) -> None:
        if not self.clients:
            return
        raw = json.dumps(payload, ensure_ascii=False)
        dead = []
        for ws, session in list(self.clients.items()):
            if session.get("authenticated"):
                try:
                    await ws.send(raw)
                except Exception:
                    dead.append(ws)
        for ws in dead:
            self.clients.pop(ws, None)


state = SmartHomeServerState()
scheduled_scene_runs: set[str] = set()


async def apply_relay_state(channel: int, turn_on: bool) -> tuple[bool, int]:
    """Serialize physical relay transitions and persist only successful changes."""
    async with state.relay_operation_lock:
        if channel not in range(1, state.active_relay_count + 1):
            return False, int(time.time() * 1000)
        if not state.driver.apply(channel, turn_on):
            return False, int(time.time() * 1000)
        now = int(time.time() * 1000)
        state.relays[channel] = {
            "channel": channel,
            "state": "ON" if turn_on else "OFF",
            "updated_at": now,
        }
        state.save_persistent_state()
        return True, now


async def run_scheduled_scene(scene: Dict[str, Any], run_key: str) -> None:
    scene_id = str(scene.get("scene_id") or scene.get("id") or "")
    try:
        succeeded = await execute_scheduled_scene(scene, run_key)
        if succeeded and scene_id in state.scenes:
            schedule = state.scenes[scene_id].setdefault("schedule", {})
            schedule["last_run_key"] = run_key
            schedule.pop("last_attempt_at", None)
            state.save_scenes()
    finally:
        scheduled_scene_runs.discard(f"{scene_id}:{run_key}")


SESSION_TOKEN_TTL_SECONDS = 12 * 60 * 60


def issue_session_token(user: Dict[str, Any], session: Dict[str, Any]) -> str:
    now = time.time()
    for digest, record in list(state.session_tokens.items()):
        if float(record.get("expires_at", 0)) <= now:
            state.session_tokens.pop(digest, None)
    token = secrets.token_urlsafe(32)
    digest = hashlib.sha256(token.encode("utf-8")).hexdigest()
    state.session_tokens[digest] = {
        "user_id": str(user["id"]),
        "expires_at": now + SESSION_TOKEN_TTL_SECONDS,
    }
    session["token_hash"] = digest
    return token


def revoke_session_tokens(user_id: str) -> None:
    for digest, record in list(state.session_tokens.items()):
        if str(record.get("user_id")) == str(user_id):
            state.session_tokens.pop(digest, None)


async def revoke_user_sessions(user_id: str, reason: str) -> None:
    revoke_session_tokens(user_id)
    for client_ws, client_session in list(state.clients.items()):
        current_user = client_session.get("user") or {}
        if str(current_user.get("id")) != str(user_id):
            continue
        client_session["authenticated"] = False
        client_session["user"] = None
        client_session["token_hash"] = None
        with contextlib.suppress(Exception):
            await client_ws.send(json.dumps({"type": "auth_required", "error": reason}, ensure_ascii=False))


def login_failure_key(ws: Any, username: str) -> str:
    remote = getattr(ws, "remote_address", None)
    ip = str(remote[0]) if isinstance(remote, tuple) and remote else "unknown"
    # Persist only a digest, not raw client IP addresses or usernames.
    return hashlib.sha256(f"{ip}:{username.casefold()}".encode("utf-8")).hexdigest()


def login_is_rate_limited(key: str) -> bool:
    record = state.login_failures.get(key) or {}
    return float(record.get("locked_until", 0)) > time.time()


def record_login_failure(key: str) -> None:
    now = time.time()
    for old_key, old_record in list(state.login_failures.items()):
        recent = [float(value) for value in old_record.get("attempts", []) if now - float(value) < 300]
        if not recent and float(old_record.get("locked_until", 0) or 0) <= now:
            state.login_failures.pop(old_key, None)
        else:
            old_record["attempts"] = recent
    record = state.login_failures.setdefault(key, {"attempts": [], "locked_until": 0})
    attempts = [float(value) for value in record.get("attempts", []) if now - float(value) < 300]
    attempts.append(now)
    record["attempts"] = attempts
    if len(attempts) >= 5:
        record["locked_until"] = now + 60
        record["attempts"] = []
    write_json_atomic(LOGIN_FAILURES_FILE, state.login_failures)


def clear_login_failures(key: str) -> None:
    if state.login_failures.pop(key, None) is not None:
        write_json_atomic(LOGIN_FAILURES_FILE, state.login_failures)


async def execute_scene_for_client(
    ws: Any,
    request_id: str,
    scene_id: str,
    scene_name: str,
    targets: Dict[int, bool],
    delays: Dict[int, int],
    actor: str,
) -> None:
    ordered_targets = sorted(targets.items(), key=lambda item: (delays.get(item[0], 0), item[0]))
    succeeded, failed = [], []
    elapsed_delay = 0
    for idx, (channel, turn_on) in enumerate(ordered_targets, start=1):
        requested_delay = delays.get(channel, 0)
        wait_seconds = max(0, requested_delay - elapsed_delay)
        if wait_seconds:
            await asyncio.sleep(wait_seconds)
        elapsed_delay = max(elapsed_delay, requested_delay)
        action = "ON" if turn_on else "OFF"
        now = int(time.time() * 1000)
        success, _ = await apply_relay_state(channel, turn_on)
        if success:
            succeeded.append(channel)
        else:
            failed.append(channel)
        try:
            await ws.send(json.dumps({
                "type": "scene_progress",
                "id": request_id,
                "scene_id": scene_id,
                "scene_name": scene_name,
                "completed": idx,
                "total": len(ordered_targets),
                "succeeded_channels": succeeded,
                "failed_channels": failed,
            }))
        except Exception:
            pass
    state.save_persistent_state()
    state.append_log(
        "scene_execution",
        f"سناریو: {scene_name}",
        f"موفق: {len(succeeded)}، ناموفق: {len(failed)}",
        actor,
    )
    try:
        await ws.send(json.dumps({
            "type": "scene_result",
            "id": request_id,
            "scene_id": scene_id,
            "scene_name": scene_name,
            "total": len(ordered_targets),
            "succeeded_channels": succeeded,
            "failed_channels": failed,
            "relays": list(state.relays.values()),
            "simulated": state.driver.is_simulation,
        }))
    except Exception:
        pass


async def handle_client(ws: Any) -> None:
    session: Dict[str, Any] = {
        "authenticated": False,
        "nonce": None,
        "pending_user": None,
        "pending_valid": False,
        "user": None,
        "token_hash": None,
    }
    state.clients[ws] = session
    try:
        async for raw in ws:
            try:
                msg = json.loads(raw)
            except (TypeError, UnicodeDecodeError, json.JSONDecodeError):
                await ws.send(json.dumps({"type": "protocol_error", "error": "پیام JSON معتبر نیست."}, ensure_ascii=False))
                continue
            if not isinstance(msg, dict):
                await ws.send(json.dumps({"type": "protocol_error", "error": "ساختار پیام باید یک شیء JSON باشد."}, ensure_ascii=False))
                continue
            mtype = msg.get("type")

            if mtype == "ping":
                await ws.send(json.dumps({"type": "pong", "id": msg.get("id")}))
                continue

            if mtype == "auth_resume":
                token = msg.get("session_token")
                token_digest = hashlib.sha256(token.encode("utf-8")).hexdigest() if isinstance(token, str) and len(token) >= 32 else ""
                record = state.session_tokens.get(token_digest)
                user = next(
                    (item for item in state.users.values() if record and str(item.get("id")) == str(record.get("user_id"))),
                    None,
                )
                valid_resume = bool(
                    not session.get("authenticated")
                    and record
                    and float(record.get("expires_at", 0)) > time.time()
                    and user
                    and user.get("is_active", True)
                )
                if valid_resume:
                    record["expires_at"] = time.time() + SESSION_TOKEN_TTL_SECONDS
                    session["authenticated"] = True
                    session["user"] = user
                    session["token_hash"] = token_digest
                    await ws.send(json.dumps({
                        "type": "auth_resume_result",
                        "id": msg.get("id"),
                        "success": True,
                        "session_token": token,
                        "username": user["username"],
                        "display_name": user["display_name"],
                        "role": user["role"],
                        "can_manage_security": user.get("can_manage_security", False),
                        "can_manage_users": user.get("can_manage_users", False),
                    }, ensure_ascii=False))
                else:
                    if token_digest:
                        state.session_tokens.pop(token_digest, None)
                    session["token_hash"] = None
                    await ws.send(json.dumps({
                        "type": "auth_resume_result",
                        "id": msg.get("id"),
                        "success": False,
                        "error": "نشست معتبر نیست؛ دوباره وارد شوید.",
                    }, ensure_ascii=False))
                continue

            if mtype == "auth_challenge_request":
                uname = str(msg.get("username") or "").strip()
                if not uname or len(uname) > 64:
                    await ws.send(json.dumps({"type": "auth_challenge", "id": msg.get("id"), "error": "نام کاربری معتبر نیست."}, ensure_ascii=False))
                    continue
                rate_key = login_failure_key(ws, uname)
                if login_is_rate_limited(rate_key):
                    await ws.send(json.dumps({"type": "auth_challenge", "id": msg.get("id"), "error": "تعداد تلاش‌های ناموفق زیاد است؛ یک دقیقه دیگر تلاش کنید."}, ensure_ascii=False))
                    continue
                user = state.users.get(uname)
                pending_valid = bool(user and user.get("is_active", True))
                salt = user["salt"] if pending_valid else base64.b64encode(secrets.token_bytes(16)).decode("ascii")
                nonce = secrets.token_hex(16)
                session["nonce"] = nonce
                session["pending_user"] = uname
                session["pending_valid"] = pending_valid
                session["login_failure_key"] = rate_key
                await ws.send(json.dumps({
                    "type": "auth_challenge",
                    "id": msg.get("id"),
                    "salt": salt,
                    "nonce": nonce,
                    "iterations": user_iterations(user) if pending_valid else PASSWORD_HASH_ITERATIONS,
                }))
                continue

            if mtype == "auth":
                uname = str(msg.get("username") or "").strip()
                user = state.users.get(uname)
                nonce = session.get("nonce")
                rate_key = session.get("login_failure_key") or login_failure_key(ws, uname)
                pending_user = session.get("pending_user")
                pending_valid = session.get("pending_valid", False)
                nonce_matches = bool(nonce and msg.get("nonce") == nonce and pending_user == uname)
                session["nonce"] = None
                session["pending_user"] = None
                session["pending_valid"] = False
                if not nonce_matches or not pending_valid or not user or not user.get("is_active", True):
                    record_login_failure(rate_key)
                    await ws.send(json.dumps({"type": "auth_result", "id": msg.get("id"), "success": False, "error": "نام کاربری یا رمز عبور نادرست است."}, ensure_ascii=False))
                    continue
                expected = hashlib.sha256(f"{user['password_hash']}:{nonce}".encode("utf-8")).hexdigest()
                if secrets.compare_digest(expected, str(msg.get("proof", ""))):
                    clear_login_failures(rate_key)
                    session["authenticated"] = True
                    session["user"] = user
                    user["last_login_at"] = int(time.time() * 1000)
                    write_json_atomic(USERS_FILE, state.users)
                    session_token = issue_session_token(user, session)
                    await ws.send(json.dumps({
                        "type": "auth_result",
                        "id": msg.get("id"),
                        "success": True,
                        "session_token": session_token,
                        "username": user["username"],
                        "display_name": user["display_name"],
                        "role": user["role"],
                        "can_manage_security": user.get("can_manage_security", False),
                        "can_manage_users": user.get("can_manage_users", False),
                    }, ensure_ascii=False))
                else:
                    record_login_failure(rate_key)
                    await ws.send(json.dumps({"type": "auth_result", "id": msg.get("id"), "success": False, "error": "نام کاربری یا رمز عبور نادرست است."}, ensure_ascii=False))
                continue

            if not session.get("authenticated"):
                await ws.send(json.dumps({"type": "error", "error": "احراز هویت الزامی است."}))
                continue

            if mtype == "logout":
                token_hash = session.get("token_hash")
                if token_hash:
                    state.session_tokens.pop(token_hash, None)
                session["authenticated"] = False
                session["user"] = None
                session["token_hash"] = None
                await ws.send(json.dumps({"type": "logout_result", "success": True}))
                continue

            if mtype == "password_change":
                uname = (msg.get("username") or "").strip()
                user = session.get("user")
                nonce = session.get("nonce")
                if not user or uname != user.get("username") or session.get("pending_user") != uname:
                    await ws.send(json.dumps({"type": "password_change_result", "id": msg.get("id"), "success": False, "error": "درخواست تغییر رمز معتبر نیست."}))
                    continue
                if session.get("pw_failures", 0) >= 5:
                    await ws.send(json.dumps({"type": "password_change_result", "id": msg.get("id"), "success": False, "error": "تعداد تلاش‌های ناموفق زیاد است. دوباره وارد شوید."}, ensure_ascii=False))
                    continue
                if not nonce or msg.get("nonce") != nonce:
                    await ws.send(json.dumps({"type": "password_change_result", "id": msg.get("id"), "success": False, "error": "اعتبار درخواست تغییر رمز منقضی شده است."}))
                    continue
                expected = hashlib.sha256(f"{user['password_hash']}:{nonce}".encode("utf-8")).hexdigest()
                session["nonce"] = None
                if not secrets.compare_digest(expected, str(msg.get("proof", ""))):
                    session["pw_failures"] = session.get("pw_failures", 0) + 1
                    await ws.send(json.dumps({"type": "password_change_result", "id": msg.get("id"), "success": False, "error": "رمز فعلی صحیح نیست."}, ensure_ascii=False))
                    continue
                new_hash = msg.get("new_password_hash")
                new_salt = msg.get("new_salt")
                if not valid_password_material(new_hash, new_salt):
                    await ws.send(json.dumps({"type": "password_change_result", "id": msg.get("id"), "success": False, "error": "اطلاعات رمز جدید معتبر نیست."}))
                    continue
                user["salt"] = new_salt
                user["password_hash"] = new_hash.lower()
                user["password_iterations"] = PASSWORD_HASH_ITERATIONS
                session["pw_failures"] = 0
                write_json_atomic(USERS_FILE, state.users)
                revoke_session_tokens(str(user.get("id")))
                for client_ws, client_session in list(state.clients.items()):
                    if client_ws is not ws and (client_session.get("user") or {}).get("id") == user.get("id"):
                        client_session["authenticated"] = False
                        client_session["user"] = None
                        client_session["token_hash"] = None
                        with contextlib.suppress(Exception):
                            await client_ws.send(json.dumps({
                                "type": "auth_required",
                                "error": "رمز عبور حساب تغییر کرده است؛ دوباره وارد شوید.",
                            }, ensure_ascii=False))
                session["nonce"] = None
                session["pending_user"] = None
                session["pending_valid"] = False
                session_token = issue_session_token(user, session)
                await ws.send(json.dumps({
                    "type": "password_change_result",
                    "id": msg.get("id"),
                    "success": True,
                    "session_token": session_token,
                }, ensure_ascii=False))
                continue

            actor = session["user"]["username"]
            role = session["user"]["role"]

            if mtype == "status_request":
                await ws.send(json.dumps({
                    "type": "status_response",
                    "id": msg.get("id"),
                    "relays": list(state.relays.values()),
                    "active_relay_count": state.active_relay_count,
                    "scenes": list(state.scenes.values()),
                    "scene_schedules": [
                        {
                            "scene_id": str(scene.get("scene_id") or scene.get("id") or ""),
                            "enabled": bool((scene.get("schedule") or {}).get("enabled", False)),
                        }
                        for scene in state.scenes.values()
                    ],
                    "sensors": state.sensors,
                    "security_mode": state.security["mode"],
                    "active_alerts": state.security["active_alerts"],
                    "alert_history": state.security["alert_history"],
                    "arm_home_sensor_ids": state.security["arm_home_sensor_ids"],
                    "arm_away_sensor_ids": state.security["arm_away_sensor_ids"],
                    "updated_by": state.security["updated_by"],
                    "updated_at": state.security["updated_at"],
                    "power": state.power,
                    "hardware": {"mode": state.driver.mode, "simulation": state.driver.is_simulation, "gpio_available": GPIO_AVAILABLE},
                    "users": [
                        {k: v for k, v in u.items() if k not in ("password_hash", "salt", "password_iterations")}
                        for u in state.users.values()
                    ] if role == "admin" else None,
                    "logs": state.logs[:100] if role == "admin" else [],
                }, ensure_ascii=False))

            elif mtype == "command":
                if not session["user"].get("can_control_relays", True):
                    await ws.send(json.dumps({"type": "command_ack", "id": msg.get("id"), "channel": msg.get("channel"), "success": False, "error": "عدم دسترسی کنترل رله"}))
                    continue
                device = msg.get("device")
                action = str(msg.get("action") or "").upper()
                if action not in {"ON", "OFF"}:
                    await ws.send(json.dumps({"type": "command_ack", "id": msg.get("id"), "success": False, "error": "فرمان نامعتبر است؛ فقط ON یا OFF پذیرفته می‌شود."}))
                    continue
                turn_on = action == "ON"
                now = int(time.time() * 1000)
                if device == "relay":
                    try:
                        ch = int(msg.get("channel", 0))
                    except (TypeError, ValueError):
                        ch = 0
                    success, now = await apply_relay_state(ch, turn_on)
                    if not success:
                        await ws.send(json.dumps({"type": "command_ack", "id": msg.get("id"), "channel": ch, "success": False, "error": "کانال نامعتبر است یا درایور سخت‌افزار اجرا نکرد."}))
                        continue
                    log = state.append_log("relay_change", f"RELAY_{ch:02d} -> {action}", f"توسط {actor}", actor, ch)
                    await ws.send(json.dumps({"type": "command_ack", "id": msg.get("id"), "channel": ch, "state": action, "success": True, "simulated": state.driver.is_simulation, "updated_at": now}))
                    await state.broadcast({"type": "relay_update", "channel": ch, "state": action, "updated_at": now, "simulated": state.driver.is_simulation})
                    for client, client_session in list(state.clients.items()):
                        if client_session.get("authenticated") and (client_session.get("user") or {}).get("role") == "admin":
                            try:
                                await client.send(json.dumps({"type": "event_log", "log": log}, ensure_ascii=False))
                            except Exception:
                                pass
                elif device == "relay_all":
                    results = []
                    async with state.relay_operation_lock:
                        for ch in range(1, state.active_relay_count + 1):
                            ok = state.driver.apply(ch, turn_on)
                            if ok:
                                state.relays[ch] = {"channel": ch, "state": action, "updated_at": now}
                            results.append({"channel": ch, "state": action if ok else state.relays[ch]["state"], "success": ok, "simulated": state.driver.is_simulation})
                        state.save_persistent_state()
                    state.append_log("relay_change", f"فرمان گروهی -> {action}", f"توسط {actor}", actor)
                    await ws.send(json.dumps({"type": "batch_command_ack", "id": msg.get("id"), "results": results}))
                    await state.broadcast({"type": "status_response", "relays": list(state.relays.values()), "active_relay_count": state.active_relay_count})
                else:
                    await ws.send(json.dumps({"type": "command_ack", "id": msg.get("id"), "success": False, "error": "نوع دستگاه نامعتبر است."}))

            elif mtype == "logs_clear":
                if role != "admin":
                    await ws.send(json.dumps({
                        "type": "logs_clear_ack",
                        "id": msg.get("id"),
                        "success": False,
                        "error": "فقط مدیر سیستم مجاز به پاک‌سازی تاریخچه است.",
                    }, ensure_ascii=False))
                    continue
                state.logs.clear()
                write_json_atomic(LOGS_FILE, [])
                await ws.send(json.dumps({
                    "type": "logs_clear_ack",
                    "id": msg.get("id"),
                    "success": True,
                }, ensure_ascii=False))

            elif mtype == "relay_config_update":
                if role != "admin":
                    await ws.send(json.dumps({
                        "type": "relay_config_ack", "id": msg.get("id"), "success": False,
                        "error": "فقط مدیر سیستم مجاز به تغییر تعداد کلیدها است.",
                    }, ensure_ascii=False))
                    continue
                try:
                    requested_count = int(msg.get("active_relay_count"))
                except (TypeError, ValueError):
                    requested_count = 0
                if requested_count not in range(1, 17):
                    await ws.send(json.dumps({
                        "type": "relay_config_ack", "id": msg.get("id"), "success": False,
                        "error": "تعداد کلیدهای فعال باید بین ۱ تا ۱۶ باشد.",
                    }, ensure_ascii=False))
                    continue
                used_schedules = [
                    item for item in state.relay_schedules.values()
                    if int(item.get("channel", 0)) > requested_count
                ]
                used_scenes = [
                    item for item in state.scenes.values()
                    if any(int(channel) > requested_count for channel in (item.get("targets") or {}).keys())
                ]
                if used_schedules or used_scenes:
                    await ws.send(json.dumps({
                        "type": "relay_config_ack", "id": msg.get("id"), "success": False,
                        "active_relay_count": state.active_relay_count,
                        "error": "تغییر تعداد باعث غیرفعال‌شدن کلیدهای استفاده‌شده در سناریو یا زمان‌بندی می‌شود. ابتدا آن سناریوها و زمان‌بندی‌ها را ویرایش کنید.",
                    }, ensure_ascii=False))
                    continue
                async with state.relay_operation_lock:
                    failed_off = []
                    if requested_count < state.active_relay_count:
                        for channel in range(requested_count + 1, 17):
                            if not state.driver.apply(channel, False):
                                failed_off.append(channel)
                            else:
                                state.relays[channel] = {
                                    "channel": channel,
                                    "state": "OFF",
                                    "updated_at": int(time.time() * 1000),
                                }
                        state.save_persistent_state()
                    if failed_off:
                        await ws.send(json.dumps({
                            "type": "relay_config_ack", "id": msg.get("id"), "success": False,
                            "active_relay_count": state.active_relay_count,
                            "error": "خاموش‌کردن برخی کانال‌های خارج از محدوده ناموفق بود؛ تعداد فعال تغییر نکرد.",
                            "failed_channels": failed_off,
                        }, ensure_ascii=False))
                        continue
                    state.active_relay_count = requested_count
                    state.save_server_settings()
                await ws.send(json.dumps({
                    "type": "relay_config_ack", "id": msg.get("id"), "success": True,
                    "active_relay_count": state.active_relay_count,
                }, ensure_ascii=False))
                await state.broadcast({
                    "type": "status_response",
                    "active_relay_count": state.active_relay_count,
                    "relays": list(state.relays.values()),
                })

            elif mtype == "relay_schedule_list":
                await ws.send(json.dumps({
                    "type": "relay_schedules",
                    "id": msg.get("id"),
                    "schedules": list(state.relay_schedules.values()),
                }, ensure_ascii=False))

            elif mtype == "relay_schedule_upsert":
                if not session["user"].get("can_control_relays", False):
                    await ws.send(json.dumps({"type": "relay_schedule_ack", "id": msg.get("id"), "success": False, "error": "اجازه مدیریت زمان‌بندی رله‌ها را ندارید."}))
                    continue
                schedule_id = str(msg.get("schedule_id") or "").strip()
                try:
                    channel = int(msg.get("channel"))
                except (TypeError, ValueError):
                    channel = 0
                action = str(msg.get("action") or "").upper()
                clock = str(msg.get("time") or "")
                days = msg.get("days")
                enabled = bool(msg.get("enabled", True))
                try:
                    datetime.strptime(clock, "%H:%M")
                except ValueError:
                    clock = ""
                valid_days = isinstance(days, list) and all(isinstance(d, int) and 0 <= d <= 6 for d in days)
                timezone_id = str(msg.get("timezone_id") or "UTC")
                try:
                    ZoneInfo(timezone_id)
                except Exception:
                    timezone_id = ""
                if not schedule_id or channel not in range(1, state.active_relay_count + 1) or action not in {"ON", "OFF"} or not clock or not valid_days or not days or not timezone_id:
                    await ws.send(json.dumps({"type": "relay_schedule_ack", "id": msg.get("id"), "success": False, "error": "اطلاعات زمان‌بندی نامعتبر است؛ کانال، فرمان، ساعت و روزها را بررسی کنید."}))
                    continue
                previous = state.relay_schedules.get(schedule_id, {})
                state.relay_schedules[schedule_id] = {
                    "schedule_id": schedule_id,
                    "channel": channel,
                    "action": action,
                    "time": clock,
                    "days": sorted(set(days)),
                    "enabled": enabled,
                    "timezone_id": timezone_id,
                    "last_run_key": previous.get("last_run_key"),
                    "updated_at": int(time.time() * 1000),
                }
                state.save_relay_schedules()
                await ws.send(json.dumps({"type": "relay_schedule_ack", "id": msg.get("id"), "success": True, "schedule_id": schedule_id}))
                await ws.send(json.dumps({"type": "relay_schedules", "schedules": list(state.relay_schedules.values())}, ensure_ascii=False))

            elif mtype == "relay_schedule_delete":
                if not session["user"].get("can_control_relays", False):
                    await ws.send(json.dumps({"type": "relay_schedule_ack", "id": msg.get("id"), "success": False, "error": "اجازه مدیریت زمان‌بندی رله‌ها را ندارید."}))
                    continue
                schedule_id = str(msg.get("schedule_id") or "").strip()
                existed = state.relay_schedules.pop(schedule_id, None) is not None
                if existed:
                    state.save_relay_schedules()
                await ws.send(json.dumps({"type": "relay_schedule_ack", "id": msg.get("id"), "success": existed, "schedule_id": schedule_id}))
                await ws.send(json.dumps({"type": "relay_schedules", "schedules": list(state.relay_schedules.values())}, ensure_ascii=False))

            elif mtype == "scene_upsert":
                if not session["user"].get("can_execute_scenes", False):
                    await ws.send(json.dumps({"type": "scene_ack", "id": msg.get("id"), "success": False, "error": "اجازه مدیریت سناریوها را ندارید."}))
                    continue
                scene_id, name, targets = str(msg.get("scene_id") or "").strip(), str(msg.get("name") or "").strip(), msg.get("targets")
                if not scene_id or not name or not isinstance(targets, dict) or not targets:
                    await ws.send(json.dumps({"type": "scene_ack", "id": msg.get("id"), "success": False, "error": "اطلاعات سناریو ناقص است."}))
                    continue
                normalized, valid = {}, True
                for ch_raw, act_raw in targets.items():
                    try: ch = int(ch_raw)
                    except (TypeError, ValueError):
                        valid = False
                        break
                    act = str(act_raw).upper()
                    # Keep scene definitions for all physical channels (1..16), even when
                    # some channels are temporarily disabled in the active relay configuration.
                    # Execution paths still filter against active_relay_count.
                    if ch not in range(1, 17) or act not in {"ON", "OFF", "TRUE", "FALSE"}:
                        valid = False
                        break
                    normalized[str(ch)] = "ON" if act in {"ON", "TRUE"} else "OFF"
                if not valid:
                    await ws.send(json.dumps({"type": "scene_ack", "id": msg.get("id"), "success": False, "error": "کانال یا وضعیت رله نامعتبر است."}))
                    continue
                delays_raw = msg.get("command_delays_seconds") or {}
                delays: Dict[str, int] = {}
                if not isinstance(delays_raw, dict):
                    await ws.send(json.dumps({"type": "scene_ack", "id": msg.get("id"), "success": False, "error": "زمان اجرای فرمان‌های سناریو نامعتبر است."}))
                    continue
                delays_valid = True
                for raw_ch, raw_delay in delays_raw.items():
                    try:
                        delay_seconds = int(raw_delay)
                        delay_channel = int(raw_ch)
                    except (TypeError, ValueError):
                        delays_valid = False
                        break
                    if delay_channel not in range(1, 17) or str(delay_channel) not in normalized or delay_seconds < 0 or delay_seconds > 86400:
                        delays_valid = False
                        break
                    delays[str(delay_channel)] = delay_seconds
                if not delays_valid:
                    await ws.send(json.dumps({"type": "scene_ack", "id": msg.get("id"), "success": False, "error": "تاخیر فرمان باید بین صفر تا ۸۶۴۰۰ ثانیه باشد."}))
                    continue

                schedule_raw = msg.get("schedule") or {}
                if not isinstance(schedule_raw, dict):
                    schedule_raw = {}
                schedule = {
                    "enabled": bool(schedule_raw.get("enabled", False)),
                    "start_date": str(schedule_raw.get("start_date") or ""),
                    "start_time": str(schedule_raw.get("start_time") or ""),
                    "end_time": str(schedule_raw.get("end_time") or "23:59"),
                    "end_date": str(schedule_raw.get("end_date") or ""),
                    "days": schedule_raw.get("days") or [],
                    # Use the Pi local timezone when the app sends no timezone or its legacy UTC default.
                    "timezone_id": (str(schedule_raw.get("timezone_id") or os.environ.get("TZ") or "Asia/Tehran")
                                    if str(schedule_raw.get("timezone_id") or "UTC") != "UTC"
                                    else str(os.environ.get("TZ") or "Asia/Tehran")),
                    "last_run_key": state.scenes.get(scene_id, {}).get("schedule", {}).get("last_run_key"),
                }
                if schedule["enabled"]:
                    try:
                        ZoneInfo(schedule["timezone_id"])
                        start_day = datetime.strptime(schedule["start_date"], "%Y-%m-%d").date()
                        end_day = datetime.strptime(schedule["end_date"], "%Y-%m-%d").date()
                        start_clock = datetime.strptime(schedule["start_time"], "%H:%M")
                        end_clock = datetime.strptime(schedule["end_time"], "%H:%M")
                        valid_scene_days = isinstance(schedule["days"], list) and bool(schedule["days"]) and all(isinstance(d, int) and 0 <= d <= 6 for d in schedule["days"])
                        if end_day < start_day or end_clock <= start_clock or not valid_scene_days:
                            raise ValueError("invalid date range or weekdays")
                    except Exception:
                        await ws.send(json.dumps({"type": "scene_ack", "id": msg.get("id"), "success": False, "error": "تاریخ، ساعت یا روزهای زمان‌بندی سناریو نامعتبر است."}))
                        continue
                    schedule["days"] = sorted(set(schedule["days"]))
                state.scenes[scene_id] = {
                    "scene_id": scene_id,
                    "name": name,
                    "icon": str(msg.get("icon") or "home"),
                    "targets": normalized,
                    "command_delays_seconds": delays,
                    "schedule": schedule,
                    "updated_at": int(time.time() * 1000),
                }
                state.save_scenes()
                await ws.send(json.dumps({"type": "scene_ack", "id": msg.get("id"), "success": True, "scene_id": scene_id}))

            elif mtype == "scene_delete":
                if not can_delete_scene(session["user"]):
                    await ws.send(json.dumps({"type": "scene_ack", "id": msg.get("id"), "success": False, "error": "اجازه مدیریت سناریوها را ندارید."}))
                    continue
                scene_id = str(msg.get("scene_id") or "").strip()
                existed = state.scenes.pop(scene_id, None) is not None
                if existed: state.save_scenes()
                await ws.send(json.dumps({"type": "scene_ack", "id": msg.get("id"), "success": existed, "scene_id": scene_id, "error": None if existed else "سناریو یافت نشد."}))

            elif mtype == "scene_execute":
                if not session["user"].get("can_execute_scenes", False):
                    await ws.send(json.dumps({"type": "scene_result", "id": msg.get("id"), "scene_id": msg.get("scene_id"), "total": 0, "succeeded_channels": [], "failed_channels": [], "error": "اجازه اجرای سناریو را ندارید."}))
                    continue
                targets = msg.get("targets", {})
                if not isinstance(targets, dict) or not targets:
                    await ws.send(json.dumps({"type": "scene_result", "id": msg.get("id"), "scene_id": msg.get("scene_id"), "total": 0, "succeeded_channels": [], "failed_channels": [], "error": "سناریو فاقد فرمان معتبر است."}))
                    continue
                validated = {}
                for raw_ch, raw_act in targets.items():
                    try: ch = int(raw_ch)
                    except (TypeError, ValueError): continue
                    act = str(raw_act).upper()
                    if ch in range(1, state.active_relay_count + 1) and act in {"ON", "OFF", "TRUE", "FALSE"}:
                        validated[ch] = act in {"ON", "TRUE"}
                if not validated:
                    await ws.send(json.dumps({
                        "type": "scene_result",
                        "id": msg.get("id"),
                        "scene_id": msg.get("scene_id"),
                        "total": 0,
                        "succeeded_channels": [],
                        "failed_channels": [],
                        "error": "هیچ فرمانی برای کانال فعال وجود ندارد.",
                    }, ensure_ascii=False))
                    continue
                delays_raw = msg.get("command_delays_seconds") or {}
                delays: Dict[int, int] = {}
                if isinstance(delays_raw, dict):
                    for raw_ch, raw_delay in delays_raw.items():
                        try:
                            ch_delay = int(raw_ch)
                            seconds = int(raw_delay)
                            if ch_delay in validated and 0 <= seconds <= 86400:
                                delays[ch_delay] = seconds
                        except (TypeError, ValueError):
                            pass
                asyncio.create_task(
                    execute_scene_for_client(
                        ws=ws,
                        request_id=str(msg.get("id") or ""),
                        scene_id=str(msg.get("scene_id") or ""),
                        scene_name=str(msg.get("scene_name") or ""),
                        targets=validated,
                        delays=delays,
                        actor=actor,
                    )
                )

            elif mtype == "security_command":
                if role != "admin":
                    await ws.send(json.dumps({"type": "security_update", "security_mode": state.security["mode"], "error": "تغییر وضعیت امنیت نیازمند دسترسی مدیر است."}))
                    continue
                act = normalize_security_action(msg.get("action"))
                if act is None:
                    await ws.send(json.dumps({
                        "type": "security_update",
                        "security_mode": state.security["mode"],
                        "error": "فرمان امنیتی نامعتبر است.",
                    }, ensure_ascii=False))
                    continue
                now = int(time.time() * 1000)
                if act in {"ARM_HOME", "ARM_AWAY"}:
                    requested_sensor_ids = msg.get("sensor_ids")
                    known_sensors = {str(sensor["id"]): sensor for sensor in state.sensors}
                    selected_sensor_ids = sorted({
                        sensor_id.strip()
                        for sensor_id in requested_sensor_ids
                        if isinstance(sensor_id, str) and sensor_id.strip()
                    }) if isinstance(requested_sensor_ids, list) else []
                    unknown_sensor_ids = [sensor_id for sensor_id in selected_sensor_ids if sensor_id not in known_sensors]
                    offline_sensor_ids = [
                        sensor_id for sensor_id in selected_sensor_ids
                        if sensor_id in known_sensors and not bool(known_sensors[sensor_id].get("online", False))
                    ]
                    if not selected_sensor_ids or unknown_sensor_ids:
                        await ws.send(json.dumps({
                            "type": "security_update",
                            "security_mode": state.security["mode"],
                            "arm_home_sensor_ids": state.security["arm_home_sensor_ids"],
                            "arm_away_sensor_ids": state.security["arm_away_sensor_ids"],
                            "error": "برای مسلح‌سازی، حسگرهای معتبر را انتخاب کنید.",
                        }, ensure_ascii=False))
                        continue
                    if offline_sensor_ids:
                        await ws.send(json.dumps({
                            "type": "security_update",
                            "security_mode": state.security["mode"],
                            "active_alerts": state.security["active_alerts"],
                            "alert_history": state.security["alert_history"],
                            "arm_home_sensor_ids": state.security["arm_home_sensor_ids"],
                            "arm_away_sensor_ids": state.security["arm_away_sensor_ids"],
                            "error": "مسلح‌سازی انجام نشد؛ این حسگرها آفلاین هستند: " + "، ".join(offline_sensor_ids),
                        }, ensure_ascii=False))
                        continue
                    if act == "ARM_HOME":
                        state.security["arm_home_sensor_ids"] = selected_sensor_ids
                        state.security["mode"] = "armed_home"
                    else:
                        state.security["arm_away_sensor_ids"] = selected_sensor_ids
                        state.security["mode"] = "armed_away"
                elif act == "DISARM":
                    state.security["mode"] = "disarmed"
                elif act == "ACK_ALARM":
                    # Acknowledgement is audit-only. Do not clear active alerts or disarm.
                    known_history_ids = {str(item.get("id")) for item in state.security["alert_history"]}
                    for alert in state.security["active_alerts"]:
                        alert["acknowledged"] = True
                        alert["acknowledged_by"] = actor
                        if str(alert.get("id")) not in known_history_ids:
                            state.security["alert_history"].insert(0, dict(alert))
                            known_history_ids.add(str(alert.get("id")))
                state.security["updated_by"] = actor
                state.security["updated_at"] = now
                state.save_persistent_state()
                state.append_log("security_alert", f"امنیت: {state.security['mode']}", f"توسط {actor}", actor)
                await state.broadcast({
                    "type": "security_update",
                    "security_mode": state.security["mode"],
                    "active_alerts": state.security["active_alerts"],
                    "alert_history": state.security["alert_history"],
                    "arm_home_sensor_ids": state.security["arm_home_sensor_ids"],
                    "arm_away_sensor_ids": state.security["arm_away_sensor_ids"],
                    "updated_by": actor,
                    "updated_at": now,
                })

            elif mtype == "user_command":
                if role != "admin":
                    await ws.send(json.dumps({"type": "users_list", "error": "فقط مدیر مجاز به مدیریت کاربران است."}, ensure_ascii=False))
                    continue
                act = str(msg.get("action") or "").upper()
                user_error = None
                if act == "LIST":
                    pass
                elif act == "CREATE":
                    uname = str(msg.get("username") or "").strip()
                    display_name = str(msg.get("display_name") or uname).strip()
                    u_role = str(msg.get("role") or "user").lower()
                    valid_username = (
                        3 <= len(uname) <= 32
                        and not any(ch.isspace() or ord(ch) < 32 or ch in "/\\" for ch in uname)
                    )
                    if not valid_username or not display_name or len(display_name) > 64:
                        user_error = "نام کاربری باید ۳ تا ۳۲ نویسه بدون فاصله و نام نمایشی حداکثر ۶۴ نویسه باشد."
                    elif uname in state.users:
                        user_error = "این نام کاربری قبلاً ثبت شده است."
                    elif u_role not in {"admin", "user", "guest"} or not valid_password_material(msg.get("password_hash"), msg.get("salt")):
                        user_error = "نقش یا اطلاعات رمز عبور معتبر نیست."
                    else:
                        state.users[uname] = {
                            "id": f"usr_{uuid.uuid4().hex[:8]}",
                            "username": uname,
                            "display_name": display_name,
                            "role": u_role,
                            "salt": msg.get("salt"),
                            "password_hash": str(msg.get("password_hash")).lower(),
                            "password_iterations": PASSWORD_HASH_ITERATIONS,
                            "can_control_relays": u_role != "guest",
                            "can_execute_scenes": u_role != "guest",
                            "can_manage_security": u_role == "admin",
                            "can_manage_users": u_role == "admin",
                            "is_active": True,
                            "last_login_at": None,
                        }
                elif act == "UPDATE":
                    uid = str(msg.get("user_id") or "")
                    target = next((item for item in state.users.values() if str(item.get("id")) == uid), None)
                    wants_password = msg.get("password_hash") is not None or msg.get("salt") is not None
                    if target is None:
                        user_error = "کاربر موردنظر پیدا نشد."
                    elif wants_password and target.get("id") == session["user"].get("id"):
                        user_error = "برای تغییر رمز خودتان از تنظیمات و با وارد کردن رمز فعلی استفاده کنید."
                    elif wants_password and not valid_password_material(msg.get("password_hash"), msg.get("salt")):
                        user_error = "اطلاعات رمز جدید معتبر نیست."
                    elif msg.get("role") is not None and str(msg.get("role")).lower() not in {"admin", "user", "guest"}:
                        user_error = "نقش کاربر معتبر نیست."
                    elif msg.get("is_active") is not None and not isinstance(msg.get("is_active"), bool):
                        user_error = "وضعیت فعال‌بودن کاربر معتبر نیست."
                    else:
                        candidate = dict(target)
                        if msg.get("display_name") is not None:
                            display_name = str(msg.get("display_name")).strip()
                            if not display_name or len(display_name) > 64:
                                user_error = "نام نمایشی باید بین ۱ تا ۶۴ نویسه باشد."
                            else:
                                candidate["display_name"] = display_name
                        if user_error is None and msg.get("role") is not None:
                            candidate["role"] = str(msg.get("role")).lower()
                            candidate["can_control_relays"] = candidate["role"] != "guest"
                            candidate["can_execute_scenes"] = candidate["role"] != "guest"
                            candidate["can_manage_security"] = candidate["role"] == "admin"
                            candidate["can_manage_users"] = candidate["role"] == "admin"
                        if user_error is None and msg.get("is_active") is not None:
                            candidate["is_active"] = msg["is_active"]
                        if user_error is None and wants_password:
                            candidate["password_hash"] = str(msg.get("password_hash")).lower()
                            candidate["salt"] = msg.get("salt")
                            candidate["password_iterations"] = PASSWORD_HASH_ITERATIONS
                        if user_error is None:
                            if target.get("id") == session["user"].get("id") and (
                                candidate.get("role") != "admin" or not candidate.get("is_active", True)
                            ):
                                user_error = "مدیر نمی‌تواند حساب فعال یا نقش مدیریتی خودش را حذف کند."
                            else:
                                active_admins = sum(
                                    1 for item in state.users.values()
                                    if item.get("id") != uid and item.get("role") == "admin" and item.get("is_active", True)
                                )
                                if candidate.get("role") == "admin" and candidate.get("is_active", True):
                                    active_admins += 1
                                if active_admins < 1:
                                    user_error = "حداقل یک مدیر فعال باید در سامانه باقی بماند."
                        if user_error is None:
                            old_role = target.get("role")
                            old_active = target.get("is_active", True)
                            target.update(candidate)
                            if wants_password or old_role != target.get("role") or old_active != target.get("is_active", True):
                                await revoke_user_sessions(
                                    uid,
                                    "دسترسی این حساب تغییر کرده است؛ دوباره وارد شوید.",
                                )
                elif act == "DELETE":
                    uid = str(msg.get("user_id") or "")
                    target_key = next((key for key, value in state.users.items() if str(value.get("id")) == uid), None)
                    if target_key is None:
                        user_error = "کاربر موردنظر پیدا نشد."
                    else:
                        target = state.users[target_key]
                        active_admins = sum(
                            1 for item in state.users.values()
                            if item.get("id") != uid and item.get("role") == "admin" and item.get("is_active", True)
                        )
                        if target.get("role") == "admin" and target.get("is_active", True) and active_admins < 1:
                            user_error = "آخرین مدیر فعال سامانه قابل حذف نیست."
                        else:
                            await revoke_user_sessions(uid, "حساب کاربری حذف شده است؛ دوباره وارد شوید.")
                            state.users.pop(target_key, None)
                else:
                    user_error = "فرمان مدیریت کاربر معتبر نیست."

                if user_error is not None:
                    await ws.send(json.dumps({"type": "users_list", "error": user_error}, ensure_ascii=False))
                    continue
                write_json_atomic(USERS_FILE, state.users)
                await ws.send(json.dumps({
                    "type": "users_list",
                    "users": [{k: v for k, v in u.items() if k not in ("password_hash", "salt", "password_iterations")} for u in state.users.values()],
                }, ensure_ascii=False))

    finally:
        state.clients.pop(ws, None)


async def relay_schedule_loop() -> None:
    """Execute persisted relay schedules on the Pi, independent of the mobile app."""
    while True:
        try:
            changed = False
            for schedule in list(state.relay_schedules.values()):
                if not schedule.get("enabled", True):
                    continue
                try:
                    zone = ZoneInfo(schedule.get("timezone_id") or "UTC")
                except Exception:
                    continue
                now = datetime.now(zone)
                weekday = now.weekday()  # Monday=0 ... Sunday=6
                clock = now.strftime("%H:%M")
                date_key = now.date().isoformat()
                scheduled_clock = str(schedule.get("time") or "")
                if weekday not in schedule.get("days", []) or not schedule_is_due(now, scheduled_clock):
                    continue
                run_key = f"{date_key}T{scheduled_clock}"
                if schedule.get("last_run_key") == run_key:
                    continue
                channel = int(schedule.get("channel", 0))
                action = str(schedule.get("action", "")).upper()
                if channel not in range(1, state.active_relay_count + 1) or action not in {"ON", "OFF"}:
                    continue
                attempt_at = float(schedule.get("last_attempt_at", 0) or 0)
                if time.time() - attempt_at < 30:
                    continue
                success, updated_at = await apply_relay_state(channel, action == "ON")
                if success:
                    state.append_log(
                        "relay_change",
                        f"زمان‌بندی رله {channel:02d} -> {action}",
                        f"اجرای خودکار در ساعت {clock}",
                        actor="scheduler",
                        channel=channel,
                    )
                    await state.broadcast({
                        "type": "relay_update",
                        "channel": channel,
                        "state": action,
                        "updated_at": int(time.time() * 1000),
                        "scheduled": True,
                        "simulated": state.driver.is_simulation,
                    })
                if success:
                    schedule["last_run_key"] = run_key
                    schedule.pop("last_attempt_at", None)
                else:
                    schedule["last_attempt_at"] = time.time()
                changed = True
            if changed:
                state.save_relay_schedules()
        except Exception as exc:
            print(f"Relay scheduler error: {exc}")
        await asyncio.sleep(5)


async def execute_scheduled_scene(scene: Dict[str, Any], run_key: str) -> bool:
    targets = scene.get("targets") or {}
    delays = scene.get("command_delays_seconds") or {}
    normalized: Dict[int, bool] = {}
    for raw_channel, raw_action in targets.items():
        try:
            channel = int(raw_channel)
            action = str(raw_action).upper()
        except (TypeError, ValueError):
            continue
        if channel in range(1, state.active_relay_count + 1) and action in {"ON", "OFF"}:
            normalized[channel] = action == "ON"
    ordered = sorted(
        normalized.items(),
        key=lambda item: (int(delays.get(str(item[0]), 0) or 0), item[0]),
    )
    elapsed_delay = 0
    succeeded, failed = [], []
    for channel, turn_on in ordered:
        try:
            requested_delay = max(0, min(86400, int(delays.get(str(channel), 0) or 0)))
        except (TypeError, ValueError):
            requested_delay = 0
        wait_seconds = max(0, requested_delay - elapsed_delay)
        if wait_seconds:
            await asyncio.sleep(wait_seconds)
        elapsed_delay = max(elapsed_delay, requested_delay)
        action = "ON" if turn_on else "OFF"
        success, updated_at = await apply_relay_state(channel, turn_on)
        if success:
            succeeded.append(channel)
            await state.broadcast({
                "type": "relay_update",
                "channel": channel,
                "state": action,
                "updated_at": updated_at,
                "scheduled_scene": scene.get("scene_id"),
                "simulated": state.driver.is_simulation,
            })
        else:
            failed.append(channel)
    state.append_log(
        "scene_execution",
        f"اجرای زمان‌بندی‌شده سناریو: {scene.get('name', scene.get('scene_id'))}",
        f"موفق: {len(succeeded)}، ناموفق: {len(failed)}، نوبت: {run_key}",
        actor="scheduler",
    )
    return not failed and bool(ordered)


async def scene_schedule_loop() -> None:
    """Execute saved scene schedules using the Pi local timezone by default."""
    while True:
        try:
            changed = False
            disabled_events: List[Dict[str, str]] = []
            for scene in list(state.scenes.values()):
                schedule = scene.get("schedule") or {}
                if not schedule.get("enabled", False):
                    continue

                scene_id = str(scene.get("scene_id") or scene.get("id") or "")
                try:
                    configured_timezone = str(schedule.get("timezone_id") or "").strip()
                    # The Android client historically supplied UTC as its default.
                    # For this installation, use the Pi's configured local timezone instead.
                    timezone_name = (
                        configured_timezone
                        if configured_timezone and configured_timezone != "UTC"
                        else str(os.environ.get("TZ") or "Asia/Tehran")
                    )
                    zone = ZoneInfo(timezone_name)
                    now = datetime.now(zone)
                    today = now.date()
                    clock = now.strftime("%H:%M")
                    weekday = now.weekday()
                    date_key = today.isoformat()

                    start_date = datetime.strptime(schedule.get("start_date", ""), "%Y-%m-%d").date()
                    end_date = datetime.strptime(schedule.get("end_date", ""), "%Y-%m-%d").date()
                    start_time = str(schedule.get("start_time") or "")
                    end_time = str(schedule.get("end_time") or "23:59")
                    datetime.strptime(start_time, "%H:%M")
                    datetime.strptime(end_time, "%H:%M")
                    if end_time <= start_time:
                        raise ValueError("invalid scene schedule time window")
                    days = schedule.get("days")
                    if not isinstance(days, list) or not days or any(
                        not isinstance(day, int) or day < 0 or day > 6 for day in days
                    ):
                        raise ValueError("invalid scene schedule weekdays")
                except Exception as exc:
                    schedule["enabled"] = False
                    changed = True
                    disabled_events.append({
                        "type": "scene_schedule_disabled",
                        "scene_id": scene_id,
                        "reason": "invalid_schedule",
                    })
                    print(f"Disabled invalid scene schedule {scene_id}: {exc}")
                    continue

                if today > end_date:
                    schedule["enabled"] = False
                    changed = True
                    disabled_events.append({
                        "type": "scene_schedule_disabled",
                        "scene_id": scene_id,
                        "reason": "end_date",
                    })
                    continue

                # Disable at the configured end time on the final scheduled date.
                # This only disables the schedule; it never changes relay states.
                if today == end_date and clock >= end_time:
                    schedule["enabled"] = False
                    changed = True
                    disabled_events.append({
                        "type": "scene_schedule_disabled",
                        "scene_id": scene_id,
                        "reason": "end_time",
                    })
                    continue

                if today < start_date or weekday not in days:
                    continue

                # The scene runs once at start_time only. end_time is an upper
                # boundary for the permitted daily window; it never triggers OFF.
                if not (start_time <= clock < end_time) or not schedule_is_due(now, start_time):
                    continue

                scene_targets = scene.get("targets") or {}
                has_active_target = False
                if isinstance(scene_targets, dict):
                    for raw_channel in scene_targets:
                        try:
                            channel = int(raw_channel)
                        except (TypeError, ValueError):
                            continue
                        if channel in range(1, state.active_relay_count + 1):
                            has_active_target = True
                            break
                if not has_active_target:
                    # Do not consume this schedule occurrence when all saved targets
                    # are temporarily outside the active relay configuration.
                    continue

                run_key = f"{date_key}T{start_time}"
                if schedule.get("last_run_key") == run_key:
                    continue
                attempt_at = float(schedule.get("last_attempt_at", 0) or 0)
                if time.time() - attempt_at < 30:
                    continue
                run_token = f"{scene_id}:{run_key}"
                if run_token in scheduled_scene_runs:
                    continue
                schedule["last_attempt_at"] = time.time()
                changed = True
                scheduled_scene_runs.add(run_token)
                asyncio.create_task(run_scheduled_scene(dict(scene), run_key))

            # Persist the disabled state before notifying connected clients.
            if changed:
                state.save_scenes()
            for event in disabled_events:
                await state.broadcast(event)
        except Exception as exc:
            print(f"Scene scheduler error: {exc}")
        await asyncio.sleep(5)


async def main() -> None:
    host = os.environ.get("SMARTHOME_HOST", "0.0.0.0")
    port = int(os.environ.get("SMARTHOME_PORT", "8766"))
    cert_file = os.environ.get("SMARTHOME_TLS_CERT")
    key_file = os.environ.get("SMARTHOME_TLS_KEY")
    ssl_ctx = None
    if cert_file and key_file:
        ssl_ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        ssl_ctx.load_cert_chain(certfile=cert_file, keyfile=key_file)

    print(f"SMART HOME WebSocket Server listening on {host}:{port}/ws (GPIO={GPIO_AVAILABLE})")
    async with websockets.serve(handle_client, host, port, ssl=ssl_ctx):
        scheduler_tasks = [
            asyncio.create_task(relay_schedule_loop()),
            asyncio.create_task(scene_schedule_loop()),
        ]
        try:
            await asyncio.Future()
        finally:
            for task in scheduler_tasks:
                task.cancel()
            for task in scheduler_tasks:
                with contextlib.suppress(asyncio.CancelledError):
                    await task


if __name__ == "__main__":
    asyncio.run(main())
