"""Kirim FCM data message ke topic `event_{eventId}`.

ATURAN PAYLOAD (PRD §9.6): hanya ID dan tipe, tanpa isi pesan/nama/koordinat.
Topic FCM tidak punya kontrol akses, jadi app mengambil detail dari Firestore
(dijaga Security Rules) lalu menyusun teks notifikasi sesuai bahasa penerima.
"""

import logging

from firebase_admin import messaging

from app.core.firebase import get_firebase_app

log = logging.getLogger(__name__)


def topic_for(event_id: str) -> str:
    return f"event_{event_id}"


class PushSender:
    def send_to_event(self, event_id: str, data: dict[str, str | None], *, high_priority: bool = False) -> bool:
        payload = {k: str(v) for k, v in data.items() if v is not None}
        payload.setdefault("eventId", event_id)
        message = messaging.Message(
            topic=topic_for(event_id),
            data=payload,
            android=messaging.AndroidConfig(priority="high" if high_priority else "normal", ttl=24 * 3600),
        )
        try:
            messaging.send(message, app=get_firebase_app())
            return True
        except Exception as exc:  # noqa: BLE001 - push gagal tidak boleh menggagalkan aksi utama
            log.warning("FCM gagal ke %s: %s", topic_for(event_id), exc)
            return False


_sender = PushSender()


def get_push() -> PushSender:
    return _sender
