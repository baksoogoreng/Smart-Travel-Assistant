from functools import lru_cache
from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Semua konfigurasi dari environment variable / file .env (lihat .env.example)."""

    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    app_env: str = "development"
    log_level: str = "INFO"

    # Firebase Admin (service account). Isi salah satu.
    firebase_credentials_path: str = "secrets/firebase-service-account.json"
    firebase_credentials_json: str = ""

    # Gemini
    gemini_api_key: str = ""
    # Dicoba berurutan: kalau model pertama penuh (503) / tidak tersedia (404), pakai berikutnya.
    gemini_models: str = "gemini-3.5-flash,gemini-3.5-flash-lite,gemini-2.5-flash"
    gemini_timeout_seconds: int = 30
    ai_rate_limit_per_minute: int = 10

    # Agora (live push-to-talk, F5b)
    feature_live_voice: bool = True
    agora_app_id: str = ""
    agora_app_certificate: str = ""
    agora_token_ttl_seconds: int = 14400

    # Cloudinary (signed upload)
    cloudinary_cloud_name: str = ""
    cloudinary_api_key: str = ""
    cloudinary_api_secret: str = ""
    cloudinary_root_folder: str = "smart-travel"

    # Layanan OSM & cuaca
    http_user_agent: str = "JejakKelana/0.2 (student project)"
    http_timeout_seconds: float = 20
    # Beberapa server Overpass (dipisah koma). Dicoba berurutan; yang terakhir berhasil dicoba duluan.
    overpass_urls: str = (
        "https://overpass-api.de/api/interpreter,"
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter,"
        "https://overpass.kumi.systems/api/interpreter"
    )
    overpass_timeout_seconds: float = 10
    nominatim_url: str = "https://nominatim.openstreetmap.org"
    osrm_url: str = "https://routing.openstreetmap.de/routed-foot"
    open_meteo_url: str = "https://api.open-meteo.com/v1/forecast"
    # Foto tempat (Wikimedia, tanpa key)
    wikidata_url: str = "https://www.wikidata.org/w/api.php"
    commons_url: str = "https://commons.wikimedia.org/w/api.php"
    # Cadangan data tempat saat semua server Overpass gagal ({lang} diganti id/en)
    wikipedia_url: str = "https://{lang}.wikipedia.org/w/api.php"

    @property
    def gemini_model_list(self) -> list[str]:
        return [m.strip() for m in self.gemini_models.split(",") if m.strip()]

    @property
    def overpass_url_list(self) -> list[str]:
        return [u.strip() for u in self.overpass_urls.split(",") if u.strip()]

    @property
    def firebase_configured(self) -> bool:
        return bool(self.firebase_credentials_json) or (
            bool(self.firebase_credentials_path) and Path(self.firebase_credentials_path).is_file()
        )

    @property
    def gemini_configured(self) -> bool:
        return bool(self.gemini_api_key)

    @property
    def agora_configured(self) -> bool:
        return bool(self.agora_app_id and self.agora_app_certificate)

    @property
    def cloudinary_configured(self) -> bool:
        return bool(self.cloudinary_cloud_name and self.cloudinary_api_key and self.cloudinary_api_secret)


@lru_cache
def get_settings() -> Settings:
    return Settings()
