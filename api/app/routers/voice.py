from fastapi import APIRouter, Depends

from app.core import clock
from app.core.auth import CurrentUser, get_current_user
from app.core.config import get_settings
from app.core.deps import get_db
from app.core.errors import unavailable
from app.schemas import VoiceTokenIn, VoiceTokenOut
from app.services import agora
from app.services import events as ev

router = APIRouter(prefix="/voice", tags=["voice"])


@router.post("/token", response_model=VoiceTokenOut)
def voice_token(body: VoiceTokenIn, user: CurrentUser = Depends(get_current_user), db=Depends(get_db)):
    """Token Agora untuk channel live push-to-talk `event_{eventId}` (F5b)."""
    s = get_settings()
    if not s.feature_live_voice:
        raise unavailable("LIVE_VOICE_DISABLED", "Live push-to-talk sedang dinonaktifkan.")
    if not s.agora_configured:
        raise unavailable("LIVE_VOICE_NOT_CONFIGURED", "Agora belum dikonfigurasi di server.")
    now = clock.now()
    event, _ = ev.require_member(db, body.eventId, user.uid)
    ev.require_not_archived(event, now)
    token = agora.build_token(body.eventId, user.uid, now)
    ev.member_ref(db, body.eventId, user.uid).set({"agoraUid": token["uid"]}, merge=True)
    return token
