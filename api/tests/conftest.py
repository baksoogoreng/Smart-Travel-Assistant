from datetime import datetime, timezone
from typing import Callable

import httpx
import pytest
from fastapi import Request
from fastapi.testclient import TestClient

from app.core import clock
from app.core.auth import CurrentUser, get_current_user
from app.core.cache import clear_all_caches
from app.core.config import get_settings
from app.core.deps import get_db, get_gemini, get_http_client, get_push
from app.core.errors import ApiError
from app.main import app
from app.routers import ai as ai_router
from app.routers import users as users_router
from app.services import coordination as coordination_service
from app.services import geocode as geocode_service
from tests.fakes import FakeFirestore, FakeGemini, FakePush

NOW = datetime(2026, 12, 2, 5, 0, tzinfo=timezone.utc)  # 14.00 di Tokyo

TEST_ENV = {
    "APP_ENV": "test",
    "FIREBASE_CREDENTIALS_PATH": "",
    "FIREBASE_CREDENTIALS_JSON": "",
    "GEMINI_API_KEY": "",
    "AGORA_APP_ID": "",
    "AGORA_APP_CERTIFICATE": "",
    "CLOUDINARY_CLOUD_NAME": "",
    "CLOUDINARY_API_KEY": "",
    "CLOUDINARY_API_SECRET": "",
    "FEATURE_LIVE_VOICE": "true",
    "AI_RATE_LIMIT_PER_MINUTE": "10",
    "WIKIPEDIA_URL": "https://{lang}.wikipedia.org/w/api.php",
    "OVERPASS_URLS": "https://overpass-api.de/api/interpreter,https://maps.mail.ru/osm/tools/overpass/api/interpreter,"
                     "https://overpass.kumi.systems/api/interpreter",
    "NOMINATIM_URL": "https://nominatim.openstreetmap.org",
    "OSRM_URL": "https://routing.openstreetmap.de/routed-foot",
    "OPEN_METEO_URL": "https://api.open-meteo.com/v1/forecast",
    "CLOUDINARY_ROOT_FOLDER": "smart-travel",
}


class Clock:
    def __init__(self):
        self.value = NOW

    def __call__(self) -> datetime:
        return self.value


@pytest.fixture(autouse=True)
def env(monkeypatch):
    """Isolasi dari .env developer: semua integrasi kosong kecuali di-set per test."""
    for k, v in TEST_ENV.items():
        monkeypatch.setenv(k, v)
    get_settings.cache_clear()
    clear_all_caches()
    ai_router.limiter.reset()
    users_router.username_limiter.reset()
    coordination_service._last_remind.clear()
    monkeypatch.setattr(geocode_service, "MIN_INTERVAL", 0)
    yield monkeypatch
    get_settings.cache_clear()


@pytest.fixture
def set_env(env):
    def _set(**values):
        for k, v in values.items():
            env.setenv(k, str(v))
        get_settings.cache_clear()
    return _set


@pytest.fixture
def now(monkeypatch) -> Clock:
    c = Clock()
    monkeypatch.setattr(clock, "now", c)
    return c


@pytest.fixture
def db() -> FakeFirestore:
    return FakeFirestore()


@pytest.fixture
def push() -> FakePush:
    return FakePush()


@pytest.fixture
def gemini() -> FakeGemini:
    return FakeGemini()


@pytest.fixture
def http_routes() -> dict[str, Callable[[httpx.Request], httpx.Response]]:
    """Isi per test: {"host": handler}. Request ke host lain = error."""
    return {}


@pytest.fixture
def http_calls() -> list[httpx.Request]:
    return []


@pytest.fixture
def client(db, push, gemini, http_routes, http_calls, now):
    def handler(request: httpx.Request) -> httpx.Response:
        http_calls.append(request)
        route = http_routes.get(request.url.host)
        if route is None:
            raise httpx.ConnectError(f"no mock for {request.url.host}")
        return route(request)

    http = httpx.Client(transport=httpx.MockTransport(handler))

    def fake_user(request: Request) -> CurrentUser:
        auth = request.headers.get("Authorization", "")
        if not auth.startswith("Bearer "):
            raise ApiError(401, "UNAUTHENTICATED", "no token")
        uid = auth.removeprefix("Bearer ")
        return CurrentUser(uid=uid, name=uid.capitalize())

    app.dependency_overrides.update({
        get_db: lambda: db,
        get_push: lambda: push,
        get_gemini: lambda: gemini,
        get_http_client: lambda: http,
        get_current_user: fake_user,
    })
    with TestClient(app) as c:
        yield c
    app.dependency_overrides.clear()
    http.close()


def auth(uid: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {uid}"}


@pytest.fixture
def make_event(client, db):
    """Buat Event lewat API (Tokyo, 1–5 Des 2026) dan opsional tambahkan member."""

    def _make(organizer: str = "rani", members: tuple[str, ...] = (), **overrides) -> dict:
        db.document(f"users/{organizer}").set({"name": organizer.capitalize()})
        body = {
            "name": "Tokyo Trip",
            "destination": "Tokyo",
            "timezone": "Asia/Tokyo",
            "startDate": "2026-12-01",
            "endDate": "2026-12-05",
            **overrides,
        }
        res = client.post("/events", json=body, headers=auth(organizer))
        assert res.status_code == 201, res.text
        event = res.json()
        for m in members:
            db.document(f"users/{m}").set({"name": m.capitalize()})
            r = client.post("/events/join", json={"code": event["inviteCode"]}, headers=auth(m))
            assert r.status_code == 200, r.text
        return event

    return _make


@pytest.fixture(autouse=True)
def reset_overpass_preference(monkeypatch):
    from app.services import places
    monkeypatch.setattr(places, "_preferred_url", None)
