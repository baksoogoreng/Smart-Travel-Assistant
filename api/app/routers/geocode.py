from fastapi import APIRouter, Depends, Query

from app.core.auth import CurrentUser, get_current_user
from app.core.deps import get_http_client
from app.schemas import GeocodeResult, Lang, ReverseGeocodeOut
from app.services import geocode

router = APIRouter(prefix="/geocode", tags=["geocode"])


@router.get("/search", response_model=list[GeocodeResult])
def search(
    q: str = Query(min_length=2, max_length=200),
    lang: Lang = "id",
    limit: int = Query(5, ge=1, le=10),
    user: CurrentUser = Depends(get_current_user),
    http=Depends(get_http_client),
):
    """Cari lokasi (Nominatim) untuk input itinerary. Debounce di Android, server membatasi 1 request/detik."""
    return geocode.search(http, q, lang, limit)


@router.get("/reverse", response_model=ReverseGeocodeOut)
def reverse(
    lat: float = Query(ge=-90, le=90),
    lng: float = Query(ge=-180, le=180),
    lang: Lang = "id",
    user: CurrentUser = Depends(get_current_user),
    http=Depends(get_http_client),
):
    """Nama kota/negara + emoji bendera dari koordinat (untuk caption foto milestone)."""
    return geocode.reverse(http, lat, lng, lang)
