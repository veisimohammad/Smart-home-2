# Raspberry Pi WebSocket server

First run (Linux shell):

```bash
export SMARTHOME_ADMIN_PASS='use-a-unique-password-at-least-12-chars'
export SMARTHOME_MODE=simulation  # software-only test
python3 smart_home_server.py
```

For actual relay hardware, install `gpiozero`, verify the board's active-low/active-high behavior and GPIO pin mapping, then set `SMARTHOME_MODE=hardware`. Hardware mode will not silently fall back to simulation.

Sensor and UPS telemetry remain unavailable until physical drivers are implemented and connected.

