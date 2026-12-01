from datetime import timedelta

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
