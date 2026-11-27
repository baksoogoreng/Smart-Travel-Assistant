from fastapi import APIRouter, Depends

from app.core.auth import CurrentUser, get_current_user
from app.routers import not_implemented

router = APIRouter(prefix="/places", tags=["places"])


@router.get("/nearby")
def nearby(
    lat: float,
    lng: float,
    radius: int = 1000,
    category: str | None = None,
    user: CurrentUser = Depends(get_current_user),
):
    """Tempat sekitar dari Overpass (OSM), di-cache."""
    raise not_implemented()
