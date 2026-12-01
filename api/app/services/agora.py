"""Token Agora RTC untuk live push-to-talk (F5b)."""

import hashlib
from datetime import datetime, timedelta

from agora_token_builder import RtcTokenBuilder
from agora_token_builder.RtcTokenBuilder import Role_Publisher

from app.core.config import get_settings


def agora_uid_for(firebase_uid: str) -> int:
    """UID Agora (int 32-bit positif) yang deterministik dari UID Firebase."""
    digest = hashlib.sha256(firebase_uid.encode()).digest()
    return int.from_bytes(digest[:4], "big") % (2**31 - 2) + 1


def channel_for(event_id: str) -> str:
    return f"event_{event_id}"


def build_token(event_id: str, firebase_uid: str, now: datetime) -> dict:
    s = get_settings()
    uid = agora_uid_for(firebase_uid)
    expires_at = now + timedelta(seconds=s.agora_token_ttl_seconds)
    channel = channel_for(event_id)
    token = RtcTokenBuilder.buildTokenWithUid(
        s.agora_app_id, s.agora_app_certificate, channel, uid, Role_Publisher, int(expires_at.timestamp())
    )
    return {"appId": s.agora_app_id, "channel": channel, "uid": uid, "token": token, "expiresAt": expires_at}
