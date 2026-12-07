import hashlib

from app.services.agora import agora_uid_for
from tests.conftest import auth


def test_voice_token(client, db, set_env, make_event):
    eid = make_event(members=("dimas",))["id"]
    body = {"eventId": eid}
    assert client.post("/voice/token", json=body, headers=auth("dimas")).json()["detail"]["code"] == "LIVE_VOICE_NOT_CONFIGURED"

    set_env(AGORA_APP_ID="a" * 32, AGORA_APP_CERTIFICATE="b" * 32)
    res = client.post("/voice/token", json=body, headers=auth("dimas"))
    assert res.status_code == 200, res.text
    t = res.json()
    assert t["channel"] == f"event_{eid}" and t["uid"] == agora_uid_for("dimas") and t["token"]
    assert db.docs(f"events/{eid}/members")["dimas"]["agoraUid"] == t["uid"]
    assert client.post("/voice/token", json=body, headers=auth("stranger")).status_code == 403

    set_env(FEATURE_LIVE_VOICE="false")
    assert client.post("/voice/token", json=body, headers=auth("dimas")).json()["detail"]["code"] == "LIVE_VOICE_DISABLED"


def test_agora_uid_is_stable_positive_int():
    assert agora_uid_for("x") == agora_uid_for("x")
    assert 0 < agora_uid_for("y") < 2**31


def test_upload_signature(client, set_env, now, make_event):
    eid = make_event(members=("dimas",))["id"]
    assert client.post("/uploads/signature", json={"kind": "avatar"}, headers=auth("dimas")).status_code == 503

    set_env(CLOUDINARY_CLOUD_NAME="demo", CLOUDINARY_API_KEY="123", CLOUDINARY_API_SECRET="secret")
    res = client.post("/uploads/signature", json={"kind": "voice", "eventId": eid}, headers=auth("dimas"))
    assert res.status_code == 200, res.text
    s = res.json()
    assert s["uploadUrl"] == "https://api.cloudinary.com/v1_1/demo/video/upload"
    assert s["folder"] == f"smart-travel/events/{eid}/voices"
    expected = hashlib.sha1(
        f"allowed_formats={s['allowedFormats']}&folder={s['folder']}&timestamp={s['timestamp']}secret".encode()
    ).hexdigest()
    assert s["signature"] == expected and s["timestamp"] == int(now.value.timestamp())
    # .m4a dari MediaRecorder dideteksi Cloudinary sebagai "mp4"
    assert "mp4" in s["allowedFormats"].split(",") and "aac" in s["allowedFormats"].split(",")

    assert client.post("/uploads/signature", json={"kind": "photo"}, headers=auth("dimas")).json()["detail"]["code"] == "EVENT_ID_REQUIRED"
    assert client.post("/uploads/signature", json={"kind": "photo", "eventId": eid}, headers=auth("x")).status_code == 403
    frame = client.post("/uploads/signature", json={"kind": "frame", "eventId": eid}, headers=auth("rani"))
    assert frame.status_code == 200, frame.text
    assert frame.json()["folder"] == f"smart-travel/events/{eid}/frames" and frame.json()["allowedFormats"] == "png,webp"
    assert client.post("/uploads/signature", json={"kind": "frame", "eventId": eid}, headers=auth("dimas")).status_code == 403
    avatar = client.post("/uploads/signature", json={"kind": "avatar"}, headers=auth("dimas")).json()
    assert avatar["folder"] == "smart-travel/users/dimas" and avatar["resourceType"] == "image"
