from datetime import datetime, timedelta, timezone

from tests.conftest import NOW, auth


def test_start_free_time_with_meeting_point(client, db, push, make_event):
    event = make_event(members=("dimas",))
    eid = event["id"]
    body = {"durationMinutes": 120, "meetingPoint": {"name": "Kaminarimon", "lat": 35.711, "lng": 139.796}, "radiusM": 1000}
    assert client.post(f"/events/{eid}/freetime", json=body, headers=auth("dimas")).status_code == 403

    res = client.post(f"/events/{eid}/freetime", json=body, headers=auth("rani"))
    assert res.status_code == 201
    s = res.json()
    assert s["active"] and s["meetingName"] == "Kaminarimon" and s["radiusM"] == 1000
    assert s["endAt"].startswith("2026-12-02T07:00:00")
    assert push.sent[-1]["data"] == {"type": "freetime", "action": "start", "sessionId": s["id"], "eventId": eid}
    msg = [m for m in db.docs(f"events/{eid}/messages").values() if m["systemCode"] == "freetime_started"][0]
    assert msg["systemParams"]["minutes"] == 120

    # sesi baru menutup sesi lama
    res2 = client.post(f"/events/{eid}/freetime", json=body, headers=auth("rani"))
    sessions = db.docs(f"events/{eid}/freeTimeSessions")
    assert sessions[s["id"]]["active"] is False and sessions[res2.json()["id"]]["active"] is True


def test_start_free_time_from_itinerary(client, db, make_event):
    eid = make_event()["id"]
    db.document(f"events/{eid}/itinerary/i1").set({"title": "Asakusa", "placeName": "Kaminarimon", "lat": 35.7, "lng": 139.7})
    db.document(f"events/{eid}/itinerary/i2").set({"title": "Tanpa lokasi"})
    ok = client.post(f"/events/{eid}/freetime", json={"durationMinutes": 30, "itineraryItemId": "i1"}, headers=auth("rani"))
    assert ok.json()["meetingName"] == "Kaminarimon"
    bad = client.post(f"/events/{eid}/freetime", json={"durationMinutes": 30, "itineraryItemId": "i2"}, headers=auth("rani"))
    assert bad.json()["detail"]["code"] == "ITEM_HAS_NO_LOCATION"
    none = client.post(f"/events/{eid}/freetime", json={"durationMinutes": 30}, headers=auth("rani"))
    assert none.json()["detail"]["code"] == "MEETING_POINT_REQUIRED"


def test_free_time_requires_ongoing_event(client, make_event):
    eid = make_event(startDate="2026-12-10", endDate="2026-12-12")["id"]
    body = {"durationMinutes": 30, "meetingPoint": {"name": "A", "lat": 1, "lng": 2}}
    assert client.post(f"/events/{eid}/freetime", json=body, headers=auth("rani")).json()["detail"]["code"] == "EVENT_NOT_ONGOING"


def test_end_free_time_counts_returned(client, db, push, make_event):
    eid = make_event(members=("dimas", "budi"))["id"]
    body = {"durationMinutes": 60, "meetingPoint": {"name": "A", "lat": 1, "lng": 2}}
    sid = client.post(f"/events/{eid}/freetime", json=body, headers=auth("rani")).json()["id"]
    db.document(f"events/{eid}/freeTimeSessions/{sid}/checkins/dimas").set({"status": "returned"})

    res = client.post(f"/events/{eid}/freetime/{sid}/end", headers=auth("rani"))
    assert res.status_code == 200
    assert (res.json()["returnedCount"], res.json()["memberCount"], res.json()["active"]) == (1, 2, False)
    assert push.sent[-1]["data"]["action"] == "end"
    again = client.post(f"/events/{eid}/freetime/{sid}/end", headers=auth("rani"))
    assert again.json()["detail"]["code"] == "FREETIME_NOT_ACTIVE"


def test_sos_goes_to_ongoing_events_only(client, db, push, make_event):
    ongoing = make_event(members=("dimas",))["id"]
    future = make_event(organizer="budi", members=("dimas",), startDate="2026-12-20", endDate="2026-12-22")["id"]
    res = client.post("/sos", json={"lat": 35.71, "lng": 139.79, "accuracyM": 12, "batteryPct": 34}, headers=auth("dimas"))
    out = res.json()
    assert out["sentTo"] == [ongoing] and out["alerts"][0]["eventId"] == ongoing
    alert_id = out["alerts"][0]["alertId"]
    sos = [m for m in db.docs(f"events/{ongoing}/messages").values() if m["systemCode"] == "sos"][0]
    assert sos["systemParams"]["lat"] == 35.71 and sos["senderId"] == "dimas"
    assert sos["systemParams"]["batteryPct"] == 34 and sos["systemParams"]["alertId"] == alert_id
    assert db.docs(f"events/{ongoing}/sosAlerts")[alert_id]["status"] == "active"
    assert push.sent[-1]["high"] and push.sent[-1]["data"]["type"] == "sos"
    assert "lat" not in push.sent[-1]["data"]  # payload hanya ID
    assert not any(m["systemCode"] == "sos" for m in db.docs(f"events/{future}/messages").values())


def test_notify_message(client, db, push, now, make_event):
    eid = make_event(members=("dimas",))["id"]
    db.document(f"events/{eid}/messages/m1").set({"type": "text", "senderId": "dimas", "text": "halo"})
    db.document(f"events/{eid}/messages/m2").set({"type": "announcement", "senderId": "rani", "text": "bus!"})

    assert client.post("/notify/message", json={"eventId": eid, "messageId": "m1"}, headers=auth("rani")).status_code == 403
    res = client.post("/notify/message", json={"eventId": eid, "messageId": "m1"}, headers=auth("dimas"))
    assert res.json() == {"pushed": True, "messageId": "m1"}
    assert push.sent[-1]["data"] == {"type": "message", "messageType": "text", "messageId": "m1", "senderId": "dimas", "eventId": eid}
    assert "halo" not in str(push.sent[-1])

    client.post("/notify/message", json={"eventId": eid, "messageId": "m2"}, headers=auth("rani"))
    assert push.sent[-1]["high"] is True
    assert client.post("/notify/message", json={"eventId": eid, "messageId": "zz"}, headers=auth("dimas")).status_code == 404

    now.value += timedelta(days=10)
    assert client.post("/notify/message", json={"eventId": eid, "messageId": "m1"}, headers=auth("dimas")).status_code == 409


def test_notify_itinerary_pushes_only_for_today(client, db, push, make_event):
    eid = make_event()["id"]
    today = NOW + timedelta(hours=1)
    tomorrow = NOW + timedelta(days=1)
    db.document(f"events/{eid}/itinerary/a").set({"title": "Makan siang", "startTime": today})
    db.document(f"events/{eid}/itinerary/b").set({"title": "Museum", "startTime": tomorrow})

    a = client.post("/notify/itinerary", json={"eventId": eid, "itemId": "a", "change": "updated"}, headers=auth("rani")).json()
    assert a["pushed"] is True
    b = client.post("/notify/itinerary", json={"eventId": eid, "itemId": "b", "change": "created"}, headers=auth("rani")).json()
    assert b["pushed"] is False
    msgs = db.docs(f"events/{eid}/messages")
    assert msgs[a["messageId"]]["systemCode"] == "itinerary_updated"
    assert msgs[b["messageId"]]["systemParams"]["title"] == "Museum"

    d = client.post("/notify/itinerary", json={"eventId": eid, "itemId": "c", "change": "deleted"}, headers=auth("rani"))
    assert d.json()["detail"]["code"] == "TITLE_REQUIRED"
    d2 = client.post("/notify/itinerary", json={
        "eventId": eid, "itemId": "c", "change": "deleted", "title": "Taman",
        "startTime": datetime(2026, 12, 2, 8, tzinfo=timezone.utc).isoformat(),
    }, headers=auth("rani"))
    assert d2.json()["pushed"] is True


def test_sos_single_event_and_resolve(client, db, push, make_event):
    eid = make_event(members=("dimas", "sinta"))["id"]
    other = make_event(organizer="budi", members=("dimas",))["id"]
    res = client.post("/sos", json={"lat": 35.71, "lng": 139.79, "eventId": eid}, headers=auth("dimas"))
    assert res.json()["sentTo"] == [eid]
    assert not db.docs(f"events/{other}/sosAlerts")
    alert_id = res.json()["alerts"][0]["alertId"]

    # anggota biasa (bukan pengirim) tidak boleh menandai aman
    bad = client.post(f"/events/{eid}/sos/{alert_id}/resolve", headers=auth("sinta"))
    assert bad.status_code == 403
    ok = client.post(f"/events/{eid}/sos/{alert_id}/resolve", headers=auth("rani"))
    assert ok.status_code == 200 and ok.json()["status"] == "resolved" and ok.json()["resolvedBy"] == "rani"
    msgs = [m for m in db.docs(f"events/{eid}/messages").values() if m.get("systemCode") == "sos_resolved"]
    assert msgs and msgs[0]["systemParams"]["name"] == "Dimas"
    assert push.sent[-1]["data"]["action"] == "resolved"
    # idempoten
    again = client.post(f"/events/{eid}/sos/{alert_id}/resolve", headers=auth("dimas"))
    assert again.status_code == 200 and len([m for m in db.docs(f"events/{eid}/messages").values()
                                             if m.get("systemCode") == "sos_resolved"]) == 1
    assert client.post(f"/events/{eid}/sos/nope/resolve", headers=auth("rani")).json()["detail"]["code"] == "SOS_NOT_FOUND"


def test_remind_not_returned(client, db, push, make_event):
    eid = make_event(members=("dimas", "sinta"))["id"]
    sid = client.post(f"/events/{eid}/freetime", json={"durationMinutes": 60, "meetingPoint": {"name": "Kaminarimon", "lat": 35.71, "lng": 139.79}},
                      headers=auth("rani")).json()["id"]
    db.document(f"events/{eid}/freeTimeSessions/{sid}/checkins/dimas").set({"status": "returned"})
    assert client.post(f"/events/{eid}/freetime/{sid}/remind", headers=auth("dimas")).status_code == 403
    res = client.post(f"/events/{eid}/freetime/{sid}/remind", headers=auth("rani"))
    assert res.json() == {"pushed": True, "notReturnedCount": 1, "memberCount": 2}
    assert push.sent[-1]["data"] == {"type": "freetime", "action": "remind", "sessionId": sid, "eventId": eid}
    again = client.post(f"/events/{eid}/freetime/{sid}/remind", headers=auth("rani"))
    assert again.status_code == 429


def test_meeting_point_photo_and_note(client, db, push, make_event):
    eid = make_event(members=("dimas",))["id"]
    photo = "https://res.cloudinary.com/demo/image/upload/v1/kaminarimon.jpg"
    body = {"durationMinutes": 60, "meetingPoint": {"name": "Kaminarimon", "lat": 35.711, "lng": 139.796},
            "meetingPhotoUrl": photo, "meetingNote": "  Depan lampion merah  "}
    s = client.post(f"/events/{eid}/freetime", json=body, headers=auth("rani")).json()
    assert s["meetingPhotoUrl"] == photo and s["meetingNote"] == "Depan lampion merah"
    session = db.docs(f"events/{eid}/freeTimeSessions")[s["id"]]
    first = db.docs(f"events/{eid}/messages")[session["meetingMessageId"]]
    assert first["type"] == "photo" and first["meetingPoint"] and first["imageUrl"] == photo
    assert first["text"] == "Depan lampion merah"

    url = f"/events/{eid}/freetime/{s['id']}/meeting"
    assert client.put(url, json={"note": "x"}, headers=auth("dimas")).status_code == 403
    assert client.put(url, json={"photoUrl": "https://evil.example/x.jpg"}, headers=auth("rani")).status_code == 422

    # hapus foto, catatan tetap: pesan lama dihapus, pesan teks baru dikirim
    res = client.put(url, json={"note": "Depan lampion merah"}, headers=auth("rani"))
    assert res.status_code == 200 and res.json()["meetingPhotoUrl"] is None
    msgs = db.docs(f"events/{eid}/messages")
    assert msgs[session["meetingMessageId"]]["deleted"] is True
    new_id = db.docs(f"events/{eid}/freeTimeSessions")[s["id"]]["meetingMessageId"]
    assert msgs[new_id]["type"] == "text" and push.sent[-1]["data"]["messageId"] == new_id

    # hapus semua: tidak ada pesan baru
    res = client.put(url, json={}, headers=auth("rani"))
    assert res.json()["meetingNote"] is None
    assert db.docs(f"events/{eid}/freeTimeSessions")[s["id"]]["meetingMessageId"] is None
    assert db.docs(f"events/{eid}/messages")[new_id]["deleted"] is True
