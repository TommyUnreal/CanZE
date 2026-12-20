import csv
import io
import json
import math
import os
import sqlite3
import time
import urllib.parse
import urllib.request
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
            single["short_id"] = _short_id("T", single.get("id"))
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
            "short_id": _short_id("T", first.get("id")),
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


def _short_id(prefix: str, raw_id: Optional[str]) -> str:
    s = str(raw_id or "")
    if s.startswith(("offline-", "backfill-")) and len(s) > 8:
        return f"{prefix}-{s[-8:]}"
    return f"{prefix}-{s[:8]}"


def _fetch_nominatim_place(lat: float, lon: float) -> Optional[str]:
    """Reverse-geocode GPS coordinates to a Czech municipality name via OSM Nominatim."""
    params = urllib.parse.urlencode({
        "format": "jsonv2",
        "lat": f"{lat:.6f}",
        "lon": f"{lon:.6f}",
        "zoom": "10",
        "accept-language": "cs",
    })
    url = f"https://nominatim.openstreetmap.org/reverse?{params}"
    req = urllib.request.Request(url, headers={"User-Agent": "ZoeTelemetryDashboard/2.2"})
    try:
        with urllib.request.urlopen(req, timeout=3.0) as resp:
            if resp.status != 200:
                return None
            data = json.loads(resp.read().decode("utf-8"))
    except Exception:
        return None
    addr = data.get("address") or {}
    for key in ("municipality", "city", "town", "village", "hamlet", "suburb"):
        val = (addr.get(key) or "").strip()
        if val:
            return val
    return (data.get("name") or "").strip() or None


def _is_sleep_sentinel(row: Dict[str, Any]) -> bool:
    """Return True if a sample contains known ZOE Q210 BMS sleep sentinel values."""
    soh = row.get("soh")
    if soh is not None:
        try:
            if float(soh) > 105.0:
                return True
        except (TypeError, ValueError):
            pass
    temp = row.get("battery_temp_avg") if "battery_temp_avg" in row else row.get("batteryTempAvg")
    if temp is not None:
        try:
            if float(temp) >= 75.0:
                return True
        except (TypeError, ValueError):
            pass
    hv_v = row.get("hv_voltage") if "hv_voltage" in row else row.get("hvVoltage")
    if hv_v is not None:
        try:
            if float(hv_v) >= 480.0:
                return True
        except (TypeError, ValueError):
            pass
    return False


def _parse_offline_base_ts(charge_id: Optional[str]) -> Optional[int]:
    """Extract baseline timestamp ms from 'offline-<base_ts>-<curr_ts>' IDs."""
    if not charge_id or not charge_id.startswith("offline-"):
        return None
    parts = charge_id.split("-")
    if len(parts) < 3:
        return None
    try:
        return int(parts[1])
    except ValueError:
        return None


def _has_trip_between(
    trip_intervals: Optional[List[tuple]],
    start_ms: int,
    end_ms: int,
) -> bool:
    if not trip_intervals:
        return False
    for ts_start, ts_end in trip_intervals:
        if ts_start is None or ts_end is None:
            continue
        if ts_end >= start_ms and ts_start <= end_ms:
            return True
    return False


def _merge_charges(
    charges: List[Dict[str, Any]],
    max_gap_min: int = 30,
    same_odo_max_gap_min: int = 720,
    sample_stats_lookup: Optional[Any] = None,
    trip_intervals: Optional[List[tuple]] = None,
) -> List[Dict[str, Any]]:
    """Merge consecutive charging sessions at the same odometer.

    Merges when gap <= max_gap_min, OR when both sessions have the same odometer,
    gap <= same_odo_max_gap_min (e.g. overnight 12h), and no driving trip occurred
    between them. Avoids double-counting overlapping offline-* legs.
    """
    if not charges:
        return []
    ordered = sorted(charges, key=lambda c: (c.get("start_time_ms") or 0, c.get("end_time_ms") or 0))
    max_gap_ms = max_gap_min * 60 * 1000
    same_odo_max_gap_ms = same_odo_max_gap_min * 60 * 1000
    groups: List[List[Dict[str, Any]]] = []
    for c in ordered:
        if not groups:
            groups.append([c])
            continue
        prev_group_end = max((g.get("end_time_ms") or g.get("start_time_ms") or 0) for g in groups[-1])
        prev_odo = next((g.get("odometer_km") for g in reversed(groups[-1]) if g.get("odometer_km") is not None), None)
        curr_odo = c.get("odometer_km")
        curr_start = c.get("start_time_ms") or 0
        same_odo = (
            prev_odo is None
            or curr_odo is None
            or abs(float(curr_odo) - float(prev_odo)) <= 1.0
        )
        gap_ms = curr_start - prev_group_end
        should_merge = False
        if same_odo and gap_ms <= max_gap_ms:
            should_merge = True
        elif (
            same_odo
            and prev_odo is not None
            and curr_odo is not None
            and gap_ms <= same_odo_max_gap_ms
            and not _has_trip_between(trip_intervals, prev_group_end, curr_start)
        ):
            should_merge = True
        if should_merge:
            groups[-1].append(c)
        else:
            groups.append([c])

    merged_list: List[Dict[str, Any]] = []
    for legs in groups:
        if len(legs) == 1:
            single = dict(legs[0])
            single["duration_min"] = _duration_min(single.get("start_time_ms"), single.get("end_time_ms"))
            if sample_stats_lookup is not None and (float(single.get("charged_kwh") or 0.0) <= 0.0 or single.get("avg_outside_temp") is None):
                stats = sample_stats_lookup(single.get("start_time_ms"), single.get("end_time_ms"))
                if stats and stats.get("charged_kwh") is not None and float(single.get("charged_kwh") or 0.0) <= 0.0 and float(stats["charged_kwh"]) > 0.0:
                    single["charged_kwh"] = round(float(stats["charged_kwh"]), 3)
                if stats and stats.get("max_power_kw") is not None and float(single.get("max_power_kw") or 0.0) <= 0.0:
                    single["max_power_kw"] = round(float(stats["max_power_kw"]), 2)
                if stats and stats.get("avg_power_kw") is not None and float(single.get("avg_power_kw") or 0.0) <= 0.0:
                    single["avg_power_kw"] = round(float(stats["avg_power_kw"]), 2)
                if stats and stats.get("max_battery_temp") is not None and float(single.get("max_battery_temp") or 0.0) <= 0.0:
                    single["max_battery_temp"] = round(float(stats["max_battery_temp"]), 1)
                if stats and stats.get("avg_outside_temp") is not None and single.get("avg_outside_temp") is None:
                    single["avg_outside_temp"] = round(float(stats["avg_outside_temp"]), 1)
            single["segment_count"] = 1
            single["merged_ids"] = [single["id"]] if single.get("id") else []
            single["short_id"] = _short_id("C", single.get("id"))
            merged_list.append(single)
            continue

        start_ms = min(int(l.get("start_time_ms") or 0) for l in legs)
        end_ms = max(int(l.get("end_time_ms") or l.get("start_time_ms") or 0) for l in legs)
        dur_min = _duration_min(start_ms, end_ms)

        # Avoid double-counting overlapping offline-* legs whose baseline timestamp
        # falls before the end of an earlier leg in the same merged group.
        non_overlapping_kwh_sum = 0.0
        active_legs: List[Dict[str, Any]] = []
        covered_end_ms = 0
        for idx, l in enumerate(legs):
            ls = int(l.get("start_time_ms") or 0)
            le = int(l.get("end_time_ms") or ls)
            base_ts = _parse_offline_base_ts(l.get("id"))
            overlaps_prev = idx > 0 and base_ts is not None and base_ts < covered_end_ms
            if not overlaps_prev:
                non_overlapping_kwh_sum += float(l.get("charged_kwh") or 0.0)
                active_legs.append(l)
            covered_end_ms = max(covered_end_ms, le)

        max_power = max((float(l.get("max_power_kw") or 0.0) for l in legs), default=0.0)
        temps = [
            float(l["max_battery_temp"])
            for l in legs
            if l.get("max_battery_temp") is not None
            and float(l["max_battery_temp"]) != 0.0
            and float(l["max_battery_temp"]) < 75.0
        ]
        max_temp = max(temps) if temps else max(
            (float(l.get("max_battery_temp") or 0.0) for l in legs if float(l.get("max_battery_temp") or 0.0) < 75.0),
            default=0.0,
        )

        pwr_weighted = 0.0
        pwr_weight_sum = 0.0
        for l in (active_legs or legs):
            p = float(l.get("avg_power_kw") or 0.0)
            if p <= 0.0:
                continue
            ls = int(l.get("start_time_ms") or 0)
            le = int(l.get("end_time_ms") or ls)
            w = float(max(60_000, le - ls))
            pwr_weighted += p * w
            pwr_weight_sum += w
        avg_power = (pwr_weighted / pwr_weight_sum) if pwr_weight_sum > 0 else 0.0

        out_temp_weighted = 0.0
        out_temp_weight_sum = 0.0
        for l in legs:
            ot = l.get("avg_outside_temp")
            if ot is None:
                continue
            ls = int(l.get("start_time_ms") or 0)
            le = int(l.get("end_time_ms") or ls)
            w = float(max(60_000, le - ls))
            out_temp_weighted += float(ot) * w
            out_temp_weight_sum += w
        avg_out_temp: Optional[float] = (out_temp_weighted / out_temp_weight_sum) if out_temp_weight_sum > 0 else None

        charged_kwh = non_overlapping_kwh_sum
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
                s_out_temp = stats.get("avg_outside_temp")
                if s_out_temp is not None and avg_out_temp is None:
                    avg_out_temp = float(s_out_temp)

        if avg_power <= 0.0 and charged_kwh > 0.0 and dur_min and dur_min > 0:
            avg_power = min(43.0, charged_kwh / (dur_min / 60.0))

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
            "short_id": _short_id("C", legs[0].get("id")),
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
            "avg_outside_temp": round(avg_out_temp, 1) if avg_out_temp is not None else None,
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
                    avg_outside_temp REAL,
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

                CREATE TABLE IF NOT EXISTS expenses (
                    id TEXT PRIMARY KEY,
                    vin TEXT NOT NULL,
                    date_ms INTEGER NOT NULL,
                    category TEXT NOT NULL DEFAULT 'service',
                    title TEXT NOT NULL,
                    location TEXT,
                    amount REAL NOT NULL,
                    currency TEXT DEFAULT 'CZK',
                    exchange_rate REAL DEFAULT 1.0,
                    target_currency TEXT DEFAULT 'CZK',
                    converted_amount REAL NOT NULL,
                    odometer_km REAL,
                    note TEXT
                );
                CREATE TABLE IF NOT EXISTS geocode_cache (
                    lat_key TEXT NOT NULL,
                    lon_key TEXT NOT NULL,
                    name TEXT,
                    updated_ms INTEGER NOT NULL,
                    PRIMARY KEY (lat_key, lon_key)
                );

                CREATE INDEX IF NOT EXISTS idx_expenses_date ON expenses(date_ms DESC);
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
                "ALTER TABLE charges ADD COLUMN avg_outside_temp REAL",
                "ALTER TABLE expenses ADD COLUMN location TEXT",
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
        ingested_samples = 0
        with self._connect() as conn:
            for s in samples:
                if _is_sleep_sentinel(s):
                    continue
                ingested_samples += 1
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
                        charged_kwh, max_power_kw, avg_power_kw, max_battery_temp, avg_outside_temp, odometer_km,
                        lat, lon
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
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
                        avg_outside_temp = COALESCE(excluded.avg_outside_temp, charges.avg_outside_temp),
                        odometer_km = excluded.odometer_km,
                        lat = COALESCE(excluded.lat, charges.lat),
                        lon = COALESCE(excluded.lon, charges.lon)
                    """,
                    (
                        c["id"], vin, c["startTimeMs"], c["endTimeMs"], c.get("startSoc"),
                        c.get("endSoc"), c.get("chargedKwh"), c.get("maxPowerKw"),
                        c.get("avgPowerKw"), c.get("maxBatteryTemp"), c.get("avgOutsideTemp"), c.get("odometerKm"),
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
            "samples": ingested_samples,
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

    def _reverse_geocode(
        self,
        conn: sqlite3.Connection,
        lat: Optional[float],
        lon: Optional[float],
    ) -> Optional[str]:
        if lat is None or lon is None:
            return None
        lat_key = f"{float(lat):.3f}"
        lon_key = f"{float(lon):.3f}"
        cached = conn.execute(
            "SELECT name FROM geocode_cache WHERE lat_key = ? AND lon_key = ?",
            (lat_key, lon_key),
        ).fetchone()
        if cached is not None:
            return cached["name"] or None
        if os.getenv("ZOE_GEOCODE_ENABLED", "true").lower() != "true":
            return None
        name = _fetch_nominatim_place(float(lat), float(lon))
        if name:
            conn.execute(
                """
                INSERT OR REPLACE INTO geocode_cache (lat_key, lon_key, name, updated_ms)
                VALUES (?, ?, ?, ?)
                """,
                (lat_key, lon_key, name, int(time.time() * 1000)),
            )
            return name
        return None

    def _enrich_trip(
        self,
        row: Dict[str, Any],
        places: List[Dict[str, Any]],
        conn: Optional[sqlite3.Connection] = None,
    ) -> Dict[str, Any]:
        r = dict(row)
        r["duration_min"] = _duration_min(r.get("start_time_ms"), r.get("end_time_ms"))
        r["resolved_start_place"] = (
            (r.get("start_place") or "").strip()
            or _resolve_place(r.get("start_lat"), r.get("start_lon"), places)
            or (self._reverse_geocode(conn, r.get("start_lat"), r.get("start_lon")) if conn is not None else None)
        )
        r["resolved_end_place"] = (
            (r.get("end_place") or "").strip()
            or _resolve_place(r.get("end_lat"), r.get("end_lon"), places)
            or (self._reverse_geocode(conn, r.get("end_lat"), r.get("end_lon")) if conn is not None else None)
        )
        r["month"] = _month_from_ms(r.get("start_time_ms"))
        return r

    def _enrich_charge(
        self,
        row: Dict[str, Any],
        places: List[Dict[str, Any]],
        conn: Optional[sqlite3.Connection] = None,
    ) -> Dict[str, Any]:
        r = dict(row)
        r["duration_min"] = _duration_min(r.get("start_time_ms"), r.get("end_time_ms"))
        gps_place = _resolve_place_obj(r.get("lat"), r.get("lon"), places)
        explicit_name = (r.get("place") or "").strip()
        matched_place = _find_place_by_name(explicit_name, places) if explicit_name else gps_place
        if matched_place is None:
            matched_place = gps_place
        r["resolved_place"] = (
            explicit_name
            or (gps_place.get("name") if gps_place else None)
            or (self._reverse_geocode(conn, r.get("lat"), r.get("lon")) if conn is not None else None)
        )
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
            sentinel_filter = (
                "AND (soh IS NULL OR soh <= 105) "
                "AND (battery_temp_avg IS NULL OR battery_temp_avg < 75) "
                "AND (hv_voltage IS NULL OR hv_voltage < 480)"
            )
            s0 = conn.execute(
                f"""
                SELECT avail_energy_kwh FROM samples
                WHERE vin = ? AND timestamp_ms BETWEEN ? AND ?
                  AND avail_energy_kwh IS NOT NULL AND avail_energy_kwh > 0
                  {sentinel_filter}
                ORDER BY ABS(timestamp_ms - ?) ASC LIMIT 1
                """,
                (vin, start_ms - window, start_ms + window, start_ms),
            ).fetchone()
            s1 = conn.execute(
                f"""
                SELECT avail_energy_kwh FROM samples
                WHERE vin = ? AND timestamp_ms BETWEEN ? AND ?
                  AND avail_energy_kwh IS NOT NULL AND avail_energy_kwh > 0
                  {sentinel_filter}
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
                SELECT avail_energy_kwh, charging_power_kw, power_kw, plug_connected, battery_temp_avg, outside_temp
                FROM samples
                WHERE vin = ? AND timestamp_ms BETWEEN ? AND ?
                  AND (soh IS NULL OR soh <= 105)
                  AND (battery_temp_avg IS NULL OR battery_temp_avg < 75)
                  AND (hv_voltage IS NULL OR hv_voltage < 480)
                ORDER BY timestamp_ms ASC
                """,
                (vin, start_ms - window, end_ms + window),
            ).fetchall()
            if not rows:
                return None
            raw_energies = [float(r["avail_energy_kwh"]) for r in rows if r["avail_energy_kwh"] is not None]
            has_nonzero = any(e > 1.0 for e in raw_energies)
            energies = [e for e in raw_energies if e > 0.0] if has_nonzero else raw_energies
            powers: List[float] = []
            for r in rows:
                cp = float(r["charging_power_kw"]) if r["charging_power_kw"] is not None else 0.0
                hp = float(r["power_kw"]) if (r["power_kw"] is not None and r["plug_connected"] != 0) else 0.0
                p = max(cp, hp, 0.0)
                if p > 0.4:
                    powers.append(p)
            temps = [float(r["battery_temp_avg"]) for r in rows if r["battery_temp_avg"] is not None and float(r["battery_temp_avg"]) < 75.0]
            out_temps = [float(r["outside_temp"]) for r in rows if r["outside_temp"] is not None]
            return {
                "charged_kwh": max(0.0, max(energies) - energies[0]) if len(energies) >= 2 else None,
                "max_power_kw": max(powers) if powers else None,
                "avg_power_kw": (sum(powers) / len(powers)) if powers else None,
                "max_battery_temp": max(temps) if temps else None,
                "avg_outside_temp": (sum(out_temps) / len(out_temps)) if out_temps else None,
            }
        return _lookup

    def _is_phantom_offline_charge(self, conn: sqlite3.Connection, vin: str, row: Dict[str, Any]) -> bool:
        cid = str(row.get("id") or "")
        if not cid.startswith("offline-"):
            return False
        start_soc = float(row.get("start_soc") or 0.0)
        end_soc = float(row.get("end_soc") or 0.0)
        if start_soc != 0.0 or end_soc <= 5.0:
            return False
        max_temp = row.get("max_battery_temp")
        if max_temp is not None and float(max_temp) >= 75.0:
            return True
        st_ms = int(row.get("start_time_ms") or 0)
        if st_ms <= 0:
            return False
        window_ms = 5 * 60 * 1000
        bad = conn.execute(
            """
            SELECT 1 FROM samples
            WHERE vin = ? AND timestamp_ms BETWEEN ? AND ?
              AND (soh > 105 OR battery_temp_avg >= 75 OR hv_voltage >= 480)
            LIMIT 1
            """,
            (vin, st_ms - window_ms, st_ms + window_ms),
        ).fetchone()
        return bad is not None

    def _get_trip_intervals(self, conn: sqlite3.Connection, vin: str) -> List[tuple]:
        return [
            (r["start_time_ms"], r["end_time_ms"])
            for r in conn.execute(
                "SELECT start_time_ms, end_time_ms FROM trips WHERE vin = ?", (vin,)
            ).fetchall()
        ]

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
                [self._enrich_trip(r, places, conn=conn) for r in rows],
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
                or ql in str(r.get("id") or "").lower()
                or ql in str(r.get("short_id") or "").lower()
                or any(ql in str(mid).lower() for mid in (r.get("merged_ids") or []))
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
            trip_intervals = self._get_trip_intervals(conn, vin)
            valid_rows = [r for r in rows if not self._is_phantom_offline_charge(conn, vin, r)]
            raw_enriched = [self._enrich_charge(r, places, conn=conn) for r in valid_rows]
            enriched = _merge_charges(
                raw_enriched,
                max_gap_min=30,
                same_odo_max_gap_min=720,
                sample_stats_lookup=stats_lookup,
                trip_intervals=trip_intervals,
            )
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
                or ql in str(r.get("id") or "").lower()
                or ql in str(r.get("short_id") or "").lower()
                or any(ql in str(mid).lower() for mid in (r.get("merged_ids") or []))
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

    def delete_trip(self, vin: str, trip_id: str) -> bool:
        all_trips = self.list_trips(vin, limit=5000, offset=0)["items"]
        target_ids = [trip_id]
        for t in all_trips:
            if t.get("id") == trip_id or t.get("short_id") == trip_id:
                target_ids = list(t.get("merged_ids") or [trip_id])
                break
        with self._connect() as conn:
            deleted = 0
            for tid in target_ids:
                cur = conn.execute("DELETE FROM trips WHERE vin = ? AND id = ?", (vin, tid))
                deleted += cur.rowcount
            return deleted > 0

    def delete_charge(self, vin: str, charge_id: str) -> bool:
        all_charges = self.list_charges(vin, limit=5000, offset=0)["items"]
        target_ids = [charge_id]
        for c in all_charges:
            if c.get("id") == charge_id or c.get("short_id") == charge_id:
                target_ids = list(c.get("merged_ids") or [charge_id])
                break
        with self._connect() as conn:
            deleted = 0
            for cid in target_ids:
                cur = conn.execute("DELETE FROM charges WHERE vin = ? AND id = ?", (vin, cid))
                deleted += cur.rowcount
            return deleted > 0

    def list_expenses(
        self,
        vin: str,
        category: Optional[str] = None,
        month: Optional[str] = None,
        q: Optional[str] = None,
    ) -> List[Dict[str, Any]]:
        with self._connect() as conn:
            rows = [
                dict(r)
                for r in conn.execute(
                    "SELECT * FROM expenses WHERE vin = ? ORDER BY date_ms DESC", (vin,)
                ).fetchall()
            ]
        items: List[Dict[str, Any]] = []
        for r in rows:
            r["month"] = _month_from_ms(r.get("date_ms"))
            r["short_id"] = f"E-{str(r.get('id') or '')[:8]}"
            if category and (r.get("category") or "") != category:
                continue
            if month and r.get("month") != month:
                continue
            if q:
                ql = q.strip().lower()
                if (
                    ql not in (r.get("title") or "").lower()
                    and ql not in (r.get("location") or "").lower()
                    and ql not in (r.get("note") or "").lower()
                    and ql not in (r.get("category") or "").lower()
                    and ql not in str(r.get("id") or "").lower()
                    and ql not in str(r.get("short_id") or "").lower()
                ):
                    continue
            items.append(r)
        return items

    def upsert_expense(
        self,
        vin: str,
        date_ms: int,
        title: str,
        amount: float,
        category: str = "service",
        location: Optional[str] = None,
        currency: str = "CZK",
        exchange_rate: float = 1.0,
        target_currency: str = "CZK",
        odometer_km: Optional[float] = None,
        note: Optional[str] = None,
        expense_id: Optional[str] = None,
    ) -> Dict[str, Any]:
        eid = expense_id or str(uuid.uuid4())
        clean_title = title.strip()
        clean_location = location.strip() if isinstance(location, str) and location.strip() else None
        clean_cat = (category or "service").strip().lower() or "service"
        clean_cur = (currency or "CZK").strip().upper()[:8] or "CZK"
        clean_tgt = (target_currency or "CZK").strip().upper()[:8] or "CZK"
        clean_rate = float(exchange_rate) if exchange_rate and float(exchange_rate) > 0 else 1.0
        clean_amount = round(float(amount), 2)
        converted = round(clean_amount * clean_rate, 2)
        clean_note = note.strip() if isinstance(note, str) and note.strip() else None
        clean_odo = float(odometer_km) if odometer_km is not None else None
        with self._connect() as conn:
            conn.execute(
                """
                INSERT INTO expenses (
                    id, vin, date_ms, category, title, location, amount, currency,
                    exchange_rate, target_currency, converted_amount, odometer_km, note
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    date_ms = excluded.date_ms,
                    category = excluded.category,
                    title = excluded.title,
                    location = excluded.location,
                    amount = excluded.amount,
                    currency = excluded.currency,
                    exchange_rate = excluded.exchange_rate,
                    target_currency = excluded.target_currency,
                    converted_amount = excluded.converted_amount,
                    odometer_km = excluded.odometer_km,
                    note = excluded.note
                """,
                (
                    eid, vin, int(date_ms), clean_cat, clean_title, clean_location, clean_amount,
                    clean_cur, clean_rate, clean_tgt, converted, clean_odo, clean_note,
                ),
            )
            row = conn.execute("SELECT * FROM expenses WHERE id = ?", (eid,)).fetchone()
        out = dict(row) if row else {
            "id": eid, "vin": vin, "date_ms": int(date_ms), "category": clean_cat,
            "title": clean_title, "location": clean_location, "amount": clean_amount, "currency": clean_cur,
            "exchange_rate": clean_rate, "target_currency": clean_tgt,
            "converted_amount": converted, "odometer_km": clean_odo, "note": clean_note,
        }
        out["month"] = _month_from_ms(out.get("date_ms"))
        out["short_id"] = f"E-{str(out.get('id') or '')[:8]}"
        return out

    def delete_expense(self, vin: str, expense_id: str) -> bool:
        with self._connect() as conn:
            cur = conn.execute("DELETE FROM expenses WHERE vin = ? AND id = ?", (vin, expense_id))
            return cur.rowcount > 0

    def get_costs_summary(self, vin: str) -> Dict[str, Any]:
        places = self.list_places()
        with self._connect() as conn:
            trip_rows = [
                dict(r)
                for r in conn.execute(
                    "SELECT * FROM trips WHERE vin = ? ORDER BY start_time_ms DESC", (vin,)
                ).fetchall()
            ]
            charge_rows = [
                dict(r)
                for r in conn.execute(
                    "SELECT * FROM charges WHERE vin = ? ORDER BY start_time_ms DESC", (vin,)
                ).fetchall()
            ]
            odo_span_row = conn.execute(
                """
                SELECT MIN(odometer_km) AS min_odo, MAX(odometer_km) AS max_odo
                FROM (
                    SELECT odometer_km FROM samples WHERE vin = ? AND odometer_km IS NOT NULL AND odometer_km > 0
                      AND (soh IS NULL OR soh <= 105) AND (battery_temp_avg IS NULL OR battery_temp_avg < 75) AND (hv_voltage IS NULL OR hv_voltage < 480)
                    UNION ALL
                    SELECT start_odometer_km AS odometer_km FROM trips WHERE vin = ? AND start_odometer_km IS NOT NULL AND start_odometer_km > 0
                    UNION ALL
                    SELECT end_odometer_km AS odometer_km FROM trips WHERE vin = ? AND end_odometer_km IS NOT NULL AND end_odometer_km > 0
                    UNION ALL
                    SELECT odometer_km FROM charges WHERE vin = ? AND odometer_km IS NOT NULL AND odometer_km > 0
                    UNION ALL
                    SELECT odometer_km FROM expenses WHERE vin = ? AND odometer_km IS NOT NULL AND odometer_km > 0
                )
                """,
                (vin, vin, vin, vin, vin),
            ).fetchone()
            stats_lookup = self._make_charge_stats_lookup(conn, vin)
            trip_intervals = [(r["start_time_ms"], r["end_time_ms"]) for r in trip_rows]
            valid_charges = [r for r in charge_rows if not self._is_phantom_offline_charge(conn, vin, r)]
            all_charges = _merge_charges(
                [self._enrich_charge(r, places, conn=conn) for r in valid_charges],
                max_gap_min=30,
                same_odo_max_gap_min=720,
                sample_stats_lookup=stats_lookup,
                trip_intervals=trip_intervals,
            )
            all_trips = _merge_trips(
                [self._enrich_trip(r, places, conn=conn) for r in trip_rows],
                max_pause_min=30,
                energy_lookup=self._make_energy_lookup(conn, vin),
            )
        expenses = self.list_expenses(vin)

        charging_cost = round(sum(float(c.get("converted_total_cost") or 0.0) for c in all_charges), 2)
        charged_kwh = round(sum(float(c.get("charged_kwh") or 0.0) for c in all_charges), 2)
        priced_kwh = sum(
            float(c.get("charged_kwh") or 0.0)
            for c in all_charges
            if c.get("converted_total_cost") is not None
        )
        service_cost = round(sum(float(e.get("converted_amount") or 0.0) for e in expenses), 2)
        total_cost = round(charging_cost + service_cost, 2)

        tracked_dist = round(sum(float(t.get("distance_km") or 0.0) for t in all_trips), 1)
        min_odo = odo_span_row["min_odo"] if odo_span_row else None
        max_odo = odo_span_row["max_odo"] if odo_span_row else None
        odo_span_km = round(max(0.0, float(max_odo) - float(min_odo)), 1) if (min_odo is not None and max_odo is not None) else 0.0
        effective_dist = max(odo_span_km, tracked_dist)

        monthly_map: Dict[str, Dict[str, Any]] = {}
        def _bucket(m: str) -> Dict[str, Any]:
            return monthly_map.setdefault(
                m,
                {
                    "month": m,
                    "charging_cost": 0.0,
                    "service_cost": 0.0,
                    "total_cost": 0.0,
                    "distance_km": 0.0,
                    "charged_kwh": 0.0,
                },
            )

        for c in all_charges:
            m = c.get("month")
            if not m:
                continue
            b = _bucket(m)
            b["charging_cost"] += float(c.get("converted_total_cost") or 0.0)
            b["charged_kwh"] += float(c.get("charged_kwh") or 0.0)
        for e in expenses:
            m = e.get("month")
            if not m:
                continue
            b = _bucket(m)
            b["service_cost"] += float(e.get("converted_amount") or 0.0)
        for t in all_trips:
            m = t.get("month")
            if not m:
                continue
            b = _bucket(m)
            b["distance_km"] += float(t.get("distance_km") or 0.0)

        monthly_costs: List[Dict[str, Any]] = []
        for m in sorted(monthly_map.keys(), reverse=True):
            b = monthly_map[m]
            c_cost = round(b["charging_cost"], 2)
            s_cost = round(b["service_cost"], 2)
            t_cost = round(c_cost + s_cost, 2)
            dist = round(b["distance_km"], 1)
            monthly_costs.append({
                "month": m,
                "charging_cost": c_cost,
                "service_cost": s_cost,
                "total_cost": t_cost,
                "distance_km": dist,
                "charged_kwh": round(b["charged_kwh"], 2),
                "cost_per_km": round(t_cost / dist, 2) if dist > 0 else None,
            })

        months_active = max(1, len(monthly_costs)) if (all_charges or expenses or all_trips) else 0

        cat_agg: Dict[str, Dict[str, Any]] = {}
        if charging_cost > 0 or all_charges:
            cat_agg["charging"] = {"category": "charging", "amount": charging_cost, "count": len(all_charges)}
        for e in expenses:
            cat = e.get("category") or "other"
            entry = cat_agg.setdefault(cat, {"category": cat, "amount": 0.0, "count": 0})
            entry["amount"] += float(e.get("converted_amount") or 0.0)
            entry["count"] += 1
        by_category = []
        for entry in sorted(cat_agg.values(), key=lambda x: x["amount"], reverse=True):
            amt = round(entry["amount"], 2)
            share = round((amt / total_cost) * 100.0, 1) if total_cost > 0 else 0.0
            by_category.append({
                "category": entry["category"],
                "amount": amt,
                "share_pct": share,
                "count": int(entry["count"]),
            })

        def _div(num: float, den: float, digits: int = 2) -> Optional[float]:
            return round(num / den, digits) if den > 0 else None

        return {
            "currency": "CZK",
            "totals": {
                "charging_cost": charging_cost,
                "service_cost": service_cost,
                "total_cost": total_cost,
                "charged_kwh": charged_kwh,
                "charge_count": len(all_charges),
                "expense_count": len(expenses),
                "tracked_distance_km": tracked_dist,
                "odometer_span_km": odo_span_km,
                "effective_distance_km": effective_dist,
                "months_active": months_active,
            },
            "averages": {
                "cost_per_km_charging": _div(charging_cost, effective_dist, 2),
                "cost_per_km_service": _div(service_cost, effective_dist, 2),
                "cost_per_km_total": _div(total_cost, effective_dist, 2),
                "cost_per_100km_charging": _div(charging_cost * 100.0, effective_dist, 1),
                "cost_per_100km_total": _div(total_cost * 100.0, effective_dist, 1),
                "avg_price_per_kwh": _div(charging_cost, priced_kwh, 2),
                "avg_cost_per_month_charging": _div(charging_cost, float(months_active), 2) if months_active > 0 else None,
                "avg_cost_per_month_total": _div(total_cost, float(months_active), 2) if months_active > 0 else None,
                "avg_cost_per_charge": _div(charging_cost, float(len(all_charges)), 2),
            },
            "by_category": by_category,
            "monthly_costs": monthly_costs,
            "expenses": expenses,
        }

    def export_csv(self, vin: str, kind: str) -> str:
        buf = io.StringIO()
        buf.write("\ufeff")  # UTF-8 BOM for Excel
        writer = csv.writer(buf, delimiter=";")

        if kind == "trips":
            data = self.list_trips(vin, limit=5000, offset=0)["items"]
            writer.writerow([
                "ID", "Start date", "End date", "Duration (min)", "From", "To",
                "Start lat", "Start lon", "End lat", "End lon",
                "Distance (km)", "SoC start (%)", "SoC end (%)",
                "Energy (kWh)", "Avg consumption (kWh/100km)", "Avg speed (km/h)",
                "Battery temp (°C)", "Note",
            ])
            for t in data:
                s_dt = datetime.fromtimestamp(t["start_time_ms"] / 1000.0).strftime("%Y-%m-%d %H:%M") if t.get("start_time_ms") else ""
                e_dt = datetime.fromtimestamp(t["end_time_ms"] / 1000.0).strftime("%Y-%m-%d %H:%M") if t.get("end_time_ms") else ""
                writer.writerow([
                    t.get("short_id") or t.get("id") or "",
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
                "ID", "Start date", "End date", "Duration (min)", "Place", "Lat", "Lon",
                "SoC start (%)", "SoC end (%)", "Charged (kWh)",
                "Max power (kW)", "Avg power (kW)", "Max temp (°C)", "Outside temp (°C)", "Odometer (km)", "Note",
            ])
            for c in data:
                s_dt = datetime.fromtimestamp(c["start_time_ms"] / 1000.0).strftime("%Y-%m-%d %H:%M") if c.get("start_time_ms") else ""
                e_dt = datetime.fromtimestamp(c["end_time_ms"] / 1000.0).strftime("%Y-%m-%d %H:%M") if c.get("end_time_ms") else ""
                writer.writerow([
                    c.get("short_id") or c.get("id") or "",
                    s_dt, e_dt, c.get("duration_min") or "",
                    c.get("resolved_place") or "", c.get("lat") or "", c.get("lon") or "",
                    c.get("start_soc") or 0, c.get("end_soc") or 0, c.get("charged_kwh") or 0,
                    c.get("max_power_kw") or 0, c.get("avg_power_kw") or 0,
                    c.get("max_battery_temp") or 0, "" if c.get("avg_outside_temp") is None else c.get("avg_outside_temp"), c.get("odometer_km") or "",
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
                """
                SELECT * FROM samples
                WHERE vin = ?
                  AND (soh IS NULL OR soh <= 105)
                  AND (battery_temp_avg IS NULL OR battery_temp_avg < 75)
                  AND (hv_voltage IS NULL OR hv_voltage < 480)
                ORDER BY timestamp_ms DESC LIMIT 1
                """,
                (vin,),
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
                    self._enrich_trip(dict(r), places, conn=conn)
                    for r in conn.execute(
                        "SELECT * FROM trips WHERE vin = ? ORDER BY start_time_ms DESC", (vin,)
                    ).fetchall()
                ],
                max_pause_min=30,
                energy_lookup=trip_energy_lookup,
            )
            recent_trips = all_trips_merged[:20]
            charge_stats_lookup = self._make_charge_stats_lookup(conn, vin)
            trip_intervals = self._get_trip_intervals(conn, vin)
            valid_charge_rows = [
                dict(r)
                for r in conn.execute(
                    "SELECT * FROM charges WHERE vin = ? ORDER BY start_time_ms DESC", (vin,)
                ).fetchall()
            ]
            valid_charge_rows = [
                r for r in valid_charge_rows if not self._is_phantom_offline_charge(conn, vin, r)
            ]
            all_charges_merged = _merge_charges(
                [self._enrich_charge(r, places, conn=conn) for r in valid_charge_rows],
                max_gap_min=30,
                same_odo_max_gap_min=720,
                sample_stats_lookup=charge_stats_lookup,
                trip_intervals=trip_intervals,
            )
            recent_charges = all_charges_merged[:20]
            soh_history = [
                {"timestamp_ms": r["timestamp_ms"], "odometer_km": r["odometer_km"], "soh": r["soh"]}
                for r in conn.execute(
                    "SELECT timestamp_ms, odometer_km, soh FROM snapshots WHERE vin = ? AND soh IS NOT NULL AND soh <= 105 ORDER BY timestamp_ms ASC LIMIT 2000",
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
