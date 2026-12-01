"""Cuaca dari Open-Meteo (gratis, tanpa key)."""

import logging

import httpx

from app.core.cache import SafeTTLCache
from app.core.config import get_settings
from app.core.errors import bad_gateway

log = logging.getLogger(__name__)
_cache = SafeTTLCache(maxsize=256, ttl=10 * 60)

RAIN_CONDITIONS = {"drizzle", "rain", "snow", "thunderstorm"}


def condition_of(code: int | None) -> str:
    """WMO weather code -> kunci kondisi. Teks ditampilkan Android sesuai bahasa."""
    if code is None:
        return "unknown"
    if code == 0:
        return "clear"
    if code in (1, 2):
        return "partly_cloudy"
    if code == 3:
        return "cloudy"
    if code in (45, 48):
        return "fog"
    if 51 <= code <= 57:
        return "drizzle"
    if 61 <= code <= 67 or 80 <= code <= 82:
        return "rain"
    if 71 <= code <= 77 or code in (85, 86):
        return "snow"
    if code >= 95:
        return "thunderstorm"
    return "unknown"


def _fetch(http: httpx.Client, lat: float, lng: float) -> dict:
    params = {
        "latitude": lat,
        "longitude": lng,
        "current": "temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,weather_code,wind_speed_10m,is_day",
        "hourly": "temperature_2m,precipitation_probability,weather_code",
        "forecast_hours": 12,
        "timezone": "auto",
    }
    try:
        res = http.get(get_settings().open_meteo_url, params=params)
        res.raise_for_status()
        return res.json()
    except (httpx.HTTPError, ValueError) as exc:
        log.warning("Open-Meteo gagal: %s", exc)
        raise bad_gateway("WEATHER_UNAVAILABLE", "Data cuaca sedang tidak tersedia.") from None


def get_weather(http: httpx.Client, lat: float, lng: float) -> dict:
    key = (round(lat, 2), round(lng, 2))
    raw = _cache.get_or_set(key, lambda: _fetch(http, key[0], key[1]))

    cur = raw.get("current") or {}
    hourly = raw.get("hourly") or {}
    times = hourly.get("time") or []
    hours = [
        {
            "time": t,
            "temperatureC": (hourly.get("temperature_2m") or [None] * len(times))[i],
            "precipitationProbability": (hourly.get("precipitation_probability") or [None] * len(times))[i],
            "weatherCode": (hourly.get("weather_code") or [None] * len(times))[i],
        }
        for i, t in enumerate(times)
    ]
    for h in hours:
        h["condition"] = condition_of(h["weatherCode"])

    condition = condition_of(cur.get("weather_code"))
    temp = cur.get("temperature_2m")
    next_rain = max((h["precipitationProbability"] or 0 for h in hours[:3]), default=0)
    outdoor_ok = (
        condition not in RAIN_CONDITIONS
        and next_rain < 50
        and (temp is None or 5 <= temp <= 33)
    )
    return {
        "timezone": raw.get("timezone"),
        "current": {
            "time": cur.get("time"),
            "temperatureC": temp,
            "apparentTemperatureC": cur.get("apparent_temperature"),
            "humidity": cur.get("relative_humidity_2m"),
            "precipitationMm": cur.get("precipitation"),
            "windSpeedKmh": cur.get("wind_speed_10m"),
            "weatherCode": cur.get("weather_code"),
            "condition": condition,
            "isDay": bool(cur.get("is_day", 1)),
        },
        "hourly": hours,
        "recommendation": "outdoor" if outdoor_ok else "indoor",
    }
