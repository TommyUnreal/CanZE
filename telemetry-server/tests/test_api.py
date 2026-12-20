import os
import sys
import tempfile

import pytest
from fastapi.testclient import TestClient

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

os.environ["ZOE_API_KEY"] = "test-secret-key"
os.environ["MQTT_ENABLED"] = "false"
os.environ["ZOE_GEOCODE_ENABLED"] = "false"
_tmp_db = tempfile.NamedTemporaryFile(suffix=".db", delete=False)
_tmp_db.close()
os.environ["ZOE_DB_PATH"] = _tmp_db.name

from app.main import app  # noqa: E402
from app.mqtt_publisher import build_discovery_messages, build_state_payload  # noqa: E402


client = TestClient(app)


def test_health_endpoint():
    resp = client.get("/api/health")
    assert resp.status_code == 200
    body = resp.json()
    assert body["status"] == "ok"
    assert body["vin"] == "VF1AG000000000000"


def test_dashboard_renders_on_empty_db():
    resp = client.get("/")
    assert resp.status_code == 200
    assert "Renault ZOE Ph1 Q210" in resp.text
    assert "zoe-telemetry-app" in resp.text
    assert "/static/zoe-ui.js" in resp.text
    summary = client.get("/api/v1/summary")
    assert summary.status_code == 200
    assert summary.json()["monthly_stats"] == []


def test_ingest_rejects_missing_or_wrong_api_key():
    assert client.post("/api/v1/ingest", json={"vin": "VF1AG000000000000"}).status_code == 401
    assert (
        client.post(
            "/api/v1/ingest",
            headers={"X-API-Key": "wrong"},
            json={"vin": "VF1AG000000000000"},
        ).status_code
        == 401
    )


def test_ingest_idempotent_and_renders_dashboard():
    payload = {
        "vin": "VF1AG000000000000",
        "samples": [
            {
                "id": "s-1",
                "timestampMs": 1734500000000,
                "soc": 78.5,
                "realSoc": 76.2,
                "soh": 88.0,
                "odometerKm": 65432.1,
                "rangeKm": 112.0,
                "availEnergyKwh": 17.3,
                "batteryTempAvg": 19.5,
                "aux12V": 12.72,
                "chargingStatus": 3,
                "chargingPowerKw": 11.2,
            }
        ],
        "trips": [
            {
                "id": "t-1",
                "startTimeMs": 1734490000000,
                "endTimeMs": 1734491800000,
                "startOdometerKm": 65412.1,
                "endOdometerKm": 65432.1,
                "distanceKm": 20.0,
                "startSoc": 92.0,
                "endSoc": 78.5,
                "energyUsedKwh": 3.0,
                "avgConsumptionKwh100": 15.0,
                "avgSpeedKmh": 40.0,
                "avgBatteryTemp": 18.0,
            }
        ],
        "charges": [
            {
                "id": "c-1",
                "startTimeMs": 1734495000000,
                "endTimeMs": 1734498600000,
                "startSoc": 30.0,
                "endSoc": 78.5,
                "chargedKwh": 10.5,
                "maxPowerKw": 21.8,
                "avgPowerKw": 11.2,
                "maxBatteryTemp": 24.0,
                "odometerKm": 65432.1,
            }
        ],
        "snapshots": [
            {
                "id": "sn-1",
                "timestampMs": 1734500000000,
                "odometerKm": 65432.1,
                "soh": 88.0,
                "availEnergyKwh": 17.3,
                "cellVoltageMin": 3.92,
                "cellVoltageMax": 3.94,
                "cellImbalanceMv": 20.0,
                "aux12V": 12.72,
                "cellVoltages": [3.93] * 96,
                "moduleTemps": [19.0] * 12,
                "activeDtcs": [],
            },
            {
                "id": "sn-2",
                "timestampMs": 1734503600000,
                "odometerKm": 65450.0,
                "soh": 87.9,
                "availEnergyKwh": 16.9,
                "cellVoltageMin": 3.91,
                "cellVoltageMax": 3.93,
                "cellImbalanceMv": 20.0,
                "aux12V": 12.70,
                "cellVoltages": [3.92] * 96,
                "moduleTemps": [20.0] * 12,
                "activeDtcs": [],
            },
        ],
    }

    r1 = client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=payload)
    assert r1.status_code == 200
    # Repeat same payload to verify idempotence
    r2 = client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=payload)
    assert r2.status_code == 200

    summary = client.get("/api/v1/summary").json()
    assert summary["totals"]["sample_count"] == 1
    assert summary["totals"]["trip_count"] == 1
    assert summary["totals"]["charge_count"] == 1
    assert len(summary["latest_snapshot"]["cell_voltages"]) == 96
    assert len(summary["monthly_stats"]) == 1
    assert summary["monthly_stats"][0]["distance_km"] == 20.0
    assert summary["monthly_stats"][0]["charged_kwh"] == 10.5
    assert len(summary["odometer_history"]) >= 1
    assert summary["odometer_history"][-1]["odometer_km"] == 65450.0
    assert len(summary["charge_history"]) == 1
    assert summary["charge_history"][0]["charged_kwh"] == 10.5
    assert summary["default_lang"] == "en"

    html = client.get("/")
    assert html.status_code == 200
    assert "Renault ZOE Ph1 Q210" in html.text
    assert "zoe-telemetry-app" in html.text
    assert "/static/zoe-ui.js" in html.text


def test_history_places_editing_and_csv_export():
    # Add a saved place near a trip/charge coordinate
    p_resp = client.post(
        "/api/v1/places",
        json={"name": "Home Wallbox", "lat": 50.08, "lon": 14.43, "radius_m": 200, "kind": "home"},
    )
    assert p_resp.status_code == 200
    place_id = p_resp.json()["id"]

    # Ingest a trip & charge with GPS coordinates
    payload = {
        "vin": "VF1AG000000000000",
        "trips": [
            {
                "id": "t-gps",
                "startTimeMs": 1734600000000,
                "endTimeMs": 1734601800000,
                "startOdometerKm": 65500.0,
                "endOdometerKm": 65515.0,
                "distanceKm": 15.0,
                "startSoc": 80.0,
                "endSoc": 70.0,
                "energyUsedKwh": 2.4,
                "avgConsumptionKwh100": 16.0,
                "avgSpeedKmh": 30.0,
                "avgBatteryTemp": 15.0,
                "startLat": 50.0801,
                "startLon": 14.4301,
                "endLat": 50.10,
                "endLon": 14.50,
            }
        ],
        "charges": [
            {
                "id": "c-gps",
                "startTimeMs": 1734605000000,
                "endTimeMs": 1734608600000,
                "startSoc": 40.0,
                "endSoc": 80.0,
                "chargedKwh": 8.8,
                "maxPowerKw": 11.0,
                "avgPowerKw": 8.8,
                "maxBatteryTemp": 22.0,
                "odometerKm": 65515.0,
                "lat": 50.0802,
                "lon": 14.4302,
            }
        ],
    }
    assert client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=payload).status_code == 200

    # Verify automatic place resolution on trips and charges
    trips = client.get("/api/v1/trips").json()
    gps_trip = next(t for t in trips["items"] if t["id"] == "t-gps")
    assert gps_trip["resolved_start_place"] == "Home Wallbox"
    assert gps_trip["duration_min"] == 30

    charges = client.get("/api/v1/charges").json()
    gps_charge = next(c for c in charges["items"] if c["id"] == "c-gps")
    assert gps_charge["resolved_place"] == "Home Wallbox"
    assert gps_charge["duration_min"] == 60

    # Manual edit of trip note & end place
    assert (
        client.patch(
            "/api/v1/trips/t-gps",
            json={"end_place": "Work", "note": "Morning commute"},
        ).status_code
        == 200
    )
    filtered = client.get("/api/v1/trips", params={"q": "Work"}).json()
    assert filtered["total"] == 1
    assert filtered["items"][0]["note"] == "Morning commute"

    # CSV export
    csv_trips = client.get("/api/v1/export/trips.csv")
    assert csv_trips.status_code == 200
    assert "Home Wallbox" in csv_trips.text
    csv_charges = client.get("/api/v1/export/charges.csv")
    assert csv_charges.status_code == 200
    assert "Home Wallbox" in csv_charges.text

    # Delete place
    assert client.delete(f"/api/v1/places/{place_id}").status_code == 200


def test_mqtt_discovery_and_state_payload():
    msgs = build_discovery_messages("VF1AG000000000000")
    topics = [t for t, _ in msgs]
    assert "homeassistant/sensor/zoe_q210_soc/config" in topics
    assert "homeassistant/sensor/zoe_q210_soh/config" in topics
    assert "homeassistant/sensor/zoe_q210_active_dtc_count/config" in topics
    assert "homeassistant/sensor/zoe_q210_month_charged_kwh/config" in topics
    assert "homeassistant/sensor/zoe_q210_month_distance_km/config" in topics
    assert "homeassistant/sensor/zoe_q210_month_avg_consumption/config" in topics
    assert len(msgs) >= 24
    # Verify short readable names and device name
    by_topic = dict(msgs)
    assert by_topic["homeassistant/sensor/zoe_q210_soc/config"]["name"] == "SoC"
    assert by_topic["homeassistant/sensor/zoe_q210_avg_consumption_30d/config"]["name"] == "Avg (30d)"
    assert by_topic["homeassistant/sensor/zoe_q210_soc/config"]["device"]["name"] == "ZOE"
    assert all(len(p["name"]) <= 15 for _, p in msgs)

    summary = client.get("/api/v1/summary").json()
    state = build_state_payload(summary)
    assert state["soc"] == 78.5
    assert state["soh"] == 88
    assert isinstance(state["soh"], int)
    assert isinstance(state["odometer_km"], int)
    assert isinstance(state["range_km"], int)
    assert isinstance(state["cell_imbalance_mv"], int)
    assert state["charging_status"] == "Charging"
    assert state["active_dtc_count"] == 0
    assert "month_charged_kwh" in state
    assert "month_distance_km" in state
    assert "month_avg_consumption" in state


def test_short_ids_search_and_csv_id_column():
    trips = client.get("/api/v1/trips").json()["items"]
    assert trips
    t0 = trips[0]
    assert t0["short_id"].startswith("T-")
    found_t = client.get("/api/v1/trips", params={"q": t0["short_id"]}).json()
    assert found_t["total"] == 1

    charges = client.get("/api/v1/charges").json()["items"]
    assert charges
    c0 = charges[0]
    assert c0["short_id"].startswith("C-")
    found_c = client.get("/api/v1/charges", params={"q": c0["short_id"]}).json()
    assert found_c["total"] == 1

    csv_trips = client.get("/api/v1/export/trips.csv").text
    assert csv_trips.lstrip("\ufeff").startswith("ID;")
    csv_charges = client.get("/api/v1/export/charges.csv").text
    assert csv_charges.lstrip("\ufeff").startswith("ID;")


def test_overnight_charge_merge_no_double_count_and_sentinel_filtering():
    t_base = 1797716041773  # 19.12.2026 22:34
    payload = {
        "vin": "VF1AG000000000000",
        "samples": [
            {
                "id": "s-sentinel-bad",
                "timestampMs": 1797757683988,
                "soc": 0.0,
                "realSoc": 54.42,
                "soh": 126.0,
                "odometerKm": 44182.0,
                "rangeKm": 1023.0,
                "availEnergyKwh": 0.0,
                "batteryTempAvg": 80.0,
                "hvVoltage": 500.0,
            }
        ],
        "charges": [
            # Evening/night leg 1: 22:34 -> 01:49 (23% -> 100%, 12.04 kWh, odo 44144)
            {
                "id": "night-leg-1",
                "startTimeMs": t_base,
                "endTimeMs": t_base + 195 * 60_000,
                "startSoc": 23.0,
                "endSoc": 100.0,
                "chargedKwh": 12.04,
                "maxPowerKw": 9.7,
                "avgPowerKw": 3.6,
                "maxBatteryTemp": 18.0,
                "odometerKm": 44144.0,
            },
            # Overlapping offline leg 2: 03:23 -> 08:19 (gap 94 min > 30 min, same odo 44144,
            # baseline timestamp overlaps inside leg 1 -> must NOT double-count 1.61 kWh!)
            {
                "id": f"offline-{t_base + 60_000}-{t_base + 585 * 60_000}",
                "startTimeMs": t_base + 289 * 60_000,
                "endTimeMs": t_base + 585 * 60_000,
                "startSoc": 84.3,
                "endSoc": 100.0,
                "chargedKwh": 1.61,
                "maxPowerKw": 2.5,
                "avgPowerKw": 0.4,
                "maxBatteryTemp": 18.0,
                "odometerKm": 44144.0,
            },
            # Phantom sleep-sentinel charge: 0% -> 60% with max_battery_temp 80
            {
                "id": "offline-1797757683988-1797759424460",
                "startTimeMs": 1797757683988,
                "endTimeMs": 1797759424460,
                "startSoc": 0.0,
                "endSoc": 59.82,
                "chargedKwh": 9.19,
                "maxPowerKw": 19.0,
                "avgPowerKw": 19.0,
                "maxBatteryTemp": 80.0,
                "odometerKm": 44182.0,
            },
        ],
    }
    res = client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=payload)
    assert res.status_code == 200
    # Sentinel sample must be rejected on ingest
    assert res.json()["ingested"]["samples"] == 0

    charges = client.get("/api/v1/charges").json()["items"]
    ids = [c["id"] for c in charges]
    assert "offline-1797757683988-1797759424460" not in ids

    overnight = next(c for c in charges if c["id"] == "night-leg-1")
    assert overnight["segment_count"] == 2
    assert overnight["start_soc"] == 23.0
    assert overnight["end_soc"] == 100.0
    # Overlapping offline leg was excluded from kwh sum
    assert overnight["charged_kwh"] == pytest.approx(12.04, abs=0.05)


def test_costs_and_expenses_crud_and_delete_endpoints():
    # Create service expense (tire change)
    exp = client.post(
        "/api/v1/expenses",
        json={
            "date_ms": 1734500000000,
            "category": "tires",
            "title": "Výměna pneu",
            "location": "Pneuservis Plzeň",
            "amount": 1200.0,
            "currency": "CZK",
            "exchange_rate": 1.0,
            "odometer_km": 65432.0,
            "note": "Zimní sada",
        },
    )
    assert exp.status_code == 200
    exp_id = exp.json()["id"]
    assert exp.json()["short_id"].startswith("E-")
    assert exp.json()["location"] == "Pneuservis Plzeň"
    assert exp.json()["converted_amount"] == 1200.0

    # Searchable by location
    found_loc = client.get("/api/v1/expenses", params={"q": "Plzeň"}).json()["items"]
    assert len(found_loc) == 1
    assert found_loc[0]["id"] == exp_id

    # Update expense
    upd = client.put(
        f"/api/v1/expenses/{exp_id}",
        json={
            "date_ms": 1734500000000,
            "category": "tires",
            "title": "Výměna pneu + vyvážení",
            "location": "BestDrive Praha",
            "amount": 1500.0,
            "currency": "CZK",
            "exchange_rate": 1.0,
            "odometer_km": 65432.0,
        },
    )
    assert upd.status_code == 200
    assert upd.json()["converted_amount"] == 1500.0
    assert upd.json()["location"] == "BestDrive Praha"

    # Verify costs summary
    costs = client.get("/api/v1/costs").json()
    assert costs["totals"]["service_cost"] == pytest.approx(1500.0)
    assert costs["totals"]["expense_count"] == 1
    assert costs["totals"]["effective_distance_km"] > 0
    assert costs["averages"]["cost_per_km_service"] is not None
    assert costs["averages"]["cost_per_km_total"] is not None
    assert any(cat["category"] == "tires" for cat in costs["by_category"])

    # Delete expense
    assert client.delete(f"/api/v1/expenses/{exp_id}").status_code == 200
    assert client.delete(f"/api/v1/expenses/{exp_id}").status_code == 404

    # Delete trip & charge
    trips = client.get("/api/v1/trips").json()["items"]
    assert client.delete(f"/api/v1/trips/{trips[0]['id']}").status_code == 200
    charges = client.get("/api/v1/charges").json()["items"]
    assert client.delete(f"/api/v1/charges/{charges[0]['id']}").status_code == 200


def test_reverse_geocode_fallback_and_cache(monkeypatch):
    import app.db as db_mod

    calls = []

    def fake_nominatim(lat, lon):
        calls.append((round(lat, 3), round(lon, 3)))
        return "Horažďovice"

    monkeypatch.setenv("ZOE_GEOCODE_ENABLED", "true")
    monkeypatch.setattr(db_mod, "_fetch_nominatim_place", fake_nominatim)

    payload = {
        "vin": "VF1AG000000000000",
        "trips": [
            {
                "id": "t-geocode-1",
                "startTimeMs": 1734700000000,
                "endTimeMs": 1734701800000,
                "startOdometerKm": 65600.0,
                "endOdometerKm": 65625.0,
                "distanceKm": 25.0,
                "startSoc": 80.0,
                "endSoc": 60.0,
                "energyUsedKwh": 3.5,
                "avgConsumptionKwh100": 14.0,
                "avgSpeedKmh": 50.0,
                "avgBatteryTemp": 12.0,
                "startLat": 49.40109,
                "startLon": 13.71689,
                "endLat": 49.40119,
                "endLon": 13.71680,
            }
        ],
    }
    assert client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=payload).status_code == 200

    # First read resolves via Nominatim and caches the grid cell
    t1 = next(t for t in client.get("/api/v1/trips").json()["items"] if t["id"] == "t-geocode-1")
    assert t1["resolved_start_place"] == "Horažďovice"
    assert t1["resolved_end_place"] == "Horažďovice"
    assert calls.count((49.401, 13.717)) == 1

    # Second read must hit SQLite geocode_cache with zero extra calls
    t2 = next(t for t in client.get("/api/v1/trips").json()["items"] if t["id"] == "t-geocode-1")
    assert t2["resolved_start_place"] == "Horažďovice"
    assert calls.count((49.401, 13.717)) == 1

    # Cleanup
    assert client.delete("/api/v1/trips/t-geocode-1").status_code == 200
