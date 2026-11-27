from fastapi import APIRouter, Depends
from pydantic import BaseModel

from app.core.auth import CurrentUser, get_current_user
from app.routers import not_implemented

router = APIRouter(prefix="/events", tags=["events"])


class CreateEventRequest(BaseModel):
    name: str
    destination: str
    timezone: str           # contoh: "Asia/Tokyo"
    startDate: str          # "YYYY-MM-DD"
    endDate: str            # "YYYY-MM-DD"


class JoinEventRequest(BaseModel):
    code: str


@router.post("")
def create_event(body: CreateEventRequest, user: CurrentUser = Depends(get_current_user)):
    """Buat Event + member organizer + kode undangan unik (inviteCodes tidak bisa ditulis dari app)."""
    raise not_implemented()


@router.post("/join")
def join_event(body: JoinEventRequest, user: CurrentUser = Depends(get_current_user)):
    """Cek kode & Event belum arsip, tambahkan user sebagai member, posting pesan sistem."""
    raise not_implemented()


@router.get("/{event_id}/recap")
def get_recap(event_id: str, lang: str = "id", user: CurrentUser = Depends(get_current_user)):
    """Kembalikan rekap Event arsip; buat (statistik + cerita Gemini) kalau belum ada."""
    raise not_implemented()
