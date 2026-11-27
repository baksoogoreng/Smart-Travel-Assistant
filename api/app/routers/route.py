from fastapi import APIRouter, Depends

from app.core.auth import CurrentUser, get_current_user
from app.routers import not_implemented

router = APIRouter(prefix="/route", tags=["route"])


@router.get("")
def walking_route(
    fromLat: float,
    fromLng: float,
    toLat: float,
    toLng: float,
    user: CurrentUser = Depends(get_current_user),
):
    """Rute jalan kaki dari OSRM: polyline, jarak, durasi."""
    raise not_implemented()
