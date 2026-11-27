from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def test_health():
    res = client.get("/health")
    assert res.status_code == 200
    assert res.json() == {"status": "ok"}


def test_protected_endpoint_requires_token():
    res = client.get("/weather", params={"lat": 0, "lng": 0})
    assert res.status_code == 401
