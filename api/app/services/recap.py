"""Rekap Perjalanan (F13) untuk Event arsip.

Dihitung sekali saat pertama dibuka lalu disimpan di `events/{id}/recap/summary`.
Cerita AI disimpan per bahasa (`story.id`, `story.en`) supaya Gemini tidak dipanggil berulang.
"""

import logging
from collections import defaultdict
from datetime import datetime

from google.cloud.firestore_v1 import FieldFilter
from pydantic import BaseModel

from app.core.auth import CurrentUser
from app.core.errors import ApiError, conflict
from app.services import events as ev
from app.services.gemini import GeminiService, language_name

log = logging.getLogger(__name__)

MILESTONES = (5_000, 10_000, 20_000)
MAX_HIGHLIGHTS = 6


class _Story(BaseModel):
    story: str


def _compute(db, event: dict, now: datetime) -> dict:
    ref = ev.event_ref(db, event["id"])
    tz = ev.parse_timezone(event["timezone"])

    members = {m.id: m.to_dict() or {} for m in ref.collection("members").stream()}

    # langkah & jarak per anggota, dan langkah per hari (untuk milestone)
    per_member: dict[str, dict] = {uid: {"steps": 0, "distanceM": 0, "milestones": []} for uid in members}
    daily: dict[str, dict] = defaultdict(lambda: defaultdict(int))
    for a in db.collection("activities").where(filter=FieldFilter("eventId", "==", event["id"])).stream():
        d = a.to_dict() or {}
        uid = d.get("uid")
        if uid not in per_member:
            continue
        steps = int(d.get("steps") or 0)
        per_member[uid]["steps"] += steps
        per_member[uid]["distanceM"] += int(d.get("distanceM") or 0)
        started = ev.as_utc(d.get("startAt"))
        if started:
            daily[uid][started.astimezone(tz).date()] += steps
    for uid, days in daily.items():
        best = max(days.values(), default=0)
        per_member[uid]["milestones"] = [m for m in MILESTONES if best >= m]

    # pesan
    message_count = voice_count = 0
    for m in ref.collection("messages").stream():
        d = m.to_dict() or {}
        if d.get("deleted") or d.get("type") == "system":
            continue
        message_count += 1
        if d.get("type") == "voice":
            voice_count += 1

    # foto: milestone dulu, lalu yang terbaru
    photos = [{"id": p.id, **(p.to_dict() or {})} for p in ref.collection("photos").stream()]
    photos.sort(key=lambda p: (p.get("milestone") is None, -(ev.as_utc(p.get("createdAt")) or now).timestamp()))
    highlights = [
        {"photoId": p["id"], "imageUrl": p.get("imageUrl"), "caption": p.get("caption"), "milestone": p.get("milestone")}
        for p in photos[:MAX_HIGHLIGHTS]
    ]

    # kedisiplinan check-in: kembali sebelum sesi berakhir
    sessions = list(ref.collection("freeTimeSessions").stream())
    travelers = sum(1 for d in members.values() if d.get("role") != ev.ORGANIZER)
    on_time = expected = 0
    for s in sessions:
        end_at = ev.as_utc((s.to_dict() or {}).get("endAt"))
        expected += travelers
        for c in s.reference.collection("checkins").stream():
            cd = c.to_dict() or {}
            at = ev.as_utc(cd.get("checkedInAt"))
            if cd.get("status") == "returned" and at and end_at and at <= end_at:
                on_time += 1
    rate = round(min(1.0, on_time / expected), 3) if expected else None

    # jalur itinerary berurutan
    items = [i.to_dict() or {} for i in ref.collection("itinerary").stream()]
    items = [i for i in items if i.get("lat") is not None and i.get("lng") is not None]
    items.sort(key=lambda i: ev.as_utc(i.get("startTime")) or now)
    path = [
        {"title": i.get("title"), "lat": i["lat"], "lng": i["lng"], "startTime": ev.as_utc(i.get("startTime"))}
        for i in items
    ]

    start_local = ev.as_utc(event["startAt"]).astimezone(tz).date()
    end_local = ev.as_utc(event["endAt"]).astimezone(tz).date()
    stats = {
        "days": max(1, (end_local - start_local).days + 1),
        "memberCount": len(members),
        "totalSteps": sum(m["steps"] for m in per_member.values()),
        "totalDistanceM": sum(m["distanceM"] for m in per_member.values()),
        "photoCount": len(photos),
        "messageCount": message_count,
        "voiceMessageCount": voice_count,
        "freeTimeSessionCount": len(sessions),
        "checkinOnTimeRate": rate,
    }
    return {
        "stats": stats,
        "perMember": per_member,
        "itineraryPath": path,
        "highlights": highlights,
        "story": {},
        "generatedAt": now,
    }


def _story(gemini: GeminiService, event: dict, recap: dict, lang: str) -> str | None:
    if not gemini.available:
        return None
    s = recap["stats"]
    places = ", ".join(p["title"] for p in recap["itineraryPath"] if p.get("title"))[:800]
    prompt = (
        f"Trip: {event.get('name')} to {event.get('destination')}, {s['days']} days, {s['memberCount']} travelers.\n"
        f"Itinerary: {places or '-'}\n"
        f"Total steps: {s['totalSteps']}, distance: {round(s['totalDistanceM'] / 1000, 1)} km, "
        f"photos: {s['photoCount']}, free time sessions: {s['freeTimeSessionCount']}, "
        f"on-time return rate: {s['checkinOnTimeRate'] if s['checkinOnTimeRate'] is not None else '-'}.\n\n"
        f"Write a warm, fun 3-4 sentence trip recap in {language_name(lang)} that the group can share. "
        "Use only the facts above."
    )
    try:
        return gemini.generate_json(prompt, _Story, temperature=0.8).story
    except ApiError as exc:
        log.warning("Cerita rekap gagal dibuat: %s", exc.code)
        return None


def get_recap(db, gemini: GeminiService, user: CurrentUser, event_id: str, lang: str, now: datetime) -> dict:
    event, _ = ev.require_member(db, event_id, user.uid)
    if ev.status_of(event, now) != ev.ARCHIVED:
        raise conflict("EVENT_NOT_ARCHIVED", "Rekap tersedia setelah Event selesai.")

    ref = ev.event_ref(db, event_id).collection("recap").document("summary")
    snap = ref.get()
    recap = snap.to_dict() if snap.exists else None
    if recap is None:
        recap = _compute(db, event, now)
        ref.set(recap)

    story = (recap.get("story") or {}).get(lang)
    if story is None:
        story = _story(gemini, event, recap, lang)
        if story:
            ref.set({"story": {lang: story}}, merge=True)

    me = (recap.get("perMember") or {}).get(user.uid) or {"steps": 0, "distanceM": 0, "milestones": []}
    return {
        "eventId": event_id,
        "generatedAt": ev.as_utc(recap["generatedAt"]),
        "stats": recap["stats"],
        "me": me,
        "itineraryPath": recap["itineraryPath"],
        "highlights": recap["highlights"],
        "story": story,
    }
