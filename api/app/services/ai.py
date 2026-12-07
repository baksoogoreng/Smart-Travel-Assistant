"""AI Free Time Explorer (F8): rekomendasi tempat & place insight dengan Gemini.

Anti-halusinasi: Gemini hanya boleh memilih dari daftar tempat OSM yang dikirim;
ID yang tidak ada di daftar dibuang sebelum dikirim ke Android.
"""

import logging
from datetime import datetime

import httpx
from google.genai import types
from pydantic import BaseModel, Field

from app.core.auth import CurrentUser
from app.core.cache import SafeTTLCache
from app.core.config import get_settings
from app.core.errors import ApiError, bad_gateway, forbidden, not_found, unprocessable
from app.schemas import PlaceInsightIn, RecommendIn
from app.services import events as ev
from app.services import geocode, places, weather
from app.services.coordination import active_free_time
from app.services.gemini import GeminiService, language_name

log = logging.getLogger(__name__)

DEFAULT_MINUTES = 60
MAX_PLACES_FOR_AI = 60
MAX_RECOMMENDATIONS = 5

_insight_cache = SafeTTLCache(maxsize=1024, ttl=24 * 3600)


# ---------- schema output Gemini ----------

class _AiPick(BaseModel):
    placeId: str
    reason: str
    estMinutes: int
    indoor: bool


class _AiRecommendation(BaseModel):
    summary: str
    recommendations: list[_AiPick]


class _AiPhotoSpot(BaseModel):
    name: str
    tip: str


class _AiInsight(BaseModel):
    summary: str
    history: str
    funFacts: list[str]
    mustTry: list[str]
    mustBuy: list[str]
    tips: list[str]
    photoSpots: list[_AiPhotoSpot] = Field(default_factory=list)
    idealMinutes: int | None = None
    bestTime: str | None = None
    confidence: str


class _AiTranscript(BaseModel):
    transcript: str
    language: str | None = None


SYSTEM_GUIDE = (
    "You are a friendly local travel guide inside a group-travel app. "
    "Be concise, practical, and honest. Never invent places. "
    "Write plain text only: no markdown, no emoji, no decorative Unicode letters. "
    "Write every name in Latin script; romanize local names (e.g. Senso-ji, not 浅草寺)."
)


def _radius_for(minutes: int) -> int:
    # waktu jalan pulang-pergi kira-kira separuh waktu yang tersedia
    return max(400, min(2000, minutes * 25))


def recommend(
    db, http: httpx.Client, gemini: GeminiService, user: CurrentUser, body: RecommendIn, now: datetime
) -> dict:
    event, _ = ev.require_member(db, body.eventId, user.uid)

    minutes = body.minutesAvailable
    if minutes is None:
        session = active_free_time(db, body.eventId, now)
        minutes = int((ev.as_utc(session["endAt"]) - now).total_seconds() // 60) if session else DEFAULT_MINUTES
        minutes = max(10, minutes)

    candidates = places.nearby_places(
        http, body.lat, body.lng, radius=_radius_for(minutes), lang=body.lang, limit=MAX_PLACES_FOR_AI, with_photos=False
    )
    try:
        wx = weather.get_weather(http, body.lat, body.lng)
    except ApiError:
        wx = None

    if not candidates:
        return {"summary": "", "minutesAvailable": minutes, "weatherCondition": wx and wx["current"]["condition"], "recommendations": []}

    lines = [
        f"{p['id']} | {p['name']} | {p['category']} | {p['distanceM']} m"
        + (f" | cuisine: {p['cuisine']}" if p.get("cuisine") else "")
        for p in candidates
    ]
    weather_line = (
        f"{wx['current']['condition']}, {wx['current']['temperatureC']}°C, suggestion: {wx['recommendation']}"
        if wx else "unknown"
    )
    prompt = (
        f"Destination: {event.get('destination')}\n"
        f"Traveler request: {body.query}\n"
        f"Preferences: {', '.join(body.preferences) or '-'}\n"
        f"Time available: {minutes} minutes (must return to the group in time)\n"
        f"Weather: {weather_line}\n\n"
        "Nearby places (id | name | category | walking distance):\n" + "\n".join(lines) + "\n\n"
        f"Pick at most {MAX_RECOMMENDATIONS} places ONLY from the list above (use the exact id). "
        "Order them as a sensible plan that fits the time, including walking. "
        "Prefer indoor places if the weather suggestion is indoor. "
        f"Write `summary` (2-3 sentences) and each `reason` (1 sentence) in {language_name(body.lang)}. "
        "estMinutes = suggested minutes to spend there."
    )
    result = gemini.generate_json(prompt, _AiRecommendation, system=SYSTEM_GUIDE, temperature=0.6)

    by_id = {p["id"]: p for p in candidates}
    recs, seen = [], set()
    for pick in result.recommendations:
        place = by_id.get(pick.placeId)
        if place is None or pick.placeId in seen:
            continue  # buang ID yang tidak ada di daftar (halusinasi)
        seen.add(pick.placeId)
        recs.append({
            "placeId": place["id"],
            "name": place["name"],
            "category": place["category"],
            "lat": place["lat"],
            "lng": place["lng"],
            "distanceM": place["distanceM"],
            "reason": pick.reason,
            "estMinutes": max(5, pick.estMinutes),
            "indoor": pick.indoor,
            "photoUrl": place.get("photoUrl"),
            "wikidata": place.get("wikidata"),
        })
    recs = recs[:MAX_RECOMMENDATIONS]
    places.add_photos(http, recs)
    for r in recs:
        r.pop("wikidata", None)
    return {
        "summary": result.summary,
        "minutesAvailable": minutes,
        "weatherCondition": wx["current"]["condition"] if wx else None,
        "recommendations": recs,
    }


def place_insight(http: httpx.Client, gemini: GeminiService, body: PlaceInsightIn) -> dict:
    key = (body.name.strip().lower(), round(body.lat, 3), round(body.lng, 3), body.lang)

    def generate() -> dict:
        try:
            area = geocode.reverse(http, body.lat, body.lng, body.lang)
            where = ", ".join(x for x in (area.get("city"), area.get("country")) if x)
        except ApiError:
            where = ""
        prompt = (
            f"Place: {body.name}\n"
            f"Category: {body.category or '-'}\n"
            f"Location: {where or '-'} ({body.lat:.5f}, {body.lng:.5f})\n\n"
            f"Write in {language_name(body.lang)} for a traveler standing nearby: "
            "`summary` (2 sentences), `history` (short paragraph), `funFacts` (2-4), "
            "`mustTry` local food/drinks nearby (2-4), `mustBuy` souvenirs (2-4), `tips` (2-4 practical tips), "
            "`photoSpots` (2-3 best photo spots at/around this place: `name` + one-sentence `tip`), "
            "`idealMinutes` (typical visit length in minutes), `bestTime` (best time to visit, a few words). "
            "If you are not sure about this specific place, keep it general about the area and set "
            "`confidence` to \"low\"; otherwise \"high\" or \"medium\"."
        )
        r = gemini.generate_json(prompt, _AiInsight, system=SYSTEM_GUIDE, temperature=0.5)
        out = r.model_dump()
        if out["confidence"] not in ("high", "medium", "low"):
            out["confidence"] = "medium"
        if out.get("idealMinutes") is not None:
            out["idealMinutes"] = max(5, min(600, out["idealMinutes"]))
        return out

    return _insight_cache.get_or_set(key, generate)


# ---------- transkrip voice message ----------

MAX_AUDIO_BYTES = 3 * 1024 * 1024  # 60 detik m4a ±0,5 MB; batas aman
AUDIO_MIME = {
    "m4a": "audio/mp4", "mp4": "audio/mp4", "aac": "audio/aac", "mp3": "audio/mpeg",
    "ogg": "audio/ogg", "opus": "audio/ogg", "wav": "audio/wav", "webm": "audio/webm",
}


def _audio_mime(url: str) -> str:
    ext = url.split("?", 1)[0].rsplit(".", 1)[-1].lower()
    return AUDIO_MIME.get(ext, "audio/mp4")


def transcribe_message(db, http: httpx.Client, gemini: GeminiService, user: CurrentUser, event_id: str, message_id: str) -> dict:
    """Transkrip voice message (Gemini menerima audio). Hasil disimpan di `messages/{id}.transcript`.

    Dipanggil pengirim setelah voice message terkirim. Kalau sudah ada transkrip, langsung dikembalikan.
    """
    ev.require_member(db, event_id, user.uid)
    ref = ev.event_ref(db, event_id).collection("messages").document(message_id)
    snap = ref.get()
    if not snap.exists:
        raise not_found("MESSAGE_NOT_FOUND", "Pesan tidak ditemukan.")
    msg = snap.to_dict()
    if msg.get("transcript"):
        return {"messageId": message_id, "transcript": msg["transcript"], "language": msg.get("transcriptLang")}
    if msg.get("senderId") != user.uid:
        raise forbidden("NOT_MESSAGE_SENDER", "Hanya pengirim yang bisa meminta transkrip.")
    audio_url = msg.get("audioUrl") or ""
    cloud = get_settings().cloudinary_cloud_name
    if msg.get("type") not in ("voice", "announcement") or not audio_url:
        raise unprocessable("NOT_A_VOICE_MESSAGE", "Pesan ini bukan voice message.")
    if not cloud or not audio_url.startswith(f"https://res.cloudinary.com/{cloud}/"):
        raise unprocessable("AUDIO_URL_NOT_ALLOWED", "Audio harus berasal dari Cloudinary milik server.")

    try:
        res = http.get(audio_url, timeout=20)
        res.raise_for_status()
        audio = res.content
    except httpx.HTTPError as exc:
        log.warning("Unduh audio gagal: %s", exc)
        raise bad_gateway("AUDIO_UNAVAILABLE", "Audio tidak bisa diunduh.") from None
    if len(audio) > MAX_AUDIO_BYTES:
        raise unprocessable("AUDIO_TOO_LARGE", "Audio terlalu besar untuk ditranskrip.")

    prompt = [
        types.Part.from_bytes(data=audio, mime_type=_audio_mime(audio_url)),
        "Transcribe this short voice message from a group-travel chat exactly as spoken, "
        "in the original language. Return `transcript` (plain text, no timestamps) and `language` "
        "(ISO 639-1 code). If there is no speech, return an empty transcript.",
    ]
    result = gemini.generate_json(prompt, _AiTranscript, temperature=0.0)
    text = result.transcript.strip()[:2000]
    ref.update({"transcript": text, "transcriptLang": result.language})
    return {"messageId": message_id, "transcript": text, "language": result.language}
