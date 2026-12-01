from fastapi import APIRouter, Depends

from app.core import clock
from app.core.auth import CurrentUser, get_current_user
from app.core.config import get_settings
from app.core.deps import get_db, get_gemini, get_http_client
from app.core.ratelimit import RateLimiter
from app.schemas import PlaceInsightIn, PlaceInsightOut, RecommendIn, RecommendOut, TranscribeIn, TranscribeOut
from app.services import ai

router = APIRouter(prefix="/ai", tags=["ai"])

limiter = RateLimiter(lambda: get_settings().ai_rate_limit_per_minute, 60)


@router.post("/recommend", response_model=RecommendOut)
def recommend(
    body: RecommendIn, user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), http=Depends(get_http_client), gemini=Depends(get_gemini),
):
    """Rekomendasi tempat dari Gemini berdasarkan lokasi, sisa waktu free time, cuaca, dan permintaan."""
    limiter.check(user.uid)
    return ai.recommend(db, http, gemini, user, body, clock.now())


@router.post("/place-insight", response_model=PlaceInsightOut)
def place_insight(
    body: PlaceInsightIn, user: CurrentUser = Depends(get_current_user),
    http=Depends(get_http_client), gemini=Depends(get_gemini),
):
    """Sejarah, fakta, makanan wajib, oleh-oleh, dan tips sebuah tempat. Di-cache 24 jam."""
    limiter.check(user.uid)
    return ai.place_insight(http, gemini, body)


@router.post("/transcribe", response_model=TranscribeOut)
def transcribe(
    body: TranscribeIn, user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), http=Depends(get_http_client), gemini=Depends(get_gemini),
):
    """Transkrip voice message (dipanggil pengirim setelah pesan terkirim). Disimpan di `messages/{id}.transcript`."""
    limiter.check(user.uid)
    return ai.transcribe_message(db, http, gemini, user, body.eventId, body.messageId)
