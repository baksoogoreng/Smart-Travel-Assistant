from fastapi import APIRouter, Depends

from app.core import clock
from app.core.auth import CurrentUser, get_current_user
from app.core.deps import get_db, get_push
from app.schemas import SosAlertOut, SosIn, SosOut
from app.services import coordination

router = APIRouter(tags=["sos"])


@router.post("/sos", response_model=SosOut)
def sos(body: SosIn, user: CurrentUser = Depends(get_current_user), db=Depends(get_db), push=Depends(get_push)):
    """Kirim SOS (pesan sistem + push prioritas tinggi). Tanpa `eventId` = semua Event yang sedang berlangsung."""
    sent, alerts = coordination.send_sos(db, push, user, body, clock.now())
    return {"sentTo": sent, "alerts": alerts}


@router.post("/events/{event_id}/sos/{alert_id}/resolve", response_model=SosAlertOut)
def resolve_sos(
    event_id: str, alert_id: str, user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), push=Depends(get_push),
):
    """Tandai SOS sudah aman (organizer atau pengirim SOS)."""
    return coordination.resolve_sos(db, push, user, event_id, alert_id, clock.now())
