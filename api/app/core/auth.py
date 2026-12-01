"""Dependency FastAPI untuk memverifikasi Firebase ID token dari header Authorization."""

import logging
from dataclasses import dataclass

from fastapi import Depends
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from firebase_admin import auth

from app.core.errors import ApiError
from app.core.firebase import get_firebase_app

log = logging.getLogger(__name__)
_bearer = HTTPBearer(auto_error=False)


@dataclass
class CurrentUser:
    uid: str
    email: str | None = None
    name: str | None = None
    picture: str | None = None


def get_current_user(
    creds: HTTPAuthorizationCredentials | None = Depends(_bearer),
) -> CurrentUser:
    if creds is None:
        raise ApiError(401, "UNAUTHENTICATED", "Header Authorization: Bearer <Firebase ID token> wajib diisi.")
    app = get_firebase_app()
    try:
        decoded = auth.verify_id_token(creds.credentials, app=app)
    except auth.ExpiredIdTokenError:
        raise ApiError(401, "TOKEN_EXPIRED", "Token sudah kedaluwarsa. Ambil token baru.") from None
    except Exception as exc:  # noqa: BLE001 - semua kegagalan verifikasi = 401
        log.info("Token tidak valid: %s", exc)
        raise ApiError(401, "INVALID_TOKEN", "Token tidak valid.") from None
    return CurrentUser(
        uid=decoded["uid"],
        email=decoded.get("email"),
        name=decoded.get("name"),
        picture=decoded.get("picture"),
    )
