from datetime import timedelta

from tests.conftest import auth


def test_profile_and_unique_username(client, db, make_event):
    eid = make_event(members=("dimas",))["id"]
    res = client.put("/users/me", json={"name": "Dimas", "username": "@Dimas.K", "phone": "+62 812-3456", "language": "en"},
                     headers=auth("dimas"))
    assert res.status_code == 200, res.text
    out = res.json()
    assert out["username"] == "dimas.k" and out["phone"] == "+628123456" and out["language"] == "en"
    assert db.document("usernames/dimas.k").get().to_dict()["uid"] == "dimas"
    # nomor HP disalin ke keanggotaan Event
    assert db.document(f"events/{eid}/members/dimas").get().to_dict()["phone"] == "+628123456"

    taken = client.put("/users/me", json={"name": "Budi", "username": "dimas.k"}, headers=auth("budi"))
    assert taken.status_code == 409 and taken.json()["detail"]["code"] == "USERNAME_TAKEN"
    invalid = client.put("/users/me", json={"name": "Budi", "username": "a b"}, headers=auth("budi"))
    assert invalid.json()["detail"]["code"] == "USERNAME_INVALID"

    # ganti username melepas yang lama
    client.put("/users/me", json={"name": "Dimas", "username": "dimas"}, headers=auth("dimas"))
    assert not db.document("usernames/dimas.k").get().exists
    assert client.get("/users/me", headers=auth("dimas")).json()["username"] == "dimas"


def test_username_available_without_auth(client, db):
    db.document("usernames/rani").set({"uid": "rani"})
    assert client.get("/users/username-available?username=Rani").json() == {"username": "rani", "valid": True, "available": False}
    assert client.get("/users/username-available?username=budi_99").json()["available"] is True
    assert client.get("/users/username-available?username=x").json()["valid"] is False


def test_join_copies_phone(client, db, make_event):
    db.document("users/sinta/private/profile").set({"phone": "+819012"})
    eid = make_event(members=("sinta",))["id"]
    assert db.document(f"events/{eid}/members/sinta").get().to_dict()["phone"] == "+819012"


def test_leaderboard(client, db, now, make_event):
    eid = make_event(members=("dimas", "sinta"))["id"]
    today = now.value  # 14.00 Tokyo, 2 Des
    db.document("activities/a1").set({"uid": "dimas", "eventId": eid, "startAt": today - timedelta(hours=3), "steps": 6000, "distanceM": 4000})
    db.document("activities/a2").set({"uid": "dimas", "eventId": eid, "startAt": today - timedelta(hours=1), "steps": 4248, "distanceM": 3600})
    db.document("activities/a3").set({"uid": "sinta", "eventId": eid, "startAt": today, "steps": 12000, "distanceM": 9000})
    db.document("activities/old").set({"uid": "rani", "eventId": eid, "startAt": today - timedelta(days=1), "steps": 99999})
    db.document("activities/other").set({"uid": "rani", "eventId": "x", "startAt": today, "steps": 99999})

    res = client.get(f"/events/{eid}/leaderboard", headers=auth("dimas"))
    out = res.json()
    assert out["date"] == "2026-12-02"
    assert [(e["uid"], e["steps"], e["rank"]) for e in out["entries"]] == [("sinta", 12000, 1), ("dimas", 10248, 2), ("rani", 0, 3)]
    assert out["me"]["rank"] == 2
    assert client.get(f"/events/{eid}/leaderboard?date=2026-12-01", headers=auth("dimas")).json()["entries"][0]["uid"] == "rani"
    assert client.get(f"/events/{eid}/leaderboard", headers=auth("stranger")).status_code == 403
