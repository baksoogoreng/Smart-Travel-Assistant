"""Statistik grup yang butuh data lintas anggota (activities bersifat privat per user di Security Rules)."""

from datetime import date, datetime

from google.cloud.firestore_v1 import FieldFilter

from app.core.auth import CurrentUser
from app.services import events as ev


def leaderboard(db, user: CurrentUser, event_id: str, day: str | None, now: datetime) -> dict:
    """Peringkat langkah anggota pada satu hari (zona waktu Event). Default: hari ini."""
    event, _ = ev.require_member(db, event_id, user.uid)
    tz = ev.parse_timezone(event["timezone"])
    target: date = ev.parse_date(day, "date") if day else now.astimezone(tz).date()

    totals: dict[str, dict] = {}
    for snap in db.collection("activities").where(filter=FieldFilter("eventId", "==", event_id)).stream():
        a = snap.to_dict() or {}
        start = ev.as_utc(a.get("startAt"))
        if start is None or start.astimezone(tz).date() != target or not a.get("uid"):
            continue
        t = totals.setdefault(a["uid"], {"steps": 0, "distanceM": 0})
        t["steps"] += int(a.get("steps") or 0)
        t["distanceM"] += int(a.get("distanceM") or 0)

    member_ids = [m.id for m in ev.event_ref(db, event_id).collection("members").stream()]
    rows = [
        {"uid": uid, "name": ev.display_name(db, uid), **totals.get(uid, {"steps": 0, "distanceM": 0})}
        for uid in member_ids
    ]
    rows.sort(key=lambda r: (-r["steps"], r["name"].lower()))
    entries, rank, prev = [], 0, None
    for i, r in enumerate(rows, start=1):
        if r["steps"] != prev:
            rank, prev = i, r["steps"]
        entries.append({**r, "rank": rank})
    me = next((e for e in entries if e["uid"] == user.uid), None)
    return {"date": target.isoformat(), "entries": entries, "me": me}
