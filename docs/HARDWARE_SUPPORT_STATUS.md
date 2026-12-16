# Smart Home 2 — Hardware Support Status

## Implemented in software

- Raspberry Pi relay control supports simulation and GPIO hardware modes.
- Default BCM relay mapping avoids the Raspberry Pi I2C, SPI, and UART pin groups.
- A custom 16-channel mapping can be supplied through `SMARTHOME_RELAY_GPIO_PINS` as a JSON object whose keys are relay channel numbers and whose values are BCM pin numbers.
- Invalid, duplicated, reserved, or incomplete mappings fail during startup.
- Channels above the configured active relay count are forced OFF during state recovery and before a successful reduction of the active count.
- Relay state transitions from manual commands, scenes, and schedulers are serialized through a shared asynchronous lock.
- TLS configuration rejects a certificate/key half-configuration.
- Login throttling survives server restarts while storing only a digest of the client identity.
- Server startup fails closed if a persisted relay cannot be restored or an inactive channel cannot be forced OFF.
- Unknown security actions and malformed JSON payloads are rejected.
- Scene deletion is administrator-only.
- Release Android builds reject insecure `ws://` server configurations.

## Not yet operationally integrated

Physical sensor and UPS ingestion is not included in this branch. The current server exposes sensor and power telemetry models as offline/unknown until a concrete hardware interface is implemented.

Before enabling physical security or power monitoring, the project must specify and validate:
- Exact sensor models and electrical/interface requirements.
- Sensor gateway or GPIO/I2C/1-Wire driver selection.
- UPS manufacturer/model and supported protocol (for example, SNMP or USB/NUT).
- Polling intervals, stale-data thresholds, failure behavior, and alarm semantics.
- Hardware-in-the-loop tests on the target Raspberry Pi and attached devices.

The application must not be treated as a certified alarm, fire-protection, or power-safety system based only on the current software state.

## Deployment checks

1. Confirm the selected BCM pins against the exact Raspberry Pi revision and all attached peripherals.
2. Confirm relay input polarity and board isolation requirements before enabling hardware mode.
3. Set both `SMARTHOME_TLS_CERT` and `SMARTHOME_TLS_KEY`, or leave both unset for a development-only non-TLS setup.
4. Release Android builds require WSS; configure a trusted certificate on the server and enable WSS in app settings.
