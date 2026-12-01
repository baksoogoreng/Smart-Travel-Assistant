from fastapi import APIRouter

from app import __version__
from app.core.config import get_settings
from app.schemas import HealthOut

router = APIRouter(tags=["health"])


@router.get("/health", response_model=HealthOut)
def health() -> dict:
    """Cek server hidup + integrasi mana yang sudah dikonfigurasi (tanpa auth, aman untuk ping)."""
    s = get_settings()
    return {
        "status": "ok",
        "version": __version__,
        "environment": s.app_env,
        "integrations": {
            "firebase": s.firebase_configured,
            "gemini": s.gemini_configured,
            "agora": s.agora_configured and s.feature_live_voice,
            "cloudinary": s.cloudinary_configured,
        },
    }
