"""Dependency FastAPI. Di test, semuanya di-override lewat `app.dependency_overrides`."""

from firebase_admin import firestore

from app.core.firebase import get_firebase_app
from app.services.gemini import get_gemini  # noqa: F401 - re-export
from app.services.http import get_http_client  # noqa: F401 - re-export
from app.services.push import get_push  # noqa: F401 - re-export


def get_db():
    return firestore.client(app=get_firebase_app())
