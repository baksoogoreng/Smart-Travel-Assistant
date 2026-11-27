from fastapi import APIRouter, Depends

from app.core.auth import CurrentUser, get_current_user
from app.routers import not_implemented

router = APIRouter(prefix="/weather", tags=["weather"])


@router.get("")
def weather(lat: float, lng: float, user: CurrentUser = Depends(get_current_user)):
    """Cuaca sekarang + beberapa jam ke depan dari Open-Meteo."""
    raise not_implemented()
