"""Profil user: nama panggilan, username unik, foto, nomor HP, bahasa.

- `users/{uid}`                 publik (dibaca user lain): name, username, photoUrl, createdAt
- `users/{uid}/private/profile` pemilik saja: email, phone, language, eventIds
- `usernames/{username}`        reservasi unik → {uid}; hanya server
- `events/{id}/members/{uid}.phone` salinan nomor HP untuk sesama anggota Event (tombol Telepon)
"""

import re

from google.api_core.exceptions import AlreadyExists
from google.cloud.firestore import SERVER_TIMESTAMP

from app.core.auth import CurrentUser
from app.core.errors import conflict, unprocessable
from app.schemas import USERNAME_PATTERN, UserProfileIn
from app.services import events as ev

_USERNAME_RE = re.compile(USERNAME_PATTERN)
RESERVED = {"admin", "organizer", "jejakkelana", "support", "system", "null", "undefined"}


def normalize_username(value: str) -> str:
    return value.strip().lstrip("@").lower()


def is_valid_username(username: str) -> bool:
    return bool(_USERNAME_RE.match(username)) and username not in RESERVED


def username_available(db, username: str, uid: str | None = None) -> bool:
    snap = db.collection("usernames").document(username).get()
    return not snap.exists or (uid is not None and (snap.to_dict() or {}).get("uid") == uid)


def _clean_phone(phone: str | None) -> str | None:
    if phone is None:
        return None
    cleaned = re.sub(r"[^\d+]", "", phone)
    return cleaned or None


def get_profile(db, user: CurrentUser) -> dict:
    public = db.collection("users").document(user.uid).get()
    private = ev.private_profile_ref(db, user.uid).get()
    pub = (public.to_dict() or {}) if public.exists else {}
    prv = (private.to_dict() or {}) if private.exists else {}
    return {
        "uid": user.uid,
        "name": pub.get("name") or user.name or "",
        "username": pub.get("username"),
        "photoUrl": pub.get("photoUrl"),
        "phone": prv.get("phone"),
        "language": prv.get("language"),
        "email": prv.get("email") or user.email,
    }


def upsert_profile(db, user: CurrentUser, body: UserProfileIn) -> dict:
    """Buat/ubah profil. Username dicadangkan secara atomik (create() gagal kalau sudah dipakai)."""
    user_ref = db.collection("users").document(user.uid)
    snap = user_ref.get()
    current = (snap.to_dict() or {}) if snap.exists else {}
    old_username = current.get("username")

    new_username = normalize_username(body.username) if body.username else old_username
    if body.username:
        if not is_valid_username(new_username):
            raise unprocessable("USERNAME_INVALID", "Username hanya huruf kecil, angka, titik, dan garis bawah (3–20).")
        if new_username != old_username:
            try:
                db.collection("usernames").document(new_username).create({"uid": user.uid, "createdAt": SERVER_TIMESTAMP})
            except AlreadyExists:
                if not username_available(db, new_username, user.uid):
                    raise conflict("USERNAME_TAKEN", "Username sudah dipakai.") from None

    public = {"name": body.name.strip(), "username": new_username}
    if body.photoUrl is not None:
        public["photoUrl"] = body.photoUrl or None
    if not snap.exists:
        public["createdAt"] = SERVER_TIMESTAMP
    user_ref.set(public, merge=True)

    private: dict = {}
    if user.email:
        private["email"] = user.email
    if body.language is not None:
        private["language"] = body.language
    phone = _clean_phone(body.phone) if body.phone is not None else None
    if body.phone is not None:
        private["phone"] = phone
    if private:
        ev.private_profile_ref(db, user.uid).set(private, merge=True)

    if old_username and new_username != old_username:
        db.collection("usernames").document(old_username).delete()

    # salin nomor HP ke keanggotaan Event supaya bisa dilihat sesama anggota
    if body.phone is not None:
        sync_phone_to_events(db, user.uid, phone)
    return get_profile(db, user)


def sync_phone_to_events(db, uid: str, phone: str | None) -> None:
    profile = ev.private_profile_ref(db, uid).get()
    event_ids = (profile.to_dict() or {}).get("eventIds", []) if profile.exists else []
    for event_id in event_ids:
        ref = ev.member_ref(db, event_id, uid)
        if ref.get().exists:
            ref.update({"phone": phone})


def phone_of(db, uid: str) -> str | None:
    snap = ev.private_profile_ref(db, uid).get()
    return (snap.to_dict() or {}).get("phone") if snap.exists else None
