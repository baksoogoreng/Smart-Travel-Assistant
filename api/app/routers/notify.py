"""Push untuk aksi yang ditulis app langsung ke Firestore (chat & itinerary)."""

from fastapi import APIRouter, Depends

from app.core import clock
from app.core.auth import CurrentUser, get_current_user
from app.core.deps import get_db, get_push
from app.schemas import NotifyItineraryIn, NotifyMessageIn, NotifyOut
from app.services import coordination

router = APIRouter(prefix="/notify", tags=["notify"])


@router.post("/message", response_model=NotifyOut)
def notify_message(body: NotifyMessageIn, user: CurrentUser = Depends(get_current_user), db=Depends(get_db), push=Depends(get_push)):
    """Panggil setelah menulis pesan chat (teks/voice/pengumuman/foto) ke Firestore."""
    pushed = coordination.notify_message(db, push, user, body.eventId, body.messageId, clock.now())
    return {"pushed": pushed, "messageId": body.messageId}


@router.post("/itinerary", response_model=NotifyOut)
def notify_itinerary(body: NotifyItineraryIn, user: CurrentUser = Depends(get_current_user), db=Depends(get_db), push=Depends(get_push)):
    """Panggil setelah organizer mengubah itinerary. Server memposting pesan sistem;
    push hanya dikirim untuk item hari ini saat Event berlangsung."""
    pushed, msg_id = coordination.notify_itinerary(db, push, user, body, clock.now())
    return {"pushed": pushed, "messageId": msg_id}
