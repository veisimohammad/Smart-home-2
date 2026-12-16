import importlib.util
import json
import os
import sys
from datetime import datetime
from pathlib import Path

import pytest

SERVER_DIR = Path(__file__).resolve().parents[1]
MODULE_PATH = SERVER_DIR / "smart_home_server.py"


def load_server_module(tmp_path: Path):
    os.environ["SMARTHOME_MODE"] = "simulation"
    os.environ["SMARTHOME_ADMIN_PASS"] = "Test-Only-Admin-Password-2026"
    os.environ["SMARTHOME_DATA_DIR"] = str(tmp_path)
    sys.path.insert(0, str(SERVER_DIR))
    spec = importlib.util.spec_from_file_location(f"smart_home_server_hardening_test_{tmp_path.name}", MODULE_PATH)
    module = importlib.util.module_from_spec(spec)
    assert spec and spec.loader
    spec.loader.exec_module(module)
    return module


def test_default_gpio_mapping_avoids_i2c_spi_uart_and_uses_unique_pins(tmp_path):
    server = load_server_module(tmp_path)
    mapping = server.validate_relay_gpio_mapping(server.DEFAULT_RELAY_GPIO_PINS)
    assert set(mapping) == set(range(1, 17))
    assert len(set(mapping.values())) == 16
    assert not (set(mapping.values()) & server.RESERVED_GPIO_PINS)
    assert [mapping[channel] for channel in range(1, 5)] == [5, 6, 13, 19]


def test_gpio_mapping_rejects_reserved_and_duplicate_pins(tmp_path):
    server = load_server_module(tmp_path)
    invalid_reserved = dict(server.DEFAULT_RELAY_GPIO_PINS)
    invalid_reserved[1] = 2
    with pytest.raises(ValueError):
        server.validate_relay_gpio_mapping(invalid_reserved)

    invalid_duplicate = dict(server.DEFAULT_RELAY_GPIO_PINS)
    invalid_duplicate[1] = invalid_duplicate[2]
    with pytest.raises(ValueError):
        server.validate_relay_gpio_mapping(invalid_duplicate)


def test_unknown_security_actions_are_rejected(tmp_path):
    server = load_server_module(tmp_path)
    assert server.normalize_security_action("ack_alarm") == "ACK_ALARM"
    assert server.normalize_security_action("ARM_HOME") == "ARM_HOME"
    assert server.normalize_security_action("CLEAR_HISTORY") is None
    assert server.normalize_security_action(None) is None


def test_only_admin_can_delete_scenes(tmp_path):
    server = load_server_module(tmp_path)
    assert server.can_delete_scene({"role": "admin", "can_execute_scenes": True})
    assert not server.can_delete_scene({"role": "user", "can_execute_scenes": True})
    assert not server.can_delete_scene({"role": "guest", "can_execute_scenes": False})


def test_tls_requires_certificate_and_key_together(tmp_path):
    server = load_server_module(tmp_path)
    assert server.build_tls_context(None, None) is None
    with pytest.raises(RuntimeError):
        server.build_tls_context("/tmp/cert.pem", None)
    with pytest.raises(RuntimeError):
        server.build_tls_context(None, "/tmp/key.pem")

def test_schedule_grace_window_catches_delayed_scheduler_tick(tmp_path):
    server = load_server_module(tmp_path)
    now = datetime(2026, 12, 17, 10, 1, 0)
    assert server.schedule_is_due(now, "10:00")
    assert not server.schedule_is_due(now, "09:58")
    assert not server.schedule_is_due(now, "10:02")
    assert not server.schedule_is_due(now, "not-a-time")


def test_persistent_recovery_never_restores_inactive_relays_on(tmp_path):
    server = load_server_module(tmp_path)
    (tmp_path / "server_settings.json").write_text(
        json.dumps({"active_relay_count": 2}), encoding="utf-8"
    )
    (tmp_path / "relay_state.json").write_text(
        json.dumps({
            "relays": [
                {"channel": 1, "state": "ON", "updated_at": 1},
                {"channel": 3, "state": "ON", "updated_at": 2},
                {"channel": 16, "state": "ON", "updated_at": 3},
            ],
            "security": {"mode": "armed_home", "alert_history": [{"id": "keep"}]},
        }),
        encoding="utf-8",
    )
    instance = server.SmartHomeServerState()
    assert instance.active_relay_count == 2
    assert instance.relays[1]["state"] == "ON"
    assert instance.relays[3]["state"] == "OFF"
    assert instance.relays[16]["state"] == "OFF"
    assert instance.security["mode"] == "armed_home"
    assert instance.security["alert_history"][0]["id"] == "keep"
    persisted = json.loads((tmp_path / "relay_state.json").read_text(encoding="utf-8"))
    persisted_states = {item["channel"]: item["state"] for item in persisted["relays"]}
    assert persisted_states[3] == "OFF"
    assert persisted_states[16] == "OFF"
    assert persisted["security"]["mode"] == "armed_home"


def test_login_rate_limit_survives_server_restart_without_persisting_raw_identity(tmp_path):
    server = load_server_module(tmp_path)

    class FakeWebSocket:
        remote_address = ("203.0.113.10", 12345)

    key = server.login_failure_key(FakeWebSocket(), "Admin")
    assert len(key) == 64
    assert "203.0.113.10" not in key
    for _ in range(5):
        server.record_login_failure(key)
    assert server.login_is_rate_limited(key)

    restarted = server.SmartHomeServerState()
    server.state = restarted
    assert server.login_is_rate_limited(key)
