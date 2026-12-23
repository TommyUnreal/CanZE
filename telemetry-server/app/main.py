import os
from contextlib import asynccontextmanager
from datetime import datetime
from typing import Any, Dict, List, Optional

from fastapi import Depends, FastAPI, Header, HTTPException, Query, Request
from fastapi.responses import HTMLResponse, Response
from fastapi.staticfiles import StaticFiles
from fastapi.templating import Jinja2Templates
from pydantic import BaseModel, Field

from app.db import TelemetryDB
from app.mqtt_publisher import CHARGE_STATUS_LABELS, MqttPublisher

ZOE_VIN = os.getenv("ZOE_VIN", "VF1AG000000000000")
ZOE_DB_PATH = os.getenv("ZOE_DB_PATH", "/data/zoe.db")
ZOE_API_KEY = os.getenv("ZOE_API_KEY", "")
ZOE_DEFAULT_LANG = "cs" if os.getenv("ZOE_DEFAULT_LANG", "en").lower().startswith("cs") else "en"

db = TelemetryDB(ZOE_DB_PATH)
mqtt_pub = MqttPublisher(ZOE_VIN)


@asynccontextmanager
async def lifespan(_app: FastAPI):
    mqtt_pub.connect()
    try:
        mqtt_pub.publish_summary(db.get_summary(ZOE_VIN))
    except Exception:
        pass
    yield
    mqtt_pub.close()


app = FastAPI(title="ZOE Q210 Telemetry Server", version="2.0.0", lifespan=lifespan)
_base_dir = os.path.dirname(__file__)
_static_dir = os.path.join(_base_dir, "static")
os.makedirs(_static_dir, exist_ok=True)
app.mount("/static", StaticFiles(directory=_static_dir), name="static")
templates = Jinja2Templates(directory=os.path.join(_base_dir, "templates"))


def format_ts(ms: Optional[int]) -> str:
    if not ms:
        return "--"
    try:
        return datetime.fromtimestamp(ms / 1000.0).strftime("%d.%m.%Y %H:%M")
    except Exception:
        return "--"


templates.env.filters["ts"] = format_ts


class IngestPayload(BaseModel):
    vin: str = Field(default=ZOE_VIN)
    appVersion: str = "2.0.0"
    samples: List[Dict[str, Any]] = Field(default_factory=list)
    trips: List[Dict[str, Any]] = Field(default_factory=list)
    charges: List[Dict[str, Any]] = Field(default_factory=list)
    snapshots: List[Dict[str, Any]] = Field(default_factory=list)
    bmsChargeHistory: List[Dict[str, Any]] = Field(default_factory=list)
    dtcEvents: List[Dict[str, Any]] = Field(default_factory=list)


class DtcEventNoteUpdate(BaseModel):
    note: Optional[str] = None


class TripMetaUpdate(BaseModel):
    start_place: Optional[str] = None
    end_place: Optional[str] = None
    note: Optional[str] = None


class ChargeMetaUpdate(BaseModel):
    place: Optional[str] = None
    note: Optional[str] = None
    provider: Optional[str] = None
    price_per_kwh: Optional[float] = None
    currency: Optional[str] = None
    exchange_rate: Optional[float] = None
    target_currency: Optional[str] = None
    extra_fee: Optional[float] = None
    total_cost: Optional[float] = None


class PlaceCreate(BaseModel):
    name: str = Field(min_length=1, max_length=80)
    lat: float
    lon: float
    radius_m: float = 150.0
    kind: str = "general"
    price_per_kwh: Optional[float] = None
    currency: str = "CZK"
    provider: Optional[str] = None


class ExpenseCreate(BaseModel):
    date_ms: int
    category: str = "service"
    title: str = Field(min_length=1, max_length=120)
    location: Optional[str] = None
    amount: float = Field(ge=0)
    currency: str = "CZK"
    exchange_rate: float = 1.0
    target_currency: str = "CZK"
    odometer_km: Optional[float] = None
    note: Optional[str] = None


def verify_api_key(x_api_key: Optional[str] = Header(default=None, alias="X-API-Key")) -> None:
    expected = os.getenv("ZOE_API_KEY", ZOE_API_KEY)
    if not expected:
        raise HTTPException(status_code=503, detail="Server API key not configured")
    if not x_api_key or x_api_key != expected:
        raise HTTPException(status_code=401, detail="Invalid API key")


@app.get("/api/health")
def health() -> Dict[str, Any]:
    return {"status": "ok", "service": "zoe-telemetry", "vin": ZOE_VIN}


@app.post("/api/v1/ingest")
def ingest(payload: IngestPayload, _auth: None = Depends(verify_api_key)) -> Dict[str, Any]:
    counts = db.ingest_batch(
        vin=payload.vin or ZOE_VIN,
        samples=payload.samples,
        trips=payload.trips,
        charges=payload.charges,
        snapshots=payload.snapshots,
        bms_charge_history=payload.bmsChargeHistory,
        dtc_events=payload.dtcEvents,
    )
    summary = db.get_summary(payload.vin or ZOE_VIN)
    mqtt_pub.publish_summary(summary)
    return {"status": "ok", "ingested": counts}


@app.get("/api/v1/bms-charges")
def list_bms_charges() -> Dict[str, Any]:
    return {"items": db.list_bms_charge_history(ZOE_VIN)}


@app.get("/api/v1/dtc-events")
def list_dtc_events(
    ecu: Optional[str] = Query(default=None),
    event_type: Optional[str] = Query(default=None),
    q: Optional[str] = Query(default=None),
    limit: int = Query(default=200, ge=1, le=1000),
) -> Dict[str, Any]:
    return db.list_dtc_events(ZOE_VIN, ecu=ecu, event_type=event_type, q=q, limit=limit)


@app.patch("/api/v1/dtc-events/{event_id}")
def patch_dtc_event(event_id: str, body: DtcEventNoteUpdate) -> Dict[str, Any]:
    ok = db.update_dtc_event_note(ZOE_VIN, event_id, body.note)
    if not ok:
        raise HTTPException(status_code=404, detail="DTC event not found")
    return {"status": "ok", "id": event_id}


@app.delete("/api/v1/dtc-events/{event_id}")
def delete_dtc_event(event_id: str) -> Dict[str, Any]:
    ok = db.delete_dtc_event(ZOE_VIN, event_id)
    if not ok:
        raise HTTPException(status_code=404, detail="DTC event not found")
    return {"status": "ok", "deleted": event_id}


@app.get("/api/v1/summary")
def summary() -> Dict[str, Any]:
    data = db.get_summary(ZOE_VIN)
    cha_code = (data.get("latest_sample") or {}).get("charging_status")
    data["charge_label"] = CHARGE_STATUS_LABELS.get(cha_code, "Unknown") if cha_code is not None else "No data"
    data["default_lang"] = ZOE_DEFAULT_LANG
    return data


@app.get("/api/v1/trips")
def list_trips(
    month: Optional[str] = Query(default=None),
    q: Optional[str] = Query(default=None),
    limit: int = Query(default=50, ge=1, le=500),
    offset: int = Query(default=0, ge=0),
) -> Dict[str, Any]:
    return db.list_trips(ZOE_VIN, month=month, q=q, limit=limit, offset=offset)


@app.patch("/api/v1/trips/{trip_id}")
def patch_trip(trip_id: str, body: TripMetaUpdate) -> Dict[str, Any]:
    ok = db.update_trip_meta(
        trip_id=trip_id,
        start_place=body.start_place,
        end_place=body.end_place,
        note=body.note,
        vin=ZOE_VIN,
    )
    if not ok:
        raise HTTPException(status_code=404, detail="Trip not found")
    return {"status": "ok", "id": trip_id}


@app.delete("/api/v1/trips/{trip_id}")
def delete_trip(trip_id: str) -> Dict[str, Any]:
    ok = db.delete_trip(ZOE_VIN, trip_id)
    if not ok:
        raise HTTPException(status_code=404, detail="Trip not found")
    return {"status": "ok", "deleted": trip_id}


@app.get("/api/v1/charges")
def list_charges(
    month: Optional[str] = Query(default=None),
    q: Optional[str] = Query(default=None),
    limit: int = Query(default=50, ge=1, le=500),
    offset: int = Query(default=0, ge=0),
) -> Dict[str, Any]:
    return db.list_charges(ZOE_VIN, month=month, q=q, limit=limit, offset=offset)


@app.patch("/api/v1/charges/{charge_id}")
def patch_charge(charge_id: str, body: ChargeMetaUpdate) -> Dict[str, Any]:
    ok = db.update_charge_meta(
        charge_id=charge_id,
        place=body.place,
        note=body.note,
        provider=body.provider,
        price_per_kwh=body.price_per_kwh,
        currency=body.currency,
        exchange_rate=body.exchange_rate,
        target_currency=body.target_currency,
        extra_fee=body.extra_fee,
        total_cost=body.total_cost,
    )
    if not ok:
        raise HTTPException(status_code=404, detail="Charge not found")
    return {"status": "ok", "id": charge_id}


@app.delete("/api/v1/charges/{charge_id}")
def delete_charge(charge_id: str) -> Dict[str, Any]:
    ok = db.delete_charge(ZOE_VIN, charge_id)
    if not ok:
        raise HTTPException(status_code=404, detail="Charge not found")
    return {"status": "ok", "deleted": charge_id}


@app.get("/api/v1/costs")
def get_costs() -> Dict[str, Any]:
    return db.get_costs_summary(ZOE_VIN)


@app.get("/api/v1/expenses")
def list_expenses(
    category: Optional[str] = Query(default=None),
    month: Optional[str] = Query(default=None),
    q: Optional[str] = Query(default=None),
) -> Dict[str, Any]:
    return {"items": db.list_expenses(ZOE_VIN, category=category, month=month, q=q)}


@app.post("/api/v1/expenses")
def create_expense(body: ExpenseCreate) -> Dict[str, Any]:
    return db.upsert_expense(
        vin=ZOE_VIN,
        date_ms=body.date_ms,
        category=body.category,
        title=body.title,
        location=body.location,
        amount=body.amount,
        currency=body.currency,
        exchange_rate=body.exchange_rate,
        target_currency=body.target_currency,
        odometer_km=body.odometer_km,
        note=body.note,
    )


@app.put("/api/v1/expenses/{expense_id}")
def update_expense(expense_id: str, body: ExpenseCreate) -> Dict[str, Any]:
    return db.upsert_expense(
        vin=ZOE_VIN,
        date_ms=body.date_ms,
        category=body.category,
        title=body.title,
        location=body.location,
        amount=body.amount,
        currency=body.currency,
        exchange_rate=body.exchange_rate,
        target_currency=body.target_currency,
        odometer_km=body.odometer_km,
        note=body.note,
        expense_id=expense_id,
    )


@app.delete("/api/v1/expenses/{expense_id}")
def delete_expense(expense_id: str) -> Dict[str, Any]:
    ok = db.delete_expense(ZOE_VIN, expense_id)
    if not ok:
        raise HTTPException(status_code=404, detail="Expense not found")
    return {"status": "ok", "deleted": expense_id}


@app.get("/api/v1/places")
def list_places() -> Dict[str, Any]:
    return {"items": db.list_places()}


@app.post("/api/v1/places")
def create_place(body: PlaceCreate) -> Dict[str, Any]:
    return db.upsert_place(
        name=body.name,
        lat=body.lat,
        lon=body.lon,
        radius_m=body.radius_m,
        kind=body.kind,
        price_per_kwh=body.price_per_kwh,
        currency=body.currency,
        provider=body.provider,
    )


@app.put("/api/v1/places/{place_id}")
def update_place(place_id: str, body: PlaceCreate) -> Dict[str, Any]:
    return db.upsert_place(
        name=body.name,
        lat=body.lat,
        lon=body.lon,
        radius_m=body.radius_m,
        kind=body.kind,
        place_id=place_id,
        price_per_kwh=body.price_per_kwh,
        currency=body.currency,
        provider=body.provider,
    )


@app.delete("/api/v1/places/{place_id}")
def delete_place(place_id: str) -> Dict[str, Any]:
    ok = db.delete_place(place_id)
    if not ok:
        raise HTTPException(status_code=404, detail="Place not found")
    return {"status": "ok", "deleted": place_id}


@app.get("/api/v1/export/{kind}.csv")
def export_csv(kind: str) -> Response:
    if kind == "dtc-events":
        csv_text = db.export_dtc_events_csv(ZOE_VIN)
    elif kind in ("trips", "charges"):
        csv_text = db.export_csv(ZOE_VIN, kind)
    else:
        raise HTTPException(status_code=404, detail="Unsupported export kind")
    return Response(
        content=csv_text,
        media_type="text/csv; charset=utf-8",
        headers={"Content-Disposition": f"attachment; filename=zoe_{kind}.csv"},
    )


@app.get("/", response_class=HTMLResponse)
def dashboard(request: Request):
    data = db.get_summary(ZOE_VIN)
    cha_code = (data.get("latest_sample") or {}).get("charging_status")
    cha_label = CHARGE_STATUS_LABELS.get(cha_code, "Unknown") if cha_code is not None else "No data"
    return templates.TemplateResponse(
        request,
        "index.html",
        {
            "data": data,
            "charge_label": cha_label,
            "default_lang": ZOE_DEFAULT_LANG,
        },
    )
