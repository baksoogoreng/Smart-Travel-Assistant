from fastapi import APIRouter, Depends, Query

from app.core.auth import CurrentUser, get_current_user
from app.core.deps import get_http_client
from app.schemas import RouteOut
from app.services import routing

router = APIRouter(prefix="/route", tags=["route"])


@router.get("", response_model=RouteOut)
def walking_route(
    fromLat: float = Query(ge=-90, le=90),
    fromLng: float = Query(ge=-180, le=180),
    toLat: float = Query(ge=-90, le=90),
    toLng: float = Query(ge=-180, le=180),
    user: CurrentUser = Depends(get_current_user),
    http=Depends(get_http_client),
):
    """Rute jalan kaki. Kalau server rute gagal, dikembalikan garis lurus dengan approximate=true."""
    return routing.walking_route(http, fromLat, fromLng, toLat, toLng)
