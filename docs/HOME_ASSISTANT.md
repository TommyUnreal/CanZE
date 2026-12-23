# Home Assistant Integration Guide

This guide explains how to connect the **CanZE (Renault ZOE Ph1 Q210 fork)** Android app to a self-hosted telemetry backend and **Home Assistant** on your local network (LAN/VPN) — **without exposing your vehicle data to the public internet**.

> [!IMPORTANT]
> All addresses, keys, and VINs in this guide are placeholders (`<SERVER_IP>`, `<ZOE_API_KEY>`, `<MQTT_PASSWORD>`, `VF1AG000000000000`). Store real secrets only in gitignored files (`.env`, `secrets.yaml`, `secrets/canze-local.json`).

## Architecture

```mermaid
flowchart LR
    A["CanZE Android<br/>(Vgate iCar BT3.0 + Room)"] -->|"Home Wi-Fi<br/>HTTP/HTTPS + X-API-Key"| B["zoe-telemetry<br/>(FastAPI :8124)"]
    B --> C[("SQLite WAL<br/>/data/zoe.db")]
    B --> D["Mosquitto MQTT<br/>(:1883)"]
    D -->|"MQTT Auto-Discovery"| E["Home Assistant<br/>(24 sensors)"]
    E -->|"Private proxy<br/>/api/zoe_panel/..."| B
    E --> F["zoe_panel sidebar<br/>(HA UI)"]
```

- **Offline-first collection:** The phone queues samples, trips, charges, `dtc_events`, and the 10-slot `bms_charge_history` ledger in a local Room database (`v1 → v4`) and uploads them automatically over home Wi-Fi.
- **Long-term storage:** `zoe-telemetry` stores history in SQLite (WAL mode) and computes aggregations (30-day consumption, monthly summaries, SOH curve, odometer history, charging history with outside temperature, offline charge reconciliation, DTC history, and service/maintenance cost tracking).
- **Private Home Assistant access:** MQTT feeds 24 sensors under the `ZOE` device. The web history browser embeds as a custom `zoe_panel` sidebar panel that proxies requests through Home Assistant's authenticated API (`/api/zoe_panel/...`).

## 1. Deploy `zoe-telemetry` and Mosquitto (Docker)

All server, web UI, and Home Assistant integration sources live in [`telemetry-server/`](../telemetry-server/).

1. Enter `telemetry-server/`, copy `.env.example` to `.env` (never commit `.env` to Git), and fill in your values:

```dotenv
ZOE_API_KEY=<ZOE_API_KEY>
ZOE_VIN=VF1AG000000000000
ZOE_DEFAULT_LANG=en
MQTT_USER=zoe
MQTT_PASS=<MQTT_PASSWORD>
```

2. Build and start the stack (`docker-compose.yml` is included in `telemetry-server/`):

```yaml
services:
  zoe-mosquitto:
    image: eclipse-mosquitto:2
    container_name: zoe-mosquitto
    restart: unless-stopped
    ports:
      - "1883:1883"
    environment:
      - MQTT_USER=${MQTT_USER:-zoe}
      - MQTT_PASS=${MQTT_PASS:?MQTT_PASS must be set in .env}
    volumes:
      - ./mosquitto/mosquitto.conf:/mosquitto/config/mosquitto.conf:ro
      - ./mosquitto/entrypoint.sh:/entrypoint.sh:ro
      - ./mosquitto/data:/mosquitto/data
      - ./mosquitto/log:/mosquitto/log
    entrypoint: ["/bin/sh", "/entrypoint.sh"]
    healthcheck:
      test: ["CMD-SHELL", "mosquitto_sub -t '$$SYS/broker/uptime' -C 1 -W 3 -u \"$$MQTT_USER\" -P \"$$MQTT_PASS\" >/dev/null 2>&1 || exit 1"]
      interval: 30s
      timeout: 5s
      retries: 3

  zoe-telemetry:
    build: .
    container_name: zoe-telemetry
    restart: unless-stopped
    depends_on:
      zoe-mosquitto:
        condition: service_healthy
    ports:
      - "8124:8124"
    environment:
      - ZOE_API_KEY=${ZOE_API_KEY:?ZOE_API_KEY must be set in .env}
      - ZOE_VIN=${ZOE_VIN:-VF1AG000000000000}
      - ZOE_DB_PATH=/data/zoe.db
      - MQTT_HOST=zoe-mosquitto
      - MQTT_PORT=1883
      - MQTT_USER=${MQTT_USER:-zoe}
      - MQTT_PASS=${MQTT_PASS:?MQTT_PASS must be set in .env}
      - MQTT_ENABLED=true
      - ZOE_DEFAULT_LANG=${ZOE_DEFAULT_LANG:-en}
    volumes:
      - ./data:/data
    healthcheck:
      test: ["CMD", "python", "-c", "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8124/api/health', timeout=3)"]
      interval: 30s
      timeout: 5s
      retries: 3
```

Start and verify:

```bash
docker compose up -d
curl http://<SERVER_IP>:8124/api/health
```

## 2. MQTT Auto-Discovery in Home Assistant

1. In Home Assistant, go to **Settings → Devices & Services → Add Integration → MQTT**.
2. Enter broker `<SERVER_IP>`, port `1883`, username `zoe`, and password `<MQTT_PASSWORD>`.
3. After the server publishes its summary, Home Assistant automatically creates the **ZOE** device with **24 sensors**:

| Object ID | Unit | Precision | Description / JSON attributes |
| :--- | :--- | :--- | :--- |
| `soc` | `%` | 1 | Usable state of charge |
| `real_soc` | `%` | 1 | Real BMS state of charge |
| `soh` | `%` | 0 | Battery state of health |
| `range_km` | `km` | 0 | Estimated range |
| `odometer_km` | `km` | 0 | Odometer (`total_increasing`) |
| `battery_energy_kwh` | `kWh` | 2 | Available battery energy |
| `battery_temp_avg` | `°C` | 1 | Average module temperature |
| `battery_temp_min` | `°C` | 1 | Minimum module temperature |
| `battery_temp_max` | `°C` | 1 | Maximum module temperature |
| `cell_voltage_min` | `V` | 3 | Lowest cell voltage |
| `cell_voltage_max` | `V` | 3 | Highest cell voltage |
| `cell_imbalance_mv` | `mV` | 0 | Cell voltage delta (max - min) |
| `aux_12v_voltage` | `V` | 2 | Auxiliary 12V battery voltage |
| `charging_status` | — | — | Charging status text |
| `charging_power_kw` | `kW` | 2 | Current charging power |
| `last_charge_kwh` | `kWh` | 2 | Energy added in last charge |
| `last_trip_distance_km` | `km` | 1 | Distance of last trip |
| `last_trip_consumption` | `kWh/100km` | 1 | JSON attributes on `zoe/zoe_q210/trips` |
| `avg_consumption_30d` | `kWh/100km` | 1 | 30-day average consumption |
| `month_charged_kwh` | `kWh` | 2 | JSON attributes on `zoe/zoe_q210/monthly` |
| `month_distance_km` | `km` | 1 | Total distance this month |
| `month_avg_consumption` | `kWh/100km` | 1 | Monthly average consumption |
| `active_dtc_count` | — | 0 | JSON attributes on `zoe/zoe_q210/dtcs` |
| `last_sync` | `timestamp` | — | Timestamp of last sync |

## 3. Private History Sidebar Panel (`zoe_panel`)

The `zoe_panel` custom component adds the full history viewer directly to the Home Assistant sidebar. Requests route through HA's authenticated proxy (`/api/zoe_panel/...`), so port `8124` never needs to be exposed to the internet.

1. Copy [`telemetry-server/ha_custom_component/zoe_panel/`](../telemetry-server/ha_custom_component/zoe_panel/) into your Home Assistant `config/custom_components/zoe_panel/` directory.
2. Enable it in `configuration.yaml`:

```yaml
zoe_panel:
```

3. By default, `zoe_panel` proxies requests to `http://127.0.0.1:8124/api/v1` (adjust `BACKEND_BASE` in `custom_components/zoe_panel/__init__.py` if `zoe-telemetry` runs on another host).
4. *(Optional)* Import the Lovelace dashboard template from [`telemetry-server/homeassistant/zoe-dashboard.yaml`](../telemetry-server/homeassistant/zoe-dashboard.yaml) and replace `VF1AG000000000000` / `<SERVER_IP>`.
5. Restart Home Assistant. The **Renault ZOE** sidebar item appears with 8 tabs (*Overview*, *Trips*, *Charging*, *Costs*, *Charts* with `1W` / `2W` / `1M` / `6M` / `1Y` / `5Y` / `All time` range buttons, *Battery*, *Diagnostics*, and *Settings* for saved places, providers, and pricing), automatic light/dark theme sync with HA, and an `EN / CS` language switcher.

To run the backend unit tests locally:

```bash
cd telemetry-server
pip install -r requirements.txt pytest httpx
pytest tests/test_api.py -v
```

## 4. Configure the Android App

1. Copy `canze-config.example.json` to `secrets/canze-local.json` (gitignored):

```json
{
  "serverUrl": "http://<SERVER_IP>:8124",
  "apiKey": "<ZOE_API_KEY>",
  "vin": "VF1AG000000000000",
  "carModel": "ZOE_Q210",
  "btDeviceName": "V-LINK",
  "btDeviceAddress": "",
  "wifiOnlySync": true,
  "autoSyncEnabled": true,
  "language": "en",
  "darkMode": true
}
```

2. Connect your phone with USB debugging enabled and run:

```powershell
.\configure-app.ps1
```

The script writes the file into app-private storage via `run-as`, `ConfigImportReceiver` encrypts `apiKey` inside `EncryptedSharedPreferences`, and the staging file is immediately deleted.

3. *(Optional)* Enable GPS location tagging in **Tools & Settings** to record start/end coordinates for trips and charging locations.

## Security Recommendations

- Never commit `.env`, `secrets.yaml`, `secrets/canze-local.json`, real API keys, MQTT passwords, or personal VINs.
- Keep ports `8124` and `1883` accessible only on your LAN or through a VPN (e.g., WireGuard/Tailscale).
- For encrypted transport on your LAN, put `zoe-telemetry` behind an HTTPS reverse proxy and set `serverUrl` to `https://...`.
