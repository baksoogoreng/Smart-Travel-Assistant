from fastapi import APIRouter, Depends, Query

from app.core.auth import CurrentUser, get_current_user
from app.core.deps import get_http_client
from app.schemas import WeatherOut
from app.services import weather

router = APIRouter(prefix="/weather", tags=["weather"])


@router.get("", response_model=WeatherOut)
def get_weather(
    lat: float = Query(ge=-90, le=90),
    lng: float = Query(ge=-180, le=180),
    user: CurrentUser = Depends(get_current_user),
    http=Depends(get_http_client),
):
    """Cuaca sekarang + 12 jam ke depan (Open-Meteo) dan saran indoor/outdoor. Di-cache 10 menit."""
    return weather.get_weather(http, lat, lng)
