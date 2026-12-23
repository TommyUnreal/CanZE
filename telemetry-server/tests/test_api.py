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


def _make_isolated_client(tmp_path):
    import importlib
    import app.main as main_mod
    from app.db import TelemetryDB

    db_file = str(tmp_path / "isolated.db")
    old_db = main_mod.db
    main_mod.db = TelemetryDB(db_file)
    return main_mod, old_db


def test_inferred_trip_gap_with_charge_at_origin_and_phantom_charge_filtered(tmp_path):
    """Replicates live DB gap: Doma(44249,0%) -> charge(44249,100%) -> phantom offline charge -> Plzen(44279,62.5%)."""
    main_mod, old_db = _make_isolated_client(tmp_path)
    try:
        t0 = 1797768912128
        payload = {
            "vin": "VF1AG000000000000",
            "trips": [
                {
                    "id": "trip-doma-end",
                    "startTimeMs": t0,
                    "endTimeMs": t0 + 800_000,
                    "startOdometerKm": 44240.0,
                    "endOdometerKm": 44249.0,
                    "distanceKm": 9.0,
                    "startSoc": 5.5,
                    "endSoc": 0.0,
                    "energyUsedKwh": 0.785,
                    "avgConsumptionKwh100": 8.7,
                    "avgSpeedKmh": 37.8,
                    "avgBatteryTemp": 18.8,
                    "startLat": 49.5789,
                    "startLon": 13.4219,
                    "endLat": 49.5789,
                    "endLon": 13.4219,
                },
                {
                    "id": "trip-plzen-back",
                    "startTimeMs": 1797927540980,
                    "endTimeMs": 1797930911924,
                    "startOdometerKm": 44279.0,
                    "endOdometerKm": 44308.0,
                    "distanceKm": 29.0,
                    "startSoc": 62.54,
                    "endSoc": 23.28,
                    "energyUsedKwh": 6.495,
                    "avgConsumptionKwh100": 22.4,
                    "avgSpeedKmh": 57.4,
                    "avgBatteryTemp": 9.3,
                    "startLat": 49.7296,
                    "startLon": 13.3215,
                    "endLat": 49.5787,
                    "endLon": 13.4217,
                },
            ],
            "charges": [
                # Real overnight charge at Doma (44249 km, 0% -> 100%)
                {
                    "id": "real-charge-doma",
                    "startTimeMs": t0 + 900_000,
                    "endTimeMs": 1797790933983,
                    "startSoc": 0.0,
                    "endSoc": 100.0,
                    "chargedKwh": 15.0,
                    "maxPowerKw": 4.0,
                    "avgPowerKw": 3.5,
                    "maxBatteryTemp": 19.0,
                    "odometerKm": 44249.0,
                    "lat": 49.5789,
                    "lon": 13.4219,
                },
                # Phantom offline charge: baseline sample at 44252, end sample at 44279 with soc=62.74 & plug=0
                {
                    "id": "offline-1797923243108-1797927419065",
                    "startTimeMs": 1797925859065,
                    "endTimeMs": 1797927419065,
                    "startSoc": 91.24,
                    "endSoc": 100.0,
                    "chargedKwh": 6.0,
                    "maxPowerKw": 13.8,
                    "avgPowerKw": 13.8,
                    "maxBatteryTemp": 10.0,
                    "odometerKm": 44279.0,
                },
            ],
            "samples": [
                {
                    "id": "s-44249-full",
                    "timestampMs": 1797807199000,
                    "soc": 100.0,
                    "availEnergyKwh": 15.415,
                    "odometerKm": 44249.0,
                    "plugConnected": 1,
                    "batteryTempAvg": 10.0,
                },
                {
                    "id": "s-44252-base",
                    "timestampMs": 1797923210000,
                    "soc": 91.24,
                    "availEnergyKwh": 13.89,
                    "odometerKm": 44252.0,
                    "plugConnected": 0,
                    "batteryTempAvg": 3.0,
                },
                {
                    "id": "s-44279-arrive",
                    "timestampMs": 1797927419065,
                    "soc": 62.74,
                    "availEnergyKwh": 9.495,
                    "odometerKm": 44279.0,
                    "plugConnected": 0,
                    "batteryTempAvg": 7.0,
                },
            ],
        }
        assert client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=payload).status_code == 200
        # Label saved places for Doma & Plzen
        assert client.post("/api/v1/places", json={"name": "Doma", "lat": 49.5789, "lon": 13.4219, "radius_m": 250}).status_code == 200
        assert client.post("/api/v1/places", json={"name": "Plzeň", "lat": 49.7296, "lon": 13.3215, "radius_m": 250}).status_code == 200

        # Phantom offline charge must be excluded
        charges = client.get("/api/v1/charges").json()["items"]
        charge_ids = [c["id"] for c in charges]
        assert "offline-1797923243108-1797927419065" not in charge_ids
        assert "real-charge-doma" in charge_ids

        # Missing trip Doma -> Plzen must be inferred
        trips_resp = client.get("/api/v1/trips").json()
        assert trips_resp["filtered_totals"]["inferred_count"] == 1
        inferred = next(t for t in trips_resp["items"] if t["is_inferred"])
        assert inferred["short_id"].startswith("T-~")
        assert inferred["resolved_start_place"] == "Doma"
        assert inferred["resolved_end_place"] == "Plzeň"
        assert inferred["distance_km"] == pytest.approx(30.0)
        assert inferred["start_soc"] == pytest.approx(100.0)
        assert inferred["end_soc"] == pytest.approx(62.74)
        assert inferred["energy_used_kwh"] == pytest.approx(5.92, abs=0.01)
        assert inferred["avg_consumption_kwh100"] == pytest.approx(19.73, abs=0.1)
        assert inferred["time_estimated"] is True
        assert inferred["duration_min"] is None
        assert inferred["avg_speed_kmh"] is None
        assert inferred["avg_battery_temp"] is None
        assert inferred["avg_outside_temp"] is None

        # Search by Czech keyword matches inferred trip
        assert client.get("/api/v1/trips", params={"q": "dopočítáno"}).json()["total"] == 1

        # CSV export includes Source column and leaves inferred start/end dates empty
        csv_text = client.get("/api/v1/export/trips.csv").text.lstrip("\ufeff")
        assert csv_text.startswith("ID;Source;")
        assert ";inferred;;;;" in csv_text

        # Self-healing: when the real missing trip is later ingested, inferred trip disappears
        fill_trip = {
            "vin": "VF1AG000000000000",
            "trips": [
                {
                    "id": "trip-gap-real",
                    "startTimeMs": 1797920000000,
                    "endTimeMs": 1797927419065,
                    "startOdometerKm": 44249.0,
                    "endOdometerKm": 44279.0,
                    "distanceKm": 30.0,
                    "startSoc": 100.0,
                    "endSoc": 62.74,
                    "energyUsedKwh": 5.92,
                    "avgConsumptionKwh100": 19.73,
                    "avgSpeedKmh": 55.0,
                    "avgBatteryTemp": 6.0,
                    "startLat": 49.5789,
                    "startLon": 13.4219,
                    "endLat": 49.7296,
                    "endLon": 13.3215,
                }
            ],
        }
        assert client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=fill_trip).status_code == 200
        trips_after = client.get("/api/v1/trips").json()
        assert trips_after["filtered_totals"]["inferred_count"] == 0
        assert all(not t["is_inferred"] for t in trips_after["items"])
    finally:
        main_mod.db = old_db


def test_inferred_trip_multileg_trailing_override_and_dismiss(tmp_path):
    """Tests multi-leg split by intermediate charge, trailing inferred trip, PATCH override, and DELETE dismiss."""
    main_mod, old_db = _make_isolated_client(tmp_path)
    try:
        base_ms = 1798000000000
        payload = {
            "vin": "VF1AG000000000000",
            "trips": [
                {
                    "id": "t-start",
                    "startTimeMs": base_ms,
                    "endTimeMs": base_ms + 600_000,
                    "startOdometerKm": 1000.0,
                    "endOdometerKm": 1010.0,
                    "distanceKm": 10.0,
                    "startSoc": 90.0,
                    "endSoc": 80.0,
                    "energyUsedKwh": 1.6,
                    "avgConsumptionKwh100": 16.0,
                    "avgSpeedKmh": 45.0,
                    "avgBatteryTemp": 15.0,
                    "startLat": 49.58,
                    "startLon": 13.42,
                    "endLat": 49.58,
                    "endLon": 13.42,
                },
                {
                    "id": "t-after-gap",
                    "startTimeMs": base_ms + 20_000_000,
                    "endTimeMs": base_ms + 21_000_000,
                    "startOdometerKm": 1060.0,
                    "endOdometerKm": 1070.0,
                    "distanceKm": 10.0,
                    "startSoc": 70.0,
                    "endSoc": 60.0,
                    "energyUsedKwh": 1.6,
                    "avgConsumptionKwh100": 16.0,
                    "avgSpeedKmh": 45.0,
                    "avgBatteryTemp": 15.0,
                    "startLat": 49.73,
                    "startLon": 13.36,
                    "endLat": 49.73,
                    "endLon": 13.36,
                },
            ],
            "charges": [
                # Intermediate charge splits 1010 -> 1060 into 1010->1035 and 1035->1060
                {
                    "id": "c-mid",
                    "startTimeMs": base_ms + 5_000_000,
                    "endTimeMs": base_ms + 9_000_000,
                    "startSoc": 40.0,
                    "endSoc": 90.0,
                    "chargedKwh": 8.0,
                    "maxPowerKw": 11.0,
                    "avgPowerKw": 10.0,
                    "maxBatteryTemp": 20.0,
                    "odometerKm": 1035.0,
                    "lat": 49.65,
                    "lon": 13.40,
                },
            ],
            "samples": [
                # Trailing sample at 1090 km creates a trailing inferred trip 1070 -> 1090
                {
                    "id": "s-trail",
                    "timestampMs": base_ms + 25_000_000,
                    "soc": 40.0,
                    "availEnergyKwh": 6.4,
                    "odometerKm": 1090.0,
                    "plugConnected": 0,
                    "batteryTempAvg": 16.0,
                },
            ],
        }
        assert client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=payload).status_code == 200
        assert client.post("/api/v1/places", json={"name": "A", "lat": 49.58, "lon": 13.42, "radius_m": 200}).status_code == 200
        assert client.post("/api/v1/places", json={"name": "MidCharger", "lat": 49.65, "lon": 13.40, "radius_m": 200}).status_code == 200
        assert client.post("/api/v1/places", json={"name": "B", "lat": 49.73, "lon": 13.36, "radius_m": 200}).status_code == 200

        items = client.get("/api/v1/trips").json()["items"]
        inferred = [t for t in items if t["is_inferred"]]
        assert len(inferred) == 3  # 1010->1035, 1035->1060, 1070->1090

        leg1 = next(t for t in inferred if t["start_odometer_km"] == 1010.0)
        assert leg1["end_odometer_km"] == 1035.0
        assert leg1["resolved_start_place"] == "A"
        assert leg1["resolved_end_place"] == "MidCharger"

        leg2 = next(t for t in inferred if t["start_odometer_km"] == 1035.0)
        assert leg2["end_odometer_km"] == 1060.0
        assert leg2["resolved_start_place"] == "MidCharger"
        assert leg2["resolved_end_place"] == "B"

        trailing = next(t for t in inferred if t["start_odometer_km"] == 1070.0)
        assert trailing["end_odometer_km"] == 1090.0
        assert trailing["distance_km"] == pytest.approx(20.0)
        assert trailing["resolved_start_place"] == "B"

        # PATCH override on inferred trip persists
        assert client.patch(
            f"/api/v1/trips/{trailing['id']}",
            json={"end_place": "Cíl C", "note": "Doplněno ručně"},
        ).status_code == 200
        updated = next(t for t in client.get("/api/v1/trips").json()["items"] if t["id"] == trailing["id"])
        assert updated["resolved_end_place"] == "Cíl C"
        assert updated["note"] == "Doplněno ručně"

        # DELETE dismisses inferred trip
        assert client.delete(f"/api/v1/trips/{trailing['id']}").status_code == 200
        remaining_ids = [t["id"] for t in client.get("/api/v1/trips").json()["items"]]
        assert trailing["id"] not in remaining_ids
    finally:
        main_mod.db = old_db


def test_route_discontinuity_flatbed_same_odometer(tmp_path):
    """Same odometer with GPS jump >= 1 km marks route_discontinuity=True without inventing distance."""
    main_mod, old_db = _make_isolated_client(tmp_path)
    try:
        base_ms = 1798100000000
        payload = {
            "vin": "VF1AG000000000000",
            "trips": [
                {
                    "id": "t-flat-1",
                    "startTimeMs": base_ms,
                    "endTimeMs": base_ms + 600_000,
                    "startOdometerKm": 5000.0,
                    "endOdometerKm": 5010.0,
                    "distanceKm": 10.0,
                    "startSoc": 80.0,
                    "endSoc": 70.0,
                    "energyUsedKwh": 1.6,
                    "avgConsumptionKwh100": 16.0,
                    "avgSpeedKmh": 45.0,
                    "avgBatteryTemp": 15.0,
                    "startLat": 49.58,
                    "startLon": 13.42,
                    "endLat": 49.58,
                    "endLon": 13.42,
                },
                {
                    "id": "t-flat-2",
                    "startTimeMs": base_ms + 10_000_000,
                    "endTimeMs": base_ms + 11_000_000,
                    "startOdometerKm": 5010.0,
                    "endOdometerKm": 5020.0,
                    "distanceKm": 10.0,
                    "startSoc": 70.0,
                    "endSoc": 60.0,
                    "energyUsedKwh": 1.6,
                    "avgConsumptionKwh100": 16.0,
                    "avgSpeedKmh": 45.0,
                    "avgBatteryTemp": 15.0,
                    "startLat": 49.73,
                    "startLon": 13.36,
                    "endLat": 49.73,
                    "endLon": 13.36,
                },
            ],
        }
        assert client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=payload).status_code == 200
        trips = client.get("/api/v1/trips").json()["items"]
        assert len(trips) == 2
        assert all(not t["is_inferred"] for t in trips)
        t2 = next(t for t in trips if t["id"] == "t-flat-2")
        assert t2["route_discontinuity"] is True
    finally:
        main_mod.db = old_db


def test_charges_return_places_sorted_by_frequency(tmp_path):
    """GET /api/v1/charges returns charge_places sorted by usage count descending with saved metadata."""
    main_mod, old_db = _make_isolated_client(tmp_path)
    try:
        t0 = 1798200000000
        payload = {
            "vin": "VF1AG000000000000",
            "charges": [
                {"id": "c-1", "startTimeMs": t0, "endTimeMs": t0 + 1_800_000, "startSoc": 20.0, "endSoc": 60.0, "chargedKwh": 8.0, "odometerKm": 1000.0, "place": "Práce"},
                {"id": "c-2", "startTimeMs": t0 + 10_000_000, "endTimeMs": t0 + 11_800_000, "startSoc": 30.0, "endSoc": 80.0, "chargedKwh": 10.0, "odometerKm": 1050.0, "place": "Doma"},
                {"id": "c-3", "startTimeMs": t0 + 20_000_000, "endTimeMs": t0 + 21_800_000, "startSoc": 40.0, "endSoc": 90.0, "chargedKwh": 10.0, "odometerKm": 1100.0, "place": "Doma"},
                {"id": "c-4", "startTimeMs": t0 + 30_000_000, "endTimeMs": t0 + 31_800_000, "startSoc": 50.0, "endSoc": 100.0, "chargedKwh": 10.0, "odometerKm": 1150.0, "place": "doma"},
            ],
        }
        assert client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=payload).status_code == 200
        assert client.patch("/api/v1/charges/c-1", json={"place": "Práce"}).status_code == 200
        assert client.patch("/api/v1/charges/c-2", json={"place": "Doma"}).status_code == 200
        assert client.patch("/api/v1/charges/c-3", json={"place": "Doma"}).status_code == 200
        assert client.patch("/api/v1/charges/c-4", json={"place": "doma"}).status_code == 200
        assert client.post("/api/v1/places", json={"name": "Doma", "lat": 49.58, "lon": 13.42, "radius_m": 150, "kind": "general"}).status_code == 200
        assert client.post("/api/v1/places", json={"name": "Doma", "lat": 49.58, "lon": 13.42, "radius_m": 150, "kind": "charger", "provider": "ČEZ", "price_per_kwh": 3.7, "currency": "CZK"}).status_code == 200
        assert client.post("/api/v1/places", json={"name": "Lidl Plzeň", "lat": 49.73, "lon": 13.36, "radius_m": 150, "kind": "charger", "provider": "Lidl"}).status_code == 200

        resp = client.get("/api/v1/charges")
        assert resp.status_code == 200
        cp = resp.json()["charge_places"]
        names = [p["name"] for p in cp]
        assert names == ["Doma", "Práce", "Lidl Plzeň"]
        assert cp[0]["count"] == 3
        assert cp[0]["kind"] == "charger"
        assert cp[0]["provider"] == "ČEZ"
        assert cp[0]["price_per_kwh"] == pytest.approx(3.7)
        assert cp[1]["count"] == 1
        assert cp[2]["count"] == 0
        assert cp[2]["provider"] == "Lidl"
    finally:
        main_mod.db = old_db


def test_bms_charge_history_ingest_and_phantom_cross_check(tmp_path):
    """Ingests 10-slot BMS charge history, deduplicates upserts, and rejects unconfirmed offline-* charges in covered odo range."""
    main_mod, old_db = _make_isolated_client(tmp_path)
    try:
        t0 = 1798300000000
        payload = {
            "vin": "VF1AG000000000000",
            "charges": [
                # Confirmed by BMS ledger at 44249
                {"id": "offline-1000-2000", "startTimeMs": t0, "endTimeMs": t0 + 3_600_000, "startSoc": 50.0, "endSoc": 100.0, "chargedKwh": 8.0, "odometerKm": 44249.0},
                # Phantom: 44279 is within BMS ledger range [44200, 44300] but has NO matching BMS record
                {"id": "offline-3000-4000", "startTimeMs": t0 + 10_000_000, "endTimeMs": t0 + 11_000_000, "startSoc": 80.0, "endSoc": 95.0, "chargedKwh": 3.0, "odometerKm": 44279.0},
            ],
            "bmsChargeHistory": [
                {"slotIndex": 0, "odometerKm": 44300.0, "endSoc": 90.0, "durationMin": 90, "tempC": 12.0, "chargeType": 2, "endStatus": 1, "observedAtMs": t0},
                {"slotIndex": 1, "odometerKm": 44249.0, "endSoc": 100.0, "durationMin": 180, "tempC": 10.0, "chargeType": 1, "endStatus": 1, "observedAtMs": t0},
                {"slotIndex": 2, "odometerKm": 44200.0, "endSoc": 85.0, "durationMin": 60, "tempC": 11.0, "chargeType": 1, "endStatus": 1, "observedAtMs": t0},
                # Invalid entry should be skipped
                {"slotIndex": 3, "odometerKm": 0.0, "endSoc": 50.0, "durationMin": 10, "observedAtMs": t0},
            ],
        }
        r = client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=payload)
        assert r.status_code == 200
        assert r.json()["ingested"]["bms_charge_history"] == 3

        # Re-ingest same slot 0 with newer observedAtMs should deduplicate (count stays 3)
        r2 = client.post(
            "/api/v1/ingest",
            headers={"X-API-Key": "test-secret-key"},
            json={
                "vin": "VF1AG000000000000",
                "bmsChargeHistory": [
                    {"slotIndex": 0, "odometerKm": 44300.0, "endSoc": 90.0, "durationMin": 90, "observedAtMs": t0 + 60_000},
                ],
            },
        )
        assert r2.status_code == 200
        bms_items = client.get("/api/v1/bms-charges").json()["items"]
        assert len(bms_items) == 3
        assert bms_items[0]["odometer_km"] == pytest.approx(44300.0)
        assert bms_items[0]["last_seen_ms"] == t0 + 60_000
        assert bms_items[0]["first_seen_ms"] == t0

        # Confirmed offline charge stays, unconfirmed one inside covered range is filtered out
        charge_ids = [c["id"] for c in client.get("/api/v1/charges").json()["items"]]
        assert "offline-1000-2000" in charge_ids
        assert "offline-3000-4000" not in charge_ids
    finally:
        main_mod.db = old_db


def test_dtc_events_ingest_filter_note_delete_and_csv():
    t0 = 1797800000000
    payload = {
        "vin": "VF1AG000000000000",
        "dtcEvents": [
            {
                "id": "dtc-ev-1",
                "timestampMs": t0,
                "ecu": "BCB-OBC",
                "code": "DTC33E2",
                "rawId": "33E292",
                "eventType": "DETECTED",
                "severity": "WARNING",
                "titleCs": "Chyba nabíječky",
                "flags": "active",
                "odometerKm": 82500.0,
                "carMileageKm": 82450,
                "carOccurrenceCount": 2,
                "timesDetected": 1,
                "timesCleared": 0,
                "isRecurring": False,
                "note": None,
            },
            {
                "id": "dtc-ev-2",
                "timestampMs": t0 + 60_000,
                "ecu": "BCB-OBC",
                "code": "DTC33E2",
                "rawId": "33E292",
                "eventType": "CLEARED",
                "severity": "WARNING",
                "titleCs": "Chyba nabíječky",
                "flags": "",
                "odometerKm": 82501.0,
                "timesDetected": 1,
                "timesCleared": 1,
                "isRecurring": False,
                "note": "Po výměně 12V",
            },
        ],
    }
    res = client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=payload)
    assert res.status_code == 200
    assert res.json()["ingested"]["dtc_events"] == 2

    listing = client.get("/api/v1/dtc-events").json()
    assert listing["stats"]["total"] >= 2
    assert listing["stats"]["cleared"] >= 1
    assert "BCB-OBC" in listing["ecus"]

    filtered = client.get("/api/v1/dtc-events", params={"ecu": "BCB-OBC", "event_type": "CLEARED"}).json()
    assert any(it["id"] == "dtc-ev-2" for it in filtered["items"])

    patched = client.patch("/api/v1/dtc-events/dtc-ev-1", json={"note": "Ověřeno v servisu"})
    assert patched.status_code == 200
    recheck = client.get("/api/v1/dtc-events", params={"q": "Ověřeno"}).json()
    assert len(recheck["items"]) == 1
    assert recheck["items"][0]["id"] == "dtc-ev-1"

    csv_resp = client.get("/api/v1/export/dtc-events.csv")
    assert csv_resp.status_code == 200
    assert "DTC33E2" in csv_resp.text
    assert "BCB-OBC" in csv_resp.text

    # Re-ingesting with note=None must clear a previously saved note
    clear_note_payload = {
        "vin": "VF1AG000000000000",
        "dtcEvents": [
            {
                "id": "dtc-ev-1",
                "timestampMs": t0,
                "ecu": "BCB-OBC",
                "code": "DTC33E2",
                "rawId": "33E292",
                "eventType": "DETECTED",
                "severity": "WARNING",
                "titleCs": "Chyba nabíječky",
                "flags": "active",
                "note": None,
            }
        ],
    }
    assert client.post("/api/v1/ingest", headers={"X-API-Key": "test-secret-key"}, json=clear_note_payload).status_code == 200
    after_clear = client.get("/api/v1/dtc-events", params={"ecu": "BCB-OBC"}).json()["items"]
    ev1 = next(it for it in after_clear if it["id"] == "dtc-ev-1")
    assert ev1["note"] is None

    deleted = client.delete("/api/v1/dtc-events/dtc-ev-1")
    assert deleted.status_code == 200
    assert client.delete("/api/v1/dtc-events/dtc-ev-1").status_code == 404
