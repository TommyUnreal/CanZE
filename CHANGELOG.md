# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog 1.1.0](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [2.1.0] - 2026-12-19

### Added
- **One-click all-ECU scan (`EcuScanner`)**: reads DTC fault codes and firmware versions across safe Renault ZOE Q210 ECUs (intentionally skips `AIRBAG` and `ESC` for safety).
- **Offline diagnostics cache (`DiagnosticsCacheStore`)**: keeps the last scanned DTC codes and firmware versions available after disconnecting from the vehicle.
- **Background telemetry collector (`TelemetryCollector`)**: polls 15 core CAN SIDs every 5 s and feeds the automatic trip/charge detector.
- **Optional GPS location tagging**: adds optional location permissions, Room database migration `v1 → v2` (`MIGRATION_1_2`), and a toggle in *Tools & Settings*.
- **English default & full i18n**: defaults the app, contextual help (`assets/help/help_en.json`), Compose UI resources (`res/values/strings_ui.xml`), code comments, and documentation to English, while preserving full Czech localization (`res/values-cs/`, `assets/help/help_cs.json`, `assets/ZOE/dtc_guide_cs.json`).
- **Home Assistant integration guide**: added [docs/HOME_ASSISTANT.md](docs/HOME_ASSISTANT.md) covering architecture, `zoe-telemetry` + Mosquitto Docker Compose, 24 MQTT Auto-Discovery sensors, and the private `zoe_panel` sidebar panel.

### Changed
- **Separated live diagnostics and offline DTC guide**: the Diagnostics screen now displays only codes actually read from the vehicle; the 753-entry offline DTC dictionary lives in a dedicated searchable modal.
- **Flush active sessions on Bluetooth disconnect**: `CanzeFieldBridge` invokes `flushActiveSessions()` so ongoing trips or charges are saved cleanly to the Room queue.
- **Sanitized repository for public release**: removed default personal values (VIN, local LAN IP, home server hostname) from source files, tests, example config, and documentation; removed hardcoded IP from `network_security_config.xml`.
- **`.gitignore`**: ignores local AI/APM tooling (`.agents/`, `.apm-local/`, `.gemini/`, `.kotlin/`, `apm.yml`, `apm.lock.yaml`).
- **Documentation**: rewrote `README.md`, `CHANGELOG.md`, and `docs/HOME_ASSISTANT.md` in English, reconstructing upstream `fesch/CanZE` history from git log.

## [2.0.0] - 2026-12-19

### Added
- **Jetpack Compose + Material 3 UI** (*OEM Instrument Cluster*): dark default theme + light sunlight mode, tabular numerals (`tnum`), portrait (`NavigationBar`) and landscape (`NavigationRail`) support without dropping Bluetooth.
- **Migration of ~30 screens** into 5 hubs (*Driving*, *Charging*, *Battery*, *Diagnostics*, *Tools & Settings*) on top of the unchanged Java core for Vgate iCar BT3.0 / ISO-TP / ELM327.
- **Contextual help system** (`HelpRepository`): `(?)` button on every screen and tap-to-explain sheets for key metrics with normal ZOE Q210 ranges.
- **Offline 753-entry DTC guide** (`assets/ZOE/dtc_guide_cs.json`): covers 14 ZOE Ph1 ECUs with severity, *"Can I drive?"* indicator, explanation, recommended steps, and offline search.
- **Offline-first telemetry & Wi-Fi sync**: Room queue, automatic trip/charge detection (`TripChargeDetector`), WorkManager sync (`LanSyncWorker`) over home Wi-Fi to `zoe-telemetry` + Home Assistant MQTT Auto-Discovery.
- **Encrypted config provisioning**: `EncryptedSharedPreferences`, `canze-config.example.json` template, one-command `configure-app.ps1` ADB script, and manual `.json` / paste import inside the app.
- **Unit tests**: coverage for the 753 DTC entries, `HelpRepository`, `TripChargeDetector`, and `ConfigImportManager`.

### Changed
- Upgraded to Gradle `8.9`, AGP `8.7.2`, Kotlin `2.0.21`, `compileSdk`/`targetSdk 34`, `minSdk 23`.
- Applied Firebase plugins conditionally only when `app/google-services.json` exists so `fdroid` builds work cleanly without Firebase.
- `.gitignore`: added `secrets/`, `canze-local.json`, `*.secret.json`, `.env`, `.env.*`.

## [1.68-beta2] - 2023-09-30

*Reconstructed from upstream `fesch/CanZE` git history.*

### Added
- Hungarian translation (contributed by `adamyno`).
- *Heatmap* feature for open testing (`2023-08-31`).

### Changed
- Updated toolchain and Gradle plugins (`2023-06-13`).
- Disabled `minifyEnabled` in the `release` build type (`2023-09-29`).

### Fixed
- Bluetooth permission (`BLUETOOTH_CONNECT`) and connection stability fixes (`2023-06`–`2023-08`).

## [1.60] - 2021-02-04

*Reconstructed from upstream `fesch/CanZE` git history (including F-Droid release bumps on `2021-05-07` and `2021-06-08`).*

### Added
- Reduction factor on coasting in the freeframe view.

### Changed
- Upgraded Gradle plugin to `4.1.2`.
- Plotter: rounded min/max values to 2 decimal places.

### Fixed
- Adjusted device initialization and Bluetooth background mode handling.

## [1.59] - 2021-01-22

*Reconstructed from upstream `fesch/CanZE` git history.*

### Changed
- Upstream maintenance release (`build 91`).

## [1.58] - 2021-01-14

*Reconstructed from upstream `fesch/CanZE` git history.*

### Changed
- Upstream maintenance release (`build 90`).

## [1.57] - 2021-01-08

*Reconstructed from upstream `fesch/CanZE` git history.*

### Changed
- Upstream maintenance release (`build 89`).

## [1.56] - 2021-01-02

*Reconstructed from upstream `fesch/CanZE` git history.*

### Changed
- Upstream maintenance release (`build 88`).

## [1.55] - 2020-12-28

*Reconstructed from upstream `fesch/CanZE` git history (including patch releases `1.55a` on `2020-12-28` and `1.55b` on `2020-12-29`).*

### Fixed
- Fixed crash (*panic*) when converting settings (`1.55a`).

[Unreleased]: https://github.com/TommyUnreal/CanZE/compare/master...HEAD
[2.1.0]: https://github.com/TommyUnreal/CanZE/compare/e9554a60...HEAD
[2.0.0]: https://github.com/TommyUnreal/CanZE/compare/e9554a60...HEAD
[1.68-beta2]: https://github.com/fesch/CanZE/commit/62ce73cb
[1.60]: https://github.com/fesch/CanZE/commit/2329e2f1
[1.59]: https://github.com/fesch/CanZE/commit/e8849c84
[1.58]: https://github.com/fesch/CanZE/commit/ef33a14e
[1.57]: https://github.com/fesch/CanZE/commit/cf8703a9
[1.56]: https://github.com/fesch/CanZE/commit/45e2f468
[1.55]: https://github.com/fesch/CanZE/commit/86d7e109
