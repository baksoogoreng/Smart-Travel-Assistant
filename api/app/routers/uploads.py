from fastapi import APIRouter, Depends

from app.core import clock
from app.core.auth import CurrentUser, get_current_user
from app.core.config import get_settings
from app.core.deps import get_db
from app.core.errors import unavailable, unprocessable
from app.schemas import UploadSignatureIn, UploadSignatureOut
from app.services import cloudinary
from app.services import events as ev

router = APIRouter(prefix="/uploads", tags=["uploads"])


@router.post("/signature", response_model=UploadSignatureOut)
def upload_signature(body: UploadSignatureIn, user: CurrentUser = Depends(get_current_user), db=Depends(get_db)):
    """Signature untuk upload langsung ke Cloudinary (foto, voice message, avatar, frame foto). Berlaku ±1 jam."""
    if not get_settings().cloudinary_configured:
        raise unavailable("UPLOADS_NOT_CONFIGURED", "Cloudinary belum dikonfigurasi di server.")
    now = clock.now()
    if body.kind in ("photo", "voice", "frame"):
        if not body.eventId:
            raise unprocessable("EVENT_ID_REQUIRED", "eventId wajib untuk upload foto/voice/frame.")
        if body.kind == "frame":
            event, _ = ev.require_organizer(db, body.eventId, user.uid)
        else:
            event, _ = ev.require_member(db, body.eventId, user.uid)
        ev.require_not_archived(event, now)
    return cloudinary.build_signature(body.kind, user.uid, body.eventId, now)
