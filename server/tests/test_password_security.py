"""End-to-end password-security tests for the Smart Home WebSocket server.

Run:  python3 -m pytest server/tests -q      (or)      python3 server/tests/test_password_security.py

The test starts a real server process on a free port with a temporary data directory seeded with
LEGACY accounts (100k PBKDF2 iterations, no ``password_iterations`` field), then drives it with a
client that follows the same challenge/proof protocol as the Android app.
"""
import asyncio
import base64
import hashlib
import json
import os
import secrets
import socket
import subprocess
import sys
import tempfile
import time
from pathlib import Path

import websockets

SERVER = Path(os.environ.get("SMARTHOME_SERVER") or Path(__file__).resolve().parents[1] / "smart_home_server.py")
NEW, OLD = 600_000, 100_000


def pbk(password: str, salt_b64: str, iterations: int) -> str:
    return hashlib.pbkdf2_hmac("sha256", password.encode(), base64.b64decode(salt_b64), iterations, dklen=32).hex()


def proof(password: str, salt: str, nonce: str, iterations: int) -> str:
    return hashlib.sha256(f"{pbk(password, salt, iterations)}:{nonce}".encode()).hexdigest()


def material(password: str, iterations: int = NEW):
    salt = base64.b64encode(secrets.token_bytes(16)).decode()
    return salt, pbk(password, salt, iterations)


def legacy_user(username, role, password, uid):
    salt = base64.b64encode(secrets.token_bytes(16)).decode()
    return {
        "id": uid, "username": username, "display_name": username, "role": role, "salt": salt,
        "password_hash": pbk(password, salt, OLD),  # no "password_iterations": a pre-upgrade account
        "can_control_relays": True, "can_execute_scenes": True, "can_manage_security": role == "admin",
        "can_manage_users": role == "admin", "is_active": True, "last_login_at": None,
    }


class Server:
    def __enter__(self):
        self.dir = tempfile.TemporaryDirectory()
        users = {"admin": legacy_user("admin", "admin", "legacy-admin-pass", "usr_admin"),
                 "sara": legacy_user("sara", "user", "sara-old-pass", "usr_sara")}
        Path(self.dir.name, "users.json").write_text(json.dumps(users))
        with socket.socket() as s:
            s.bind(("127.0.0.1", 0))
            self.port = s.getsockname()[1]
        env = dict(os.environ, SMARTHOME_DATA_DIR=self.dir.name, SMARTHOME_PORT=str(self.port), SMARTHOME_HOST="127.0.0.1")
        self.proc = subprocess.Popen([sys.executable, str(SERVER)], env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        for _ in range(50):
            try:
                socket.create_connection(("127.0.0.1", self.port), timeout=0.2).close()
                break
            except OSError:
                time.sleep(0.1)
        self.url = f"ws://127.0.0.1:{self.port}/ws"
        self.users_file = Path(self.dir.name, "users.json")
        return self

    def __exit__(self, *exc):
        self.proc.terminate()
        self.proc.wait(5)
        self.dir.cleanup()


async def rpc(ws, msg, want):
    await ws.send(json.dumps(msg))
    while True:
        reply = json.loads(await asyncio.wait_for(ws.recv(), 15))
        if reply.get("type") == want:
            return reply


async def challenge(ws, username):
    return await rpc(ws, {"type": "auth_challenge_request", "id": "c", "username": username}, "auth_challenge")


async def login(ws, username, password):
    ch = await challenge(ws, username)
    if "salt" not in ch:
        return None, ch
    res = await rpc(ws, {"type": "auth", "id": "a", "username": username, "nonce": ch["nonce"],
                         "proof": proof(password, ch["salt"], ch["nonce"], ch["iterations"])}, "auth_result")
    return res, ch


async def user_cmd(ws, **kw):
    return await rpc(ws, {"type": "user_command", "id": "u", **kw}, "users_list")


async def change_own(ws, username, current, new, new_iter=NEW):
    ch = await challenge(ws, username)
    salt, h = material(new, new_iter)
    return await rpc(ws, {"type": "password_change", "id": "p", "username": username, "nonce": ch["nonce"],
                          "proof": proof(current, ch["salt"], ch["nonce"], ch["iterations"]),
                          "new_password_hash": h, "new_salt": salt}, "password_change_result")


async def scenario():
    results = []
    check = lambda name, cond, extra="": results.append((name, bool(cond), extra))
    with Server() as srv:
        admin = await websockets.connect(srv.url)
        res, ch = await login(admin, "admin", "legacy-admin-pass")
        check("legacy admin logs in with the SAME old password (challenge says 100k)", res["success"] and ch["iterations"] == OLD)
        admin_token = res.get("session_token")
        check("successful login issues a session ticket", isinstance(admin_token, str) and len(admin_token) >= 32)

        resumed = await websockets.connect(srv.url)
        resume_result = await rpc(
            resumed,
            {"type": "auth_resume", "id": "resume-1", "session_token": admin_token},
            "auth_resume_result",
        )
        check("a reconnect can resume the authenticated session", resume_result.get("success") is True)
        resumed_status = await rpc(resumed, {"type": "status_request", "id": "resumed-status"}, "status_response")
        check("resumed session can request protected status", resumed_status.get("type") == "status_response")
        logout_result = await rpc(resumed, {"type": "logout"}, "logout_result")
        check("logout revokes the session ticket", logout_result.get("success") is True)
        rejected_resume = await websockets.connect(srv.url)
        rejected = await rpc(
            rejected_resume,
            {"type": "auth_resume", "id": "resume-2", "session_token": admin_token},
            "auth_resume_result",
        )
        check("a logged-out session ticket cannot be reused", rejected.get("success") is False)
        await resumed.close()
        await rejected_resume.close()

        listing = await user_cmd(admin, action="LIST")
        leaked = [k for u in listing["users"] for k in u if k in ("password_hash", "salt", "password_iterations", "password")]
        check("user list never contains salt / hash / iterations / password", not leaked and len(listing["users"]) == 2, leaked)

        s, h = material("brand-new-pass-1")
        listing = await user_cmd(admin, action="CREATE", username="newbie", display_name="N", role="user", salt=s, password_hash=h)
        check("admin creates a user (hash only, no plaintext)", any(u["username"] == "newbie" for u in listing["users"]))
        bad = await user_cmd(admin, action="CREATE", username="broken", display_name="B", role="user", salt="x", password_hash="y")
        check("create with invalid password material is rejected with an error", "error" in bad)

        newbie = await websockets.connect(srv.url)
        res, ch = await login(newbie, "newbie", "brand-new-pass-1")
        check("new users are created with 600k iterations", res["success"] and ch["iterations"] == NEW, ch["iterations"])

        sara = await websockets.connect(srv.url)
        res, _ = await login(sara, "sara", "sara-old-pass")
        check("legacy user logs in with the old password", res["success"])
        sara_id = next(u["id"] for u in (await user_cmd(admin, action="LIST"))["users"] if u["username"] == "sara")

        s2, h2 = material("sara-reset-by-admin")
        reply = await user_cmd(admin, action="UPDATE", user_id=sara_id, display_name="sara", role="user", is_active=True, salt=s2, password_hash=h2)
        check("admin sets a new password for another user", "users" in reply and "error" not in reply)
        await sara.send(json.dumps({"type": "status_request", "id": "s"}))
        kicked = json.loads(await asyncio.wait_for(sara.recv(), 5))
        check("the user's open session is revoked after the reset", kicked.get("type") == "auth_required")
        fresh = await websockets.connect(srv.url)
        res, _ = await login(fresh, "sara", "sara-old-pass")
        check("old password stops working after admin reset", res is not None and not res["success"])
        res, ch = await login(fresh, "sara", "sara-reset-by-admin")
        check("new password works at next sign-in; hash is now 600k", res["success"] and ch["iterations"] == NEW)

        before = srv.users_file.read_text()
        s3, h3 = material("admin-self-reset-attempt")
        reply = await user_cmd(admin, action="UPDATE", user_id="usr_admin", display_name="HACKED", role="admin", is_active=True, salt=s3, password_hash=h3)
        check("admin cannot reset OWN password from the users panel (needs current password)", "error" in reply)
        check("...and nothing else was changed by that rejected request", srv.users_file.read_text() == before)

        reply = await user_cmd(admin, action="UPDATE", user_id=sara_id, display_name="CHANGED", role="admin", is_active=False, salt="bad", password_hash="bad")
        sara_rec = json.loads(srv.users_file.read_text())["sara"]
        check("invalid password material rejects the whole update (atomic)", "error" in reply and sara_rec["display_name"] == "sara" and sara_rec["role"] == "user")

        reply = await user_cmd(newbie, action="LIST")
        check("non-admin cannot use user management", "error" in reply)

        res = await change_own(admin, "admin", "legacy-admin-pass", "admin-brand-new-pass")
        check("self-service change with the correct current password works (legacy 100k proof)", res["success"])
        stored = json.loads(srv.users_file.read_text())["admin"]
        check("stored admin record is upgraded to 600k", stored.get("password_iterations") == NEW)
        res = await change_own(admin, "admin", "WRONG-current", "another-new-pass-1")
        check("self-service change with a wrong current password is rejected", not res["success"])

        locked = None
        for _ in range(6):
            locked = await change_own(admin, "admin", "WRONG-current", "another-new-pass-1")
        check("too many wrong current-password attempts are locked out", not locked["success"] and "تلاش" in locked["error"])
        res = await change_own(admin, "admin", "admin-brand-new-pass", "another-new-pass-1")
        check("lockout also blocks the correct password for this session", not res["success"])

        relogin = await websockets.connect(srv.url)
        res, ch = await login(relogin, "admin", "admin-brand-new-pass")
        check("changed admin password is valid at next sign-in with 600k", res["success"] and ch["iterations"] == NEW)
        res, _ = await login(relogin, "admin", "legacy-admin-pass")
        check("admin's previous password is rejected", res is not None and not res["success"])

        raw = srv.users_file.read_text()
        plain = [p for p in ("legacy-admin-pass", "sara-old-pass", "brand-new-pass-1", "sara-reset-by-admin", "admin-brand-new-pass") if p in raw]
        check("no password is stored in plain text", not plain, plain)
        for ws in (admin, newbie, sara, fresh, relogin):
            await ws.close()
    return results


def test_password_security():
    results = asyncio.run(scenario())
    failed = [(n, e) for n, ok, e in results if not ok]
    assert not failed, failed


if __name__ == "__main__":
    out = asyncio.run(scenario())
    for name, ok, extra in out:
        print(("PASS  " if ok else "FAIL  ") + name + (f"   [{extra}]" if extra else ""))
    print(f"\n{sum(ok for _, ok, _ in out)}/{len(out)} passed")
    sys.exit(0 if all(ok for _, ok, _ in out) else 1)
