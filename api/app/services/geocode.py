"""Geocoding lewat Nominatim. Kebijakan Nominatim: maks 1 request/detik + User-Agent jelas."""

import logging
import threading
import time

import httpx

from app.core.cache import SafeTTLCache
from app.core.config import get_settings
from app.core.errors import bad_gateway
from app.services.emergency import emergency_numbers
from app.services.geo import flag_emoji

log = logging.getLogger(__name__)
_search_cache = SafeTTLCache(maxsize=512, ttl=24 * 3600)
_reverse_cache = SafeTTLCache(maxsize=1024, ttl=24 * 3600)

_throttle_lock = threading.Lock()
_last_call = 0.0
MIN_INTERVAL = 1.0


def _get(http: httpx.Client, path: str, params: dict, lang: str) -> object:
    global _last_call
    with _throttle_lock:
        wait = MIN_INTERVAL - (time.monotonic() - _last_call)
        if wait > 0:
            time.sleep(wait)
        _last_call = time.monotonic()
    try:
        res = http.get(
            get_settings().nominatim_url.rstrip("/") + path,
            params={**params, "format": "jsonv2"},
            headers={"Accept-Language": lang},
        )
        res.raise_for_status()
        return res.json()
    except (httpx.HTTPError, ValueError) as exc:
        log.warning("Nominatim gagal: %s", exc)
        raise bad_gateway("GEOCODE_UNAVAILABLE", "Pencarian lokasi sedang tidak tersedia.") from None


def search(http: httpx.Client, q: str, lang: str = "id", limit: int = 5) -> list[dict]:
    key = (q.strip().lower(), lang, limit)

    def fetch() -> list[dict]:
        rows = _get(http, "/search", {"q": q, "limit": limit, "addressdetails": 0}, lang)
        return [
            {
                "name": r.get("name") or r.get("display_name", "").split(",")[0],
                "displayName": r.get("display_name"),
                "lat": float(r["lat"]),
                "lng": float(r["lon"]),
                "category": r.get("category"),
                "type": r.get("type"),
            }
            for r in rows
            if "lat" in r and "lon" in r
        ]

    return _search_cache.get_or_set(key, fetch)


def reverse(http: httpx.Client, lat: float, lng: float, lang: str = "id") -> dict:
    key = (round(lat, 3), round(lng, 3), lang)

    def fetch() -> dict:
        r = _get(http, "/reverse", {"lat": key[0], "lon": key[1], "zoom": 17, "addressdetails": 1}, lang)
        addr = (r or {}).get("address", {}) if isinstance(r, dict) else {}
        cc = (addr.get("country_code") or "").upper() or None
        return {
            "city": addr.get("city") or addr.get("town") or addr.get("village") or addr.get("county"),
            "region": addr.get("state") or addr.get("province"),
            "country": addr.get("country"),
            "countryCode": cc,
            "flag": flag_emoji(cc),
            "displayName": (r or {}).get("display_name") if isinstance(r, dict) else None,
            "road": addr.get("road") or addr.get("pedestrian") or addr.get("footway"),
            "suburb": addr.get("suburb") or addr.get("quarter") or addr.get("neighbourhood"),
            "emergency": emergency_numbers(cc),
        }

    return _reverse_cache.get_or_set(key, fetch)
