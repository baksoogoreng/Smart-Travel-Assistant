from fastapi import APIRouter, Depends, HTTPException, status
from pydantic import BaseModel

from app.core.auth import CurrentUser, get_current_user
from app.core.config import get_settings
from app.routers import not_implemented

router = APIRouter(prefix="/voice", tags=["voice"])


class VoiceTokenRequest(BaseModel):
    eventId: str


@router.post("/token")
def voice_token(body: VoiceTokenRequest, user: CurrentUser = Depends(get_current_user)):
    """Token Agora untuk channel event_{eventId} (cek anggota & Event belum arsip)."""
    if not get_settings().feature_live_voice:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "Live voice disabled")
    raise not_implemented()
