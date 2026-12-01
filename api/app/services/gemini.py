"""Pembungkus Gemini API dengan structured output (JSON sesuai schema Pydantic)."""

import logging
import threading
from typing import TypeVar

from google import genai
from google.genai import errors, types
from pydantic import BaseModel, ValidationError

from app.core.config import get_settings
from app.core.errors import ApiError, bad_gateway, unavailable

log = logging.getLogger(__name__)
T = TypeVar("T", bound=BaseModel)

LANG_NAMES = {"id": "Bahasa Indonesia", "en": "English"}


def language_name(lang: str) -> str:
    return LANG_NAMES.get(lang, "Bahasa Indonesia")


class GeminiService:
    def __init__(self) -> None:
        self._client: genai.Client | None = None
        self._lock = threading.Lock()

    @property
    def available(self) -> bool:
        return get_settings().gemini_configured

    def _get_client(self) -> genai.Client:
        with self._lock:
            if self._client is None:
                s = get_settings()
                self._client = genai.Client(
                    api_key=s.gemini_api_key,
                    http_options=types.HttpOptions(api_version="v1beta", timeout=s.gemini_timeout_seconds * 1000),
                )
            return self._client

    def generate_json(
        self,
        prompt: str | list,
        schema: type[T],
        *,
        system: str | None = None,
        temperature: float = 0.7,
    ) -> T:
        """Panggil Gemini dengan output JSON. `prompt` bisa teks atau list parts (mis. audio + teks).

        Model dicoba berurutan sesuai GEMINI_MODELS: kalau model penuh (503) / tidak ada (404),
        lanjut ke model berikutnya.
        """
        if not self.available:
            raise unavailable("AI_NOT_CONFIGURED", "Fitur AI belum dikonfigurasi di server (GEMINI_API_KEY).")
        config = types.GenerateContentConfig(
            system_instruction=system,
            response_mime_type="application/json",
            response_schema=schema,
            temperature=temperature,
        )
        res = None
        last_error: ApiError | None = None
        for model in get_settings().gemini_model_list:
            try:
                res = self._get_client().models.generate_content(model=model, contents=prompt, config=config)
                break
            except errors.APIError as exc:
                log.warning("Gemini %s error %s: %s", model, exc.code, str(exc)[:200])
                if exc.code == 429:
                    last_error = ApiError(429, "AI_RATE_LIMITED", "Kuota AI sedang penuh. Coba lagi sebentar.")
                else:
                    last_error = bad_gateway("AI_UNAVAILABLE", "Layanan AI sedang bermasalah.")
                if exc.code in (404, 429, 500, 502, 503, 504):
                    continue  # coba model berikutnya
                raise last_error from None
            except Exception as exc:  # noqa: BLE001 - timeout/jaringan
                log.warning("Gemini %s gagal: %s", model, exc)
                last_error = bad_gateway("AI_UNAVAILABLE", "Layanan AI sedang bermasalah.")
        if res is None:
            raise last_error or bad_gateway("AI_UNAVAILABLE", "Layanan AI sedang bermasalah.")

        parsed = res.parsed
        if isinstance(parsed, schema):
            return parsed
        try:
            return schema.model_validate_json(res.text or "")
        except ValidationError:
            log.warning("Respons Gemini tidak sesuai schema: %r", (res.text or "")[:300])
            raise bad_gateway("AI_BAD_RESPONSE", "Respons AI tidak bisa dibaca. Coba lagi.") from None


_service = GeminiService()


def get_gemini() -> GeminiService:
    return _service
