"""Private Home Assistant sidebar panel & authenticated proxy for ZOE telemetry."""

from __future__ import annotations

import logging
import re
from pathlib import Path

from aiohttp import web
from homeassistant.components import panel_custom
from homeassistant.components.http import HomeAssistantView, StaticPathConfig
from homeassistant.core import HomeAssistant
from homeassistant.helpers.aiohttp_client import async_get_clientsession

DOMAIN = "zoe_panel"
BACKEND_BASE = "http://127.0.0.1:8124/api/v1"
STATIC_URL = "/zoe_panel_static"

_ALLOWED_RE = re.compile(
    r"^(summary|trips|trips/[A-Za-z0-9_-]+|charges|charges/[A-Za-z0-9_-]+|costs|expenses|expenses/[A-Za-z0-9_-]+|places|places/[A-Za-z0-9_-]+|dtc-events|dtc-events/[A-Za-z0-9_-]+|export/trips\.csv|export/charges\.csv|export/dtc-events\.csv)$"
)
_LOGGER = logging.getLogger(__name__)


class ZoeTelemetryProxyView(HomeAssistantView):
    """Authenticated reverse proxy to the local-only zoe-telemetry API."""

    url = "/api/zoe_panel/{subpath:.*}"
    name = "api:zoe_panel"
    requires_auth = True

    async def _forward(self, request: web.Request, subpath: str) -> web.Response:
        if not _ALLOWED_RE.match(subpath):
            return web.json_response({"error": "Not found"}, status=404)

        target_url = f"{BACKEND_BASE}/{subpath}"
        if request.query_string:
            target_url = f"{target_url}?{request.query_string}"

        hass: HomeAssistant = request.app["hass"]
        session = async_get_clientsession(hass)
        headers = {}
        body = None
        if request.method in ("POST", "PATCH", "PUT"):
            body = await request.read()
            if "Content-Type" in request.headers:
                headers["Content-Type"] = request.headers["Content-Type"]

        try:
            async with session.request(
                request.method, target_url, headers=headers, data=body, timeout=15
            ) as resp:
                data = await resp.read()
                out_headers = {}
                if "Content-Disposition" in resp.headers:
                    out_headers["Content-Disposition"] = resp.headers["Content-Disposition"]
                content_type = resp.headers.get("Content-Type", "application/json").split(";")[0]
                return web.Response(
                    body=data,
                    status=resp.status,
                    content_type=content_type,
                    headers=out_headers,
                )
        except Exception as exc:
            _LOGGER.warning("Failed to proxy zoe_panel request to %s: %s", subpath, exc)
            return web.json_response({"error": "ZOE telemetry server unavailable"}, status=502)

    async def get(self, request: web.Request, subpath: str) -> web.Response:
        return await self._forward(request, subpath)

    async def post(self, request: web.Request, subpath: str) -> web.Response:
        return await self._forward(request, subpath)

    async def patch(self, request: web.Request, subpath: str) -> web.Response:
        return await self._forward(request, subpath)

    async def put(self, request: web.Request, subpath: str) -> web.Response:
        return await self._forward(request, subpath)

    async def delete(self, request: web.Request, subpath: str) -> web.Response:
        return await self._forward(request, subpath)


async def async_setup(hass: HomeAssistant, config: dict) -> bool:
    """Register the static assets, authenticated proxy view, and sidebar panel."""
    www_dir = Path(__file__).parent / "www"
    await hass.http.async_register_static_paths(
        [StaticPathConfig(STATIC_URL, str(www_dir), cache_headers=False)]
    )
    hass.http.register_view(ZoeTelemetryProxyView())
    await panel_custom.async_register_panel(
        hass,
        webcomponent_name="zoe-ha-panel",
        frontend_url_path="zoe-history",
        sidebar_title="Renault ZOE",
        sidebar_icon="mdi:car-electric",
        module_url=f"{STATIC_URL}/zoe-ha-panel.js?v=15",
        require_admin=False,
    )
    return True
