import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI

from app import __version__
from app.core.config import get_settings
from app.core.errors import ApiError, api_error_handler
from app.routers import ai, events, geocode, health, notify, places, route, sos, uploads, users, voice, weather
from app.services.http import close_http_client

log = logging.getLogger("app")


@asynccontextmanager
async def lifespan(_: FastAPI):
    s = get_settings()
    logging.basicConfig(level=s.log_level.upper(), format="%(asctime)s %(levelname)s %(name)s: %(message)s")
    log.info(
        "JejakKelana API %s (%s) | firebase=%s gemini=%s agora=%s cloudinary=%s",
        __version__, s.app_env, s.firebase_configured, s.gemini_configured,
        s.agora_configured and s.feature_live_voice, s.cloudinary_configured,
    )
    if not s.firebase_configured:
        log.warning("Firebase belum dikonfigurasi: semua endpoint ber-auth akan membalas 503.")
    yield
    close_http_client()


def create_app() -> FastAPI:
    app = FastAPI(
        title="JejakKelana API",
        version=__version__,
        description="Backend untuk app JejakKelana. Kontrak lengkap: docs/API.md.",
        lifespan=lifespan,
    )
    app.add_exception_handler(ApiError, api_error_handler)
    for router in (health, users, events, sos, notify, places, weather, route, geocode, ai, voice, uploads):
        app.include_router(router.router)
    return app


app = create_app()
