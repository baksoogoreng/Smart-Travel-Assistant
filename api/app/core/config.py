from functools import lru_cache

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    gemini_api_key: str = ""
    gemini_model: str = "gemini-flash-latest"

    firebase_credentials_path: str = ""
    firebase_credentials_json: str = ""

    agora_app_id: str = ""
    agora_app_certificate: str = ""
    agora_token_ttl_seconds: int = 14400

    http_user_agent: str = "SmartTravelAssistant/0.1 (student project)"
    overpass_url: str = "https://overpass-api.de/api/interpreter"
    nominatim_url: str = "https://nominatim.openstreetmap.org"
    osrm_url: str = "https://router.project-osrm.org"
    open_meteo_url: str = "https://api.open-meteo.com/v1/forecast"

    feature_live_voice: bool = True


@lru_cache
def get_settings() -> Settings:
    return Settings()
