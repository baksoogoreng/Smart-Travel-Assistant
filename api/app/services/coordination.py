"""Koordinasi grup: sesi free time, SOS, dan push untuk chat & itinerary."""

from datetime import datetime, timedelta

from google.cloud.firestore import SERVER_TIMESTAMP
from google.cloud.firestore_v1 import FieldFilter

from app.core.auth import CurrentUser
from app.core.errors import ApiError, conflict, forbidden, not_found, unprocessable
from app.schemas import MeetingInfoIn, NotifyItineraryIn, SosIn, StartFreeTimeIn
from app.services import events as ev
from app.services.push import PushSender

# ---------- free time ----------

def _session_out(event_id: str, session_id: str, data: dict) -> dict:
    return {
        "id": session_id,
        "eventId": event_id,
        "startAt": ev.as_utc(data["startAt"]),
        "endAt": ev.as_utc(data["endAt"]),
        "meetingName": data["meetingName"],
        "meetingLat": data["meetingLat"],
        "meetingLng": data["meetingLng"],
        "radiusM": data.get("radiusM"),
        "meetingPhotoUrl": data.get("meetingPhotoUrl"),
        "meetingNote": data.get("meetingNote"),
        "active": data["active"],
    }


def _clean_note(note: str | None) -> str | None:
    note = (note or "").strip()
    return note or None


def _meeting_message(batch, db, event_id: str, sender_id: str, session_id: str, meeting_name: str,
                     photo_url: str | None, note: str | None) -> str | None:
    """Foto/catatan titik kumpul dikirim ke chat (ditandai `meetingPoint`). Pin-nya ditampilkan app dari sesi aktif."""
    if not photo_url and not note:
        return None
    ref = ev.event_ref(db, event_id).collection("messages").document()
    data = {
        "type": "photo" if photo_url else "text",
        "senderId": sender_id,
        "createdAt": SERVER_TIMESTAMP,
        "deleted": False,
        "listenedBy": [],
        "meetingPoint": True,
        "meetingName": meeting_name,
        "sessionId": session_id,
    }
    if photo_url:
        data["imageUrl"] = photo_url
    if note:
        data["text"] = note
    batch.set(ref, data)
    return ref.id


def start_free_time(db, push: PushSender, user: CurrentUser, event_id: str, body: StartFreeTimeIn, now: datetime) -> dict:
    event, _ = ev.require_organizer(db, event_id, user.uid)
    if ev.status_of(event, now) != ev.ONGOING:
        raise conflict("EVENT_NOT_ONGOING", "Free time hanya bisa dimulai saat Event berlangsung.")

    ref = ev.event_ref(db, event_id)
    if body.itineraryItemId:
        item = ref.collection("itinerary").document(body.itineraryItemId).get()
        if not item.exists:
            raise not_found("ITINERARY_ITEM_NOT_FOUND", "Item itinerary tidak ditemukan.")
        d = item.to_dict()
        if d.get("lat") is None or d.get("lng") is None:
            raise unprocessable("ITEM_HAS_NO_LOCATION", "Item itinerary ini belum punya lokasi.")
        meeting = {"name": d.get("placeName") or d.get("title") or "Meeting point", "lat": d["lat"], "lng": d["lng"]}
    elif body.meetingPoint:
        meeting = body.meetingPoint.model_dump()
    else:
        raise unprocessable("MEETING_POINT_REQUIRED", "Isi itineraryItemId atau meetingPoint.")

    end_at = now + timedelta(minutes=body.durationMinutes)
    batch = db.batch()
    # hanya satu sesi aktif per Event
    for old in ref.collection("freeTimeSessions").where(filter=FieldFilter("active", "==", True)).stream():
        batch.update(old.reference, {"active": False, "endAt": now})
    session_ref = ref.collection("freeTimeSessions").document()
    data = {
        "startAt": now,
        "endAt": end_at,
        "meetingName": meeting["name"],
        "meetingLat": meeting["lat"],
        "meetingLng": meeting["lng"],
        "radiusM": body.radiusM,
        "meetingPhotoUrl": body.meetingPhotoUrl,
        "meetingNote": _clean_note(body.meetingNote),
        "active": True,
        "createdBy": user.uid,
        "createdAt": SERVER_TIMESTAMP,
    }
    data["meetingMessageId"] = _meeting_message(batch, db, event_id, user.uid, session_ref.id, meeting["name"],
                                                data["meetingPhotoUrl"], data["meetingNote"])
    batch.set(session_ref, data)
    ev.add_system_message(batch, db, event_id, user.uid, "freetime_started", {
        "minutes": body.durationMinutes,
        "meetingName": meeting["name"],
        "endAt": end_at.isoformat(),
        "sessionId": session_ref.id,
    })
    batch.commit()
    push.send_to_event(event_id, {"type": "freetime", "action": "start", "sessionId": session_ref.id}, high_priority=True)
    return _session_out(event_id, session_ref.id, data)


def end_free_time(db, push: PushSender, user: CurrentUser, event_id: str, session_id: str, now: datetime) -> dict:
    ev.require_organizer(db, event_id, user.uid)
    ref = ev.event_ref(db, event_id)
    session_ref = ref.collection("freeTimeSessions").document(session_id)
    snap = session_ref.get()
    if not snap.exists:
        raise not_found("FREETIME_NOT_FOUND", "Sesi free time tidak ditemukan.")
    data = snap.to_dict()
    if not data.get("active"):
        raise conflict("FREETIME_NOT_ACTIVE", "Sesi free time sudah berakhir.")

    member_count = sum(1 for m in ref.collection("members").stream() if (m.to_dict() or {}).get("role") != ev.ORGANIZER)
    returned = sum(
        1 for c in session_ref.collection("checkins").stream() if (c.to_dict() or {}).get("status") == "returned"
    )
    batch = db.batch()
    batch.update(session_ref, {"active": False, "endAt": now})
    ev.add_system_message(batch, db, event_id, user.uid, "freetime_ended", {
        "returned": returned,
        "total": member_count,
        "sessionId": session_id,
    })
    batch.commit()
    push.send_to_event(event_id, {"type": "freetime", "action": "end", "sessionId": session_id})
    out = _session_out(event_id, session_id, {**data, "active": False, "endAt": now})
    out.update(returnedCount=returned, memberCount=member_count)
    return out


def update_meeting_info(db, push: PushSender, user: CurrentUser, event_id: str, session_id: str,
                        body: MeetingInfoIn, now: datetime) -> dict:
    """Organizer menambah/mengganti/menghapus foto & catatan titik kumpul sesi aktif.

    Pesan titik kumpul lama di chat dihapus (soft delete) dan yang baru dikirim, jadi chat hanya
    menyimpan versi terbaru. Kirim keduanya null untuk menghapus semuanya.
    """
    event, _ = ev.require_organizer(db, event_id, user.uid)
    ev.require_not_archived(event, now)
    session_ref = ev.event_ref(db, event_id).collection("freeTimeSessions").document(session_id)
    snap = session_ref.get()
    if not snap.exists:
        raise not_found("FREETIME_NOT_FOUND", "Sesi free time tidak ditemukan.")
    data = snap.to_dict()
    if not data.get("active") or ev.as_utc(data["endAt"]) <= now:
        raise conflict("FREETIME_NOT_ACTIVE", "Sesi free time sudah berakhir.")

    photo, note = body.photoUrl, _clean_note(body.note)
    batch = db.batch()
    old_id = data.get("meetingMessageId")
    if old_id:
        batch.update(ev.event_ref(db, event_id).collection("messages").document(old_id), {"deleted": True})
    msg_id = _meeting_message(batch, db, event_id, user.uid, session_id, data["meetingName"], photo, note)
    update = {"meetingPhotoUrl": photo, "meetingNote": note, "meetingMessageId": msg_id}
    batch.update(session_ref, update)
    batch.commit()
    if msg_id:
        push.send_to_event(event_id, {
            "type": "message",
            "messageType": "photo" if photo else "text",
            "messageId": msg_id,
            "senderId": user.uid,
        })
    return _session_out(event_id, session_id, {**data, **update})


def active_free_time(db, event_id: str, now: datetime) -> dict | None:
    sessions = ev.event_ref(db, event_id).collection("freeTimeSessions").where(filter=FieldFilter("active", "==", True)).stream()
    for s in sessions:
        d = s.to_dict()
        if ev.as_utc(d["endAt"]) > now:
            return {"id": s.id, **d}
    return None


# ---------- SOS ----------

def send_sos(
    db, push: PushSender, user: CurrentUser, body: SosIn, now: datetime
) -> tuple[list[str], list[dict]]:
    """Kirim SOS. `body.eventId` kosong = semua Event berlangsung yang diikuti user (guncang HP).

    Setiap SOS dicatat di `events/{id}/sosAlerts/{alertId}` (status active → resolved) dan pesan sistem `sos`.
    """
    if body.eventId:
        event_ids = [body.eventId]
    else:
        profile = ev.private_profile_ref(db, user.uid).get()
        event_ids = (profile.to_dict() or {}).get("eventIds", []) if profile.exists else []
    name = ev.display_name(db, user.uid, user.name)
    sent: list[str] = []
    alerts: list[dict] = []
    for event_id in event_ids:
        snap = ev.event_ref(db, event_id).get()
        if not snap.exists or ev.get_membership(db, event_id, user.uid) is None:
            continue
        if ev.status_of(snap.to_dict(), now) != ev.ONGOING:
            continue
        ref = ev.event_ref(db, event_id)
        alert_ref = ref.collection("sosAlerts").document()
        batch = db.batch()
        msg_id = ev.add_system_message(batch, db, event_id, user.uid, "sos", {
            "name": name,
            "lat": body.lat,
            "lng": body.lng,
            "accuracyM": body.accuracyM,
            "batteryPct": body.batteryPct,
            "alertId": alert_ref.id,
        })
        batch.set(alert_ref, {
            "uid": user.uid,
            "name": name,
            "lat": body.lat,
            "lng": body.lng,
            "accuracyM": body.accuracyM,
            "batteryPct": body.batteryPct,
            "status": "active",
            "messageId": msg_id,
            "createdAt": SERVER_TIMESTAMP,
            "resolvedBy": None,
            "resolvedAt": None,
        })
        batch.commit()
        push.send_to_event(
            event_id,
            {"type": "sos", "action": "new", "messageId": msg_id, "alertId": alert_ref.id, "senderId": user.uid},
            high_priority=True,
        )
        sent.append(event_id)
        alerts.append({"eventId": event_id, "alertId": alert_ref.id, "messageId": msg_id})
    return sent, alerts


def resolve_sos(db, push: PushSender, user: CurrentUser, event_id: str, alert_id: str, now: datetime) -> dict:
    """Tandai SOS sudah aman: oleh organizer atau pengirim SOS sendiri."""
    event, membership = ev.require_member(db, event_id, user.uid)
    ref = ev.event_ref(db, event_id).collection("sosAlerts").document(alert_id)
    snap = ref.get()
    if not snap.exists:
        raise not_found("SOS_NOT_FOUND", "SOS tidak ditemukan.")
    alert = snap.to_dict()
    if membership.get("role") != ev.ORGANIZER and alert.get("uid") != user.uid:
        raise forbidden("ORGANIZER_ONLY", "Hanya organizer atau pengirim SOS yang bisa menandai aman.")
    if alert.get("status") != "resolved":
        batch = db.batch()
        batch.update(ref, {"status": "resolved", "resolvedBy": user.uid, "resolvedAt": now})
        msg_id = ev.add_system_message(batch, db, event_id, user.uid, "sos_resolved", {
            "name": alert.get("name"),
            "resolverName": ev.display_name(db, user.uid, user.name),
            "alertId": alert_id,
        })
        batch.commit()
        if ev.status_of(event, now) != ev.ARCHIVED:
            push.send_to_event(event_id, {
                "type": "sos", "action": "resolved", "alertId": alert_id, "messageId": msg_id, "senderId": user.uid,
            })
        alert.update(status="resolved", resolvedBy=user.uid)
    return {
        "id": alert_id,
        "eventId": event_id,
        "uid": alert.get("uid"),
        "name": alert.get("name") or "",
        "lat": alert.get("lat"),
        "lng": alert.get("lng"),
        "accuracyM": alert.get("accuracyM"),
        "batteryPct": alert.get("batteryPct"),
        "status": alert.get("status"),
        "resolvedBy": alert.get("resolvedBy"),
    }


# ---------- pengingat free time ----------

REMIND_COOLDOWN_S = 60
_last_remind: dict[str, datetime] = {}


def remind_not_returned(db, push: PushSender, user: CurrentUser, event_id: str, session_id: str, now: datetime) -> dict:
    """Organizer mengingatkan anggota yang belum kembali. Push ke topic; HP yang sudah check-in mengabaikannya."""
    event, _ = ev.require_organizer(db, event_id, user.uid)
    ev.require_not_archived(event, now)
    ref = ev.event_ref(db, event_id)
    session_ref = ref.collection("freeTimeSessions").document(session_id)
    snap = session_ref.get()
    if not snap.exists:
        raise not_found("FREETIME_NOT_FOUND", "Sesi free time tidak ditemukan.")
    if not (snap.to_dict() or {}).get("active"):
        raise conflict("FREETIME_NOT_ACTIVE", "Sesi free time sudah berakhir.")

    members = [m.id for m in ref.collection("members").stream() if (m.to_dict() or {}).get("role") != ev.ORGANIZER]
    returned = {
        c.id for c in session_ref.collection("checkins").stream() if (c.to_dict() or {}).get("status") == "returned"
    }
    not_returned = [uid for uid in members if uid not in returned]

    key = f"{event_id}/{session_id}"
    last = _last_remind.get(key)
    if last is not None and (now - last).total_seconds() < REMIND_COOLDOWN_S:
        raise ApiError(429, "RATE_LIMITED", "Pengingat baru saja dikirim. Tunggu sebentar.")
    pushed = False
    if not_returned:
        _last_remind[key] = now
        pushed = push.send_to_event(
            event_id, {"type": "freetime", "action": "remind", "sessionId": session_id}, high_priority=True
        )
    return {"pushed": pushed, "notReturnedCount": len(not_returned), "memberCount": len(members)}


# ---------- notify chat & itinerary ----------

def notify_message(db, push: PushSender, user: CurrentUser, event_id: str, message_id: str, now: datetime) -> bool:
    event, _ = ev.require_member(db, event_id, user.uid)
    ev.require_not_archived(event, now)
    snap = ev.event_ref(db, event_id).collection("messages").document(message_id).get()
    if not snap.exists:
        raise not_found("MESSAGE_NOT_FOUND", "Pesan tidak ditemukan.")
    msg = snap.to_dict()
    if msg.get("senderId") != user.uid:
        raise forbidden("NOT_MESSAGE_SENDER", "Hanya pengirim pesan yang bisa memicu notifikasi.")
    msg_type = msg.get("type", "text")
    return push.send_to_event(
        event_id,
        {
            "type": "message",
            "messageType": msg_type,
            "messageId": message_id,
            "senderId": user.uid,
            "wasLive": "true" if msg.get("wasLive") else None,
        },
        high_priority=msg_type == "announcement",
    )


def notify_itinerary(db, push: PushSender, user: CurrentUser, body: NotifyItineraryIn, now: datetime) -> tuple[bool, str]:
    """Posting pesan sistem perubahan itinerary. Push hanya untuk item hari ini saat Event berlangsung."""
    event, _ = ev.require_organizer(db, body.eventId, user.uid)
    ev.require_not_archived(event, now)

    if body.change == "deleted":
        if not body.title:
            raise unprocessable("TITLE_REQUIRED", "title wajib diisi untuk change=deleted.")
        title, start_time = body.title, body.startTime
    else:
        item = ev.event_ref(db, body.eventId).collection("itinerary").document(body.itemId).get()
        if not item.exists:
            raise not_found("ITINERARY_ITEM_NOT_FOUND", "Item itinerary tidak ditemukan.")
        d = item.to_dict()
        title, start_time = d.get("title") or "", d.get("startTime")

    start_time = ev.as_utc(start_time)
    msg_id = ev.add_system_message(None, db, body.eventId, user.uid, f"itinerary_{body.change}", {
        "title": title,
        "itemId": body.itemId,
        "startTime": start_time.isoformat() if start_time else None,
    })

    tz = ev.parse_timezone(event["timezone"])
    is_today = start_time is not None and start_time.astimezone(tz).date() == now.astimezone(tz).date()
    pushed = False
    if ev.status_of(event, now) == ev.ONGOING and is_today:
        pushed = push.send_to_event(body.eventId, {
            "type": "itinerary",
            "change": body.change,
            "itemId": body.itemId,
            "messageId": msg_id,
        })
    return pushed, msg_id
