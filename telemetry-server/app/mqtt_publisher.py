import json
import logging
import os
from datetime import datetime, timezone
from typing import Any, Dict, List, Optional, Tuple

logger = logging.getLogger("zoe.mqtt")

CHARGE_STATUS_LABELS = {
    0: "Not charging",
    1: "Waiting (sched.)",
    2: "Finished",
    3: "Charging",
    4: "Charge error",
    5: "Waiting",
    6: "Flap open",
    7: "Unavailable",
}


def build_discovery_messages(vin: str, prefix: str = "homeassistant") -> List[Tuple[str, Dict[str, Any]]]:
    """
    Build Home Assistant MQTT Auto-Discovery payloads for Device 'ZOE'.
    Short sensor names avoid truncation in Lovelace cards; keeping identifiers
    and unique_ids stable updates the existing HA device in-place.
    """
    node = "zoe_q210"
    device = {
        "identifiers": [f"renault_zoe_{vin.lower()}"],
        "name": "ZOE",
        "manufacturer": "Renault",
        "model": "Renault ZOE Ph1 Q210 (22 kWh)",
        "sw_version": "CanZE Telemetry 2.0",
        "serial_number": vin,
    }
    base = f"zoe/{node}"

    # (object_id, short_name, unit, device_class, state_class, precision, icon, value_template)
    sensors = [
        ("soc", "SoC", "%", "battery", "measurement", 1, "mdi:battery", "{{ value_json.soc }}"),
        ("real_soc", "Real SoC", "%", "battery", "measurement", 1, "mdi:battery-high", "{{ value_json.real_soc }}"),
        ("soh", "SOH", "%", None, "measurement", 0, "mdi:battery-heart-variant", "{{ value_json.soh }}"),
        ("range_km", "Range", "km", "distance", "measurement", 0, "mdi:map-marker-distance", "{{ value_json.range_km }}"),
        ("odometer_km", "Odometer", "km", "distance", "total_increasing", 0, "mdi:counter", "{{ value_json.odometer_km }}"),
        ("battery_energy_kwh", "Energy", "kWh", "energy_storage", "measurement", 2, "mdi:battery-charging-medium", "{{ value_json.battery_energy_kwh }}"),
        ("battery_temp_avg", "Bat. temp", "°C", "temperature", "measurement", 1, "mdi:thermometer", "{{ value_json.battery_temp_avg }}"),
        ("battery_temp_min", "Temp min", "°C", "temperature", "measurement", 1, "mdi:thermometer-low", "{{ value_json.battery_temp_min }}"),
        ("battery_temp_max", "Temp max", "°C", "temperature", "measurement", 1, "mdi:thermometer-high", "{{ value_json.battery_temp_max }}"),
        ("cell_voltage_min", "Cell min", "V", "voltage", "measurement", 3, "mdi:sine-wave", "{{ value_json.cell_voltage_min }}"),
        ("cell_voltage_max", "Cell max", "V", "voltage", "measurement", 3, "mdi:sine-wave", "{{ value_json.cell_voltage_max }}"),
        ("cell_imbalance_mv", "Cell delta", "mV", "voltage", "measurement", 0, "mdi:delta", "{{ value_json.cell_imbalance_mv }}"),
        ("aux_12v_voltage", "12V battery", "V", "voltage", "measurement", 2, "mdi:car-battery", "{{ value_json.aux_12v_voltage }}"),
        ("charging_status", "Charging", None, None, None, None, "mdi:ev-station", "{{ value_json.charging_status }}"),
        ("charging_power_kw", "Charge pwr", "kW", "power", "measurement", 2, "mdi:flash", "{{ value_json.charging_power_kw }}"),
        ("last_charge_kwh", "Last charge", "kWh", "energy", "total", 2, "mdi:battery-charging", "{{ value_json.last_charge_kwh }}"),
        ("last_trip_distance_km", "Last trip", "km", "distance", "measurement", 1, "mdi:road-variant", "{{ value_json.last_trip_distance_km }}"),
        ("last_trip_consumption", "Trip cons.", "kWh/100km", None, "measurement", 1, "mdi:gauge", "{{ value_json.last_trip_consumption }}"),
        ("avg_consumption_30d", "Avg (30d)", "kWh/100km", None, "measurement", 1, "mdi:chart-line", "{{ value_json.avg_consumption_30d }}"),
        ("month_charged_kwh", "Charged (mo)", "kWh", "energy", "total", 2, "mdi:lightning-bolt", "{{ value_json.month_charged_kwh }}"),
        ("month_distance_km", "Driven (mo)", "km", "distance", "total", 1, "mdi:map-marker-path", "{{ value_json.month_distance_km }}"),
        ("month_avg_consumption", "Cons. (mo)", "kWh/100km", None, "measurement", 1, "mdi:calendar-month", "{{ value_json.month_avg_consumption }}"),
        ("active_dtc_count", "Active DTCs", None, None, "measurement", 0, "mdi:alert-circle-outline", "{{ value_json.active_dtc_count }}"),
        ("last_sync", "Last sync", None, "timestamp", None, None, "mdi:clock-check-outline", "{{ value_json.last_sync }}"),
    ]

    messages: List[Tuple[str, Dict[str, Any]]] = []
    for object_id, name, unit, device_class, state_class, precision, icon, value_template in sensors:
        topic = f"{prefix}/sensor/{node}_{object_id}/config"
        payload: Dict[str, Any] = {
            "name": name,
            "unique_id": f"{node}_{vin.lower()}_{object_id}",
            "state_topic": f"{base}/state",
            "value_template": value_template,
            "icon": icon,
            "device": device,
        }
        if unit:
            payload["unit_of_measurement"] = unit
        if device_class:
            payload["device_class"] = device_class
        if state_class:
            payload["state_class"] = state_class
        if precision is not None:
            payload["suggested_display_precision"] = precision
        if object_id == "active_dtc_count":
            payload["json_attributes_topic"] = f"{base}/dtcs"
        elif object_id == "last_trip_consumption":
            payload["json_attributes_topic"] = f"{base}/trips"
        elif object_id == "month_charged_kwh":
            payload["json_attributes_topic"] = f"{base}/monthly"
        messages.append((topic, payload))
    return messages


def build_state_payload(summary: Dict[str, Any]) -> Dict[str, Any]:
    s = summary.get("latest_sample") or {}
    sn = summary.get("latest_snapshot") or {}
    lt = summary.get("last_trip") or {}
    lc = summary.get("last_charge") or {}
    cm = summary.get("current_month") or {}
    temps = [t for t in (sn.get("module_temps") or []) if isinstance(t, (int, float))]
    dtcs = sn.get("active_dtcs") or []

    cha_code = s.get("charging_status")
    plug = s.get("plug_connected")
    if cha_code is not None:
        cha_label = CHARGE_STATUS_LABELS.get(cha_code, "Unknown")
    elif plug == 0:
        cha_label = "Not charging"
    elif plug == 1:
        cha_label = "Connected"
    else:
        cha_label = "No data"

    cha_power = s.get("charging_power_kw")
    if cha_power is None and (plug == 0 or cha_code in (0, 2)):
        cha_power = 0.0

    car_avg_cons = s.get("avg_consumption_kwh100")
    avg_cons_30d = summary.get("avg_consumption_30d")
    if avg_cons_30d is None:
        avg_cons_30d = car_avg_cons

    last_trip_cons = lt.get("avg_consumption_kwh100")
    if last_trip_cons is None:
        last_trip_cons = car_avg_cons

    return {
        "soc": _r(s.get("soc"), 1),
        "real_soc": _r(s.get("real_soc"), 1),
        "soh": _r(sn.get("soh") if sn.get("soh") is not None else s.get("soh"), 0),
        "range_km": _r(s.get("range_km"), 0),
        "odometer_km": _r(s.get("odometer_km") if s.get("odometer_km") is not None else sn.get("odometer_km"), 0),
        "battery_energy_kwh": _r(s.get("avail_energy_kwh") if s.get("avail_energy_kwh") is not None else sn.get("avail_energy_kwh"), 2),
        "battery_temp_avg": _r(s.get("battery_temp_avg"), 1),
        "battery_temp_min": _r(min(temps), 1) if temps else None,
        "battery_temp_max": _r(max(temps), 1) if temps else None,
        "cell_voltage_min": _r(sn.get("cell_voltage_min"), 3),
        "cell_voltage_max": _r(sn.get("cell_voltage_max"), 3),
        "cell_imbalance_mv": _r(sn.get("cell_imbalance_mv"), 0),
        "aux_12v_voltage": _r(s.get("aux_12v") if s.get("aux_12v") is not None else sn.get("aux_12v"), 2),
        "charging_status": cha_label,
        "charging_power_kw": _r(cha_power, 2),
        "last_charge_kwh": _r(lc.get("charged_kwh") if lc.get("charged_kwh") is not None else 0.0, 2),
        "last_trip_distance_km": _r(lt.get("distance_km") if lt.get("distance_km") is not None else 0.0, 1),
        "last_trip_consumption": _r(last_trip_cons, 1),
        "avg_consumption_30d": _r(avg_cons_30d, 1),
        "month_charged_kwh": _r(cm.get("charged_kwh") if cm.get("charged_kwh") is not None else 0.0, 2),
        "month_distance_km": _r(cm.get("distance_km") if cm.get("distance_km") is not None else 0.0, 1),
        "month_avg_consumption": _r(cm.get("avg_consumption_kwh100"), 1),
        "active_dtc_count": len(dtcs),
        "last_sync": datetime.now(timezone.utc).isoformat(),
    }


def _r(val: Optional[float], digits: int) -> Optional[Any]:
    if val is None:
        return None
    try:
        rounded = round(float(val), digits)
        return int(rounded) if digits == 0 else rounded
    except (TypeError, ValueError):
        return None


class MqttPublisher:
    def __init__(self, vin: str):
        self.vin = vin
        self.enabled = os.getenv("MQTT_ENABLED", "false").lower() == "true"
        self.host = os.getenv("MQTT_HOST", "zoe-mosquitto")
        self.port = int(os.getenv("MQTT_PORT", "1883"))
        self.user = os.getenv("MQTT_USER", "zoe")
        self.password = os.getenv("MQTT_PASS", "")
        self.prefix = os.getenv("HA_DISCOVERY_PREFIX", "homeassistant")
        self._client = None

    def connect(self) -> None:
        if not self.enabled:
            return
        try:
            import paho.mqtt.client as mqtt

            client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id="zoe-telemetry-bridge")
            if self.user:
                client.username_pw_set(self.user, self.password)
            client.connect(self.host, self.port, keepalive=60)
            client.loop_start()
            self._client = client
            self.publish_discovery()
            logger.info("Connected to MQTT broker %s:%s and published HA discovery", self.host, self.port)
        except Exception as exc:
            logger.warning("MQTT unavailable (%s); continuing without broker", exc)
            self._client = None

    def publish_discovery(self) -> None:
        if not self._client:
            return
        for topic, payload in build_discovery_messages(self.vin, self.prefix):
            self._client.publish(topic, json.dumps(payload, ensure_ascii=False), qos=1, retain=True)

    def publish_summary(self, summary: Dict[str, Any]) -> None:
        if not self._client:
            return
        state = build_state_payload(summary)
        dtcs = (summary.get("latest_snapshot") or {}).get("active_dtcs") or []
        trips_attr = []
        for t in (summary.get("recent_trips") or [])[:15]:
            ts_ms = t.get("start_time_ms")
            try:
                date_str = datetime.fromtimestamp(ts_ms / 1000.0).strftime("%d.%m. %H:%M") if ts_ms else "--"
            except Exception:
                date_str = "--"
            trips_attr.append(
                {
                    "date": date_str,
                    "distance_km": _r(t.get("distance_km"), 1),
                    "energy_kwh": _r(t.get("energy_used_kwh"), 2),
                    "consumption_kwh100": _r(t.get("avg_consumption_kwh100"), 1),
                    "avg_speed_kmh": _r(t.get("avg_speed_kmh"), 0),
                }
            )
        monthly_attr = summary.get("monthly_stats") or []

        self._client.publish("zoe/zoe_q210/state", json.dumps(state, ensure_ascii=False), qos=1, retain=True)
        self._client.publish(
            "zoe/zoe_q210/dtcs",
            json.dumps({"dtcs": dtcs, "count": len(dtcs)}, ensure_ascii=False),
            qos=1,
            retain=True,
        )
        self._client.publish(
            "zoe/zoe_q210/trips",
            json.dumps({"trips": trips_attr}, ensure_ascii=False),
            qos=1,
            retain=True,
        )
        self._client.publish(
            "zoe/zoe_q210/monthly",
            json.dumps({"months": monthly_attr}, ensure_ascii=False),
            qos=1,
            retain=True,
        )

    def close(self) -> None:
        if self._client:
            try:
                self._client.loop_stop()
                self._client.disconnect()
            except Exception:
                pass
