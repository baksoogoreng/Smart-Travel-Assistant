from datetime import datetime, timedelta, timezone

from tests.conftest import auth


def test_create_event(client, db, make_event):
    event = make_event()
    assert event["role"] == "organizer"
    assert event["status"] == "ongoing"
    assert len(event["inviteCode"]) == 6
    # 1 Des 00.00 Tokyo = 30 Nov 15.00 UTC; 5 Des 23.59.59 Tokyo = 5 Des 14.59.59 UTC
    assert event["startAt"].startswith("2026-11-30T15:00:00")
    assert event["endAt"].startswith("2026-12-05T14:59:59")

    eid = event["id"]
    assert db.docs(f"events/{eid}/members") == {"rani": db.docs(f"events/{eid}/members")["rani"]}
    assert db.docs(f"events/{eid}/members")["rani"]["role"] == "organizer"
    assert db.document("users/rani/private/profile").get().to_dict()["eventIds"] == [eid]
    assert db.document(f"inviteCodes/{event['inviteCode']}").get().to_dict()["eventId"] == eid


def test_create_event_validation(client):
    base = {"name": "X", "destination": "Y", "timezone": "Asia/Tokyo", "startDate": "2026-12-01", "endDate": "2026-12-05"}
    cases = [
        ({"timezone": "Mars/Base"}, "INVALID_TIMEZONE"),
        ({"endDate": "2026-11-30"}, "INVALID_DATE_RANGE"),
        ({"startDate": "01-12-2026"}, "INVALID_DATE"),
        ({"startDate": "2026-11-01", "endDate": "2026-11-02"}, "EVENT_ALREADY_ENDED"),
        ({"endDate": "2027-03-01"}, "EVENT_TOO_LONG"),
    ]
    for override, code in cases:
        res = client.post("/events", json={**base, **override}, headers=auth("rani"))
        assert res.status_code == 422, override
        assert res.json()["detail"]["code"] == code


def test_join_event(client, db, make_event):
    event = make_event()
    db.document("users/dimas").set({"name": "Dimas"})
    code = event["inviteCode"].lower()[:3] + "-" + event["inviteCode"][3:]  # normalisasi
    res = client.post("/events/join", json={"code": code}, headers=auth("dimas"))
    assert res.status_code == 200
    assert res.json()["alreadyMember"] is False
    assert res.json()["event"]["role"] == "member"

    eid = event["id"]
    assert db.docs(f"events/{eid}/members")["dimas"]["role"] == "member"
    msgs = list(db.docs(f"events/{eid}/messages").values())
    assert msgs[0]["systemCode"] == "member_joined" and msgs[0]["systemParams"] == {"name": "Dimas"}

    again = client.post("/events/join", json={"code": event["inviteCode"]}, headers=auth("dimas"))
    assert again.json()["alreadyMember"] is True
    assert len(db.docs(f"events/{eid}/messages")) == 1


def test_join_errors(client, now, make_event):
    assert client.post("/events/join", json={"code": "ZZZZZZ"}, headers=auth("x")).json()["detail"]["code"] == "INVITE_NOT_FOUND"
    event = make_event()
    now.value += timedelta(days=10)
    res = client.post("/events/join", json={"code": event["inviteCode"]}, headers=auth("late"))
    assert res.status_code == 410
    assert res.json()["detail"]["code"] == "EVENT_ARCHIVED"


def test_extend_event(client, db, push, now, make_event):
    event = make_event(members=("dimas",))
    eid = event["id"]
    assert client.post(f"/events/{eid}/extend", json={"endDate": "2026-12-06"}, headers=auth("dimas")).status_code == 403
    assert client.post(f"/events/{eid}/extend", json={"endDate": "2026-12-04"}, headers=auth("rani")).json()["detail"]["code"] == "INVALID_END_DATE"

    res = client.post(f"/events/{eid}/extend", json={"endDate": "2026-12-06"}, headers=auth("rani"))
    assert res.status_code == 200
    assert res.json()["endAt"].startswith("2026-12-06T14:59:59")
    assert push.sent[-1]["data"]["change"] == "extended"
    assert any(m["systemCode"] == "event_extended" for m in db.docs(f"events/{eid}/messages").values())

    now.value += timedelta(days=10)
    assert client.post(f"/events/{eid}/extend", json={"endDate": "2026-12-20"}, headers=auth("rani")).status_code == 409


def test_end_event(client, db, push, make_event):
    event = make_event(members=("dimas",))
    eid = event["id"]
    db.document(f"events/{eid}/locations/dimas").set({"lat": 1, "lng": 2})
    db.document(f"events/{eid}/freeTimeSessions/s1").set({"active": True, "endAt": event["endAt"]})

    res = client.post(f"/events/{eid}/end", headers=auth("rani"))
    assert res.status_code == 200
    assert res.json()["status"] == "archived" and res.json()["endedEarly"] is True
    assert db.docs(f"events/{eid}/locations") == {}
    assert db.docs(f"events/{eid}/freeTimeSessions")["s1"]["active"] is False
    assert push.sent[-1]["data"]["change"] == "ended" and push.sent[-1]["high"]
    assert client.post(f"/events/{eid}/end", headers=auth("rani")).json()["detail"]["code"] == "EVENT_ARCHIVED"


def test_delete_event(client, db, push, make_event):
    event = make_event(members=("dimas",))
    eid = event["id"]
    assert client.delete(f"/events/{eid}", headers=auth("dimas")).status_code == 403
    assert client.delete(f"/events/{eid}", headers=auth("rani")).status_code == 204
    assert not any(p.startswith(f"events/{eid}") for p in db.store)
    assert not db.document(f"inviteCodes/{event['inviteCode']}").get().exists
    assert db.document("users/dimas/private/profile").get().to_dict()["eventIds"] == []
    assert push.sent[-1]["data"] == {"type": "event", "change": "deleted", "eventId": eid}


def test_leave_and_kick(client, db, make_event):
    event = make_event(members=("dimas", "budi"))
    eid = event["id"]
    assert client.delete(f"/events/{eid}/members/rani", headers=auth("rani")).json()["detail"]["code"] == "ORGANIZER_CANNOT_LEAVE"
    assert client.delete(f"/events/{eid}/members/budi", headers=auth("dimas")).status_code == 403

    assert client.delete(f"/events/{eid}/members/dimas", headers=auth("dimas")).status_code == 204
    assert client.delete(f"/events/{eid}/members/budi", headers=auth("rani")).status_code == 204
    assert set(db.docs(f"events/{eid}/members")) == {"rani"}
    assert db.document("users/budi/private/profile").get().to_dict()["eventIds"] == []
    codes = [m["systemCode"] for m in db.docs(f"events/{eid}/messages").values()]
    assert "member_left" in codes and "member_removed" in codes
    assert client.delete(f"/events/{eid}/members/ghost", headers=auth("rani")).json()["detail"]["code"] == "MEMBER_NOT_FOUND"


def test_change_dates(client, db, push, now, make_event):
    event = make_event(members=("dimas",))
    eid = event["id"]
    db.document(f"events/{eid}/itinerary/a").set({"title": "Skytree", "startTime": datetime(2026, 12, 4, 1, 0, tzinfo=timezone.utc)})
    db.document(f"events/{eid}/itinerary/b").set({"title": "Ameyoko", "startTime": datetime(2026, 12, 5, 10, 0, tzinfo=timezone.utc)})
    url = f"/events/{eid}/dates"
    assert client.put(url, json={"startDate": "2026-12-01", "endDate": "2026-12-04"}, headers=auth("dimas")).status_code == 403
    # Event sudah berjalan: tanggal mulai terkunci
    assert client.put(url, json={"startDate": "2026-12-02", "endDate": "2026-12-05"},
                      headers=auth("rani")).json()["detail"]["code"] == "START_LOCKED"
    # tanggal selesai yang sudah lewat ditolak
    assert client.put(url, json={"startDate": "2026-12-01", "endDate": "2026-12-01"},
                      headers=auth("rani")).json()["detail"]["code"] == "INVALID_END_DATE"

    # dipersingkat: item 5 Des jadi di luar tanggal (tidak dihapus server)
    res = client.put(url, json={"startDate": "2026-12-01", "endDate": "2026-12-04"}, headers=auth("rani"))
    assert res.status_code == 200
    assert res.json()["endAt"].startswith("2026-12-04T14:59:59")
    assert res.json()["outOfRangeItems"] == 1
    assert "b" in db.docs(f"events/{eid}/itinerary")
    assert push.sent[-1]["data"]["change"] == "dates"
    assert any(m["systemCode"] == "event_dates_changed" for m in db.docs(f"events/{eid}/messages").values())


def test_change_dates_upcoming_can_move_start(client, make_event):
    event = make_event(startDate="2026-12-10", endDate="2026-12-12")
    res = client.put(f"/events/{event['id']}/dates", json={"startDate": "2026-12-14", "endDate": "2026-12-16"},
                     headers=auth("rani"))
    assert res.status_code == 200
    assert res.json()["startAt"].startswith("2026-12-13T15:00:00")
    assert res.json()["status"] == "upcoming"


def test_co_organizer_and_navigation(client, db, push, make_event):
    event = make_event(members=("dimas", "ayu"))
    eid = event["id"]
    role = lambda uid: f"/events/{eid}/members/{uid}/role"  # noqa: E731
    nav = f"/events/{eid}/nav-organizer"

    assert client.put(role("ayu"), json={"role": "organizer"}, headers=auth("dimas")).status_code == 403
    assert client.put(role("rani"), json={"role": "member"}, headers=auth("rani")).json()["detail"]["code"] == "INVALID_TARGET"
    # navigasi hanya ke organizer
    assert client.put(nav, json={"uid": "dimas"}, headers=auth("rani")).json()["detail"]["code"] == "NOT_AN_ORGANIZER"

    # dimas jadi co-organizer: navigasi tetap ke organizer utama
    res = client.put(role("dimas"), json={"role": "organizer"}, headers=auth("rani"))
    assert res.status_code == 200
    assert res.json()["organizerId"] == "rani" and res.json()["navOrganizerId"] is None
    assert db.document(f"events/{eid}/members/dimas").get().to_dict()["role"] == "organizer"
    assert push.sent[-1]["data"]["change"] == "organizer"

    # co-organizer tidak bisa mengatur peran/navigasi
    assert client.put(nav, json={"uid": "dimas"}, headers=auth("dimas")).json()["detail"]["code"] == "MAIN_ORGANIZER_ONLY"

    # organizer utama mengarahkan navigasi ke dimas
    res = client.put(nav, json={"uid": "dimas"}, headers=auth("rani"))
    assert res.json()["navOrganizerId"] == "dimas"
    assert push.sent[-1]["data"]["change"] == "nav_organizer"
    assert any(m["systemCode"] == "nav_organizer_changed" for m in db.docs(f"events/{eid}/messages").values())

    # dimas dikembalikan jadi member → navigasi kembali ke organizer utama
    res = client.put(role("dimas"), json={"role": "member"}, headers=auth("rani"))
    assert res.json()["navOrganizerId"] is None
    assert db.document(f"events/{eid}/members/dimas").get().to_dict()["role"] == "member"


def test_custom_frames(client, db, make_event):
    eid = make_event(members=("dimas",))["id"]
    body = {"name": "Tokyo", "imageUrl": "https://res.cloudinary.com/demo/image/upload/v1/f.png"}
    assert client.post(f"/events/{eid}/frames", json=body, headers=auth("dimas")).status_code == 403
    assert client.post(f"/events/{eid}/frames", json={**body, "imageUrl": "https://x.com/f.png"}, headers=auth("rani")).status_code == 422
    res = client.post(f"/events/{eid}/frames", json=body, headers=auth("rani"))
    assert res.status_code == 201
    fid = res.json()["id"]
    assert db.docs(f"events/{eid}/frames")[fid]["createdBy"] == "rani"
    assert client.delete(f"/events/{eid}/frames/{fid}", headers=auth("rani")).status_code == 204
    assert fid not in db.docs(f"events/{eid}/frames")
