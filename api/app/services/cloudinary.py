"""Signature untuk signed upload Cloudinary.

API secret tetap di server. Android meminta signature, lalu upload file langsung ke Cloudinary
(multipart: file, api_key, timestamp, folder, allowed_formats, signature).
"""

import hashlib
from datetime import datetime

from app.core.config import get_settings

KINDS = {
    # kind: (resource_type, allowed_formats)
    "photo": ("image", "jpg,jpeg,png,webp,heic"),
    # Cloudinary menyimpan audio sebagai resource "video". File .m4a dari MediaRecorder Android dikenali
    # Cloudinary sebagai format "mp4" (wadah MPEG-4), jadi mp4 wajib ada; tanpa itu upload ditolak 400.
    "voice": ("video", "m4a,mp4,aac,mp3,ogg,opus,wav"),
    "avatar": ("image", "jpg,jpeg,png,webp"),
    "frame": ("image", "png,webp"),  # frame foto kustom organizer: PNG/WebP transparan 4:5
}


def sign(params: dict[str, str | int], api_secret: str) -> str:
    to_sign = "&".join(f"{k}={params[k]}" for k in sorted(params))
    return hashlib.sha1((to_sign + api_secret).encode()).hexdigest()


def folder_for(kind: str, uid: str, event_id: str | None) -> str:
    root = get_settings().cloudinary_root_folder.strip("/")
    if kind == "avatar":
        return f"{root}/users/{uid}"
    return f"{root}/events/{event_id}/{kind}s"


def build_signature(kind: str, uid: str, event_id: str | None, now: datetime) -> dict:
    s = get_settings()
    resource_type, allowed_formats = KINDS[kind]
    params = {
        "allowed_formats": allowed_formats,
        "folder": folder_for(kind, uid, event_id),
        "timestamp": int(now.timestamp()),
    }

    # Volume voice dikeraskan lewat URL (e_volume di CloudinaryUploader Android), bukan `eager`:
    # setiap parameter yang ditandatangani wajib dikirim app persis sama, kalau tidak Cloudinary
    # menolak upload dengan "Invalid Signature".

    result = {
        "uploadUrl": f"https://api.cloudinary.com/v1_1/{s.cloudinary_cloud_name}/{resource_type}/upload",
        "cloudName": s.cloudinary_cloud_name,
        "apiKey": s.cloudinary_api_key,
        "resourceType": resource_type,
        "timestamp": params["timestamp"],
        "folder": params["folder"],
        "allowedFormats": allowed_formats,
        "signature": sign(params, s.cloudinary_api_secret),
    }

    return result
