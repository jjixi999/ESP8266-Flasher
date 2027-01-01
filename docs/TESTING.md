# Testing

## Automated (each CI run)
- Unit tests: protocol write, verify, erase, read, cancel, wrong-chip rejection (against a software fake), ZIP and manifest parsing, unsafe paths, telemetry parsing
- Debug APK build
- Android emulator with animations on: install and launch; four held frames of the startup sequence plus one live run; Home, Firmware, About, Settings and USB screens; landscape; loading a .bin through the system file picker (reported as a warning if the picker cannot be driven). Screenshots are in docs/screenshots.

Not seen in any test: the connected, detecting, connection-lost, flashing, success and failure animations, which all need a real board.

## Not tested: needs a physical phone and ESP8266
USB permission, attach and detach, auto-reset, stub upload, flashing, erase, verify, backup, serial monitor, telemetry, configuration, battery use.

## Manual checklist
0. Plug in: the board restarts once and "ESP8266 detected" appears. Unplug during a flash: "Connection lost" appears.
1. Plug in the board; grant permission.
2. Create and export a backup.
3. Flash a known .bin with Write + Verify; confirm the board boots.
4. Cancel a flash midway; flash again.
5. Erase, then restore the backup at 0x0.
6. Flash TelemetryDemo; check the monitor, graph and settings.

## Known limitations
- Keep the app in the foreground while flashing (no background service).
- ZIP or BIN files up to 16 MB; flash header bytes (mode, size) are written unchanged.
- Debug APK is signed with a temporary CI key, so a later build needs an uninstall first.
- Automatic reset timing may not suit every board.
