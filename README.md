# CanZE (Modernized Fork for Renault ZOE Ph1 Q210)

Native Android application built on top of the proven CAN/OBD2 core of [fesch/CanZE](https://github.com/fesch/CanZE), modernized with **Jetpack Compose + Material 3** for **Renault ZOE Ph1 Q210** using a **Vgate iCar BT3.0** OBD2 adapter.

## Why This Fork Exists

Upstream **CanZE** (last released as `1.68beta2` in 2023) provides a rock-solid, community-verified ELM327/ISO-TP communication core for Renault ZOE ECUs. However, its legacy UI is dated, lacks plain-language explanations for metrics and fault codes, and does not support long-term trip, charging, or battery health (SOH) telemetry.

This fork preserves the battle-tested CAN/OBD2 engine while adding a clean modern interface, structured diagnostics with plain-language DTC guidance, **English default with full Czech localization**, and a private self-hosted **Home Assistant** integration.

## What's New Compared to Upstream CanZE

- **Modern UI (Jetpack Compose + Material 3)** — *OEM Instrument Cluster* aesthetic with a dark default theme and light sunlight mode, tabular numerals (`tnum`), compact icon subtabs with looping swipe navigation (`SyncLoopingPager`), interactive labeled charts, charging curve (`kW` vs. `SoC %`), tappable 96-cell/module heatmaps, and portrait (`NavigationBar`) / landscape (`NavigationRail`) layouts without dropping Bluetooth. Organized into 5 sections (*Driving*, *Charging*, *Battery*, *Diagnostics*, *Tools & Settings*, ~30 screens).
- **English Default + Czech Localization & Contextual Help** — English (`en`) is the default language with full Czech (`cs`) localization in `res/values-cs/` and `assets/help/help_cs.json`. A `(?)` button on every screen and tap-to-explain metrics provide plain-language descriptions and normal ranges for ZOE Q210.
- **Diagnostics, DTC Clear & History, Firmware History** — dynamically discovers DTC-capable ECUs from the active vehicle's bundled `*_Fields.csv` assets across all supported car models. Includes a dedicated **DTC Clear** subtab (per-ECU and bulk UDS `14 FF FF FF` clearing, driving safety lock, post-clear verification, Copy/Share report), **DTC History** (active and separated cleared/resolved faults with date pills, vertical timelines, recurrence detection, notes, and UDS `19 06` car-memory data), **Firmware History** (tracks `Diag`, `Supplier`, `SW`, and `Version` changes with timeline diffs and Android notifications on ECU firmware updates), and the separated offline **753-entry DTC guide** (14 ECUs, severity, *"Can I keep driving?"*, step-by-step guidance).
- **Background Telemetry & History** — polls 15 core CAN SIDs every 5 s, automatically detects trips and charging sessions (flushing active sessions on Bluetooth disconnect and persisting `TripChargeDetector` state), reconciles offline charges from the 10-slot BMS charge history (`7ec.6233d4..d9`), stores an offline queue in Room (`v1 → v4` migrations for GPS coordinates, outside temperature, and `dtc_events`), and syncs over home Wi-Fi.
- **Private Home Assistant Integration** — includes the self-hosted [`telemetry-server/`](telemetry-server/) (FastAPI + SQLite + Mosquitto + web UI) and the `zoe_panel` Home Assistant custom component with 24 MQTT Auto-Discovery sensors and 8 tabs (*Overview*, *Trips*, *Charging*, *Costs*, *Charts*, *Battery*, *Diagnostics*, *Settings*) covering monthly summaries, SOH curve, odometer history, charging history with quick time-range buttons, BMS charge ledger, service/charging cost tracking, DTC history, and zero public internet exposure. See [docs/HOME_ASSISTANT.md](docs/HOME_ASSISTANT.md).
- **Secret-Safe Configuration** — stores the API key in `EncryptedSharedPreferences` (Android Keystore). Includes [canze-config.example.json](canze-config.example.json), one-command ADB provisioning via [configure-app.ps1](configure-app.ps1), and manual JSON/text import inside the app.

## Build & Tests

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat testFdroidDebugUnitTest
.\gradlew.bat assembleFdroidDebug
```

Output APK: `app/build/outputs/apk/fdroid/debug/app-fdroid-debug.apk`

## App Configuration (No Secrets in Git)

1. Copy [canze-config.example.json](canze-config.example.json) to `secrets\canze-local.json` (gitignored) and fill in `serverUrl`, `apiKey`, and `vin`.
2. With USB debugging enabled on your Android phone, run:

```powershell
.\configure-app.ps1
```

The script pushes the configuration into the app's private storage via `run-as`, encrypts `apiKey` in `EncryptedSharedPreferences`, and deletes the staging file immediately. Manual import (`.json` file or pasted text) is also available under *Tools → Home server*.

## Documentation

- [docs/HOME_ASSISTANT.md](docs/HOME_ASSISTANT.md) — architecture, usage, and setup guide for the self-hosted [`telemetry-server/`](telemetry-server/), MQTT sensors, and private Home Assistant panel.
- [telemetry-server/](telemetry-server/) — FastAPI + SQLite telemetry backend, web history browser, Mosquitto MQTT config, `zoe_panel` Home Assistant custom component, and Lovelace dashboard template.
- [CHANGELOG.md](CHANGELOG.md) — full version history following Keep a Changelog.

# Informal warning

Before you download and use this software consider the following:
you are interfering with your car and doing that with hardware and software beyond your control (and frankly, for
a large part beyond ours), created by a loose team of interested amateurs in this field. Any car is a possibly
lethal piece of machinery and you might hurt or kill yourself or others using it, or even paying attention to
the displays instead of watching the road. Be extremely prudent!

By even downloading this software, or the source code provided on github, you agree to have completely understand this.

# Formal disclaimer

CANZE (“THE SOFTWARE”) IS PROVIDED AS IS. USE THE SOFTWARE AT YOUR OWN RISK. THE AUTHORS MAKE NO WARRANTIES AS TO
PERFORMANCE OR FITNESS FOR A PARTICULAR PURPOSE, OR ANY OTHER WARRANTIES WHETHER EXPRESSED OR IMPLIED. NO ORAL OR
WRITTEN COMMUNICATION FROM OR INFORMATION PROVIDED BY THE AUTHORS SHALL CREATE A WARRANTY. UNDER NO CIRCUMSTANCES
SHALL THE AUTHORS BE LIABLE FOR DIRECT, INDIRECT, SPECIAL, INCIDENTAL, OR CONSEQUENTIAL DAMAGES RESULTING FROM THE
USE, MISUSE, OR INABILITY TO USE THE SOFTWARE, EVEN IF THE AUTHOR HAS BEEN ADVISED OF THE POSSIBILITY OF SUCH
DAMAGES. THESE EXCLUSIONS AND LIMITATIONS MAY NOT APPLY IN ALL JURISDICTIONS. YOU MAY HAVE ADDITIONAL RIGHTS AND
SOME OF THESE LIMITATIONS MAY NOT APPLY TO YOU. THIS SOFTWARE IS ONLY INTENDED FOR SCIENTIFIC USAGE.
