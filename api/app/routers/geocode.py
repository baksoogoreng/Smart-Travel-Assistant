from fastapi import APIRouter, Depends

from app.core.auth import CurrentUser, get_current_user
from app.routers import not_implemented

router = APIRouter(prefix="/geocode", tags=["geocode"])


@router.get("/search")
def search(q: str, user: CurrentUser = Depends(get_current_user)):
    """Cari lokasi lewat Nominatim (maks 1 request/detik)."""
    raise not_implemented()
