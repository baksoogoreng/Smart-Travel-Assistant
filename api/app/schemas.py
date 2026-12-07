"""Schema request/response (camelCase, sesuai JSON yang dipakai Android). Waktu = ISO 8601 UTC."""

from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field

Lang = Literal["id", "en"]


# ---------- umum ----------

class HealthOut(BaseModel):
    status: str
    version: str
    environment: str
    integrations: dict[str, bool]


# ---------- users ----------

USERNAME_PATTERN = r"^[a-z0-9_.]{3,20}$"


class UserProfileIn(BaseModel):
    name: str = Field(min_length=1, max_length=40, description="Nama panggilan (nickname) yang tampil di app")
    username: str | None = Field(default=None, max_length=32, description="Unik, huruf kecil/angka/_/. (3–20); huruf besar & '@' dinormalisasi")
    photoUrl: str | None = Field(default=None, max_length=500)
    phone: str | None = Field(default=None, max_length=24, description="Nomor HP (opsional) untuk tombol Telepon di SOS & Peta")
    language: Literal["id", "en", "system"] | None = None


class UserProfileOut(BaseModel):
    uid: str
    name: str
    username: str | None
    photoUrl: str | None
    phone: str | None
    language: str | None
    email: str | None


class UsernameCheckOut(BaseModel):
    username: str
    valid: bool
    available: bool


# ---------- events ----------

class EventOut(BaseModel):
    id: str
    name: str
    destination: str
    timezone: str
    startAt: datetime
    endAt: datetime
    inviteCode: str
    organizerId: str
    navOrganizerId: str | None = None
    endedEarly: bool
    status: Literal["upcoming", "ongoing", "archived"]
    role: Literal["organizer", "member"] | None = None


class CreateEventIn(BaseModel):
    name: str = Field(min_length=1, max_length=80)
    destination: str = Field(min_length=1, max_length=120)
    timezone: str = Field(description="Zona waktu IANA destinasi, misal Asia/Tokyo")
    startDate: str = Field(description="YYYY-MM-DD (tanggal lokal di zona waktu Event)")
    endDate: str = Field(description="YYYY-MM-DD (tanggal lokal di zona waktu Event)")


class JoinEventIn(BaseModel):
    code: str = Field(min_length=4, max_length=12)


class JoinEventOut(BaseModel):
    event: EventOut
    alreadyMember: bool


class ExtendEventIn(BaseModel):
    endDate: str = Field(description="Tanggal selesai baru YYYY-MM-DD, harus lebih lambat dari sebelumnya")


class ChangeDatesIn(BaseModel):
    startDate: str = Field(description="Tanggal mulai YYYY-MM-DD (tidak bisa diubah kalau Event sudah berjalan)")
    endDate: str = Field(description="Tanggal selesai YYYY-MM-DD (boleh lebih awal atau lebih lambat, asal belum lewat)")


class ChangeDatesOut(EventOut):
    outOfRangeItems: int = Field(description="Jumlah item itinerary yang sekarang di luar tanggal Event dan harus dihapus")


class MemberRoleIn(BaseModel):
    role: Literal["organizer", "member"]


class NavOrganizerIn(BaseModel):
    uid: str | None = Field(default=None, description="Organizer tujuan tombol \"Ke lokasi organizer\"; null = organizer utama")


# ---------- free time ----------

CLOUDINARY_URL = r"^https://res\.cloudinary\.com/.+"


class MeetingPointIn(BaseModel):
    name: str = Field(min_length=1, max_length=120)
    lat: float = Field(ge=-90, le=90)
    lng: float = Field(ge=-180, le=180)


class StartFreeTimeIn(BaseModel):
    durationMinutes: int = Field(ge=5, le=720)
    itineraryItemId: str | None = Field(default=None, description="Pakai lokasi item itinerary sebagai meeting point")
    meetingPoint: MeetingPointIn | None = Field(default=None, description="Atau tentukan meeting point manual")
    radiusM: int | None = Field(default=None, ge=100, le=20000, description="Radius area eksplorasi (opsional)")
    meetingPhotoUrl: str | None = Field(default=None, pattern=CLOUDINARY_URL, description="Foto titik kumpul (Cloudinary)")
    meetingNote: str | None = Field(default=None, max_length=300, description="Catatan titik kumpul, misal 'depan lampion merah'")


class FrameIn(BaseModel):
    """Frame foto kustom (gambar transparan yang sudah diunggah ke Cloudinary)."""
    name: str = Field(min_length=1, max_length=40)
    imageUrl: str = Field(pattern=CLOUDINARY_URL)


class FrameOut(BaseModel):
    id: str
    name: str
    imageUrl: str


class MeetingInfoIn(BaseModel):
    """Ganti foto & catatan titik kumpul sesi aktif. Kirim null untuk menghapus."""
    photoUrl: str | None = Field(default=None, pattern=CLOUDINARY_URL)
    note: str | None = Field(default=None, max_length=300)


class FreeTimeOut(BaseModel):
    id: str
    eventId: str
    startAt: datetime
    endAt: datetime
    meetingName: str
    meetingLat: float
    meetingLng: float
    radiusM: int | None
    meetingPhotoUrl: str | None = None
    meetingNote: str | None = None
    active: bool
    returnedCount: int | None = None
    memberCount: int | None = None


# ---------- sos & notify ----------

class SosIn(BaseModel):
    lat: float = Field(ge=-90, le=90)
    lng: float = Field(ge=-180, le=180)
    accuracyM: float | None = Field(default=None, ge=0)
    batteryPct: int | None = Field(default=None, ge=0, le=100)
    eventId: str | None = Field(default=None, description="Kosong = semua Event berlangsung (guncang HP). Isi = hanya Event ini")


class SosAlertRef(BaseModel):
    eventId: str
    alertId: str
    messageId: str


class SosOut(BaseModel):
    sentTo: list[str] = Field(description="ID Event yang menerima SOS")
    alerts: list[SosAlertRef] = Field(default_factory=list)


class SosAlertOut(BaseModel):
    id: str
    eventId: str
    uid: str
    name: str
    lat: float
    lng: float
    accuracyM: float | None
    batteryPct: int | None
    status: Literal["active", "resolved"]
    resolvedBy: str | None = None


class RemindOut(BaseModel):
    pushed: bool
    notReturnedCount: int
    memberCount: int


class NotifyMessageIn(BaseModel):
    eventId: str
    messageId: str


class NotifyItineraryIn(BaseModel):
    eventId: str
    itemId: str
    change: Literal["created", "updated", "deleted"]
    title: str | None = Field(default=None, description="Wajib untuk change=deleted (item sudah tidak ada)")
    startTime: datetime | None = Field(default=None, description="Untuk change=deleted")


class NotifyOut(BaseModel):
    pushed: bool
    messageId: str | None = None


# ---------- places / weather / route / geocode ----------

PlaceCategory = Literal["all", "food", "cafe", "park", "museum", "shopping", "attraction"]


class PlaceOut(BaseModel):
    id: str
    name: str
    originalName: str
    category: str
    lat: float
    lng: float
    distanceM: int
    cuisine: str | None = None
    openingHours: str | None = None
    website: str | None = None
    photoUrl: str | None = Field(default=None, description="Foto Wikimedia (tampilkan atribusi 'Wikimedia Commons')")
    wikidata: str | None = None
    source: Literal["osm", "wikipedia"] = Field(default="osm", description="wikipedia = cadangan saat Overpass gagal")


class GalleryPhoto(BaseModel):
    title: str
    imageUrl: str
    sourceUrl: str | None = Field(description="Halaman file Commons (wajib bisa dibuka untuk atribusi)")
    author: str | None
    license: str | None


class WeatherCurrent(BaseModel):
    time: str | None
    temperatureC: float | None
    apparentTemperatureC: float | None
    humidity: float | None
    precipitationMm: float | None
    windSpeedKmh: float | None
    weatherCode: int | None
    condition: str
    isDay: bool


class WeatherHour(BaseModel):
    time: str
    temperatureC: float | None
    precipitationProbability: float | None
    weatherCode: int | None
    condition: str


class WeatherOut(BaseModel):
    timezone: str | None
    current: WeatherCurrent
    hourly: list[WeatherHour]
    recommendation: Literal["outdoor", "indoor"]


class RouteOut(BaseModel):
    distanceM: int
    durationS: int
    polyline: str = Field(description="Encoded polyline (precision 5)")
    approximate: bool = Field(description="true = garis lurus karena server rute gagal")


class GeocodeResult(BaseModel):
    name: str
    displayName: str | None
    lat: float
    lng: float
    category: str | None
    type: str | None


class EmergencyNumbers(BaseModel):
    countryCode: str | None
    police: str
    ambulance: str
    fire: str
    general: str
    known: bool = Field(description="false = negara belum ada di tabel, semua nomor default 112")


class ReverseGeocodeOut(BaseModel):
    city: str | None
    region: str | None
    country: str | None
    countryCode: str | None
    flag: str | None
    displayName: str | None
    road: str | None = None
    suburb: str | None = None
    emergency: EmergencyNumbers


# ---------- AI ----------

class RecommendIn(BaseModel):
    eventId: str
    lat: float = Field(ge=-90, le=90)
    lng: float = Field(ge=-180, le=180)
    query: str = Field(min_length=1, max_length=500)
    minutesAvailable: int | None = Field(default=None, ge=10, le=720, description="Kosongkan untuk memakai sisa free time aktif")
    preferences: list[str] = Field(default_factory=list, max_length=10)
    lang: Lang = "id"


class RecommendationOut(BaseModel):
    placeId: str
    name: str
    category: str
    lat: float
    lng: float
    distanceM: int
    reason: str
    estMinutes: int
    indoor: bool
    photoUrl: str | None = None


class RecommendOut(BaseModel):
    summary: str
    minutesAvailable: int
    weatherCondition: str | None
    recommendations: list[RecommendationOut]


class PlaceInsightIn(BaseModel):
    name: str = Field(min_length=1, max_length=200)
    lat: float = Field(ge=-90, le=90)
    lng: float = Field(ge=-180, le=180)
    category: str | None = None
    lang: Lang = "id"


class PhotoSpot(BaseModel):
    name: str
    tip: str


class PlaceInsightOut(BaseModel):
    summary: str
    history: str
    funFacts: list[str]
    mustTry: list[str]
    mustBuy: list[str]
    tips: list[str]
    photoSpots: list[PhotoSpot] = Field(default_factory=list)
    idealMinutes: int | None = Field(default=None, description="Perkiraan waktu kunjungan ideal")
    bestTime: str | None = Field(default=None, description="Waktu terbaik berkunjung (teks singkat)")
    confidence: Literal["high", "medium", "low"]


class TranscribeIn(BaseModel):
    eventId: str
    messageId: str


class TranscribeOut(BaseModel):
    messageId: str
    transcript: str
    language: str | None


# ---------- leaderboard ----------

class LeaderboardEntry(BaseModel):
    uid: str
    name: str
    steps: int
    distanceM: int
    rank: int


class LeaderboardOut(BaseModel):
    date: str = Field(description="YYYY-MM-DD di zona waktu Event")
    entries: list[LeaderboardEntry]
    me: LeaderboardEntry | None


# ---------- recap ----------

class RecapStats(BaseModel):
    days: int
    memberCount: int
    totalSteps: int
    totalDistanceM: int
    photoCount: int
    messageCount: int
    voiceMessageCount: int
    freeTimeSessionCount: int
    checkinOnTimeRate: float | None


class RecapMember(BaseModel):
    steps: int
    distanceM: int
    milestones: list[int]


class RecapPoint(BaseModel):
    title: str | None
    lat: float
    lng: float
    startTime: datetime | None


class RecapPhoto(BaseModel):
    photoId: str
    imageUrl: str | None
    caption: str | None
    milestone: int | None


class RecapOut(BaseModel):
    eventId: str
    generatedAt: datetime
    stats: RecapStats
    me: RecapMember
    itineraryPath: list[RecapPoint]
    highlights: list[RecapPhoto]
    story: str | None


# ---------- voice & uploads ----------

class VoiceTokenIn(BaseModel):
    eventId: str


class VoiceTokenOut(BaseModel):
    appId: str
    channel: str
    uid: int
    token: str
    expiresAt: datetime


class UploadSignatureIn(BaseModel):
    kind: Literal["photo", "voice", "avatar", "frame"]
    eventId: str | None = Field(default=None, description="Wajib untuk photo, voice & frame (frame: organizer saja)")


class UploadSignatureOut(BaseModel):
    uploadUrl: str
    cloudName: str
    apiKey: str
    resourceType: str
    timestamp: int
    folder: str
    allowedFormats: str
    signature: str
