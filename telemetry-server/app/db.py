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


def _resolve_place_obj(lat: Optional[float], lon: Optional[float], places: List[Dict[str, Any]]) -> Optional[Dict[str, Any]]:
    if lat is None or lon is None:
        return None
    best_place: Optional[Dict[str, Any]] = None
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
            best_place = p
    return best_place


def _resolve_place(lat: Optional[float], lon: Optional[float], places: List[Dict[str, Any]]) -> Optional[str]:
    p = _resolve_place_obj(lat, lon, places)
    return p.get("name") if p else None


def _find_place_by_name(name: Optional[str], places: List[Dict[str, Any]]) -> Optional[Dict[str, Any]]:
    if not name:
        return None
    needle = name.strip().lower()
    if not needle:
        return None
    for p in places:
        if (p.get("name") or "").strip().lower() == needle:
            return p
    return None


def _merge_trips(
    trips: List[Dict[str, Any]],
    max_pause_min: int = 30,
    energy_lookup: Optional[Any] = None,
) -> List[Dict[str, Any]]:
    """Merge consecutive trips separated by pauses <= max_pause_min.

    Driving duration and average speed strictly exclude pause intervals.
    """
    if not trips:
        return []
    ordered = sorted(trips, key=lambda t: t.get("start_time_ms") or 0)
    max_pause_ms = max_pause_min * 60 * 1000
    groups: List[List[Dict[str, Any]]] = []
    for t in ordered:
        if not groups:
            groups.append([t])
            continue
        prev = groups[-1][-1]
        gap_ms = (t.get("start_time_ms") or 0) - (prev.get("end_time_ms") or 0)
        if gap_ms <= max_pause_ms:
            groups[-1].append(t)
        else:
            groups.append([t])

    merged_list: List[Dict[str, Any]] = []
    for legs in groups:
        if len(legs) == 1:
            single = dict(legs[0])
            dur = _duration_min(single.get("start_time_ms"), single.get("end_time_ms"))
            single["duration_min"] = dur
            single["total_duration_min"] = dur
            single["pause_min"] = 0
            single["segment_count"] = 1
            single["merged_ids"] = [single["id"]]
            merged_list.append(single)
            continue

        first, last = legs[0], legs[-1]
        start_ms = first.get("start_time_ms")
        end_ms = last.get("end_time_ms")
        total_dur_min = _duration_min(start_ms, end_ms)

        driving_ms = 0
        pause_ms = 0
        speed_weighted = 0.0
        speed_weight_sum = 0.0
        temp_weighted = 0.0
        temp_weight_sum = 0.0
        out_temp_weighted = 0.0
        out_temp_weight_sum = 0.0
        leg_dist_sum = 0.0
        energy_sum = 0.0
        notes: List[str] = []

        for idx, leg in enumerate(legs):
            ls = leg.get("start_time_ms") or 0
            le = leg.get("end_time_ms") or ls
            leg_ms = max(0, le - ls)
            driving_ms += leg_ms
            if idx > 0:
                prev_end = legs[idx - 1].get("end_time_ms") or ls
                pause_ms += max(0, ls - prev_end)

            d_km = float(leg.get("distance_km") or 0.0)
            leg_dist_sum += d_km
            energy_sum += float(leg.get("energy_used_kwh") or 0.0)

            w = float(leg_ms) if leg_ms > 0 else (d_km * 1000.0 if d_km > 0 else 1.0)
            spd = leg.get("avg_speed_kmh")
            if spd is not None:
                speed_weighted += float(spd) * w
                speed_weight_sum += w
            tmp = leg.get("avg_battery_temp")
            if tmp is not None:
                temp_weighted += float(tmp) * w
                temp_weight_sum += w
            otmp = leg.get("avg_outside_temp")
            if otmp is not None:
                out_temp_weighted += float(otmp) * w
                out_temp_weight_sum += w

            note = (leg.get("note") or "").strip()
            if note and note not in notes:
                notes.append(note)

        pause_min = int(round(pause_ms / 60000.0))
        driving_min = int(round(driving_ms / 60000.0))

        start_odo = next((l.get("start_odometer_km") for l in legs if l.get("start_odometer_km") is not None), None)
        end_odo = next((l.get("end_odometer_km") for l in reversed(legs) if l.get("end_odometer_km") is not None), None)
        odo_dist = (float(end_odo) - float(start_odo)) if (start_odo is not None and end_odo is not None and end_odo >= start_odo) else 0.0
        dist_km = round(max(leg_dist_sum, odo_dist), 2)
        energy_used = round(energy_sum, 3)
        avg_cons: Optional[float] = None
        if energy_lookup is not None and odo_dist > leg_dist_sum + 0.2:
            span_energy = energy_lookup(start_ms, end_ms)
            if span_energy is not None and span_energy >= energy_sum:
                energy_used = round(float(span_energy), 3)
                if dist_km > 0:
                    avg_cons = round((energy_used / dist_km) * 100.0, 2)
        if avg_cons is None:
            # Avoid dividing partial energy by full odometer distance when gap energy is unknown
            denom = leg_dist_sum if (odo_dist > leg_dist_sum + 0.2 and leg_dist_sum > 0) else dist_km
            avg_cons = round((energy_used / denom) * 100.0, 2) if denom > 0 else None
        # Average speed strictly excludes pauses (weighted average across driving legs only)
        avg_speed = round(speed_weighted / speed_weight_sum, 2) if speed_weight_sum > 0 else None
        avg_temp = round(temp_weighted / temp_weight_sum, 2) if temp_weight_sum > 0 else None
        avg_out_temp = round(out_temp_weighted / out_temp_weight_sum, 2) if out_temp_weight_sum > 0 else None

        merged = dict(first)
        merged.update({
            "id": first["id"],
            "merged_ids": [l["id"] for l in legs],
            "segment_count": len(legs),
            "start_time_ms": start_ms,
            "end_time_ms": end_ms,
            "duration_min": driving_min,
            "total_duration_min": total_dur_min,
            "pause_min": pause_min,
            "start_odometer_km": start_odo,
            "end_odometer_km": end_odo,
            "distance_km": dist_km,
            "start_soc": first.get("start_soc"),
            "end_soc": last.get("end_soc"),
            "energy_used_kwh": energy_used,
            "avg_consumption_kwh100": avg_cons,
            "avg_speed_kmh": avg_speed,
            "avg_battery_temp": avg_temp,
            "avg_outside_temp": avg_out_temp,
            "start_lat": first.get("start_lat"),
            "start_lon": first.get("start_lon"),
            "end_lat": last.get("end_lat"),
            "end_lon": last.get("end_lon"),
            "start_place": first.get("start_place"),
            "end_place": last.get("end_place"),
            "resolved_start_place": first.get("resolved_start_place"),
            "resolved_end_place": last.get("resolved_end_place"),
            "note": " | ".join(notes) if notes else None,
            "month": _month_from_ms(start_ms),
        })
        merged_list.append(merged)

    return sorted(merged_list, key=lambda t: t.get("start_time_ms") or 0, reverse=True)


def _merge_charges(
    charges: List[Dict[str, Any]],
    max_gap_min: int = 30,
    sample_stats_lookup: Optional[Any] = None,
) -> List[Dict[str, Any]]:
    """Merge consecutive charging sessions at the same odometer separated by gaps <= max_gap_min.

    Prevents phone/app reconnects during a continuous charging session from appearing
    as separate charging entries.
    """
    if not charges:
        return []
    ordered = sorted(charges, key=lambda c: (c.get("start_time_ms") or 0, c.get("end_time_ms") or 0))
    max_gap_ms = max_gap_min * 60 * 1000
    groups: List[List[Dict[str, Any]]] = []
    for c in ordered:
        if not groups:
            groups.append([c])
            continue
        prev_group_end = max((g.get("end_time_ms") or g.get("start_time_ms") or 0) for g in groups[-1])
        prev_odo = next((g.get("odometer_km") for g in reversed(groups[-1]) if g.get("odometer_km") is not None), None)
        curr_odo = c.get("odometer_km")
        same_odo = (
            prev_odo is None
            or curr_odo is None
            or abs(float(curr_odo) - float(prev_odo)) <= 1.0
        )
        gap_ms = (c.get("start_time_ms") or 0) - prev_group_end
        if same_odo and gap_ms <= max_gap_ms:
            groups[-1].append(c)
        else:
            groups.append([c])

    merged_list: List[Dict[str, Any]] = []
    for legs in groups:
        if len(legs) == 1:
            single = dict(legs[0])
            single["duration_min"] = _duration_min(single.get("start_time_ms"), single.get("end_time_ms"))
            if sample_stats_lookup is not None and float(single.get("charged_kwh") or 0.0) <= 0.0:
                stats = sample_stats_lookup(single.get("start_time_ms"), single.get("end_time_ms"))
                if stats and stats.get("charged_kwh") is not None and float(stats["charged_kwh"]) > 0.0:
                    single["charged_kwh"] = round(float(stats["charged_kwh"]), 3)
                if stats and stats.get("max_power_kw") is not None and float(single.get("max_power_kw") or 0.0) <= 0.0:
                    single["max_power_kw"] = round(float(stats["max_power_kw"]), 2)
                if stats and stats.get("avg_power_kw") is not None and float(single.get("avg_power_kw") or 0.0) <= 0.0:
                    single["avg_power_kw"] = round(float(stats["avg_power_kw"]), 2)
                if stats and stats.get("max_battery_temp") is not None and float(single.get("max_battery_temp") or 0.0) <= 0.0:
                    single["max_battery_temp"] = round(float(stats["max_battery_temp"]), 1)
            single["segment_count"] = 1
            single["merged_ids"] = [single["id"]] if single.get("id") else []
            merged_list.append(single)
            continue

        start_ms = min(int(l.get("start_time_ms") or 0) for l in legs)
        end_ms = max(int(l.get("end_time_ms") or l.get("start_time_ms") or 0) for l in legs)
        dur_min = _duration_min(start_ms, end_ms)

        kwh_sum = sum(float(l.get("charged_kwh") or 0.0) for l in legs)
        max_power = max((float(l.get("max_power_kw") or 0.0) for l in legs), default=0.0)
        temps = [float(l["max_battery_temp"]) for l in legs if l.get("max_battery_temp") is not None and float(l["max_battery_temp"]) != 0.0]
        max_temp = max(temps) if temps else max((float(l.get("max_battery_temp") or 0.0) for l in legs), default=0.0)

        pwr_weighted = 0.0
        pwr_weight_sum = 0.0
        for l in legs:
            p = float(l.get("avg_power_kw") or 0.0)
            if p <= 0.0:
                continue
            ls = int(l.get("start_time_ms") or 0)
            le = int(l.get("end_time_ms") or ls)
            w = float(max(60_000, le - ls))
            pwr_weighted += p * w
            pwr_weight_sum += w
        avg_power = (pwr_weighted / pwr_weight_sum) if pwr_weight_sum > 0 else 0.0

        charged_kwh = kwh_sum
        if sample_stats_lookup is not None:
            stats = sample_stats_lookup(start_ms, end_ms)
            if stats:
                span_kwh = stats.get("charged_kwh")
                if span_kwh is not None and float(span_kwh) > charged_kwh:
                    charged_kwh = float(span_kwh)
                s_max_pwr = stats.get("max_power_kw")
                if s_max_pwr is not None and float(s_max_pwr) > max_power:
                    max_power = float(s_max_pwr)
                s_avg_pwr = stats.get("avg_power_kw")
                if s_avg_pwr is not None and avg_power <= 0.0:
                    avg_power = float(s_avg_pwr)
                s_max_temp = stats.get("max_battery_temp")
                if s_max_temp is not None and (max_temp == 0.0 or float(s_max_temp) > max_temp):
                    max_temp = float(s_max_temp)

        start_soc = next((l.get("start_soc") for l in legs if l.get("start_soc") is not None), None)
        end_soc = next((l.get("end_soc") for l in reversed(legs) if l.get("end_soc") is not None), None)
        odo = next((l.get("odometer_km") for l in reversed(legs) if l.get("odometer_km") is not None), None)
        lat = next((l.get("lat") for l in legs if l.get("lat") is not None), None)
        lon = next((l.get("lon") for l in legs if l.get("lon") is not None), None)
        place = next((l.get("place") for l in legs if (l.get("place") or "").strip()), None)
        resolved_place = next((l.get("resolved_place") for l in legs if (l.get("resolved_place") or "").strip()), None)
        provider = next((l.get("provider") for l in legs if (l.get("provider") or "").strip()), None)
        resolved_provider = next((l.get("resolved_provider") for l in legs if (l.get("resolved_provider") or "").strip()), None)
        price = next((l.get("effective_price_per_kwh") for l in legs if l.get("effective_price_per_kwh") is not None), None)
        currency = next((l.get("effective_currency") for l in legs if l.get("effective_currency")), "CZK")
        target_currency = next((l.get("effective_target_currency") for l in legs if l.get("effective_target_currency")), "CZK")
        ex_rate = next((l.get("effective_exchange_rate") for l in legs if l.get("effective_exchange_rate") not in (None, 0)), 1.0)
        extra_fee = max((float(l.get("effective_extra_fee") or 0.0) for l in legs), default=0.0)

        notes: List[str] = []
        for l in legs:
            n = (l.get("note") or "").strip()
            if n and n not in notes:
                notes.append(n)

        source_energy_cost: Optional[float] = round(charged_kwh * float(price), 2) if price is not None else None
        if source_energy_cost is not None:
            source_total_cost: Optional[float] = round(source_energy_cost + extra_fee, 2)
        elif extra_fee > 0:
            source_total_cost = round(extra_fee, 2)
        else:
            source_total_cost = None
        converted_total_cost: Optional[float] = (
            round(source_total_cost * float(ex_rate), 2) if source_total_cost is not None else None
        )

        merged = dict(legs[0])
        merged.update({
            "id": legs[0]["id"],
            "merged_ids": [l["id"] for l in legs if l.get("id")],
            "segment_count": len(legs),
            "start_time_ms": start_ms,
            "end_time_ms": end_ms,
            "duration_min": dur_min,
            "start_soc": start_soc,
            "end_soc": end_soc,
            "charged_kwh": round(charged_kwh, 3),
            "max_power_kw": round(max_power, 2),
            "avg_power_kw": round(avg_power, 2),
            "max_battery_temp": round(max_temp, 1),
            "odometer_km": odo,
            "lat": lat,
            "lon": lon,
            "place": place,
            "resolved_place": resolved_place,
            "provider": provider,
            "resolved_provider": resolved_provider,
            "effective_price_per_kwh": float(price) if price is not None else None,
            "effective_currency": currency,
            "effective_target_currency": target_currency,
            "effective_exchange_rate": float(ex_rate),
            "effective_extra_fee": extra_fee,
            "source_total_cost": source_total_cost,
            "converted_total_cost": converted_total_cost,
            "note": " | ".join(notes) if notes else None,
            "month": _month_from_ms(start_ms),
        })
        merged_list.append(merged)

    return sorted(merged_list, key=lambda c: c.get("start_time_ms") or 0, reverse=True)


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
                    outside_temp REAL,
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
                    avg_outside_temp REAL,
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
                    kind TEXT DEFAULT 'general',
                    price_per_kwh REAL,
                    currency TEXT DEFAULT 'CZK',
                    provider TEXT
                );
                """
            )
            # Idempotent migrations for existing SQLite databases created before GPS/places/billing support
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
                "ALTER TABLE charges ADD COLUMN provider TEXT",
                "ALTER TABLE charges ADD COLUMN price_per_kwh REAL",
                "ALTER TABLE charges ADD COLUMN currency TEXT DEFAULT 'CZK'",
                "ALTER TABLE charges ADD COLUMN exchange_rate REAL DEFAULT 1.0",
                "ALTER TABLE charges ADD COLUMN target_currency TEXT DEFAULT 'CZK'",
                "ALTER TABLE charges ADD COLUMN extra_fee REAL DEFAULT 0.0",
                "ALTER TABLE charges ADD COLUMN total_cost REAL",
                "ALTER TABLE places ADD COLUMN price_per_kwh REAL",
                "ALTER TABLE places ADD COLUMN currency TEXT DEFAULT 'CZK'",
                "ALTER TABLE places ADD COLUMN provider TEXT",
                "ALTER TABLE samples ADD COLUMN outside_temp REAL",
                "ALTER TABLE trips ADD COLUMN avg_outside_temp REAL",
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
                        speed_kmh, power_kw, avail_energy_kwh, battery_temp_avg, outside_temp, hv_voltage,
                        hv_current, aux_12v, avg_consumption_kwh100, charging_status,
                        plug_connected, charging_power_kw
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        s["id"], vin, s["timestampMs"], s.get("soc"), s.get("realSoc"),
                        s.get("soh"), s.get("odometerKm"), s.get("rangeKm"), s.get("speedKmh"),
                        s.get("powerKw"), s.get("availEnergyKwh"), s.get("batteryTempAvg"),
                        s.get("outsideTemp"),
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
                        avg_speed_kmh, avg_battery_temp, avg_outside_temp, start_lat, start_lon, end_lat, end_lon
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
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
                        avg_outside_temp = COALESCE(excluded.avg_outside_temp, trips.avg_outside_temp),
                        start_lat = COALESCE(excluded.start_lat, trips.start_lat),
                        start_lon = COALESCE(excluded.start_lon, trips.start_lon),
                        end_lat = COALESCE(excluded.end_lat, trips.end_lat),
                        end_lon = COALESCE(excluded.end_lon, trips.end_lon)
                    """,
                    (
                        t["id"], vin, t["startTimeMs"], t["endTimeMs"], t.get("startOdometerKm"),
                        t.get("endOdometerKm"), t.get("distanceKm"), t.get("startSoc"),
                        t.get("endSoc"), t.get("energyUsedKwh"), t.get("avgConsumptionKwh100"),
                        t.get("avgSpeedKmh"), t.get("avgBatteryTemp"), t.get("avgOutsideTemp"),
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
        price_per_kwh: Optional[float] = None,
        currency: str = "CZK",
        provider: Optional[str] = None,
    ) -> Dict[str, Any]:
        pid = place_id or str(uuid.uuid4())
        clean_name = name.strip()
        clean_kind = kind.strip() or "general"
        clean_radius = max(20.0, min(float(radius_m), 5000.0))
        clean_currency = (currency or "CZK").strip().upper()[:8] or "CZK"
        clean_provider = provider.strip() if isinstance(provider, str) and provider.strip() else None
        clean_price = float(price_per_kwh) if price_per_kwh is not None else None
        with self._connect() as conn:
            conn.execute(
                """
                INSERT INTO places (id, name, lat, lon, radius_m, kind, price_per_kwh, currency, provider)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    name = excluded.name,
                    lat = excluded.lat,
                    lon = excluded.lon,
                    radius_m = excluded.radius_m,
                    kind = excluded.kind,
                    price_per_kwh = excluded.price_per_kwh,
                    currency = excluded.currency,
                    provider = excluded.provider
                """,
                (pid, clean_name, float(lat), float(lon), clean_radius, clean_kind, clean_price, clean_currency, clean_provider),
            )
            row = conn.execute("SELECT * FROM places WHERE id = ?", (pid,)).fetchone()
        return dict(row) if row else {
            "id": pid, "name": clean_name, "lat": lat, "lon": lon,
            "radius_m": clean_radius, "kind": clean_kind,
            "price_per_kwh": clean_price, "currency": clean_currency, "provider": clean_provider,
        }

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
        gps_place = _resolve_place_obj(r.get("lat"), r.get("lon"), places)
        explicit_name = (r.get("place") or "").strip()
        matched_place = _find_place_by_name(explicit_name, places) if explicit_name else gps_place
        if matched_place is None:
            matched_place = gps_place
        r["resolved_place"] = explicit_name or (gps_place.get("name") if gps_place else None)
        r["month"] = _month_from_ms(r.get("start_time_ms"))

        provider = (r.get("provider") or "").strip() or (matched_place.get("provider") if matched_place else None)
        price = r.get("price_per_kwh")
        if price is None and matched_place is not None:
            price = matched_place.get("price_per_kwh")
        currency = (r.get("currency") or "").strip().upper() or (
            (matched_place.get("currency") or "").strip().upper() if matched_place else ""
        ) or "CZK"
        target_currency = (r.get("target_currency") or "").strip().upper() or "CZK"
        ex_rate_raw = r.get("exchange_rate")
        exchange_rate = float(ex_rate_raw) if ex_rate_raw not in (None, 0) else 1.0
        extra_fee = float(r.get("extra_fee") or 0.0)
        charged_kwh = float(r.get("charged_kwh") or 0.0)

        source_energy_cost: Optional[float] = round(charged_kwh * float(price), 2) if price is not None else None
        if source_energy_cost is not None:
            source_total_cost: Optional[float] = round(source_energy_cost + extra_fee, 2)
        elif extra_fee > 0:
            source_total_cost = round(extra_fee, 2)
        else:
            source_total_cost = None

        stored_total = r.get("total_cost")
        if stored_total is not None:
            converted_total_cost: Optional[float] = round(float(stored_total), 2)
        elif source_total_cost is not None:
            converted_total_cost = round(source_total_cost * exchange_rate, 2)
        else:
            converted_total_cost = None

        r["resolved_provider"] = provider
        r["effective_price_per_kwh"] = float(price) if price is not None else None
        r["effective_currency"] = currency
        r["effective_target_currency"] = target_currency
        r["effective_exchange_rate"] = exchange_rate
        r["effective_extra_fee"] = extra_fee
        r["source_total_cost"] = source_total_cost
        r["converted_total_cost"] = converted_total_cost
        return r

    def _make_energy_lookup(self, conn: sqlite3.Connection, vin: str):
        def _lookup(start_ms: Optional[int], end_ms: Optional[int]) -> Optional[float]:
            if not start_ms or not end_ms:
                return None
            window = 60_000
            s0 = conn.execute(
                """
                SELECT avail_energy_kwh FROM samples
                WHERE vin = ? AND timestamp_ms BETWEEN ? AND ? AND avail_energy_kwh IS NOT NULL
                ORDER BY ABS(timestamp_ms - ?) ASC LIMIT 1
                """,
                (vin, start_ms - window, start_ms + window, start_ms),
            ).fetchone()
            s1 = conn.execute(
                """
                SELECT avail_energy_kwh FROM samples
                WHERE vin = ? AND timestamp_ms BETWEEN ? AND ? AND avail_energy_kwh IS NOT NULL
                ORDER BY ABS(timestamp_ms - ?) ASC LIMIT 1
                """,
                (vin, end_ms - window, end_ms + window, end_ms),
            ).fetchone()
            if s0 and s1 and s0["avail_energy_kwh"] is not None and s1["avail_energy_kwh"] is not None:
                diff = float(s0["avail_energy_kwh"]) - float(s1["avail_energy_kwh"])
                return diff if diff >= 0 else None
            return None
        return _lookup

    def _make_charge_stats_lookup(self, conn: sqlite3.Connection, vin: str):
        def _lookup(start_ms: Optional[int], end_ms: Optional[int]) -> Optional[Dict[str, Optional[float]]]:
            if not start_ms or not end_ms:
                return None
            window = 60_000
            rows = conn.execute(
                """
                SELECT avail_energy_kwh, charging_power_kw, power_kw, plug_connected, battery_temp_avg
                FROM samples
                WHERE vin = ? AND timestamp_ms BETWEEN ? AND ?
                ORDER BY timestamp_ms ASC
                """,
                (vin, start_ms - window, end_ms + window),
            ).fetchall()
            if not rows:
                return None
            energies = [float(r["avail_energy_kwh"]) for r in rows if r["avail_energy_kwh"] is not None]
            powers: List[float] = []
            for r in rows:
                cp = float(r["charging_power_kw"]) if r["charging_power_kw"] is not None else 0.0
                hp = float(r["power_kw"]) if (r["power_kw"] is not None and r["plug_connected"] != 0) else 0.0
                p = max(cp, hp, 0.0)
                if p > 0.4:
                    powers.append(p)
            temps = [float(r["battery_temp_avg"]) for r in rows if r["battery_temp_avg"] is not None]
            return {
                "charged_kwh": max(0.0, energies[-1] - energies[0]) if len(energies) >= 2 else None,
                "max_power_kw": max(powers) if powers else None,
                "avg_power_kw": (sum(powers) / len(powers)) if powers else None,
                "max_battery_temp": max(temps) if temps else None,
            }
        return _lookup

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
            enriched = _merge_trips(
                [self._enrich_trip(r, places) for r in rows],
                max_pause_min=30,
                energy_lookup=self._make_energy_lookup(conn, vin),
            )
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
            stats_lookup = self._make_charge_stats_lookup(conn, vin)
            raw_enriched = [self._enrich_charge(r, places) for r in rows]
            enriched = _merge_charges(raw_enriched, max_gap_min=30, sample_stats_lookup=stats_lookup)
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
        total_cost = sum(float(r.get("converted_total_cost") or 0.0) for r in filtered)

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
                "total_cost": round(total_cost, 2),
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
        provider: Optional[str] = None,
        price_per_kwh: Optional[float] = None,
        currency: Optional[str] = None,
        exchange_rate: Optional[float] = None,
        target_currency: Optional[str] = None,
        extra_fee: Optional[float] = None,
        total_cost: Optional[float] = None,
    ) -> bool:
        with self._connect() as conn:
            cur = conn.execute(
                """
                UPDATE charges SET
                    place = COALESCE(?, place),
                    note = COALESCE(?, note),
                    provider = COALESCE(?, provider),
                    price_per_kwh = COALESCE(?, price_per_kwh),
                    currency = COALESCE(?, currency),
                    exchange_rate = COALESCE(?, exchange_rate),
                    target_currency = COALESCE(?, target_currency),
                    extra_fee = COALESCE(?, extra_fee),
                    total_cost = ?
                WHERE id = ?
                """,
                (
                    place, note, provider, price_per_kwh,
                    currency.strip().upper() if currency else None,
                    exchange_rate,
                    target_currency.strip().upper() if target_currency else None,
                    extra_fee,
                    total_cost,
                    charge_id,
                ),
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
            trip_energy_lookup = self._make_energy_lookup(conn, vin)
            all_trips_merged = _merge_trips(
                [
                    self._enrich_trip(dict(r), places)
                    for r in conn.execute(
                        "SELECT * FROM trips WHERE vin = ? ORDER BY start_time_ms DESC", (vin,)
                    ).fetchall()
                ],
                max_pause_min=30,
                energy_lookup=trip_energy_lookup,
            )
            recent_trips = all_trips_merged[:20]
            charge_stats_lookup = self._make_charge_stats_lookup(conn, vin)
            all_charges_merged = _merge_charges(
                [
                    self._enrich_charge(dict(r), places)
                    for r in conn.execute(
                        "SELECT * FROM charges WHERE vin = ? ORDER BY start_time_ms DESC", (vin,)
                    ).fetchall()
                ],
                max_gap_min=30,
                sample_stats_lookup=charge_stats_lookup,
            )
            recent_charges = all_charges_merged[:20]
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
            charge_history = [
                {
                    "timestamp_ms": c["start_time_ms"],
                    "charged_kwh": round(float(c.get("charged_kwh") or 0.0), 2),
                    "start_soc": c.get("start_soc"),
                    "end_soc": c.get("end_soc"),
                    "max_power_kw": c.get("max_power_kw"),
                    "place": c.get("resolved_place"),
                }
                for c in reversed(all_charges_merged[:2000])
                if c.get("charged_kwh") is not None
            ]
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
        monthly_trips_agg: Dict[str, Dict[str, float]] = {}
        for t in all_trips_merged:
            m = t.get("month")
            if not m:
                continue
            bucket = monthly_trips_agg.setdefault(m, {"count": 0, "dist": 0.0, "energy": 0.0})
            bucket["count"] += 1
            bucket["dist"] += float(t.get("distance_km") or 0.0)
            bucket["energy"] += float(t.get("energy_used_kwh") or 0.0)
        for m, bucket in monthly_trips_agg.items():
            dist = round(bucket["dist"], 1)
            energy = round(bucket["energy"], 2)
            avg_cons = round((energy / dist) * 100.0, 1) if dist > 0 else None
            monthly_map[m] = {
                "month": m,
                "trip_count": int(bucket["count"]),
                "distance_km": dist,
                "energy_used_kwh": energy,
                "avg_consumption_kwh100": avg_cons,
                "charge_count": 0,
                "charged_kwh": 0.0,
            }
        monthly_charges_agg: Dict[str, Dict[str, float]] = {}
        for c in all_charges_merged:
            m = c.get("month")
            if not m:
                continue
            bucket = monthly_charges_agg.setdefault(m, {"count": 0, "kwh": 0.0})
            bucket["count"] += 1
            bucket["kwh"] += float(c.get("charged_kwh") or 0.0)
        for m, bucket in monthly_charges_agg.items():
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
            entry["charge_count"] = int(bucket["count"])
            entry["charged_kwh"] = round(bucket["kwh"], 2)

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
            "last_trip": all_trips_merged[0] if all_trips_merged else None,
            "last_charge": all_charges_merged[0] if all_charges_merged else None,
            "avg_consumption_30d": avg_consumption_30d,
            "totals": {
                **(dict(totals) if totals else {}),
                "trip_count": len(all_trips_merged),
                "total_distance_km": round(sum(float(t.get("distance_km") or 0.0) for t in all_trips_merged), 1),
                "charge_count": len(all_charges_merged),
                "total_charged_kwh": round(sum(float(c.get("charged_kwh") or 0.0) for c in all_charges_merged), 2),
            },
            "recent_trips": recent_trips,
            "recent_charges": recent_charges,
            "monthly_stats": monthly_stats,
            "current_month": current_month,
            "places": places,
            "soh_history": soh_history,
            "odometer_history": odometer_history,
            "charge_history": charge_history,
        }
