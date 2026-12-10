# SMART HOME – Raspberry Pi 3 Model B+ Server

## Quick Start on Raspberry Pi
```bash
cd server
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
SMARTHOME_ADMIN_PASS="your-strong-password" python3 smart_home_server.py
```

Default WebSocket endpoint:
`ws://<RASPBERRY_PI_IP>:8765/ws`

To enable TLS (`wss://`):
```bash
SMARTHOME_TLS_CERT=/path/to/cert.pem SMARTHOME_TLS_KEY=/path/to/key.pem python3 smart_home_server.py
```
