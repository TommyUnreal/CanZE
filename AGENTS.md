# CanZE Agent Guidelines

- **Changelog style:** Keep `CHANGELOG.md` entries **concise** (one short bullet per fix/feature, no long paragraphs). Follow Keep a Changelog 1.1.0 (`[Unreleased]`, versioned headings with date).
- **Versioning:** Bump both `versionName` and `versionCode` in `app/build.gradle` when releasing/installing a new version.
- **Build & verify:** Run unit tests and debug APK build with Android Studio JBR:
  - `$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"`
  - `.\gradlew.bat testFdroidDebugUnitTest assembleFdroidDebug`
- **Install:** `adb install -r app\build\outputs\apk\fdroid\debug\app-fdroid-debug.apk`
- **Bluetooth / Vgate BT3.0:** Keep `CanzeFieldBridge` connection state synced from `MainActivity.showBluetoothState()`, filter `ACTION_ACL_DISCONNECTED` by target MAC address, guard `privateConnect()` against concurrent reconnects, and retain RFCOMM ch1 fallback.
- **Telemetry:** Do not rely solely on `chargingStatus == 3` / `chargingPowerKw`; also handle `plugConnected == 1 && hvPowerKw > 0.4` with a grace period so brief BT drops do not lose sessions.
