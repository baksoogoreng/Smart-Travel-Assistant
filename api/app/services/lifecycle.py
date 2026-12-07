"""Siklus hidup Event: buat, gabung, perpanjang, akhiri, hapus, keluar/keluarkan anggota."""

import logging
import re
import secrets
from datetime import datetime, timedelta

from google.api_core.exceptions import AlreadyExists
from google.cloud.firestore import SERVER_TIMESTAMP, ArrayRemove, ArrayUnion
from google.cloud.firestore_v1 import FieldFilter

from app.core.auth import CurrentUser
from app.core.errors import ApiError, conflict, forbidden, not_found, unprocessable
from app.schemas import CreateEventIn
from app.services import events as ev
from app.services.push import PushSender

log = logging.getLogger(__name__)

CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"  # tanpa 0/O, 1/I/L yang mudah tertukar
CODE_LENGTH = 6
MAX_EVENT_DAYS = 60


def _phone_of(db, uid: str) -> str | None:
    snap = ev.private_profile_ref(db, uid).get()
    return (snap.to_dict() or {}).get("phone") if snap.exists else None


def normalize_code(code: str) -> str:
    return re.sub(r"[^A-Z0-9]", "", code.upper())


def _new_code() -> str:
    return "".join(secrets.choice(CODE_ALPHABET) for _ in range(CODE_LENGTH))


def _reserve_invite_code(db, event_id: str) -> str:
    for _ in range(10):
        code = _new_code()
        try:
            db.collection("inviteCodes").document(code).create({"eventId": event_id, "createdAt": SERVER_TIMESTAMP})
            return code
        except AlreadyExists:
            continue
    raise ApiError(500, "INVITE_CODE_FAILED", "Gagal membuat kode undangan. Coba lagi.")


# ---------- buat & gabung ----------

def create_event(db, user: CurrentUser, body: CreateEventIn, now: datetime) -> dict:
    tz = ev.parse_timezone(body.timezone)
    start = ev.parse_date(body.startDate, "startDate")
    end = ev.parse_date(body.endDate, "endDate")
    if end < start:
        raise unprocessable("INVALID_DATE_RANGE", "Tanggal selesai tidak boleh sebelum tanggal mulai.")
    if (end - start).days + 1 > MAX_EVENT_DAYS:
        raise unprocessable("EVENT_TOO_LONG", f"Durasi Event maksimal {MAX_EVENT_DAYS} hari.")
    start_at, end_at = ev.start_of_day(start, tz), ev.end_of_day(end, tz)
    if end_at < now:
        raise unprocessable("EVENT_ALREADY_ENDED", "Tanggal selesai sudah lewat.")

    ref = db.collection("events").document()
    code = _reserve_invite_code(db, ref.id)
    batch = db.batch()
    batch.set(ref, {
        "name": body.name.strip(),
        "destination": body.destination.strip(),
        "timezone": body.timezone,
        "startAt": start_at,
        "endAt": end_at,
        "inviteCode": code,
        "organizerId": user.uid,
        "endedEarly": False,
        "pinnedAnnouncementId": None,
        "createdAt": SERVER_TIMESTAMP,
    })
    batch.set(ev.member_ref(db, ref.id, user.uid), {
        "role": ev.ORGANIZER,
        "joinedAt": SERVER_TIMESTAMP,
        "lastReadAt": SERVER_TIMESTAMP,
        "phone": _phone_of(db, user.uid),
    })
    batch.set(ev.private_profile_ref(db, user.uid), {"eventIds": ArrayUnion([ref.id])}, merge=True)
    try:
        batch.commit()
    except Exception:
        db.collection("inviteCodes").document(code).delete()
        raise
    return ev.get_event(db, ref.id)


def join_event(db, user: CurrentUser, raw_code: str, now: datetime) -> tuple[dict, str, bool]:
    """Return (event, role, alreadyMember)."""
    code = normalize_code(raw_code)
    invite = db.collection("inviteCodes").document(code).get() if len(code) == CODE_LENGTH else None
    if invite is None or not invite.exists:
        raise not_found("INVITE_NOT_FOUND", "Kode undangan tidak ditemukan.")
    event_id = invite.to_dict()["eventId"]
    event = ev.get_event(db, event_id)

    membership = ev.get_membership(db, event_id, user.uid)
    if membership is not None:
        return event, membership.get("role", ev.MEMBER), True
    if ev.status_of(event, now) == ev.ARCHIVED:
        raise ApiError(410, "EVENT_ARCHIVED", "Event sudah selesai, tidak bisa bergabung lagi.")

    name = ev.display_name(db, user.uid, user.name)
    batch = db.batch()
    batch.set(ev.member_ref(db, event_id, user.uid), {
        "role": ev.MEMBER,
        "joinedAt": SERVER_TIMESTAMP,
        "lastReadAt": SERVER_TIMESTAMP,
        "phone": _phone_of(db, user.uid),
    })
    batch.set(ev.private_profile_ref(db, user.uid), {"eventIds": ArrayUnion([event_id])}, merge=True)
    ev.add_system_message(batch, db, event_id, user.uid, "member_joined", {"name": name})
    batch.commit()
    return event, ev.MEMBER, False


# ---------- perpanjang, akhiri, hapus ----------

def extend_event(db, push: PushSender, user: CurrentUser, event_id: str, end_date: str, now: datetime) -> dict:
    event, _ = ev.require_organizer(db, event_id, user.uid)
    ev.require_not_archived(event, now)
    tz = ev.parse_timezone(event["timezone"])
    new_end = ev.end_of_day(ev.parse_date(end_date, "endDate"), tz)
    if new_end <= ev.as_utc(event["endAt"]):
        raise unprocessable("INVALID_END_DATE", "Tanggal selesai baru harus lebih lambat dari sebelumnya.")
    if new_end - ev.as_utc(event["startAt"]) > timedelta(days=MAX_EVENT_DAYS):
        raise unprocessable("EVENT_TOO_LONG", f"Durasi Event maksimal {MAX_EVENT_DAYS} hari.")

    batch = db.batch()
    batch.update(ev.event_ref(db, event_id), {"endAt": new_end})
    msg_id = ev.add_system_message(batch, db, event_id, user.uid, "event_extended", {"endDate": end_date})
    batch.commit()
    push.send_to_event(event_id, {"type": "event", "change": "extended", "messageId": msg_id})
    return ev.get_event(db, event_id)


def _out_of_range_items(db, event_id: str, start_at: datetime, end_at: datetime) -> int:
    count = 0
    for item in ev.event_ref(db, event_id).collection("itinerary").stream():
        start = ev.as_utc((item.to_dict() or {}).get("startTime"))
        if start is not None and not (start_at <= start <= end_at):
            count += 1
    return count


def change_dates(db, push: PushSender, user: CurrentUser, event_id: str, start_date: str, end_date: str,
                 now: datetime) -> tuple[dict, int]:
    """Organizer mengubah tanggal Event (maju atau mundur).

    Item itinerary yang jatuh di luar tanggal baru tidak dihapus server: app menandainya merah dan
    organizer wajib menghapusnya. Return (event, jumlah item di luar tanggal).
    """
    event, _ = ev.require_organizer(db, event_id, user.uid)
    ev.require_not_archived(event, now)
    tz = ev.parse_timezone(event["timezone"])
    start = ev.parse_date(start_date, "startDate")
    end = ev.parse_date(end_date, "endDate")
    if end < start:
        raise unprocessable("INVALID_DATE_RANGE", "Tanggal selesai tidak boleh sebelum tanggal mulai.")
    if (end - start).days + 1 > MAX_EVENT_DAYS:
        raise unprocessable("EVENT_TOO_LONG", f"Durasi Event maksimal {MAX_EVENT_DAYS} hari.")
    start_at, end_at = ev.start_of_day(start, tz), ev.end_of_day(end, tz)
    old_start, old_end = ev.as_utc(event["startAt"]), ev.as_utc(event["endAt"])
    if ev.status_of(event, now) == ev.ONGOING and start_at != old_start:
        raise conflict("START_LOCKED", "Event sudah berjalan, tanggal mulai tidak bisa diubah.")
    if end_at <= now:
        raise unprocessable("INVALID_END_DATE", "Tanggal selesai sudah lewat. Untuk menyelesaikan Event sekarang, pakai Akhiri Event.")
    if start_at == old_start and end_at == old_end:
        return event, _out_of_range_items(db, event_id, start_at, end_at)

    batch = db.batch()
    batch.update(ev.event_ref(db, event_id), {"startAt": start_at, "endAt": end_at})
    msg_id = ev.add_system_message(batch, db, event_id, user.uid, "event_dates_changed",
                                   {"startDate": start_date, "endDate": end_date})
    batch.commit()
    push.send_to_event(event_id, {"type": "event", "change": "dates", "messageId": msg_id})
    return ev.get_event(db, event_id), _out_of_range_items(db, event_id, start_at, end_at)


def end_event(db, push: PushSender, user: CurrentUser, event_id: str, now: datetime) -> dict:
    event, _ = ev.require_organizer(db, event_id, user.uid)
    ev.require_not_archived(event, now)
    ref = ev.event_ref(db, event_id)

    batch = db.batch()
    batch.update(ref, {"endAt": now, "endedEarly": True})
    for loc in ref.collection("locations").stream():
        batch.delete(loc.reference)
    for session in ref.collection("freeTimeSessions").where(filter=FieldFilter("active", "==", True)).stream():
        batch.update(session.reference, {"active": False, "endAt": now})
    msg_id = ev.add_system_message(batch, db, event_id, user.uid, "event_ended", {})
    batch.commit()
    push.send_to_event(event_id, {"type": "event", "change": "ended", "messageId": msg_id}, high_priority=True)
    return ev.get_event(db, event_id)


def delete_event(db, push: PushSender, user: CurrentUser, event_id: str) -> None:
    event, _ = ev.require_organizer(db, event_id, user.uid)
    ref = ev.event_ref(db, event_id)
    member_ids = [m.id for m in ref.collection("members").stream()]

    batch = db.batch()
    for uid in member_ids:
        batch.set(ev.private_profile_ref(db, uid), {"eventIds": ArrayRemove([event_id])}, merge=True)
    if event.get("inviteCode"):
        batch.delete(db.collection("inviteCodes").document(event["inviteCode"]))
    batch.commit()
    db.recursive_delete(ref)
    push.send_to_event(event_id, {"type": "event", "change": "deleted"})


# ---------- anggota ----------

def _require_main_organizer(db, event_id: str, uid: str, now: datetime) -> dict:
    event, _ = ev.require_organizer(db, event_id, uid)
    ev.require_not_archived(event, now)
    if event.get("organizerId") != uid:
        raise forbidden("MAIN_ORGANIZER_ONLY", "Hanya organizer utama yang bisa melakukan ini.")
    return event


def set_member_role(db, push: PushSender, user: CurrentUser, event_id: str, target_uid: str, role: str,
                    now: datetime) -> dict:
    """Organizer utama menjadikan anggota organizer (co-organizer) atau mengembalikannya jadi member.

    Navigasi "Ke lokasi organizer" tidak ikut berubah: tetap ke organizer utama, kecuali organizer utama
    mengarahkannya sendiri lewat `set_nav_organizer`.
    """
    event = _require_main_organizer(db, event_id, user.uid, now)
    if target_uid == user.uid:
        raise unprocessable("INVALID_TARGET", "Organizer utama tidak bisa mengubah perannya sendiri.")
    membership = ev.get_membership(db, event_id, target_uid)
    if membership is None:
        raise not_found("MEMBER_NOT_FOUND", "Anggota tidak ditemukan.")
    if membership.get("role") == role:
        return event

    name = ev.display_name(db, target_uid)
    batch = db.batch()
    batch.update(ev.member_ref(db, event_id, target_uid), {"role": role})
    if role == ev.MEMBER and event.get("navOrganizerId") == target_uid:
        batch.update(ev.event_ref(db, event_id), {"navOrganizerId": None})  # navigasi kembali ke organizer utama
    code = "organizer_added" if role == ev.ORGANIZER else "organizer_removed"
    msg_id = ev.add_system_message(batch, db, event_id, user.uid, code, {"name": name})
    batch.commit()
    push.send_to_event(event_id, {"type": "event", "change": "organizer", "messageId": msg_id})
    return ev.get_event(db, event_id)


def set_nav_organizer(db, push: PushSender, user: CurrentUser, event_id: str, target_uid: str | None,
                      now: datetime) -> dict:
    """Organizer utama mengarahkan tombol "Ke lokasi organizer" anggota ke organizer lain (yang di lokasi).

    `target_uid` None atau uid organizer utama = kembali ke organizer utama.
    """
    event = _require_main_organizer(db, event_id, user.uid, now)
    if target_uid == event.get("organizerId"):
        target_uid = None
    if target_uid is not None:
        membership = ev.get_membership(db, event_id, target_uid)
        if membership is None:
            raise not_found("MEMBER_NOT_FOUND", "Anggota tidak ditemukan.")
        if membership.get("role") != ev.ORGANIZER:
            raise unprocessable("NOT_AN_ORGANIZER", "Jadikan anggota ini organizer dulu.")
    if event.get("navOrganizerId") == target_uid:
        return event

    name = ev.display_name(db, target_uid or event["organizerId"])
    batch = db.batch()
    batch.update(ev.event_ref(db, event_id), {"navOrganizerId": target_uid})
    msg_id = ev.add_system_message(batch, db, event_id, user.uid, "nav_organizer_changed", {"name": name})
    batch.commit()
    push.send_to_event(event_id, {"type": "event", "change": "nav_organizer", "messageId": msg_id})
    return ev.get_event(db, event_id)


def remove_member(db, user: CurrentUser, event_id: str, member_id: str, now: datetime) -> None:
    event, membership = ev.require_member(db, event_id, user.uid)
    ev.require_not_archived(event, now)

    if member_id == user.uid:
        if user.uid == event.get("organizerId"):
            raise conflict("ORGANIZER_CANNOT_LEAVE", "Organizer utama tidak bisa keluar. Akhiri atau hapus Event.")
        code = "member_left"
    else:
        if membership.get("role") != ev.ORGANIZER:
            raise forbidden("ORGANIZER_ONLY", "Hanya organizer yang bisa mengeluarkan anggota.")
        target = ev.get_membership(db, event_id, member_id)
        if target is None:
            raise not_found("MEMBER_NOT_FOUND", "Anggota tidak ditemukan.")
        if member_id == event.get("organizerId"):
            raise forbidden("MAIN_ORGANIZER_ONLY", "Organizer utama tidak bisa dikeluarkan.")
        if target.get("role") == ev.ORGANIZER and event.get("organizerId") != user.uid:
            raise forbidden("MAIN_ORGANIZER_ONLY", "Hanya organizer utama yang bisa mengeluarkan organizer lain.")
        code = "member_removed"

    name = ev.display_name(db, member_id)
    ref = ev.event_ref(db, event_id)
    batch = db.batch()
    batch.delete(ev.member_ref(db, event_id, member_id))
    if event.get("navOrganizerId") == member_id:
        batch.update(ev.event_ref(db, event_id), {"navOrganizerId": None})
    batch.delete(ref.collection("locations").document(member_id))
    batch.set(ev.private_profile_ref(db, member_id), {"eventIds": ArrayRemove([event_id])}, merge=True)
    ev.add_system_message(batch, db, event_id, user.uid, code, {"name": name})
    batch.commit()
