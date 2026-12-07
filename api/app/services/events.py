"""Helper domain Event: baca Event, cek keanggotaan/role, status, pesan sistem.

Struktur data mengikuti PRD §10.
"""

from datetime import date, datetime, time, timezone
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from google.cloud.firestore import SERVER_TIMESTAMP

from app.core.errors import conflict, forbidden, not_found, unprocessable

ORGANIZER = "organizer"
MEMBER = "member"

UPCOMING, ONGOING, ARCHIVED = "upcoming", "ongoing", "archived"


# ---------- referensi ----------

def event_ref(db, event_id: str):
    return db.collection("events").document(event_id)


def member_ref(db, event_id: str, uid: str):
    return event_ref(db, event_id).collection("members").document(uid)


def private_profile_ref(db, uid: str):
    return db.collection("users").document(uid).collection("private").document("profile")


# ---------- waktu ----------

def parse_timezone(tz: str) -> ZoneInfo:
    try:
        return ZoneInfo(tz)
    except (ZoneInfoNotFoundError, ValueError):
        raise unprocessable("INVALID_TIMEZONE", f"Zona waktu tidak dikenal: {tz}. Pakai format IANA, misal Asia/Tokyo.") from None


def parse_date(value: str, field: str) -> date:
    try:
        return date.fromisoformat(value)
    except ValueError:
        raise unprocessable("INVALID_DATE", f"{field} harus berformat YYYY-MM-DD.") from None


def start_of_day(d: date, tz: ZoneInfo) -> datetime:
    return datetime.combine(d, time.min, tz).astimezone(timezone.utc)


def end_of_day(d: date, tz: ZoneInfo) -> datetime:
    return datetime.combine(d, time(23, 59, 59), tz).astimezone(timezone.utc)


def as_utc(value) -> datetime | None:
    if value is None:
        return None
    if value.tzinfo is None:
        return value.replace(tzinfo=timezone.utc)
    return value.astimezone(timezone.utc)


# ---------- status & akses ----------

def status_of(event: dict, now: datetime) -> str:
    if now < as_utc(event["startAt"]):
        return UPCOMING
    if now < as_utc(event["endAt"]):
        return ONGOING
    return ARCHIVED


def get_event(db, event_id: str) -> dict:
    snap = event_ref(db, event_id).get()
    if not snap.exists:
        raise not_found("EVENT_NOT_FOUND", "Event tidak ditemukan.")
    return {"id": snap.id, **snap.to_dict()}


def get_membership(db, event_id: str, uid: str) -> dict | None:
    snap = member_ref(db, event_id, uid).get()
    return snap.to_dict() if snap.exists else None


def require_member(db, event_id: str, uid: str) -> tuple[dict, dict]:
    """Return (event, membership). 404 kalau Event tidak ada, 403 kalau bukan anggota."""
    event = get_event(db, event_id)
    membership = get_membership(db, event_id, uid)
    if membership is None:
        raise forbidden("NOT_A_MEMBER", "Kamu bukan anggota Event ini.")
    return event, membership


def require_organizer(db, event_id: str, uid: str) -> tuple[dict, dict]:
    event, membership = require_member(db, event_id, uid)
    if membership.get("role") != ORGANIZER:
        raise forbidden("ORGANIZER_ONLY", "Hanya organizer yang bisa melakukan ini.")
    return event, membership


def require_not_archived(event: dict, now: datetime) -> None:
    if status_of(event, now) == ARCHIVED:
        raise conflict("EVENT_ARCHIVED", "Event sudah selesai (arsip) dan tidak bisa diubah.")


# ---------- user ----------

def display_name(db, uid: str, fallback: str | None = None) -> str:
    snap = db.collection("users").document(uid).get()
    if snap.exists:
        name = (snap.to_dict() or {}).get("name")
        if name:
            return name
    return fallback or "Anggota"


# ---------- pesan sistem ----------

def system_message(sender_id: str, code: str, params: dict | None = None) -> dict:
    """Pesan sistem disimpan sebagai kode + parameter; Android menerjemahkan sesuai bahasa (PRD §9.3)."""
    return {
        "type": "system",
        "senderId": sender_id,
        "systemCode": code,
        "systemParams": params or {},
        "createdAt": SERVER_TIMESTAMP,
        "deleted": False,
        "listenedBy": [],
    }


def add_system_message(writer, db, event_id: str, sender_id: str, code: str, params: dict | None = None) -> str:
    """Tambah pesan sistem lewat `writer` (batch atau None = langsung). Return id pesan."""
    ref = event_ref(db, event_id).collection("messages").document()
    data = system_message(sender_id, code, params)
    if writer is None:
        ref.set(data)
    else:
        writer.set(ref, data)
    return ref.id


# ---------- output ----------

def event_out(event: dict, now: datetime, role: str | None) -> dict:
    return {
        "id": event["id"],
        "name": event.get("name"),
        "destination": event.get("destination"),
        "timezone": event.get("timezone"),
        "startAt": as_utc(event.get("startAt")),
        "endAt": as_utc(event.get("endAt")),
        "inviteCode": event.get("inviteCode"),
        "organizerId": event.get("organizerId"),
        "navOrganizerId": event.get("navOrganizerId"),
        "endedEarly": bool(event.get("endedEarly", False)),
        "status": status_of(event, now),
        "role": role,
    }
