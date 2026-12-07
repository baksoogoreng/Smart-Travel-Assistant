from datetime import timedelta

import httpx

from tests.conftest import auth
from tests.test_external import OVERPASS

WEATHER = {"current": {"weather_code": 0, "temperature_2m": 18, "is_day": 1},
           "hourly": {"time": [], "temperature_2m": [], "precipitation_probability": [], "weather_code": []}}


def _mock_world(http_routes):
    http_routes["overpass-api.de"] = lambda r: httpx.Response(200, json=OVERPASS)
    http_routes["api.open-meteo.com"] = lambda r: httpx.Response(200, json=WEATHER)


def test_recommend_drops_hallucinated_places(client, db, gemini, http_routes, make_event):
    _mock_world(http_routes)
    eid = make_event(members=("dimas",))["id"]
    gemini.responder = lambda prompt, schema: {
        "summary": "Mulai dari Senso-ji.",
        "recommendations": [
            {"placeId": "osm:node/1", "reason": "Ikonik", "estMinutes": 30, "indoor": False},
            {"placeId": "osm:node/999", "reason": "Tidak ada", "estMinutes": 20, "indoor": True},
            {"placeId": "osm:node/1", "reason": "Duplikat", "estMinutes": 10, "indoor": False},
        ],
    }
    body = {"eventId": eid, "lat": 35.7106, "lng": 139.7965, "query": "90 menit mau ke mana?", "minutesAvailable": 90}
    res = client.post("/ai/recommend", json=body, headers=auth("dimas"))
    assert res.status_code == 200, res.text
    out = res.json()
    assert [r["placeId"] for r in out["recommendations"]] == ["osm:node/1"]
    assert out["recommendations"][0]["name"] == "浅草寺" and out["weatherCondition"] == "clear"
    prompt = gemini.calls[0][1]
    assert "osm:node/1" in prompt and "Bahasa Indonesia" in prompt


def test_recommend_uses_active_free_time(client, db, gemini, http_routes, now, make_event):
    _mock_world(http_routes)
    eid = make_event()["id"]
    db.document(f"events/{eid}/freeTimeSessions/s").set({"active": True, "endAt": now.value + timedelta(minutes=42)})
    gemini.responder = lambda p, s: {"summary": "ok", "recommendations": []}
    res = client.post("/ai/recommend", json={"eventId": eid, "lat": 35.71, "lng": 139.79, "query": "x"}, headers=auth("rani"))
    assert res.json()["minutesAvailable"] == 42


def test_recommend_requires_membership_and_ai(client, gemini, http_routes, make_event):
    _mock_world(http_routes)
    eid = make_event()["id"]
    body = {"eventId": eid, "lat": 35.71, "lng": 139.79, "query": "x"}
    assert client.post("/ai/recommend", json=body, headers=auth("stranger")).json()["detail"]["code"] == "NOT_A_MEMBER"
    gemini.available = False
    res = client.post("/ai/recommend", json=body, headers=auth("rani"))
    assert res.status_code == 503 and res.json()["detail"]["code"] == "AI_NOT_CONFIGURED"


def test_place_insight_cached(client, gemini, http_routes):
    http_routes["nominatim.openstreetmap.org"] = lambda r: httpx.Response(200, json={"address": {"city": "Taito", "country": "Japan"}})
    gemini.responder = lambda p, s: {"summary": "s", "history": "h", "funFacts": ["f"], "mustTry": ["ningyo-yaki"],
                                     "mustBuy": ["kipas"], "tips": ["datang pagi"], "confidence": "sure"}
    body = {"name": "Nakamise Street", "lat": 35.7113, "lng": 139.7964, "lang": "en"}
    first = client.post("/ai/place-insight", json=body, headers=auth("u")).json()
    assert first["mustTry"] == ["ningyo-yaki"] and first["confidence"] == "medium"
    assert "Taito, Japan" in gemini.calls[0][1] and "English" in gemini.calls[0][1]
    client.post("/ai/place-insight", json=body, headers=auth("u"))
    assert len(gemini.calls) == 1


def test_ai_rate_limit(client, gemini, http_routes, set_env):
    http_routes["nominatim.openstreetmap.org"] = lambda r: httpx.Response(200, json={})
    gemini.responder = lambda p, s: {"summary": "s", "history": "h", "funFacts": [], "mustTry": [],
                                     "mustBuy": [], "tips": [], "confidence": "low"}
    codes = [
        client.post("/ai/place-insight", json={"name": f"P{i}", "lat": 1, "lng": 2}, headers=auth("spammer")).status_code
        for i in range(11)
    ]
    assert codes[:10] == [200] * 10 and codes[10] == 429


def test_ai_rate_limit_follows_settings(client, gemini, http_routes, set_env):
    set_env(AI_RATE_LIMIT_PER_MINUTE=2)
    http_routes["nominatim.openstreetmap.org"] = lambda r: httpx.Response(200, json={})
    gemini.responder = lambda p, s: {"summary": "s", "history": "h", "funFacts": [], "mustTry": [],
                                     "mustBuy": [], "tips": [], "confidence": "low"}
    codes = [client.post("/ai/place-insight", json={"name": f"Q{i}", "lat": 1, "lng": 2}, headers=auth("u2")).status_code
             for i in range(3)]
    assert codes == [200, 200, 429]


def test_clean_text_keeps_inter_friendly_plain_text():
    from app.services.gemini import clean_text
    assert clean_text("**𝐒𝐞𝐧𝐬𝐨-𝐣𝐢** wajib dikunjungi 🏯✨") == "Senso-ji wajib dikunjungi"
    assert clean_text("## Tips\nBawa `uang tunai`") == "Tips\nBawa uang tunai"
