from typing import Literal

from fastapi import APIRouter, Depends, Query

from app.core.auth import CurrentUser, get_current_user
from app.core.deps import get_http_client
from app.schemas import GalleryPhoto, Lang, PlaceCategory, PlaceOut
from app.services import photos, places

router = APIRouter(prefix="/places", tags=["places"])


@router.get("/nearby", response_model=list[PlaceOut])
def nearby(
    lat: float = Query(ge=-90, le=90),
    lng: float = Query(ge=-180, le=180),
    radius: int = Query(1000, ge=100, le=5000),
    category: PlaceCategory = "all",
    lang: Lang = "id",
    limit: int = Query(50, ge=1, le=100),
    sort: Literal["distance", "notable"] = "distance",
    user: CurrentUser = Depends(get_current_user),
    http=Depends(get_http_client),
):
    """Tempat sekitar dari OpenStreetMap (Overpass). Di-cache 30 menit.

    sort=distance: terdekat dulu. sort=notable: tempat terkenal (punya Wikidata/foto) dulu, lalu terdekat.
    """
    return places.nearby_places(http, lat, lng, radius=radius, category=category, lang=lang, limit=limit, sort=sort)


@router.get("/gallery", response_model=list[GalleryPhoto])
def gallery(
    lat: float = Query(ge=-90, le=90),
    lng: float = Query(ge=-180, le=180),
    radius: int = Query(300, ge=50, le=2000),
    limit: int = Query(8, ge=1, le=30),
    user: CurrentUser = Depends(get_current_user),
    http=Depends(get_http_client),
):
    """Foto Wikimedia Commons di sekitar koordinat (tab Galeri & Spot foto). Tampilkan atribusi author/license."""
    return photos.gallery(http, lat, lng, radius, limit)
