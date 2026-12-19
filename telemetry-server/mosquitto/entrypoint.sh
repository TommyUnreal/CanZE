#!/bin/sh
set -e
mkdir -p /mosquitto/data /mosquitto/log
rm -f /mosquitto/config/passwd
mosquitto_passwd -b -c /mosquitto/config/passwd "$MQTT_USER" "$MQTT_PASS"
chmod 0640 /mosquitto/config/passwd
chown mosquitto:mosquitto /mosquitto/config/passwd /mosquitto/data /mosquitto/log 2>/dev/null || true
exec mosquitto -c /mosquitto/config/mosquitto.conf
