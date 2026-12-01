import httpx

from tests.conftest import auth

OVERPASS = {
    "elements": [
        {"type": "node", "id": 1, "lat": 35.7115, "lon": 139.7966,
         "tags": {"name": "浅草寺", "name:en": "Senso-ji", "tourism": "attraction"}},
        {"type": "way", "id": 2, "center": {"lat": 35.7105, "lon": 139.7960},
         "tags": {"name": "Asakusa Menchi", "amenity": "restaurant", "cuisine": "japanese"}},
        {"type": "node", "id": 3, "lat": 35.70, "lon": 139.70, "tags": {"amenity": "cafe"}},  # tanpa nama
    ]
}


def test_nearby_places(client, http_routes, http_calls):
    http_routes["overpass-api.de"] = lambda r: httpx.Response(200, json=OVERPASS)
    params = {"lat": 35.7106, "lng": 139.7965, "lang": "en"}
    res = client.get("/places/nearby", params=params, headers=auth("u"))
    assert res.status_code == 200
    places = res.json()
    assert [p["id"] for p in places] == ["osm:way/2", "osm:node/1"]  # urut jarak, yang tanpa nama dibuang
    assert places[1]["name"] == "Senso-ji" and places[1]["originalName"] == "浅草寺"
    assert places[1]["category"] == "attraction" and places[0]["cuisine"] == "japanese"

    client.get("/places/nearby", params=params, headers=auth("u"))
    assert len(http_calls) == 1  # hit cache


def test_nearby_places_falls_back_to_next_server(client, http_routes, http_calls):
    http_routes["overpass-api.de"] = lambda r: httpx.Response(502)
    http_routes["maps.mail.ru"] = lambda r: httpx.Response(200, json=OVERPASS)
    res = client.get("/places/nearby", params={"lat": 35.7106, "lng": 139.7965}, headers=auth("u"))
    assert res.status_code == 200 and len(res.json()) == 2
    assert [c.url.host for c in http_calls] == ["overpass-api.de", "maps.mail.ru"]
    # server yang berhasil dicoba duluan berikutnya
    client.get("/places/nearby", params={"lat": 1.5, "lng": 2.5}, headers=auth("u"))
    assert http_calls[2].url.host == "maps.mail.ru"


def test_nearby_places_error(client, http_routes):
    for host in ("overpass-api.de", "maps.mail.ru", "overpass.kumi.systems"):
        http_routes[host] = lambda r: httpx.Response(504)
    res = client.get("/places/nearby", params={"lat": 1, "lng": 2}, headers=auth("u"))
    assert res.status_code == 502 and res.json()["detail"]["code"] == "PLACES_UNAVAILABLE"


def test_weather(client, http_routes):
    http_routes["api.open-meteo.com"] = lambda r: httpx.Response(200, json={
        "timezone": "Asia/Tokyo",
        "current": {"time": "2026-12-02T14:00", "temperature_2m": 12.5, "apparent_temperature": 11,
                    "relative_humidity_2m": 60, "precipitation": 0.4, "weather_code": 61,
                    "wind_speed_10m": 9, "is_day": 1},
        "hourly": {"time": ["2026-12-02T14:00", "2026-12-02T15:00"], "temperature_2m": [12.5, 12],
                   "precipitation_probability": [80, 70], "weather_code": [61, 3]},
    })
    body = client.get("/weather", params={"lat": 35.7, "lng": 139.8}, headers=auth("u")).json()
    assert body["current"]["condition"] == "rain"
    assert body["recommendation"] == "indoor"
    assert [h["condition"] for h in body["hourly"]] == ["rain", "cloudy"]


def test_route_and_fallback(client, http_routes):
    http_routes["routing.openstreetmap.de"] = lambda r: httpx.Response(200, json={
        "code": "Ok", "routes": [{"distance": 812.4, "duration": 640.2, "geometry": "abc"}]})
    params = {"fromLat": 35.71, "fromLng": 139.79, "toLat": 35.711, "toLng": 139.796}
    ok = client.get("/route", params=params, headers=auth("u")).json()
    assert ok == {"distanceM": 812, "durationS": 640, "polyline": "abc", "approximate": False}

    http_routes["routing.openstreetmap.de"] = lambda r: httpx.Response(503)
    params["toLat"] = 35.72
    fb = client.get("/route", params=params, headers=auth("u")).json()
    assert fb["approximate"] is True and fb["distanceM"] > 0 and fb["polyline"]


def test_geocode(client, http_routes):
    def nominatim(r: httpx.Request) -> httpx.Response:
        if r.url.path == "/search":
            return httpx.Response(200, json=[{"name": "Kaminarimon", "display_name": "Kaminarimon, Taito, Tokyo",
                                              "lat": "35.7111", "lon": "139.7963", "category": "tourism", "type": "attraction"}])
        return httpx.Response(200, json={"display_name": "Taito, Tokyo, Japan",
                                         "address": {"city": "Taito", "state": "Tokyo", "country": "Japan", "country_code": "jp"}})

    http_routes["nominatim.openstreetmap.org"] = nominatim
    found = client.get("/geocode/search", params={"q": "kaminarimon"}, headers=auth("u")).json()
    assert found[0]["lat"] == 35.7111 and found[0]["name"] == "Kaminarimon"
    rev = client.get("/geocode/reverse", params={"lat": 35.71, "lng": 139.79}, headers=auth("u")).json()
    assert rev["countryCode"] == "JP" and rev["flag"] == "🇯🇵" and rev["city"] == "Taito"
    assert rev["emergency"]["police"] == "110" and rev["emergency"]["ambulance"] == "119"


def test_emergency_default_112():
    from app.services.emergency import emergency_numbers
    assert emergency_numbers("ZZ") == {"countryCode": "ZZ", "police": "112", "ambulance": "112", "fire": "112",
                                       "general": "112", "known": False}
    assert emergency_numbers("de")["known"] is True and emergency_numbers("ID")["ambulance"] == "118"


def test_nearby_places_wikipedia_fallback(client, http_routes):
    for host in ("overpass-api.de", "maps.mail.ru", "overpass.kumi.systems"):
        http_routes[host] = lambda r: httpx.Response(504)
    http_routes["en.wikipedia.org"] = lambda r: httpx.Response(200, json={"query": {"pages": {
        "1": {"pageid": 871044, "title": "Sensō-ji", "description": "Buddhist temple in Tokyo",
              "coordinates": [{"lat": 35.7147, "lon": 139.7967}], "thumbnail": {"source": "https://up/sensoji.jpg"}},
        "2": {"pageid": 242250, "title": "Asakusa", "description": "District of Tokyo, Japan",
              "coordinates": [{"lat": 35.7144, "lon": 139.7966}]},
        "3": {"pageid": 5, "title": "Tokyo National Museum", "description": "Art museum",
              "coordinates": [{"lat": 35.7188, "lon": 139.7765}]},
    }}})
    res = client.get("/places/nearby", params={"lat": 35.7148, "lng": 139.7967, "lang": "en"}, headers=auth("u"))
    places = res.json()
    assert res.status_code == 200
    assert [p["id"] for p in places] == ["wiki:en:871044", "wiki:en:5"]  # distrik dibuang
    assert places[0]["photoUrl"] == "https://up/sensoji.jpg" and places[0]["source"] == "wikipedia"
    assert places[1]["category"] == "museum"
    # kategori makanan tidak punya cadangan → tetap 502
    food = client.get("/places/nearby", params={"lat": 35.7148, "lng": 139.7967, "category": "food"}, headers=auth("u"))
    assert food.status_code == 502
