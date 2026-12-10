

## Server safety and operating modes

- On first startup, set `SMARTHOME_ADMIN_PASS` to a unique password of at least 12 characters. The server refuses first-run provisioning when this variable is missing or too short; there is no public default administrator password.
- `SMARTHOME_MODE=simulation` is for software-only testing. Acknowledgements explicitly mark relay commands as simulated.
- Set `SMARTHOME_MODE=hardware` only on the Raspberry Pi after installing `gpiozero` and verifying the relay board's polarity, wiring, and GPIO mapping. Hardware mode fails at startup if GPIO support is unavailable.
- Sensor and UPS values are reported as unknown/offline until real sensor and UPS drivers are connected. Do not treat them as live readings.
- Android debug builds permit cleartext WebSocket traffic for LAN testing. Release builds disable cleartext; configure a valid TLS certificate and connect using `wss://`.
- Review `RELAY_GPIO_PINS` before connecting a 16-channel board. BCM GPIO 2/3, 9/10/11, and 14/15 are associated with I2C, SPI, and UART functions respectively and may conflict with enabled interfaces.
