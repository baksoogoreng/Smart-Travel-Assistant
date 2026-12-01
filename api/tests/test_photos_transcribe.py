import httpx

from tests.conftest import auth

OVERPASS_WITH_WIKI = {
    "elements": [
        {"type": "node", "id": 1, "lat": 35.7115, "lon": 139.7966,
         "tags": {"name": "浅草寺", "tourism": "attraction", "wikidata": "Q1"}},
        {"type": "node", "id": 2, "lat": 35.7110, "lon": 139.7960,
         "tags": {"name": "Kaminarimon", "historic": "monument", "wikimedia_commons": "File:Kaminarimon gate.jpg"}},
        {"type": "node", "id": 3, "lat": 35.7105, "lon": 139.7962,
         "tags": {"name": "Menchi", "amenity": "restaurant", "wikidata": "Q3"}},
    ]
}


def test_places_get_wikimedia_photos(client, http_routes, http_calls):
    http_routes["overpass-api.de"] = lambda r: httpx.Response(200, json=OVERPASS_WITH_WIKI)
    http_routes["www.wikidata.org"] = lambda r: httpx.Response(200, json={"entities": {
        "Q1": {"claims": {"P18": [{"mainsnak": {"datavalue": {"value": "Sensoji 2012.JPG"}}}]}},
        "Q3": {"claims": {}},
    }})
    res = client.get("/places/nearby", params={"lat": 35.7106, "lng": 139.7965}, headers=auth("u"))
    by_name = {p["originalName"]: p for p in res.json()}
    assert by_name["浅草寺"]["photoUrl"] == "https://commons.wikimedia.org/wiki/Special:FilePath/Sensoji_2012.JPG?width=640"
    assert by_name["Kaminarimon"]["photoUrl"].endswith("Kaminarimon_gate.jpg?width=640")
    assert by_name["Menchi"]["photoUrl"] is None
    wikidata_calls = [c for c in http_calls if c.url.host == "www.wikidata.org"]
    assert len(wikidata_calls) == 1 and sorted(wikidata_calls[0].url.params["ids"].split("|")) == ["Q1", "Q3"]


def test_places_without_photo_service(client, http_routes):
    http_routes["overpass-api.de"] = lambda r: httpx.Response(200, json=OVERPASS_WITH_WIKI)
    http_routes["www.wikidata.org"] = lambda r: httpx.Response(500)
    res = client.get("/places/nearby", params={"lat": 35.7106, "lng": 139.7965}, headers=auth("u"))
    assert res.status_code == 200 and len(res.json()) == 3  # foto gagal tidak membuat request gagal


def test_gallery(client, http_routes, http_calls):
    http_routes["commons.wikimedia.org"] = lambda r: httpx.Response(200, json={"query": {"pages": {
        "10": {"index": 2, "title": "File:B.jpg", "imageinfo": [{"mime": "image/jpeg", "thumburl": "https://t/b.jpg",
               "descriptionurl": "https://c/File:B.jpg", "extmetadata": {}}]},
        "11": {"index": 1, "title": "File:A lantern.jpg", "imageinfo": [{"mime": "image/jpeg", "thumburl": "https://t/a.jpg",
               "descriptionurl": "https://c/File:A.jpg",
               "extmetadata": {"Artist": {"value": "<a href='x'>Jane</a>"}, "LicenseShortName": {"value": "CC BY 2.0"},
                               "ImageDescription": {"value": "Lentera <b>raksasa</b>"}}}]},
        "12": {"index": 3, "title": "File:Map.svg", "imageinfo": [{"mime": "image/svg+xml", "thumburl": "x"}]},
    }}})
    res = client.get("/places/gallery", params={"lat": 35.71, "lng": 139.79}, headers=auth("u"))
    photos = res.json()
    assert [p["imageUrl"] for p in photos] == ["https://t/a.jpg", "https://t/b.jpg"]
    assert photos[0] == {"title": "Lentera raksasa", "imageUrl": "https://t/a.jpg", "sourceUrl": "https://c/File:A.jpg",
                         "author": "Jane", "license": "CC BY 2.0"}
    assert photos[1]["title"] == "B"

    # error tidak di-cache
    http_routes["commons.wikimedia.org"] = lambda r: httpx.Response(500)
    assert client.get("/places/gallery", params={"lat": 1, "lng": 2}, headers=auth("u")).json() == []
    http_routes["commons.wikimedia.org"] = lambda r: httpx.Response(200, json={"query": {"pages": {}}})
    client.get("/places/gallery", params={"lat": 1, "lng": 2}, headers=auth("u"))
    assert [c.url.host for c in http_calls].count("commons.wikimedia.org") == 3


def test_place_insight_extra_fields(client, gemini, http_routes):
    http_routes["nominatim.openstreetmap.org"] = lambda r: httpx.Response(200, json={})
    gemini.responder = lambda p, s: {"summary": "s", "history": "h", "funFacts": [], "mustTry": [], "mustBuy": [],
                                     "tips": [], "photoSpots": [{"name": "Kaminarimon", "tip": "Pagi hari sepi"}],
                                     "idealMinutes": 2000, "bestTime": "Pagi", "confidence": "high"}
    out = client.post("/ai/place-insight", json={"name": "Senso-ji", "lat": 35.71, "lng": 139.79}, headers=auth("u")).json()
    assert out["photoSpots"] == [{"name": "Kaminarimon", "tip": "Pagi hari sepi"}]
    assert out["idealMinutes"] == 600 and out["bestTime"] == "Pagi"
    assert "photoSpots" in gemini.calls[0][1]


def test_transcribe_voice_message(client, db, gemini, http_routes, set_env, make_event):
    set_env(CLOUDINARY_CLOUD_NAME="demo")
    eid = make_event(members=("dimas",))["id"]
    url = "https://res.cloudinary.com/demo/video/upload/v1/smart-travel/events/x/voices/a.m4a"
    db.document(f"events/{eid}/messages/v1").set({"type": "voice", "senderId": "rani", "audioUrl": url})
    db.document(f"events/{eid}/messages/v2").set({"type": "voice", "senderId": "rani", "audioUrl": "https://evil.example/a.m4a"})
    db.document(f"events/{eid}/messages/t1").set({"type": "text", "senderId": "rani", "text": "hi"})
    http_routes["res.cloudinary.com"] = lambda r: httpx.Response(200, content=b"fake-audio")
    gemini.responder = lambda p, s: {"transcript": " Bus berangkat 15 menit lagi. ", "language": "id"}

    assert client.post("/ai/transcribe", json={"eventId": eid, "messageId": "v1"}, headers=auth("dimas")).status_code == 403
    res = client.post("/ai/transcribe", json={"eventId": eid, "messageId": "v1"}, headers=auth("rani"))
    assert res.json() == {"messageId": "v1", "transcript": "Bus berangkat 15 menit lagi.", "language": "id"}
    assert db.document(f"events/{eid}/messages/v1").get().to_dict()["transcript"] == "Bus berangkat 15 menit lagi."
    # sudah ada transkrip → siapa pun anggota bisa membaca tanpa memanggil AI lagi
    client.post("/ai/transcribe", json={"eventId": eid, "messageId": "v1"}, headers=auth("dimas"))
    assert len(gemini.calls) == 1

    bad = client.post("/ai/transcribe", json={"eventId": eid, "messageId": "v2"}, headers=auth("rani"))
    assert bad.json()["detail"]["code"] == "AUDIO_URL_NOT_ALLOWED"
    text = client.post("/ai/transcribe", json={"eventId": eid, "messageId": "t1"}, headers=auth("rani"))
    assert text.json()["detail"]["code"] == "NOT_A_VOICE_MESSAGE"


def test_places_sort_notable(client, http_routes):
    data = {"elements": [
        {"type": "node", "id": 1, "lat": 35.7105, "lon": 139.7962, "tags": {"name": "Dekat", "amenity": "restaurant"}},
        {"type": "node", "id": 2, "lat": 35.7150, "lon": 139.7967, "tags": {"name": "Terkenal", "tourism": "attraction",
                                                                             "wikimedia_commons": "File:X.jpg"}},
    ]}
    http_routes["overpass-api.de"] = lambda r: httpx.Response(200, json=data)
    base = {"lat": 35.7105, "lng": 139.7962}
    by_distance = [p["name"] for p in client.get("/places/nearby", params=base, headers=auth("u")).json()]
    notable = [p["name"] for p in client.get("/places/nearby", params={**base, "sort": "notable"}, headers=auth("u")).json()]
    assert by_distance == ["Dekat", "Terkenal"] and notable == ["Terkenal", "Dekat"]
