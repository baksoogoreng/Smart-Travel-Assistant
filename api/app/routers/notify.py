"""Pengiriman FCM data message ke topic event_{eventId}.

ATURAN PAYLOAD (PRD §9.6): hanya ID dan tipe, misalnya
    {"type": "message", "eventId": "...", "messageId": "..."}
Jangan kirim isi pesan, nama, atau koordinat (termasuk SOS). Topic FCM tidak punya
kontrol akses, jadi app mengambil detail dari Firestore (dijaga Security Rules)
lalu menyusun teks notifikasi sesuai bahasa penerima.

Setiap endpoint wajib memastikan pengirim adalah anggota Event (dan organizer
untuk aksi khusus organizer) sebelum mengirim.
"""

from typing import Literal

from fastapi import APIRouter, Depends
from pydantic import BaseModel

from app.core.auth import CurrentUser, get_current_user
from app.routers import not_implemented

router = APIRouter(prefix="/notify", tags=["notify"])


class MessageNotify(BaseModel):
    eventId: str
    messageId: str


class FreeTimeNotify(BaseModel):
    eventId: str
    sessionId: str
    action: Literal["start", "end"]


class SosNotify(BaseModel):
    eventId: str
    lat: float
    lng: float


class EventNotify(BaseModel):
    eventId: str
    change: Literal["extended", "ended"]


class ItineraryNotify(BaseModel):
    eventId: str
    itemId: str
    change: Literal["created", "updated", "deleted"]


@router.post("/message")
def notify_message(body: MessageNotify, user: CurrentUser = Depends(get_current_user)):
    raise not_implemented()


@router.post("/freetime")
def notify_freetime(body: FreeTimeNotify, user: CurrentUser = Depends(get_current_user)):
    raise not_implemented()


@router.post("/sos")
def notify_sos(body: SosNotify, user: CurrentUser = Depends(get_current_user)):
    raise not_implemented()


@router.post("/event")
def notify_event(body: EventNotify, user: CurrentUser = Depends(get_current_user)):
    raise not_implemented()


@router.post("/itinerary")
def notify_itinerary(body: ItineraryNotify, user: CurrentUser = Depends(get_current_user)):
    raise not_implemented()
