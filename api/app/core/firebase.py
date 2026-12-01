"""Inisialisasi firebase-admin satu kali (lazy)."""

import json
import threading

import firebase_admin
from firebase_admin import credentials

from app.core.config import get_settings
from app.core.errors import unavailable

_lock = threading.Lock()


def get_firebase_app() -> firebase_admin.App:
    with _lock:
        try:
            return firebase_admin.get_app()
        except ValueError:
            pass

        settings = get_settings()
        if settings.firebase_credentials_json:
            cred = credentials.Certificate(json.loads(settings.firebase_credentials_json))
        elif settings.firebase_configured:
            cred = credentials.Certificate(settings.firebase_credentials_path)
        else:
            raise unavailable(
                "FIREBASE_NOT_CONFIGURED",
                "Firebase service account belum diatur (FIREBASE_CREDENTIALS_PATH / FIREBASE_CREDENTIALS_JSON).",
            )
        return firebase_admin.initialize_app(cred)
