from fastapi.testclient import TestClient

from app.main import app


def test_health_reports_integrations():
    res = TestClient(app).get("/health")
    assert res.status_code == 200
    body = res.json()
    assert body["status"] == "ok"
    assert body["integrations"] == {"firebase": False, "gemini": False, "agora": False, "cloudinary": False}


def test_protected_endpoint_requires_token():
    res = TestClient(app).get("/weather", params={"lat": 0, "lng": 0})
    assert res.status_code == 401
    assert res.json()["detail"]["code"] == "UNAUTHENTICATED"


def test_firebase_not_configured_returns_503():
    res = TestClient(app).get("/weather", params={"lat": 0, "lng": 0}, headers={"Authorization": "Bearer x"})
    assert res.status_code == 503
    assert res.json()["detail"]["code"] == "FIREBASE_NOT_CONFIGURED"
