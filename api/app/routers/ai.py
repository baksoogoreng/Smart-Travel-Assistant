from fastapi import APIRouter, Depends
from pydantic import BaseModel

from app.core.auth import CurrentUser, get_current_user
from app.routers import not_implemented

router = APIRouter(prefix="/ai", tags=["ai"])


class RecommendRequest(BaseModel):
    eventId: str
    lat: float
    lng: float
    minutesAvailable: int | None = None
    query: str
    preferences: list[str] = []
    lang: str = "id"


class PlaceInsightRequest(BaseModel):
    name: str
    lat: float
    lng: float
    category: str | None = None
    lang: str = "id"


@router.post("/recommend")
def recommend(body: RecommendRequest, user: CurrentUser = Depends(get_current_user)):
    """Gemini memilih & mengurutkan tempat dari data Overpass berdasarkan konteks (waktu, cuaca, query)."""
    raise not_implemented()


@router.post("/place-insight")
def place_insight(body: PlaceInsightRequest, user: CurrentUser = Depends(get_current_user)):
    """Sejarah, fakta, must-try, must-buy, dan tips lokal sebuah tempat."""
    raise not_implemented()
