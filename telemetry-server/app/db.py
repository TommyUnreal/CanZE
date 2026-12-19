import csv
import io
import json
import math
import os
import sqlite3
import time
import uuid
from datetime import datetime
from typing import Any, Dict, List, Optional


def _haversine_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371000.0
    p1 = math.radians(lat1)
    p2 = math.radians(lat2)
    dp = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2.0) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2.0) ** 2
    return 2.0 * r * math.atan2(math.sqrt(a), math.sqrt(max(0.0, 1.0 - a)))


def _resolve_place(lat: Optional[float], lon: Optional[float], places: List[Dict[str, Any]]) -> Optional[str]:
    if lat is None or lon is None:
        return None
    best_name: Optional[str] = None
    best_dist: float = float("inf")
    for p in places:
        plat = p.get("lat")
        plon = p.get("lon")
        radius = float(p.get("radius_m") or 150.0)
        if plat is None or plon is None:
            continue
        d = _haversine_m(float(lat), float(lon), float(plat), float(plon))
        if d <= radius and d < best_dist:
            best_dist = d
            best_name = p.get("name")
    return best_name


def _month_from_ms(ms: Optional[int]) -> Optional[str]:
    if not ms:
        return None
    try:
        return datetime.fromtimestamp(ms / 1000.0).strftime("%Y-%m")
    except Exception:
        return None


def _duration_min(start_ms: Optional[int], end_ms: Optional[int]) -> Optional[int]:
    if not start_ms or not end_ms or end_ms < start_ms:
        return None
    return max(0, int(round((end_ms - start_ms) / 60000.0)))


class TelemetryDB:
    """SQLite WAL storage for Renault ZOE Q210 long-term telemetry."""

    def __init__(self, db_path: str):
        self.db_path = db_path
        parent = os.path.dirname(db_path)
        if parent:
            os.makedirs(parent, exist_ok=True)
        self._init_schema()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(self.db_path, timeout=10)
        conn.row_factory = sqlite3.Row
        conn.execute("PRAGMA journal_mode=WAL;")
        conn.execute("PRAGMA synchronous=NORMAL;")
        return conn

    def _init_schema(self) -> None:
        with self._connect() as conn:
            conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS samples (
                    id TEXT PRIMARY KEY,
                    vin TEXT NOT NULL,
                    timestamp_ms INTEGER NOT NULL,
                    soc REAL,
                    real_soc REAL,
                    soh REAL,
                    odometer_km REAL,
                    range_km REAL,
                    speed_kmh REAL,
                    power_kw REAL,
                    avail_energy_kwh REAL,
                    battery_temp_avg REAL,
                    hv_voltage REAL,
                    hv_current REAL,
                    aux_12v REAL,
                    avg_consumption_kwh100 REAL,
                    charging_status INTEGER,
                    plug_connected INTEGER,
                    charging_power_kw REAL
                );
                CREATE INDEX IF NOT EXISTS idx_samples_ts ON samples(timestamp_ms DESC);

                CREATE TABLE IF NOT EXISTS trips (
                    id TEXT PRIMARY KEY,
                    vin TEXT NOT NULL,
                    start_time_ms INTEGER NOT NULL,
                    end_time_ms INTEGER NOT NULL,
                    start_odometer_km REAL,
                    end_odometer_km REAL,
                    distance_km REAL,
                    start_soc REAL,
                    end_soc REAL,
                    energy_used_kwh REAL,
                    avg_consumption_kwh100 REAL,
                    avg_speed_kmh REAL,
                    avg_battery_temp REAL,
                    start_lat REAL,
                    start_lon REAL,
                    end_lat REAL,
                    end_lon REAL,
                    start_place TEXT,
                    end_place TEXT,
                    note TEXT
                );
                CREATE INDEX IF NOT EXISTS idx_trips_start ON trips(start_time_ms DESC);

                CREATE TABLE IF NOT EXISTS charges (
                    id TEXT PRIMARY KEY,
                    vin TEXT NOT NULL,
                    start_time_ms INTEGER NOT NULL,
                    end_time_ms INTEGER NOT NULL,
                    start_soc REAL,
                    end_soc REAL,
                    charged_kwh REAL,
                    max_power_kw REAL,
                    avg_power_kw REAL,
                    max_battery_temp REAL,
                    odometer_km REAL,
                    lat REAL,
                    lon REAL,
                    place TEXT,
                    note TEXT
                );
                CREATE INDEX IF NOT EXISTS idx_charges_start ON charges(start_time_ms DESC);

                CREATE TABLE IF NOT EXISTS snapshots (
                    id TEXT PRIMARY KEY,
                    vin TEXT NOT NULL,
                    timestamp_ms INTEGER NOT NULL,
                    odometer_km REAL,
                    soh REAL,
                    avail_energy_kwh REAL,
                    cell_voltage_min REAL,
                    cell_voltage_max REAL,
                    cell_imbalance_mv REAL,
                    aux_12v REAL,
                    cell_voltages_json TEXT,
                    module_temps_json TEXT,
                    active_dtcs_json TEXT
                );
                CREATE INDEX IF NOT EXISTS idx_snapshots_ts ON snapshots(timestamp_ms DESC);

                CREATE TABLE IF NOT EXISTS places (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    lat REAL NOT NULL,
                    lon REAL NOT NULL,
                    radius_m REAL DEFAULT 150,
                    kind TEXT DEFAULT 'general'
                );
                """
            )
            # Idempotent migrations for existing SQLite databases created before GPS/places support
            migrations = [
                "ALTER TABLE trips ADD COLUMN start_lat REAL",
                "ALTER TABLE trips ADD COLUMN start_lon REAL",
                "ALTER TABLE trips ADD COLUMN end_lat REAL",
                "ALTER TABLE trips ADD COLUMN end_lon REAL",
                "ALTER TABLE trips ADD COLUMN start_place TEXT",
                "ALTER TABLE trips ADD COLUMN end_place TEXT",
                "ALTER TABLE trips ADD COLUMN note TEXT",
                "ALTER TABLE charges ADD COLUMN lat REAL",
                "ALTER TABLE charges ADD COLUMN lon REAL",
                "ALTER TABLE charges ADD COLUMN place TEXT",
                "ALTER TABLE charges ADD COLUMN note TEXT",
            ]
            for stmt in migrations:
                try:
                    conn.execute(stmt)
                except sqlite3.OperationalError:
                    pass

    def ingest_batch(
        self,
        vin: str,
        samples: List[Dict[str, Any]],
        trips: List[Dict[str, Any]],
        charges: List[Dict[str, Any]],
        snapshots: List[Dict[str, Any]],
    ) -> Dict[str, int]:
        with self._connect() as conn:
            for s in samples:
                conn.execute(
                    """
                    INSERT OR REPLACE INTO samples (
                        id, vin, timestamp_ms, soc, real_soc, soh, odometer_km, range_km,
                        speed_kmh, power_kw, avail_energy_kwh, battery_temp_avg, hv_voltage,
                        hv_current, aux_12v, avg_consumption_kwh100, charging_status,
                        plug_connected, charging_power_kw
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        s["id"], vin, s["timestampMs"], s.get("soc"), s.get("realSoc"),
                        s.get("soh"), s.get("odometerKm"), s.get("rangeKm"), s.get("speedKmh"),
                        s.get("powerKw"), s.get("availEnergyKwh"), s.get("batteryTempAvg"),
                        s.get("hvVoltage"), s.get("hvCurrent"), s.get("aux12V"),
                        s.get("avgConsumptionKwh100"), s.get("chargingStatus"),
                        s.get("plugConnected"), s.get("chargingPowerKw"),
                    ),
                )

            for t in trips:
                conn.execute(
                    """
                    INSERT INTO trips (
                        id, vin, start_time_ms, end_time_ms, start_odometer_km, end_odometer_km,
                        distance_km, start_soc, end_soc, energy_used_kwh, avg_consumption_kwh100,
                        avg_speed_kmh, avg_battery_temp, start_lat, start_lon, end_lat, end_lon
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        vin = excluded.vin,
                        start_time_ms = excluded.start_time_ms,
                        end_time_ms = excluded.end_time_ms,
                        start_odometer_km = excluded.start_odometer_km,
                        end_odometer_km = excluded.end_odometer_km,
                        distance_km = excluded.distance_km,
                        start_soc = excluded.start_soc,
                        end_soc = excluded.end_soc,
                        energy_used_kwh = excluded.energy_used_kwh,
                        avg_consumption_kwh100 = excluded.avg_consumption_kwh100,
                        avg_speed_kmh = excluded.avg_speed_kmh,
                        avg_battery_temp = excluded.avg_battery_temp,
                        start_lat = COALESCE(excluded.start_lat, trips.start_lat),
                        start_lon = COALESCE(excluded.start_lon, trips.start_lon),
                        end_lat = COALESCE(excluded.end_lat, trips.end_lat),
                        end_lon = COALESCE(excluded.end_lon, trips.end_lon)
                    """,
                    (
                        t["id"], vin, t["startTimeMs"], t["endTimeMs"], t.get("startOdometerKm"),
                        t.get("endOdometerKm"), t.get("distanceKm"), t.get("startSoc"),
                        t.get("endSoc"), t.get("energyUsedKwh"), t.get("avgConsumptionKwh100"),
                        t.get("avgSpeedKmh"), t.get("avgBatteryTemp"),
                        t.get("startLat"), t.get("startLon"), t.get("endLat"), t.get("endLon"),
                    ),
                )

            for c in charges:
                conn.execute(
                    """
                    INSERT INTO charges (
                        id, vin, start_time_ms, end_time_ms, start_soc, end_soc,
                        charged_kwh, max_power_kw, avg_power_kw, max_battery_temp, odometer_km,
                        lat, lon
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        vin = excluded.vin,
                        start_time_ms = excluded.start_time_ms,
                        end_time_ms = excluded.end_time_ms,
                        start_soc = excluded.start_soc,
                        end_soc = excluded.end_soc,
                        charged_kwh = excluded.charged_kwh,
                        max_power_kw = excluded.max_power_kw,
                        avg_power_kw = excluded.avg_power_kw,
                        max_battery_temp = excluded.max_battery_temp,
                        odometer_km = excluded.odometer_km,
                        lat = COALESCE(excluded.lat, charges.lat),
                        lon = COALESCE(excluded.lon, charges.lon)
                    """,
                    (
                        c["id"], vin, c["startTimeMs"], c["endTimeMs"], c.get("startSoc"),
                        c.get("endSoc"), c.get("chargedKwh"), c.get("maxPowerKw"),
                        c.get("avgPowerKw"), c.get("maxBatteryTemp"), c.get("odometerKm"),
                        c.get("lat"), c.get("lon"),
                    ),
                )

            for sn in snapshots:
                conn.execute(
                    """
                    INSERT OR REPLACE INTO snapshots (
                        id, vin, timestamp_ms, odometer_km, soh, avail_energy_kwh,
                        cell_voltage_min, cell_voltage_max, cell_imbalance_mv, aux_12v,
                        cell_voltages_json, module_temps_json, active_dtcs_json
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        sn["id"], vin, sn["timestampMs"], sn.get("odometerKm"), sn.get("soh"),
                        sn.get("availEnergyKwh"), sn.get("cellVoltageMin"), sn.get("cellVoltageMax"),
                        sn.get("cellImbalanceMv"), sn.get("aux12V"),
                        json.dumps(sn.get("cellVoltages", []), ensure_ascii=False),
                        json.dumps(sn.get("moduleTemps", []), ensure_ascii=False),
                        json.dumps(sn.get("activeDtcs", []), ensure_ascii=False),
                    ),
                )

        return {
            "samples": len(samples),
            "trips": len(trips),
            "charges": len(charges),
            "snapshots": len(snapshots),
        }

    def list_places(self) -> List[Dict[str, Any]]:
        with self._connect() as conn:
            return [
                dict(r)
                for r in conn.execute("SELECT * FROM places ORDER BY name ASC").fetchall()
            ]

    def upsert_place(
        self,
        name: str,
        lat: float,
        lon: float,
        radius_m: float = 150.0,
        kind: str = "general",
        place_id: Optional[str] = None,
    ) -> Dict[str, Any]:
        pid = place_id or str(uuid.uuid4())
        clean_name = name.strip()
        clean_kind = kind.strip() or "general"
        clean_radius = max(20.0, min(float(radius_m), 5000.0))
        with self._connect() as conn:
            conn.execute(
                """
                INSERT INTO places (id, name, lat, lon, radius_m, kind)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    name = excluded.name,
                    lat = excluded.lat,
                    lon = excluded.lon,
                    radius_m = excluded.radius_m,
                    kind = excluded.kind
                """,
                (pid, clean_name, float(lat), float(lon), clean_radius, clean_kind),
            )
            row = conn.execute("SELECT * FROM places WHERE id = ?", (pid,)).fetchone()
        return dict(row) if row else {"id": pid, "name": clean_name, "lat": lat, "lon": lon, "radius_m": clean_radius, "kind": clean_kind}

    def delete_place(self, place_id: str) -> bool:
        with self._connect() as conn:
            cur = conn.execute("DELETE FROM places WHERE id = ?", (place_id,))
            return cur.rowcount > 0

    def _enrich_trip(self, row: Dict[str, Any], places: List[Dict[str, Any]]) -> Dict[str, Any]:
        r = dict(row)
        r["duration_min"] = _duration_min(r.get("start_time_ms"), r.get("end_time_ms"))
        r["resolved_start_place"] = (r.get("start_place") or "").strip() or _resolve_place(
            r.get("start_lat"), r.get("start_lon"), places
        )
        r["resolved_end_place"] = (r.get("end_place") or "").strip() or _resolve_place(
            r.get("end_lat"), r.get("end_lon"), places
        )
        r["month"] = _month_from_ms(r.get("start_time_ms"))
        return r

    def _enrich_charge(self, row: Dict[str, Any], places: List[Dict[str, Any]]) -> Dict[str, Any]:
        r = dict(row)
        r["duration_min"] = _duration_min(r.get("start_time_ms"), r.get("end_time_ms"))
        r["resolved_place"] = (r.get("place") or "").strip() or _resolve_place(
            r.get("lat"), r.get("lon"), places
        )
        r["month"] = _month_from_ms(r.get("start_time_ms"))
        return r

    def list_trips(
        self,
        vin: str,
        month: Optional[str] = None,
        q: Optional[str] = None,
        limit: int = 50,
        offset: int = 0,
    ) -> Dict[str, Any]:
        places = self.list_places()
        with self._connect() as conn:
            rows = [
                dict(r)
                for r in conn.execute(
                    "SELECT * FROM trips WHERE vin = ? ORDER BY start_time_ms DESC", (vin,)
                ).fetchall()
            ]
        enriched = [self._enrich_trip(r, places) for r in rows]
        available_months = sorted({r["month"] for r in enriched if r.get("month")}, reverse=True)

        filtered = enriched
        if month:
            filtered = [r for r in filtered if r.get("month") == month]
        if q:
            ql = q.strip().lower()
            filtered = [
                r for r in filtered
                if ql in (r.get("resolved_start_place") or "").lower()
                or ql in (r.get("resolved_end_place") or "").lower()
                or ql in (r.get("note") or "").lower()
                or ql in (r.get("month") or "").lower()
            ]

        total_dist = sum(float(r.get("distance_km") or 0.0) for r in filtered)
        total_energy = sum(float(r.get("energy_used_kwh") or 0.0) for r in filtered)
        avg_cons = round((total_energy / total_dist) * 100.0, 1) if total_dist > 0 else None

        safe_limit = max(1, min(int(limit), 500))
        safe_offset = max(0, int(offset))
        return {
            "items": filtered[safe_offset : safe_offset + safe_limit],
            "total": len(filtered),
            "filtered_totals": {
                "count": len(filtered),
                "distance_km": round(total_dist, 1),
                "energy_used_kwh": round(total_energy, 2),
                "avg_consumption_kwh100": avg_cons,
            },
            "available_months": available_months,
        }

    def list_charges(
        self,
        vin: str,
        month: Optional[str] = None,
        q: Optional[str] = None,
        limit: int = 50,
        offset: int = 0,
    ) -> Dict[str, Any]:
        places = self.list_places()
        with self._connect() as conn:
            rows = [
                dict(r)
                for r in conn.execute(
                    "SELECT * FROM charges WHERE vin = ? ORDER BY start_time_ms DESC", (vin,)
                ).fetchall()
            ]
        enriched = [self._enrich_charge(r, places) for r in rows]
        available_months = sorted({r["month"] for r in enriched if r.get("month")}, reverse=True)

        filtered = enriched
        if month:
            filtered = [r for r in filtered if r.get("month") == month]
        if q:
            ql = q.strip().lower()
            filtered = [
                r for r in filtered
                if ql in (r.get("resolved_place") or "").lower()
                or ql in (r.get("note") or "").lower()
                or ql in (r.get("month") or "").lower()
            ]

        total_kwh = sum(float(r.get("charged_kwh") or 0.0) for r in filtered)
        max_kw = max((float(r.get("max_power_kw") or 0.0) for r in filtered), default=0.0)
        avg_kwh = round(total_kwh / len(filtered), 2) if filtered else 0.0

        safe_limit = max(1, min(int(limit), 500))
        safe_offset = max(0, int(offset))
        return {
            "items": filtered[safe_offset : safe_offset + safe_limit],
            "total": len(filtered),
            "filtered_totals": {
                "count": len(filtered),
                "charged_kwh": round(total_kwh, 2),
                "avg_charged_kwh": avg_kwh,
                "max_power_kw": round(max_kw, 1),
            },
            "available_months": available_months,
        }

    def update_trip_meta(
        self,
        trip_id: str,
        start_place: Optional[str] = None,
        end_place: Optional[str] = None,
        note: Optional[str] = None,
    ) -> bool:
        with self._connect() as conn:
            cur = conn.execute(
                """
                UPDATE trips SET
                    start_place = COALESCE(?, start_place),
                    end_place = COALESCE(?, end_place),
                    note = COALESCE(?, note)
                WHERE id = ?
                """,
                (start_place, end_place, note, trip_id),
            )
            return cur.rowcount > 0

    def update_charge_meta(
        self,
        charge_id: str,
        place: Optional[str] = None,
        note: Optional[str] = None,
    ) -> bool:
        with self._connect() as conn:
            cur = conn.execute(
                """
                UPDATE charges SET
                    place = COALESCE(?, place),
                    note = COALESCE(?, note)
                WHERE id = ?
                """,
                (place, note, charge_id),
            )
            return cur.rowcount > 0

    def export_csv(self, vin: str, kind: str) -> str:
        buf = io.StringIO()
        buf.write("\ufeff")  # UTF-8 BOM for Excel
        writer = csv.writer(buf, delimiter=";")

        if kind == "trips":
            data = self.list_trips(vin, limit=5000, offset=0)["items"]
            writer.writerow([
                "Start date", "End date", "Duration (min)", "From", "To",
                "Start lat", "Start lon", "End lat", "End lon",
                "Distance (km)", "SoC start (%)", "SoC end (%)",
                "Energy (kWh)", "Avg consumption (kWh/100km)", "Avg speed (km/h)",
                "Battery temp (°C)", "Note",
            ])
            for t in data:
                s_dt = datetime.fromtimestamp(t["start_time_ms"] / 1000.0).strftime("%Y-%m-%d %H:%M") if t.get("start_time_ms") else ""
                e_dt = datetime.fromtimestamp(t["end_time_ms"] / 1000.0).strftime("%Y-%m-%d %H:%M") if t.get("end_time_ms") else ""
                writer.writerow([
                    s_dt, e_dt, t.get("duration_min") or "",
                    t.get("resolved_start_place") or "", t.get("resolved_end_place") or "",
                    t.get("start_lat") or "", t.get("start_lon") or "",
                    t.get("end_lat") or "", t.get("end_lon") or "",
                    t.get("distance_km") or 0, t.get("start_soc") or 0, t.get("end_soc") or 0,
                    t.get("energy_used_kwh") or 0, t.get("avg_consumption_kwh100") or 0,
                    t.get("avg_speed_kmh") or 0, t.get("avg_battery_temp") or 0,
                    t.get("note") or "",
                ])
        elif kind == "charges":
            data = self.list_charges(vin, limit=5000, offset=0)["items"]
            writer.writerow([
                "Start date", "End date", "Duration (min)", "Place", "Lat", "Lon",
                "SoC start (%)", "SoC end (%)", "Charged (kWh)",
                "Max power (kW)", "Avg power (kW)", "Max temp (°C)", "Odometer (km)", "Note",
            ])
            for c in data:
                s_dt = datetime.fromtimestamp(c["start_time_ms"] / 1000.0).strftime("%Y-%m-%d %H:%M") if c.get("start_time_ms") else ""
                e_dt = datetime.fromtimestamp(c["end_time_ms"] / 1000.0).strftime("%Y-%m-%d %H:%M") if c.get("end_time_ms") else ""
                writer.writerow([
                    s_dt, e_dt, c.get("duration_min") or "",
                    c.get("resolved_place") or "", c.get("lat") or "", c.get("lon") or "",
                    c.get("start_soc") or 0, c.get("end_soc") or 0, c.get("charged_kwh") or 0,
                    c.get("max_power_kw") or 0, c.get("avg_power_kw") or 0,
                    c.get("max_battery_temp") or 0, c.get("odometer_km") or "",
                    c.get("note") or "",
                ])
        else:
            raise ValueError(f"Unsupported export kind: {kind}")

        return buf.getvalue()

    def get_summary(self, vin: str) -> Dict[str, Any]:
        now_ms = int(time.time() * 1000)
        ms_30d = now_ms - 30 * 24 * 3600 * 1000
        places = self.list_places()

        with self._connect() as conn:
            latest_sample = conn.execute(
                "SELECT * FROM samples WHERE vin = ? ORDER BY timestamp_ms DESC LIMIT 1", (vin,)
            ).fetchone()
            latest_snapshot = conn.execute(
                "SELECT * FROM snapshots WHERE vin = ? ORDER BY timestamp_ms DESC LIMIT 1", (vin,)
            ).fetchone()
            last_trip = conn.execute(
                "SELECT * FROM trips WHERE vin = ? ORDER BY start_time_ms DESC LIMIT 1", (vin,)
            ).fetchone()
            last_charge = conn.execute(
                "SELECT * FROM charges WHERE vin = ? ORDER BY start_time_ms DESC LIMIT 1", (vin,)
            ).fetchone()
            avg30 = conn.execute(
                """
                SELECT SUM(energy_used_kwh) AS e, SUM(distance_km) AS d
                FROM trips WHERE vin = ? AND start_time_ms >= ? AND distance_km > 0
                """,
                (vin, ms_30d),
            ).fetchone()
            totals = conn.execute(
                """
                SELECT
                    (SELECT COUNT(*) FROM samples WHERE vin = ?) AS sample_count,
                    (SELECT COUNT(*) FROM trips WHERE vin = ?) AS trip_count,
                    (SELECT COUNT(*) FROM charges WHERE vin = ?) AS charge_count,
                    (SELECT COALESCE(SUM(charged_kwh), 0) FROM charges WHERE vin = ?) AS total_charged_kwh,
                    (SELECT COALESCE(SUM(distance_km), 0) FROM trips WHERE vin = ?) AS total_distance_km
                """,
                (vin, vin, vin, vin, vin),
            ).fetchone()
            recent_trips = [
                self._enrich_trip(dict(r), places)
                for r in conn.execute(
                    "SELECT * FROM trips WHERE vin = ? ORDER BY start_time_ms DESC LIMIT 20", (vin,)
                ).fetchall()
            ]
            recent_charges = [
                self._enrich_charge(dict(r), places)
                for r in conn.execute(
                    "SELECT * FROM charges WHERE vin = ? ORDER BY start_time_ms DESC LIMIT 20", (vin,)
                ).fetchall()
            ]
            soh_history = [
                {"timestamp_ms": r["timestamp_ms"], "odometer_km": r["odometer_km"], "soh": r["soh"]}
                for r in conn.execute(
                    "SELECT timestamp_ms, odometer_km, soh FROM snapshots WHERE vin = ? AND soh IS NOT NULL ORDER BY timestamp_ms ASC LIMIT 2000",
                    (vin,),
                ).fetchall()
            ]
            odometer_history = [
                {"timestamp_ms": r["timestamp_ms"], "odometer_km": round(float(r["odometer_km"]), 1)}
                for r in conn.execute(
                    """
                    SELECT
                        MAX(timestamp_ms) AS timestamp_ms,
                        MAX(odometer_km) AS odometer_km
                    FROM (
                        SELECT timestamp_ms, odometer_km FROM samples WHERE vin = ? AND odometer_km IS NOT NULL AND odometer_km > 0
                        UNION ALL
                        SELECT timestamp_ms, odometer_km FROM snapshots WHERE vin = ? AND odometer_km IS NOT NULL AND odometer_km > 0
                    )
                    GROUP BY strftime('%Y-%m-%d', timestamp_ms / 1000, 'unixepoch', 'localtime')
                    ORDER BY timestamp_ms ASC
                    LIMIT 2000
                    """,
                    (vin, vin),
                ).fetchall()
            ]
            charge_history = []
            for r in conn.execute(
                """
                SELECT start_time_ms, end_time_ms, charged_kwh, start_soc, end_soc, max_power_kw, odometer_km, place, lat, lon
                FROM charges
                WHERE vin = ? AND charged_kwh IS NOT NULL
                ORDER BY start_time_ms ASC
                LIMIT 2000
                """,
                (vin,),
            ).fetchall():
                enriched = self._enrich_charge(dict(r), places)
                charge_history.append({
                    "timestamp_ms": r["start_time_ms"],
                    "charged_kwh": round(float(r["charged_kwh"]), 2),
                    "start_soc": r["start_soc"],
                    "end_soc": r["end_soc"],
                    "max_power_kw": r["max_power_kw"],
                    "place": enriched.get("resolved_place"),
                })
            monthly_trip_rows = conn.execute(
                """
                SELECT
                    strftime('%Y-%m', start_time_ms / 1000, 'unixepoch', 'localtime') AS month,
                    COUNT(*) AS trip_count,
                    COALESCE(SUM(distance_km), 0) AS distance_km,
                    COALESCE(SUM(energy_used_kwh), 0) AS energy_used_kwh
                FROM trips
                WHERE vin = ?
                GROUP BY month
                ORDER BY month DESC
                LIMIT 120
                """,
                (vin,),
            ).fetchall()
            monthly_charge_rows = conn.execute(
                """
                SELECT
                    strftime('%Y-%m', start_time_ms / 1000, 'unixepoch', 'localtime') AS month,
                    COUNT(*) AS charge_count,
                    COALESCE(SUM(charged_kwh), 0) AS charged_kwh
                FROM charges
                WHERE vin = ?
                GROUP BY month
                ORDER BY month DESC
                LIMIT 120
                """,
                (vin,),
            ).fetchall()

        monthly_map: Dict[str, Dict[str, Any]] = {}
        for r in monthly_trip_rows:
            m = r["month"]
            if not m:
                continue
            dist = round(float(r["distance_km"] or 0.0), 1)
            energy = round(float(r["energy_used_kwh"] or 0.0), 2)
            avg_cons = round((energy / dist) * 100.0, 1) if dist > 0 else None
            monthly_map[m] = {
                "month": m,
                "trip_count": int(r["trip_count"] or 0),
                "distance_km": dist,
                "energy_used_kwh": energy,
                "avg_consumption_kwh100": avg_cons,
                "charge_count": 0,
                "charged_kwh": 0.0,
            }
        for r in monthly_charge_rows:
            m = r["month"]
            if not m:
                continue
            entry = monthly_map.setdefault(
                m,
                {
                    "month": m,
                    "trip_count": 0,
                    "distance_km": 0.0,
                    "energy_used_kwh": 0.0,
                    "avg_consumption_kwh100": None,
                    "charge_count": 0,
                    "charged_kwh": 0.0,
                },
            )
            entry["charge_count"] = int(r["charge_count"] or 0)
            entry["charged_kwh"] = round(float(r["charged_kwh"] or 0.0), 2)

        monthly_stats = [monthly_map[k] for k in sorted(monthly_map.keys(), reverse=True)[:120]]
        this_month_key = datetime.now().strftime("%Y-%m")
        current_month = monthly_map.get(
            this_month_key,
            {
                "month": this_month_key,
                "trip_count": 0,
                "distance_km": 0.0,
                "energy_used_kwh": 0.0,
                "avg_consumption_kwh100": None,
                "charge_count": 0,
                "charged_kwh": 0.0,
            },
        )

        avg_consumption_30d: Optional[float] = None
        if avg30 and avg30["d"] and avg30["d"] > 0:
            avg_consumption_30d = round((avg30["e"] / avg30["d"]) * 100.0, 2)

        sample_dict = dict(latest_sample) if latest_sample else {}
        snap_dict = dict(latest_snapshot) if latest_snapshot else {}
        cells = json.loads(snap_dict.get("cell_voltages_json") or "[]")
        temps = json.loads(snap_dict.get("module_temps_json") or "[]")
        dtcs = json.loads(snap_dict.get("active_dtcs_json") or "[]")

        return {
            "vin": vin,
            "latest_sample": sample_dict,
            "latest_snapshot": {
                **{k: v for k, v in snap_dict.items() if not k.endswith("_json")},
                "cell_voltages": cells,
                "module_temps": temps,
                "active_dtcs": dtcs,
            },
            "last_trip": self._enrich_trip(dict(last_trip), places) if last_trip else None,
            "last_charge": self._enrich_charge(dict(last_charge), places) if last_charge else None,
            "avg_consumption_30d": avg_consumption_30d,
            "totals": dict(totals) if totals else {},
            "recent_trips": recent_trips,
            "recent_charges": recent_charges,
            "monthly_stats": monthly_stats,
            "current_month": current_month,
            "places": places,
            "soh_history": soh_history,
            "odometer_history": odometer_history,
            "charge_history": charge_history,
        }
