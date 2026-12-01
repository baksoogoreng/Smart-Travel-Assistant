from datetime import timedelta

from tests.conftest import NOW, auth


def _seed_trip(db, eid):
    db.document("activities/a1").set({"uid": "dimas", "eventId": eid, "steps": 7000, "distanceM": 5000, "startAt": NOW})
    db.document("activities/a2").set({"uid": "dimas", "eventId": eid, "steps": 4000, "distanceM": 3000, "startAt": NOW + timedelta(hours=2)})
    db.document("activities/a3").set({"uid": "rani", "eventId": eid, "steps": 3000, "distanceM": 2000, "startAt": NOW})
    db.document("activities/other").set({"uid": "dimas", "eventId": "lain", "steps": 99999, "startAt": NOW})
    db.document(f"events/{eid}/messages/m1").set({"type": "text", "senderId": "dimas"})
    db.document(f"events/{eid}/messages/m2").set({"type": "voice", "senderId": "rani"})
    db.document(f"events/{eid}/photos/p1").set({"imageUrl": "u1", "createdAt": NOW, "milestone": None})
    db.document(f"events/{eid}/photos/p2").set({"imageUrl": "u2", "createdAt": NOW - timedelta(days=1), "milestone": 10000})
    end = NOW + timedelta(hours=1)
    db.document(f"events/{eid}/freeTimeSessions/s1").set({"active": False, "endAt": end})
    db.document(f"events/{eid}/freeTimeSessions/s1/checkins/dimas").set({"status": "returned", "checkedInAt": end - timedelta(minutes=5)})
    db.document(f"events/{eid}/itinerary/i2").set({"title": "Asakusa", "lat": 35.71, "lng": 139.79, "startTime": NOW + timedelta(hours=3)})
    db.document(f"events/{eid}/itinerary/i1").set({"title": "Skytree", "lat": 35.71, "lng": 139.81, "startTime": NOW})


def test_recap(client, db, gemini, now, make_event):
    eid = make_event(members=("dimas",))["id"]
    _seed_trip(db, eid)
    assert client.get(f"/events/{eid}/recap", headers=auth("dimas")).json()["detail"]["code"] == "EVENT_NOT_ARCHIVED"

    now.value += timedelta(days=10)
    gemini.responder = lambda p, s: {"story": "Perjalanan seru!"}
    res = client.get(f"/events/{eid}/recap", headers=auth("dimas"))
    assert res.status_code == 200, res.text
    r = res.json()
    assert r["stats"]["days"] == 5 and r["stats"]["memberCount"] == 2
    assert r["stats"]["totalSteps"] == 14000 and r["stats"]["totalDistanceM"] == 10000
    assert (r["stats"]["messageCount"], r["stats"]["voiceMessageCount"], r["stats"]["photoCount"]) == (2, 1, 2)
    assert r["stats"]["checkinOnTimeRate"] == 1.0
    assert r["me"] == {"steps": 11000, "distanceM": 8000, "milestones": [5000, 10000]}
    assert [p["title"] for p in r["itineraryPath"]] == ["Skytree", "Asakusa"]
    assert r["highlights"][0]["photoId"] == "p2"  # foto milestone di depan
    assert r["story"] == "Perjalanan seru!"

    # dibuka lagi: pakai yang tersimpan, Gemini tidak dipanggil lagi
    client.get(f"/events/{eid}/recap", headers=auth("rani"))
    assert len(gemini.calls) == 1
    # bahasa lain: hanya cerita yang dibuat
    gemini.responder = lambda p, s: {"story": "Great trip!"}
    assert client.get(f"/events/{eid}/recap", params={"lang": "en"}, headers=auth("rani")).json()["story"] == "Great trip!"
    assert db.document(f"events/{eid}/recap/summary").get().to_dict()["story"] == {"id": "Perjalanan seru!", "en": "Great trip!"}


def test_recap_without_ai(client, gemini, now, make_event):
    eid = make_event()["id"]
    now.value += timedelta(days=10)
    gemini.available = False
    r = client.get(f"/events/{eid}/recap", headers=auth("rani")).json()
    assert r["story"] is None and r["stats"]["checkinOnTimeRate"] is None
