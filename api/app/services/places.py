"""Tempat sekitar dari OpenStreetMap lewat Overpass API."""

import logging

import httpx

from app.core.cache import SafeTTLCache
from app.core.config import get_settings
from app.core.errors import ApiError, bad_gateway
from app.services import photos
from app.services.geo import haversine_m

log = logging.getLogger(__name__)

# kategori app -> daftar (tag OSM, regex nilai)
CATEGORIES: dict[str, list[tuple[str, str] | tuple[str, str, str]]] = {
    "food": [("amenity", "restaurant|fast_food|food_court")],
    "cafe": [("amenity", "cafe|ice_cream"), ("shop", "bakery|pastry|confectionery")],
    "park": [("leisure", "park|garden|nature_reserve")],
    "museum": [("tourism", "museum|gallery")],
    "shopping": [("shop", "mall|department_store|souvenir|gift|variety_store"), ("amenity", "marketplace")],
    "attraction": [
        ("tourism", "attraction|viewpoint|zoo|aquarium|theme_park"),
        ("historic", "monument|memorial|castle|ruins|archaeological_site"),
        # kuil/masjid/gereja terkenal (punya Wikidata), mis. Senso-ji, Istiqlal
        ("amenity", "place_of_worship", '["wikidata"]'),
    ],
}
ALL = "all"

_cache = SafeTTLCache(maxsize=256, ttl=30 * 60)


def _build_query(lat: float, lng: float, radius: int, category: str) -> str:
    """Area dihitung sekali (->.a) lalu difilter per tag: jauh lebih ringan daripada `around` per kategori."""
    cats = CATEGORIES.values() if category == ALL else [CATEGORIES[category]]
    filters = "".join(
        f'nw.a["{f[0]}"~"^({f[1]})$"]{f[2] if len(f) > 2 else ""};' for group in cats for f in group
    )
    return f'[out:json][timeout:15];nw(around:{radius},{lat},{lng})["name"]->.a;({filters});out center tags 300;'


def _category_of(tags: dict) -> str | None:
    for name, filters in CATEGORIES.items():
        for f in filters:
            key, values = f[0], f[1]
            needs_wikidata = len(f) > 2
            if tags.get(key) in values.split("|") and (not needs_wikidata or tags.get("wikidata")):
                return name
    return None


_preferred_url: str | None = None


def _fetch_raw(http: httpx.Client, lat: float, lng: float, radius: int, category: str) -> list[dict]:
    """Coba server Overpass satu per satu. Server publik sering penuh, jadi fallback itu penting."""
    global _preferred_url
    settings = get_settings()
    urls = settings.overpass_url_list
    if _preferred_url in urls:
        urls = [_preferred_url] + [u for u in urls if u != _preferred_url]
    query = _build_query(lat, lng, radius, category)
    for url in urls:
        try:
            res = http.post(url, data={"data": query}, timeout=settings.overpass_timeout_seconds)
            res.raise_for_status()
            elements = res.json().get("elements", [])
            _preferred_url = url
            return elements
        except (httpx.HTTPError, ValueError) as exc:
            log.warning("Overpass %s gagal: %s", url, exc)
    raise bad_gateway("PLACES_UNAVAILABLE", "Data tempat sekitar sedang tidak tersedia. Coba lagi sebentar.")


def nearby_places(
    http: httpx.Client,
    lat: float,
    lng: float,
    radius: int = 1000,
    category: str = ALL,
    lang: str = "id",
    limit: int = 50,
    with_photos: bool = True,
    sort: str = "distance",
) -> list[dict]:
    """sort="notable": tempat yang punya Wikidata/foto (biasanya terkenal) didahulukan, lalu jarak."""
    # bulatkan ~100 m supaya cache efektif untuk user yang berdekatan
    key = (round(lat, 3), round(lng, 3), radius, category)
    try:
        elements = _cache.get_or_set(key, lambda: _fetch_raw(http, key[0], key[1], radius, category))
    except ApiError:
        # Semua server Overpass gagal → cadangan Wikipedia (hanya tempat terkenal, tanpa restoran/kafe)
        fallback = wikipedia_nearby(http, lat, lng, radius, category, lang, limit)
        if fallback is None:
            raise
        return fallback

    places: dict[str, dict] = {}
    for el in elements:
        tags = el.get("tags") or {}
        name = tags.get("name")
        el_lat = el.get("lat") or (el.get("center") or {}).get("lat")
        el_lng = el.get("lon") or (el.get("center") or {}).get("lon")
        cat = _category_of(tags)
        if not name or el_lat is None or el_lng is None or cat is None:
            continue
        place_id = f"osm:{el['type']}/{el['id']}"
        places[place_id] = {
            "id": place_id,
            "name": tags.get(f"name:{lang}") or name,
            "originalName": name,
            "category": cat,
            "lat": el_lat,
            "lng": el_lng,
            "distanceM": round(haversine_m(lat, lng, el_lat, el_lng)),
            "cuisine": tags.get("cuisine"),
            "openingHours": tags.get("opening_hours"),
            "website": tags.get("website") or tags.get("contact:website"),
            "photoUrl": photos.photo_from_tags(tags),
            "wikidata": tags.get("wikidata"),
            "source": "osm",
        }
    if sort == "notable":
        def key_fn(p: dict) -> tuple:
            return (0 if (p.get("wikidata") or p.get("photoUrl")) else 1, p["distanceM"])
    else:
        def key_fn(p: dict) -> tuple:
            return (p["distanceM"],)
    result = sorted(places.values(), key=key_fn)[:limit]
    if with_photos:
        add_photos(http, result)
    return result


def add_photos(http: httpx.Client, items: list[dict]) -> None:
    """Lengkapi `photoUrl` dari Wikidata (P18) untuk tempat yang punya tag wikidata. Gagal = tetap tanpa foto."""
    qids = [p["wikidata"] for p in items if not p.get("photoUrl") and p.get("wikidata")]
    if not qids:
        return
    found = photos.wikidata_images(http, qids)
    for p in items:
        if not p.get("photoUrl") and p.get("wikidata") in found:
            p["photoUrl"] = found[p["wikidata"]]


# ---------- cadangan: Wikipedia geosearch ----------

_wiki_cache = SafeTTLCache(maxsize=256, ttl=30 * 60)
WIKI_CATEGORIES = {ALL, "attraction", "museum", "park"}
# deskripsi Wikidata yang bukan "tempat untuk dikunjungi"
_WIKI_SKIP = ("district", "ward", "city", "town", "village", "neighborhood", "neighbourhood", "station", "school",
              "university", "company", "hospital", "road", "street", "river", "line", "kecamatan", "kelurahan",
              "stasiun", "sekolah", "jalan")


def _wiki_category(description: str) -> str:
    d = description.lower()
    if "museum" in d or "gallery" in d or "galeri" in d:
        return "museum"
    if any(w in d for w in ("park", "garden", "taman", "kebun")):
        return "park"
    return "attraction"


def wikipedia_nearby(
    http: httpx.Client, lat: float, lng: float, radius: int, category: str, lang: str, limit: int
) -> list[dict] | None:
    """Tempat terkenal dari artikel Wikipedia berkoordinat. None = tidak bisa dipakai (kategori/HTTP gagal)."""
    if category not in WIKI_CATEGORIES:
        return None
    key = (round(lat, 3), round(lng, 3), radius, lang)
    pages = _wiki_cache.get(key)
    if pages is None:
        try:
            res = http.get(
                get_settings().wikipedia_url.format(lang=lang),
                params={
                    "action": "query", "generator": "geosearch", "ggscoord": f"{lat}|{lng}",
                    "ggsradius": min(radius, 10000), "ggslimit": 50,
                    "prop": "coordinates|pageimages|description", "piprop": "thumbnail", "pithumbsize": 640,
                    "format": "json",
                },
                timeout=8,
            )
            res.raise_for_status()
            pages = list(((res.json().get("query") or {}).get("pages") or {}).values())
        except (httpx.HTTPError, ValueError) as exc:
            log.warning("Wikipedia geosearch gagal: %s", exc)
            return None
        _wiki_cache.set(key, pages)

    out = []
    for p in pages:
        coords = (p.get("coordinates") or [{}])[0]
        desc = p.get("description") or ""
        if "lat" not in coords or any(w in desc.lower() for w in _WIKI_SKIP):
            continue
        cat = _wiki_category(desc)
        if category != ALL and cat != category:
            continue
        out.append({
            "id": f"wiki:{lang}:{p['pageid']}",
            "name": p.get("title", ""),
            "originalName": p.get("title", ""),
            "category": cat,
            "lat": coords["lat"],
            "lng": coords["lon"],
            "distanceM": round(haversine_m(lat, lng, coords["lat"], coords["lon"])),
            "cuisine": None,
            "openingHours": None,
            "website": None,
            "photoUrl": (p.get("thumbnail") or {}).get("source"),
            "wikidata": None,
            "source": "wikipedia",
        })
    out.sort(key=lambda p: p["distanceM"])
    return out[:limit]
