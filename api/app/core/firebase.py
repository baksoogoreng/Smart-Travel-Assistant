"""Inisialisasi firebase-admin satu kali (lazy)."""

import json
from functools import lru_cache

import firebase_admin
from firebase_admin import credentials, firestore

from app.core.config import get_settings


@lru_cache
def get_app() -> firebase_admin.App:
    settings = get_settings()
    if settings.firebase_credentials_json:
        cred = credentials.Certificate(json.loads(settings.firebase_credentials_json))
    elif settings.firebase_credentials_path:
        cred = credentials.Certificate(settings.firebase_credentials_path)
    else:
        raise RuntimeError(
            "Firebase credentials belum diatur. Isi FIREBASE_CREDENTIALS_PATH atau FIREBASE_CREDENTIALS_JSON."
        )
    return firebase_admin.initialize_app(cred)


def get_db():
    return firestore.client(app=get_app())
