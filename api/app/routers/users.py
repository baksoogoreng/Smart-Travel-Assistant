from fastapi import APIRouter, Depends, Query, Request

from app.core.auth import CurrentUser, get_current_user
from app.core.deps import get_db
from app.core.ratelimit import RateLimiter
from app.schemas import UsernameCheckOut, UserProfileIn, UserProfileOut
from app.services import users

router = APIRouter(prefix="/users", tags=["users"])

# cek username dipanggil sebelum akun dibuat (tanpa auth) → batasi per IP
username_limiter = RateLimiter(30, 60)


@router.get("/me", response_model=UserProfileOut)
def get_me(user: CurrentUser = Depends(get_current_user), db=Depends(get_db)):
    """Profil milik sendiri (publik + privat)."""
    return users.get_profile(db, user)


@router.put("/me", response_model=UserProfileOut)
def update_me(body: UserProfileIn, user: CurrentUser = Depends(get_current_user), db=Depends(get_db)):
    """Buat/ubah profil setelah register: nama panggilan, username unik, foto, nomor HP, bahasa."""
    return users.upsert_profile(db, user, body)


@router.get("/username-available", response_model=UsernameCheckOut)
def username_available(request: Request, username: str = Query(min_length=1, max_length=32), db=Depends(get_db)):
    """Cek username sebelum register (tanpa auth, dibatasi 30 request/menit per IP)."""
    username_limiter.check(request.client.host if request.client else "unknown")
    name = users.normalize_username(username)
    valid = users.is_valid_username(name)
    return {"username": name, "valid": valid, "available": valid and users.username_available(db, name)}
