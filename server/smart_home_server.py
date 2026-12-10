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
import base64
import hashlib
import json
import os
import secrets
import ssl
import time
import uuid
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

# BCM GPIO pin mapping for 16-channel relay board on Raspberry Pi 3 Model B+
RELAY_GPIO_PINS: Dict[int, int] = {
    1: 2, 2: 3, 3: 4, 4: 17,
    5: 27, 6: 22, 7: 10, 8: 9,
    9: 11, 10: 5, 11: 6, 12: 13,
    13: 19, 14: 26, 15: 14, 16: 15,
}
ACTIVE_LOW = True  # Most opto-isolated 16-channel relay boards are active-low


def pbkdf2_hex(password: str, salt_b64: str, iterations: int = 100_000) -> str:
    salt = base64.b64decode(salt_b64)
    dk = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, iterations, dklen=32)
    return dk.hex()


class HardwareRelayDriver:
    def __init__(self) -> None:
        self.devices: Dict[int, Any] = {}
        if GPIO_AVAILABLE:
            for ch, pin in RELAY_GPIO_PINS.items():
                self.devices[ch] = OutputDevice(pin, active_high=not ACTIVE_LOW, initial_value=False)

    def apply(self, channel: int, turn_on: bool) -> bool:
        if channel not in range(1, 17):
            return False
        if GPIO_AVAILABLE and channel in self.devices:
            if turn_on:
                self.devices[channel].on()
            else:
                self.devices[channel].off()
        return True


class SmartHomeServerState:
    def __init__(self) -> None:
        DATA_DIR.mkdir(parents=True, exist_ok=True)
        self.driver = HardwareRelayDriver()
        self.relays: Dict[int, Dict[str, Any]] = {
            ch: {"channel": ch, "state": "OFF", "updated_at": int(time.time() * 1000)}
            for ch in range(1, 17)
        }
        self.security: Dict[str, Any] = {
            "mode": "disarmed",
            "active_alerts": [],
            "alert_history": [],
            "updated_by": "system",
            "updated_at": int(time.time() * 1000),
        }
        self.sensors: List[Dict[str, Any]] = [
            {"id": "sen_door_1", "name": "سنسور درب ورودی", "category": "door", "location": "ورودی اصلی", "value": "بسته", "unit": "", "online": True, "alert": False, "updated_at": int(time.time() * 1000)},
            {"id": "sen_win_1", "name": "سنسور پنجره پذیرایی", "category": "window", "location": "پذیرایی", "value": "بسته", "unit": "", "online": True, "alert": False, "updated_at": int(time.time() * 1000)},
            {"id": "sen_temp_1", "name": "دماسنج سالن", "category": "temperature", "location": "سالن اصلی", "value": "23.5", "unit": "°C", "online": True, "alert": False, "updated_at": int(time.time() * 1000)},
            {"id": "sen_hum_1", "name": "رطوبت‌سنج سالن", "category": "humidity", "location": "سالن اصلی", "value": "42", "unit": "%", "online": True, "alert": False, "updated_at": int(time.time() * 1000)},
            {"id": "sen_water_1", "name": "نشت آب آشپزخانه", "category": "water_leak", "location": "آشپزخانه", "value": "خشک", "unit": "", "online": True, "alert": False, "updated_at": int(time.time() * 1000)},
            {"id": "sen_smoke_1", "name": "سنسور دود پارکینگ", "category": "smoke", "location": "پارکینگ", "value": "عادی", "unit": "ppm", "online": True, "alert": False, "updated_at": int(time.time() * 1000)},
            {"id": "sen_fire_1", "name": "اعلام حریق موتورخانه", "category": "fire", "location": "موتورخانه", "value": "عادی", "unit": "", "online": True, "alert": False, "updated_at": int(time.time() * 1000)},
        ]
        self.power: Dict[str, Any] = {
            "grid_online": True,
            "ups_supported": True,
            "ups_on_battery": False,
            "ups_battery_percent": 98,
            "ups_load_percent": 22,
            "voltage": 223.4,
            "updated_at": int(time.time() * 1000),
        }
        self.users: Dict[str, Dict[str, Any]] = {}
        self.logs: List[Dict[str, Any]] = []
        self.clients: Dict[Any, Dict[str, Any]] = {}
        self.load_persistent_state()

    def load_persistent_state(self) -> None:
        if STATE_FILE.exists():
            saved = json.loads(STATE_FILE.read_text(encoding="utf-8"))
            for item in saved.get("relays", []):
                ch = int(item["channel"])
                if ch in self.relays:
                    turn_on = item.get("state") == "ON"
                    self.driver.apply(ch, turn_on)
                    self.relays[ch] = item
            if "security" in saved:
                self.security = saved["security"]
        else:
            self.save_persistent_state()

        if USERS_FILE.exists():
            self.users = json.loads(USERS_FILE.read_text(encoding="utf-8"))
        else:
            admin_salt = base64.b64encode(secrets.token_bytes(16)).decode("ascii")
            self.users = {
                "admin": {
                    "id": "usr_admin",
                    "username": "admin",
                    "display_name": "مدیر سیستم",
                    "role": "admin",
                    "salt": admin_salt,
                    "password_hash": pbkdf2_hex(os.environ.get("SMARTHOME_ADMIN_PASS", "admin1234"), admin_salt),
                    "can_control_relays": True,
                    "can_execute_scenes": True,
                    "can_manage_security": True,
                    "can_manage_users": True,
                    "is_active": True,
                    "last_login_at": None,
                }
            }
            USERS_FILE.write_text(json.dumps(self.users, ensure_ascii=False, indent=2), encoding="utf-8")

        if LOGS_FILE.exists():
            self.logs = json.loads(LOGS_FILE.read_text(encoding="utf-8"))

    def save_persistent_state(self) -> None:
        STATE_FILE.write_text(
            json.dumps({"relays": list(self.relays.values()), "security": self.security}, ensure_ascii=False, indent=2),
            encoding="utf-8",
        )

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
        LOGS_FILE.write_text(json.dumps(self.logs, ensure_ascii=False, indent=2), encoding="utf-8")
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


async def handle_client(ws: Any) -> None:
    session: Dict[str, Any] = {"authenticated": False, "nonce": None, "pending_user": None, "user": None}
    state.clients[ws] = session
    try:
        async for raw in ws:
            msg = json.loads(raw)
            mtype = msg.get("type")

            if mtype == "ping":
                await ws.send(json.dumps({"type": "pong", "id": msg.get("id")}))
                continue

            if mtype == "auth_challenge_request":
                uname = (msg.get("username") or "").strip()
                user = state.users.get(uname)
                if not user or not user.get("is_active", True):
                    await ws.send(json.dumps({"type": "auth_challenge", "id": msg.get("id"), "error": "کاربر یافت نشد یا غیرفعال است."}))
                    continue
                nonce = secrets.token_hex(16)
                session["nonce"] = nonce
                session["pending_user"] = uname
                await ws.send(json.dumps({
                    "type": "auth_challenge",
                    "id": msg.get("id"),
                    "salt": user["salt"],
                    "nonce": nonce,
                    "iterations": 100_000,
                }))
                continue

            if mtype == "auth":
                uname = (msg.get("username") or "").strip()
                user = state.users.get(uname)
                nonce = session.get("nonce")
                if not user or not nonce or msg.get("nonce") != nonce:
                    await ws.send(json.dumps({"type": "auth_result", "id": msg.get("id"), "success": False, "error": "احراز هویت نامعتبر است."}))
                    continue
                expected = hashlib.sha256(f"{user['password_hash']}:{nonce}".encode("utf-8")).hexdigest()
                if secrets.compare_digest(expected, msg.get("proof", "")):
                    session["authenticated"] = True
                    session["user"] = user
                    user["last_login_at"] = int(time.time() * 1000)
                    USERS_FILE.write_text(json.dumps(state.users, ensure_ascii=False, indent=2), encoding="utf-8")
                    await ws.send(json.dumps({
                        "type": "auth_result",
                        "id": msg.get("id"),
                        "success": True,
                        "username": user["username"],
                        "display_name": user["display_name"],
                        "role": user["role"],
                        "can_manage_security": user.get("can_manage_security", False),
                        "can_manage_users": user.get("can_manage_users", False),
                    }))
                else:
                    await ws.send(json.dumps({"type": "auth_result", "id": msg.get("id"), "success": False, "error": "نام کاربری یا رمز عبور نادرست است."}))
                continue

            if not session.get("authenticated"):
                await ws.send(json.dumps({"type": "error", "error": "احراز هویت الزامی است."}))
                continue

            actor = session["user"]["username"]
            role = session["user"]["role"]

            if mtype == "status_request":
                await ws.send(json.dumps({
                    "type": "status_response",
                    "id": msg.get("id"),
                    "relays": list(state.relays.values()),
                    "sensors": state.sensors,
                    "security_mode": state.security["mode"],
                    "active_alerts": state.security["active_alerts"],
                    "alert_history": state.security["alert_history"],
                    "updated_by": state.security["updated_by"],
                    "updated_at": state.security["updated_at"],
                    "power": state.power,
                    "users": [
                        {k: v for k, v in u.items() if k not in ("password_hash", "salt")}
                        for u in state.users.values()
                    ] if role == "admin" else None,
                    "logs": state.logs[:100],
                }, ensure_ascii=False))

            elif mtype == "command":
                if not session["user"].get("can_control_relays", True):
                    await ws.send(json.dumps({"type": "command_ack", "id": msg.get("id"), "channel": msg.get("channel"), "success": False, "error": "عدم دسترسی کنترل رله"}))
                    continue
                device = msg.get("device")
                action = (msg.get("action") or "").upper()
                turn_on = action == "ON"
                now = int(time.time() * 1000)

                if device == "relay":
                    ch = int(msg.get("channel", 0))
                    if state.driver.apply(ch, turn_on):
                        state.relays[ch] = {"channel": ch, "state": action, "updated_at": now}
                        state.save_persistent_state()
                        log = state.append_log("relay_change", f"RELAY_{ch:02d} -> {action}", f"توسط {actor}", actor, ch)
                        await ws.send(json.dumps({"type": "command_ack", "id": msg.get("id"), "channel": ch, "state": action, "success": True, "updated_at": now}))
                        await state.broadcast({"type": "relay_update", "channel": ch, "state": action, "updated_at": now})
                        await state.broadcast({"type": "event_log", "log": log})
                    else:
                        await ws.send(json.dumps({"type": "command_ack", "id": msg.get("id"), "channel": ch, "success": False, "error": "شماره کانال نامعتبر است."}))

                elif device == "relay_all":
                    results = []
                    for ch in range(1, 17):
                        ok = state.driver.apply(ch, turn_on)
                        if ok:
                            state.relays[ch] = {"channel": ch, "state": action, "updated_at": now}
                        results.append({"channel": ch, "state": action, "success": ok})
                    state.save_persistent_state()
                    state.append_log("relay_change", f"فرمان گروهی -> {action}", f"توسط {actor}", actor)
                    await ws.send(json.dumps({"type": "batch_command_ack", "id": msg.get("id"), "results": results}))
                    await state.broadcast({"type": "status_response", "relays": list(state.relays.values())})

            elif mtype == "scene_execute":
                targets = msg.get("targets", {})
                succeeded, failed = [], []
                total = len(targets)
                now = int(time.time() * 1000)
                for idx, (ch_str, act) in enumerate(targets.items(), start=1):
                    ch = int(ch_str)
                    turn_on = str(act).upper() == "ON"
                    if state.driver.apply(ch, turn_on):
                        state.relays[ch] = {"channel": ch, "state": "ON" if turn_on else "OFF", "updated_at": now}
                        succeeded.append(ch)
                    else:
                        failed.append(ch)
                    await ws.send(json.dumps({
                        "type": "scene_progress",
                        "scene_id": msg.get("scene_id"),
                        "scene_name": msg.get("scene_name"),
                        "completed": idx,
                        "total": total,
                        "succeeded_channels": succeeded,
                        "failed_channels": failed,
                    }))
                    await asyncio.sleep(0.05)
                state.save_persistent_state()
                state.append_log("scene_execution", f"سناریو: {msg.get('scene_name')}", f"موفق: {len(succeeded)}، ناموفق: {len(failed)}", actor)
                await ws.send(json.dumps({
                    "type": "scene_result",
                    "scene_id": msg.get("scene_id"),
                    "scene_name": msg.get("scene_name"),
                    "total": total,
                    "succeeded_channels": succeeded,
                    "failed_channels": failed,
                    "relays": list(state.relays.values()),
                }))

            elif mtype == "security_command":
                if role != "admin":
                    await ws.send(json.dumps({"type": "security_update", "security_mode": state.security["mode"], "error": "تغییر وضعیت امنیت نیازمند دسترسی مدیر است."}))
                    continue
                act = (msg.get("action") or "").upper()
                now = int(time.time() * 1000)
                if act == "ARM_HOME":
                    state.security["mode"] = "armed_home"
                elif act == "ARM_AWAY":
                    state.security["mode"] = "armed_away"
                elif act == "DISARM":
                    state.security["mode"] = "disarmed"
                elif act == "ACK_ALARM":
                    for a in state.security["active_alerts"]:
                        a["acknowledged"] = True
                        a["acknowledged_by"] = actor
                        state.security["alert_history"].insert(0, a)
                    state.security["active_alerts"] = []
                    if state.security["mode"] == "alarm_triggered":
                        state.security["mode"] = "disarmed"
                state.security["updated_by"] = actor
                state.security["updated_at"] = now
                state.save_persistent_state()
                state.append_log("security_alert", f"امنیت: {state.security['mode']}", f"توسط {actor}", actor)
                await state.broadcast({
                    "type": "security_update",
                    "security_mode": state.security["mode"],
                    "active_alerts": state.security["active_alerts"],
                    "alert_history": state.security["alert_history"],
                    "updated_by": actor,
                    "updated_at": now,
                })

            elif mtype == "user_command":
                if role != "admin":
                    await ws.send(json.dumps({"type": "users_list", "error": "فقط مدیر مجاز به مدیریت کاربران است."}))
                    continue
                act = (msg.get("action") or "").upper()
                if act == "CREATE":
                    uname = (msg.get("username") or "").strip()
                    if uname and uname not in state.users:
                        u_role = msg.get("role", "user")
                        state.users[uname] = {
                            "id": f"usr_{uuid.uuid4().hex[:8]}",
                            "username": uname,
                            "display_name": msg.get("display_name") or uname,
                            "role": u_role,
                            "salt": msg.get("salt"),
                            "password_hash": msg.get("password_hash"),
                            "can_control_relays": True,
                            "can_execute_scenes": u_role != "guest",
                            "can_manage_security": u_role == "admin",
                            "can_manage_users": u_role == "admin",
                            "is_active": True,
                            "last_login_at": None,
                        }
                        USERS_FILE.write_text(json.dumps(state.users, ensure_ascii=False, indent=2), encoding="utf-8")
                elif act == "UPDATE":
                    uid = msg.get("user_id")
                    for u in state.users.values():
                        if u["id"] == uid:
                            if msg.get("display_name"):
                                u["display_name"] = msg["display_name"]
                            if msg.get("role"):
                                u["role"] = msg["role"]
                                u["can_manage_security"] = u["role"] == "admin"
                                u["can_manage_users"] = u["role"] == "admin"
                            if msg.get("is_active") is not None:
                                u["is_active"] = bool(msg["is_active"])
                            break
                    USERS_FILE.write_text(json.dumps(state.users, ensure_ascii=False, indent=2), encoding="utf-8")
                elif act == "DELETE":
                    uid = msg.get("user_id")
                    target_key = next((k for k, v in state.users.items() if v["id"] == uid and k != "admin"), None)
                    if target_key:
                        state.users.pop(target_key, None)
                        USERS_FILE.write_text(json.dumps(state.users, ensure_ascii=False, indent=2), encoding="utf-8")
                await ws.send(json.dumps({
                    "type": "users_list",
                    "users": [{k: v for k, v in u.items() if k not in ("password_hash", "salt")} for u in state.users.values()],
                }, ensure_ascii=False))

    finally:
        state.clients.pop(ws, None)


async def main() -> None:
    host = os.environ.get("SMARTHOME_HOST", "0.0.0.0")
    port = int(os.environ.get("SMARTHOME_PORT", "8765"))
    cert_file = os.environ.get("SMARTHOME_TLS_CERT")
    key_file = os.environ.get("SMARTHOME_TLS_KEY")
    ssl_ctx = None
    if cert_file and key_file:
        ssl_ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        ssl_ctx.load_cert_chain(certfile=cert_file, keyfile=key_file)

    print(f"SMART HOME Raspberry Pi WebSocket Server listening on {host}:{port}/ws (GPIO={GPIO_AVAILABLE})")
    async with websockets.serve(handle_client, host, port, ssl=ssl_ctx):
        await asyncio.Future()


if __name__ == "__main__":
    asyncio.run(main())
