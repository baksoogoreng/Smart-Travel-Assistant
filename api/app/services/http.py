"""HTTP client bersama untuk layanan luar (Overpass, Open-Meteo, OSRM, Nominatim)."""

import threading

import httpx

from app.core.config import get_settings

_client: httpx.Client | None = None
_lock = threading.Lock()


def get_http_client() -> httpx.Client:
    global _client
    with _lock:
        if _client is None:
            s = get_settings()
            _client = httpx.Client(
                timeout=s.http_timeout_seconds,
                headers={"User-Agent": s.http_user_agent},
                follow_redirects=True,
            )
        return _client


def close_http_client() -> None:
    global _client
    with _lock:
        if _client is not None:
            _client.close()
            _client = None
