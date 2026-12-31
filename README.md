# ESP8266 Flasher

Android app (Kotlin, Jetpack Compose) that flashes ESP8266 boards over USB OTG.

**Status: not yet tested on physical hardware.** See [TESTING](docs/TESTING.md).

Download the APK from [Releases](../../releases). Docs: [hardware](docs/HARDWARE.md), [install and build](docs/BUILD.md), [testing](docs/TESTING.md).

## Screenshots (Android emulator, no board attached)
<img src="docs/screenshots/home.png" width="200"> <img src="docs/screenshots/firmware.png" width="200"> <img src="docs/screenshots/usb.png" width="200"> <img src="docs/screenshots/settings.png" width="200">

## Features
- USB host detection and permission handling
- `.bin` and `.zip` firmware (ESP Web Tools `manifest.json`, `flasher_args.json`, or manual offsets)
- Normal flash, full erase, write with MD5 verification, cancel
- Full-flash backup with checksum
- Serial monitor, telemetry graph with CSV export, configuration for compatible firmware ([example](examples/TelemetryDemo/TelemetryDemo.ino))

## Telemetry protocol
Device sends `@T key=value ...` and `@CFG key=value ...`; app sends `get` and `set <key> <value>`.

## Licence
MIT. Bundled at build time: Espressif esp-flasher-stub (via esptool 5) (Apache-2.0 OR MIT). Dependency: usb-serial-for-android (MIT).
