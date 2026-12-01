"""Rute jalan kaki dari server OSRM (default: FOSSGIS routed-foot).

Kalau server rute gagal, API tetap membalas rute garis lurus (`approximate: true`)
supaya Android tetap bisa menampilkan arah ke meeting point.
"""

import logging

import httpx

from app.core.cache import SafeTTLCache
from app.core.config import get_settings
from app.services.geo import encode_polyline, haversine_m

log = logging.getLogger(__name__)
_cache = SafeTTLCache(maxsize=512, ttl=10 * 60)

WALK_SPEED_MPS = 1.25  # ±4,5 km/jam


def _straight_line(from_lat: float, from_lng: float, to_lat: float, to_lng: float) -> dict:
    distance = haversine_m(from_lat, from_lng, to_lat, to_lng)
    return {
        "distanceM": round(distance),
        "durationS": round(distance / WALK_SPEED_MPS),
        "polyline": encode_polyline([(from_lat, from_lng), (to_lat, to_lng)]),
        "approximate": True,
    }


def _fetch(http: httpx.Client, from_lat: float, from_lng: float, to_lat: float, to_lng: float) -> dict:
    base = get_settings().osrm_url.rstrip("/")
    url = f"{base}/route/v1/foot/{from_lng},{from_lat};{to_lng},{to_lat}"
    res = http.get(url, params={"overview": "full", "geometries": "polyline", "steps": "false"})
    res.raise_for_status()
    body = res.json()
    if body.get("code") != "Ok" or not body.get("routes"):
        raise ValueError(f"OSRM code={body.get('code')}")
    route = body["routes"][0]
    return {
        "distanceM": round(route["distance"]),
        "durationS": round(route["duration"]),
        "polyline": route["geometry"],
        "approximate": False,
    }


def walking_route(http: httpx.Client, from_lat: float, from_lng: float, to_lat: float, to_lng: float) -> dict:
    key = (round(from_lat, 4), round(from_lng, 4), round(to_lat, 4), round(to_lng, 4))
    try:
        return _cache.get_or_set(key, lambda: _fetch(http, from_lat, from_lng, to_lat, to_lng))
    except (httpx.HTTPError, ValueError, KeyError) as exc:
        log.warning("OSRM gagal, pakai garis lurus: %s", exc)
        return _straight_line(from_lat, from_lng, to_lat, to_lng)
