# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog 1.1.0](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [2.3.2] - 2026-12-23

### Changed
- Updated `README.md` and `docs/HOME_ASSISTANT.md` to reflect dynamic ECU discovery, DTC clear/history, firmware history, Room v4 telemetry, and the 8-tab Home Assistant panel.

### Removed
- Removed tracked IDE files (`.idea/`), legacy `fastlane/` assets, and obsolete `NEWS.json`; simplified `.gitignore` to ignore `.idea/`.

## [2.3.1] - 2026-12-23

### Fixed
- Deferred `TripChargeDetector.process()` while waiting for full reconnect data (`SoC` + `AvailableEnergy`) and avoided overwriting the pre-gap baseline when finalizing a stale charge, preventing overnight offline charges from being lost.

## [2.3.0] - 2026-12-23

### Added
- Dedicated Compose **DTC Clear** subtab under Diagnostics with per-ECU and bulk UDS `14 FF FF FF` clear, driving safety lock, post-clear verification, and Copy/Share report.
- DTC Codes tab displays active faults plus a separated cleared/resolved history section with date pills, vertical event timelines, recurrence detection, notes, and UDS `19 06` car-memory data.
- Firmware version history tracking with change diffs (`Diag`, `Supplier`, `SW`, `Version`), vertical timeline, and Android notification on ECU firmware updates.
- Room v4 `dtc_events` table, LAN sync, and **Diagnostika / DTC** tab in `telemetry-server` and Home Assistant panel.

### Fixed
- Fixed `HorizontalPager` stalling halfway between tabs during rapid tab switches across all 4 hubs (`SyncLoopingPager`).
- Dynamically discover DTC-capable ECUs from the active vehicle's bundled `*_Fields.csv` assets instead of probing ECUs without definitions (eliminating `Can't access asset ...` toasts across all car models).

## [2.2.6] - 2026-12-23

### Changed
- Tightened Compose UI alignment, spacing, baseline alignment, equal-height metric tiles, dividers, and localized labels across all five hubs, charts, and heatmaps.
- Decoded raw numeric CAN enum states into readable localized labels on Chameleon, 12V, Leakage, and Climate screens.

### Fixed
- Treated RFCOMM stream EOF (`-1`) as `IOException` in `BluetoothManager` so Android 14+ disconnects fail fast instead of hanging until timeout.
- Registered `OnBackPressedCallback` and guarded `isFinishing()` in `CanzeActivity.onPause()` so leaving legacy screens does not drop Bluetooth.
- Synchronized `Device.initConnection()` poller creation/teardown and `ELM327` init/request methods to prevent concurrent dongle access.
- Reset `lastCommandWasFreeFrame` on `ELM327.initDevice()`, stripped `\n`/extra `>` prompts, handled `NO DATA`/`STOPPED`, and split multi-frame lines on `[\r\n]+`.

## [2.2.5] - 2026-12-22

### Added
- Sync all 10 BMS charge history slots (`7ec.6233d4..d9`) to telemetry server (`bms_charge_history` ledger) for offline charge cross-checking.
- Reconstruct missing inferred trips and add frequency-sorted charging place selector in dashboard.

### Fixed
- Guard `BmsChargeHistoryReconciler` against phantom offline charges after driving with stale BMS slot 0 (e.g. `C-27419065`).
- Add HTTP `execCommand("copy")` clipboard fallback for ID copy buttons in dashboard.
- Hide unmeasured timestamps, duration, and temperatures on inferred trips and bump HA panel cache-busting to v14.

## [2.2.4] - 2026-12-20

### Added
- **Charging outdoor temperature in dashboard**: added `avg_outside_temp` column (with auto-migration and `samples` fallback/weighted merge), Charges table `Temp` / `Teplota` column, and `Outside temp (°C)` CSV export in `telemetry-server` and HA panel UI.

### Fixed
- **External temperature in `altFieldsMode`**: changed `656.48` (`External Temp`, PID `2143`/`6143`) in `ZOE/_FieldsAlt.csv` from wrong ECU `763` (TDB/Cluster) to `764` (HVAC).

## [2.2.3] - 2026-12-20

### Added
- **Swipe navigation**: added continuous (looping) `HorizontalPager` swipe between subtabs across Driving, Charging, Battery, and Diagnostics hubs.
- **Modern charging curve**: added `CanzeChargingCurveChart` (kW vs. SoC % with optional temperature overlay) and persistent 0.5%-SoC bin `ChargingCurveTracker` on Charging > Graphs.
- **Cockpit trip distance & localized UI**: displayed trip distance, czech translation tweaks, and switched *Last 1 km* to hybrid 150 m / 12 s rolling window.
- **Dashboard IDs & Costs tab**: added short/full IDs (searchable, copyable, CSV column), delete actions in edit modals, and a new *Náklady / Costs* tab with lifetime averages and service/maintenance expense tracking.

### Fixed
- **Sleep sentinel filtering**: rejected BMS sleep frames (`SOH > 105`, `HvTemp >= 75 °C`, `HvVoltage >= 480 V`, zero SoC/energy glitches) in `CanzeFieldBridge`, `TelemetryCollector`, `BmsChargeHistoryReconciler`, and `db.py`.
- **Range fallback (`1023 km`)**: added `RangeEstimator` to compute remaining range from available energy/SoC and consumption whenever the bus reports invalid values (`> 999 km`).
- **Smoothed charts & proper scales**: added weighted moving average + monotone cubic Bezier smoothing, fixed Range chart Y-axis (`0` to start/max range), Consumption chart scales, and worst-average outlier guard (`< 5.0 kWh/100`).
- **Overnight charge merging & phantom guard**: merged same-odometer charging sessions up to 12 h apart (no intervening trip) without double-counting overlapping `offline-*` kWh, advanced baseline on live charge finish, and filtered phantom `0 → >5 %` sleep-sentinel charges.

## [2.2.2] - 2026-12-20

### Added
- **Charging > History BMS sessions**: display the last 10 BMS charge history records (`7ec.6233d4..d9`) with odometer, end SoC, duration, temperature, charge type, and end status.

### Fixed
- **Charging screen status, power & pilot in `altFieldsMode`/Ph2**: keep BCB (`793`) diagnostic session alive on Charging tabs, adjust `ACPilotDutyCycle` resolution from `BcbVersion`, and resolve charging power (`DcPowerIn`/`V×A`/`MainsActivePower`/`AvailableChargingPower`), pilot amps (`ACPilot`/duty cycle), and charging status (`SupervisorState`/plug+power fallback) when free frames `65b.41`, `42e.56`, and `42e.38` are absent.
- **`INTERVAL_ONCE` polling in `Device`**: remove one-shot fields from `applicationFields` on success and back off to 5 s on errors so sleeping ECUs cannot tight-loop.
- **Continuous charge session splitting on reconnect**: keep restored active charge sessions open when reconnecting at the same odometer with `plugConnected == 1`, skip duplicate `BmsChargeHistoryReconciler` offline entries mid-charge, and avoid emitting `0.00 kWh` records when `availEnergyKwh` is missing on reconnect.
- **Telemetry server charge & trip merging (`db.py`)**: merge consecutive charging segments at the same odometer (gap ≤ 30 min) with sample-based energy/power/temp backfill, and compute dashboard summary/monthly stats from merged trips and charges.

## [2.2.1] - 2026-12-19

### Fixed
- **Screen-off & reconnect lifecycle**: serialize Bluetooth stop/reload via a single-threaded executor off the UI thread, cancel blocked connects/retries on `onPause`/`ACTION_ACL_DISCONNECTED`, avoid reloading all CSVs on every wake, re-subscribe `CanzeFieldBridge` listeners, and add a 1 s RFCOMM release delay before reconnecting.
- **Vgate/ELM327 startup reset & timeouts**: remove shadowed `ELM327.deviceIsInitialized`, reset init state on `stopAndJoin()`, raise `atws`/`atz` timeout to 1500 ms with cold-reset `atz` fallback, wait for `>` prompt on reset banners, break immediately on disconnect/`IOException`, and restore `generalTimeout` in `finally`.
- **Dead-socket & poller race fixes**: make `retry`/`pollerActive`/`pollerThread` `volatile`, close streams and null socket on `IOException`/close, fall back to RFCOMM ch1 if SPP socket creation fails, fix `pollerThread = null` race and `Long.compare` overflow in `Device`, and stop orphaned pollers in `loadSettings()`.
- **Permission switch fallthrough**: add missing `break;` statements in `MainActivity.onRequestPermissionsResult()`.
- **Java core & SQLite**: execute `DELETE` via `database.delete()` in `CanzeDataSource`, use `CopyOnWriteArrayList` in `Field` listener notification, fix `Message` bit-length off-by-one (`>`), and add `Device.clearAllFields()` for `EcuScanner.restorePolling()`.
- **Config import & DTC scanner**: write legacy `SettingsActivity` keys and `Int` `CAR_ZOE_Q210` in `ConfigImportManager`, deduplicate `BCB-OBC` DTCs in `EcuScanner`, and avoid stale `Field` entries on polling restore.
- **Telemetry & trip tracking**: backfill/preserve partial charge samples in `TripChargeDetector`, stop `DrivingTripTracker` on charging/idle timeout with lock synchronization, and guard `TelemetryCollector` baseline/detector state until reconnect `SoC` + `AvailableEnergy` arrive.
- **Compose UI & charts**: ignore seeded `NaN` in Braking and Charging screens, guarantee unique `LazyColumn` keys and show all ECUs via `LazyRow` in Diagnostics, and keep `CanzeLineChart` gesture scrubbing alive during live updates.

## [2.2.0] - 2026-12-19

### Added
- **Compact icon submenu & landscape header**: moved subtabs for Driving, Charging, Battery, and Diagnostics into a single-row icon bar (inline with labels inside the compact landscape top bar) so screens maximize vertical space.
- **Cockpit as default driving screen**: added live SoC, power draw, trip average speed, trip average consumption, rolling 1 km consumption, and a compact range chart.
- **Interactive labeled charts**: upgraded `CanzeLineChart` with single/dual Y-axis labels, X-axis timestamps, and tap/drag crosshair inspection across Driving, Charging, and 12V charts; added tap selection on 96-cell and module heatmaps.
- **Full-trip battery history & tracker (`DrivingTripTracker`)**: records full-trip `AvailableEnergy` (0–22 kWh), `SoC` (0–100%), and `RangeEstimate` series with `SharedPreferences` persistence.
- **Telemetry web & HA panel updates**: merge trips with pauses ≤ 30 min (excluding pauses from avg speed and reconciling energy from samples), add Settings tab with places/provider/pricing, charge total cost with currency conversion & extra fee, outside temperature column, inline units/fraction consumption, and truncated note preview with hover tooltip.

### Fixed
- **Drive power sign & disconnect retention**: inverted HV power display to positive draw / negative regen on Driving screens, preserved last valid field snapshots across `NaN`/disconnects, and retained last average/best/worst consumption.
- **Wheel torque fallback**: reads `TotalPositiveTorque - TotalNegativeTorque` with `PEBTorque` / `MeanEffectiveTorque` fallback multiplied by the ZOE reduction ratio (`9.32`).
- **DTC dictionary lookup & `not configured`**: resolved 4-char Renault DTC prefixes via `rawId` in `DtcGuideRepository.lookup()` and added `not configured` (`B20155` / `AE0155`) details to `DCM / AE01` in `dtc_guide_cs.json`.

## [2.1.5] - 2026-12-19

### Fixed
- **Active trip/charge persistence**: save active `TripChargeDetector` state to `SharedPreferences` so process kills/restarts before the idle timeout do not drop trips; finalize stale sessions when a new session starts after a long gap.
- **Partial sample handling**: preserve non-null odometer, SoC, and energy values across partial moving samples.
- **Trip GPS start/end capture**: actively subscribe to `LocationManager` updates (30 s / 50 m) in `TelemetryCollector` instead of relying solely on `getLastKnownLocation()`, and fill missing `endLat`/`endLon` from `fallbackEnd` when finalizing a trip.
- **Outside temperature logging**: subscribe to `Sid.ExternalTemp` (`656.48`), persist `outsideTemp` / `avgOutsideTemp` in Room (`v2 → v3` migration), and sync to server.

## [2.1.4] - 2026-12-19

### Added
- **Offline charge reconstruction**: persist battery/BMS baseline counters (`Total_kWh`, `Counter_Full`, `Counter_Partial`, latest `ChargingHist` slot) and reconcile missed charging sessions on reconnect (`BmsChargeHistoryReconciler`).

## [2.1.3] - 2026-12-19

### Fixed
- **Firmware/DTC scan disconnect**: call `Device.stopPollerAndJoin()` instead of `ELM327.stopAndJoin()` in `EcuScanner` so scanning stops polling without disconnecting Vgate Bluetooth.

## [2.1.2] - 2026-12-19

### Fixed
- **Vgate Bluetooth stability**: ignore unrelated `ACTION_ACL_DISCONNECTED` events, serialize reconnects with backoff, fix `createRfcommSocketToServiceRecord` typo, and add RFCOMM ch1 fallback.
- **Connection badge & tabs**: sync `Vgate` status from `MainActivity` to Compose UI; prevent Diagnostics subtab truncation.
- **Charging history detection**: detect DC charging via `plugConnected` + `hvPowerKw` when `chargingStatus` is missing, with a 2-min idle grace period.

## [2.1.1] - 2026-12-19

### Fixed
- **Cell voltage heatmap sync**: save complete 96-cell snapshots with matching `SoC` timestamp and skip redundant empty periodic snapshots.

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

[Unreleased]: https://github.com/TommyUnreal/CanZE/compare/v2.3.2...HEAD
[2.3.2]: https://github.com/TommyUnreal/CanZE/releases/tag/v2.3.2
[2.3.1]: https://github.com/TommyUnreal/CanZE/releases/tag/v2.3.1
[2.2.5]: https://github.com/TommyUnreal/CanZE/releases/tag/v2.2.5
[2.2.4]: https://github.com/TommyUnreal/CanZE/releases/tag/v2.2.4
[2.2.2]: https://github.com/TommyUnreal/CanZE/releases/tag/v2.2.2
[2.2.1]: https://github.com/TommyUnreal/CanZE/releases/tag/v2.2.1
[2.2.0]: https://github.com/TommyUnreal/CanZE/releases/tag/v2.2.0
[2.1.0]: https://github.com/TommyUnreal/CanZE/releases/tag/v2.1.0
[2.0.0]: https://github.com/TommyUnreal/CanZE/compare/e9554a60...v2.1.0
[1.68-beta2]: https://github.com/fesch/CanZE/commit/62ce73cb
[1.60]: https://github.com/fesch/CanZE/commit/2329e2f1
[1.59]: https://github.com/fesch/CanZE/commit/e8849c84
[1.58]: https://github.com/fesch/CanZE/commit/ef33a14e
[1.57]: https://github.com/fesch/CanZE/commit/cf8703a9
[1.56]: https://github.com/fesch/CanZE/commit/45e2f468
[1.55]: https://github.com/fesch/CanZE/commit/86d7e109
