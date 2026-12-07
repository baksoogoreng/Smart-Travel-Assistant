# Kontrak API (untuk tim mobile)

Backend: FastAPI di `api/`. Dokumentasi interaktif (bisa dicoba langsung) ada di `GET /docs` server yang sedang jalan; skema mentah di `GET /openapi.json`.

- **Base URL:** `BuildConfig.API_BASE_URL` (lihat `mobile-android/README.md`)
- **Format:** JSON, nama field camelCase
- **Waktu:** ISO 8601 UTC (`2026-12-02T05:00:00Z`). Tampilkan dengan zona waktu Event (`event.timezone`, format IANA).
- **Bahasa:** endpoint yang menghasilkan teks menerima `lang` = `id` | `en`

## 1. Autentikasi

Semua endpoint kecuali `GET /health` wajib membawa header:

```
Authorization: Bearer <Firebase ID token>
```

`AuthInterceptor` di Android sudah menambahkannya otomatis.

## 2. Format Error

```json
{ "detail": { "code": "EVENT_ARCHIVED", "message": "Event sudah selesai (arsip) dan tidak bisa diubah." } }
```

Tampilkan pesan berdasarkan `detail.code` (pakai `strings.xml`, jangan tampilkan `message` mentah ke user). Error validasi bawaan FastAPI berupa `422` dengan `detail` berbentuk **list**.

| HTTP | Code | Arti |
|---|---|---|
| 401 | `UNAUTHENTICATED`, `INVALID_TOKEN`, `TOKEN_EXPIRED` | Token kosong/salah/kedaluwarsa → ambil token baru (`getIdToken(true)`) |
| 403 | `NOT_A_MEMBER`, `ORGANIZER_ONLY`, `NOT_MESSAGE_SENDER` | Tidak punya akses |
| 404 | `EVENT_NOT_FOUND`, `INVITE_NOT_FOUND`, `MEMBER_NOT_FOUND`, `MESSAGE_NOT_FOUND`, `ITINERARY_ITEM_NOT_FOUND`, `FREETIME_NOT_FOUND`, `SOS_NOT_FOUND` | Data tidak ada |
| 409 | `EVENT_ARCHIVED`, `EVENT_NOT_ONGOING`, `EVENT_NOT_ARCHIVED`, `FREETIME_NOT_ACTIVE`, `ORGANIZER_CANNOT_LEAVE`, `USERNAME_TAKEN` | Status tidak cocok |
| 410 | `EVENT_ARCHIVED` | Gabung ke Event yang sudah selesai |
| 422 | `INVALID_TIMEZONE`, `INVALID_DATE`, `INVALID_DATE_RANGE`, `EVENT_ALREADY_ENDED`, `EVENT_TOO_LONG`, `INVALID_END_DATE`, `MEETING_POINT_REQUIRED`, `ITEM_HAS_NO_LOCATION`, `TITLE_REQUIRED`, `EVENT_ID_REQUIRED`, `USERNAME_INVALID`, `NOT_A_VOICE_MESSAGE`, `AUDIO_URL_NOT_ALLOWED`, `AUDIO_TOO_LARGE` | Input tidak valid |
| 429 | `RATE_LIMITED`, `AI_RATE_LIMITED` | Terlalu sering (AI: default 10 request/menit per user) |
| 502 | `PLACES_UNAVAILABLE`, `WEATHER_UNAVAILABLE`, `GEOCODE_UNAVAILABLE`, `AI_UNAVAILABLE`, `AI_BAD_RESPONSE`, `AUDIO_UNAVAILABLE` | Layanan luar bermasalah → tampilkan "coba lagi" |
| 503 | `FIREBASE_NOT_CONFIGURED`, `AI_NOT_CONFIGURED`, `UPLOADS_NOT_CONFIGURED`, `LIVE_VOICE_NOT_CONFIGURED`, `LIVE_VOICE_DISABLED` | Fitur belum diaktifkan di server → sembunyikan/nonaktifkan fiturnya |

## 3. Lewat API atau langsung ke Firestore?

| Aksi | Lewat | Catatan |
|---|---|---|
| Profil (nama, username unik, foto, nomor HP, bahasa) | **API** `PUT /users/me` | `users/{uid}` tidak bisa ditulis dari app |
| Buat / gabung Event | **API** | Kode undangan unik, pesan sistem otomatis |
| Perpanjang / akhiri / hapus Event | **API** | Validasi + push otomatis |
| Keluar / keluarkan anggota | **API** | |
| Mulai / akhiri free time | **API** | Push + pesan sistem otomatis |
| SOS & tandai aman | **API** | `sosAlerts/{id}` hanya ditulis server |
| Ingatkan anggota yang belum kembali | **API** | Push ke topic; HP yang sudah check-in mengabaikannya |
| Edit nama/destinasi Event, pin pengumuman | Firestore | Hanya organizer, selama belum arsip |
| Itinerary (tambah/ubah/hapus) | Firestore → lalu `POST /notify/itinerary` | Server memposting pesan sistem + push kalau perlu |
| Kirim chat (teks/voice/pengumuman/foto/tempat) | Firestore → lalu `POST /notify/message` | Supaya pesan tetap tersimpan saat offline. Voice: pengirim lalu memanggil `POST /ai/transcribe` |
| Tandai didengar, soft delete pesan, `lastReadAt` | Firestore | |
| Share lokasi, check-in free time | Firestore | |
| Pesan sistem `checkin` & `milestone` | Firestore | Pesan sistem lain hanya boleh dibuat server |
| Foto album (metadata) | Firestore (setelah upload ke Cloudinary) | Ditulis sekali saat create; update hanya `likedBy` (like story) |
| Aktivitas (langkah & rute) | Firestore `activities/{id}` | Field `uid`, `eventId`, `startAt`, `steps`, `distanceM`, `polyline` |

Mengubah data Firestore langsung (tanpa API) untuk aksi di baris "API" akan ditolak oleh Security Rules.

## 4. Endpoint

### Health

`GET /health` (tanpa auth)
```json
{ "status": "ok", "version": "0.2.0", "environment": "production",
  "integrations": { "firebase": true, "gemini": true, "agora": false, "cloudinary": true } }
```
Pakai `integrations` untuk menyembunyikan fitur yang belum aktif (misal live push-to-talk).

### Profil

| Method & Path | Body / Query | Respons |
|---|---|---|
| `GET /users/me` | – | `UserProfileOut` |
| `PUT /users/me` | `{name, username?, photoUrl?, phone?, language?: id\|en\|system}` | `UserProfileOut` |
| `GET /users/username-available` (**tanpa auth**, 30/menit per IP) | `?username=` | `{username, valid, available}` |

```json
// UserProfileOut
{ "uid": "uidDimas", "name": "Dimas", "username": "dimas.k", "photoUrl": null, "phone": "+628123456", "language": "en", "email": "dimas@mail.com" }
```
- Username dinormalisasi (huruf kecil, tanpa `@`), pola `^[a-z0-9_.]{3,20}$`, unik lewat koleksi `usernames/{username}` (server). Username lama otomatis dilepas.
- `phone` disalin ke `events/{id}/members/{uid}.phone` untuk semua Event user (tombol **Telepon** di SOS/Peta), dan otomatis saat buat/gabung Event.
- Alur register di app: cek `username-available` → `createUserWithEmailAndPassword` → `PUT /users/me`.

### Event

Semua respons Event memakai bentuk `EventOut`:
```json
{
  "id": "aB3dE...", "name": "Tokyo Trip 2026", "destination": "Tokyo", "timezone": "Asia/Tokyo",
  "startAt": "2026-11-30T15:00:00Z", "endAt": "2026-12-05T14:59:59Z",
  "inviteCode": "JKV7Q2", "organizerId": "uidRani", "endedEarly": false,
  "status": "ongoing", "role": "organizer"
}
```
`status`: `upcoming` | `ongoing` | `archived`. Status juga bisa dihitung di app dari `startAt`/`endAt`.

| Method & Path | Body | Respons | Siapa |
|---|---|---|---|
| `POST /events` | `{name, destination, timezone, startDate, endDate}` (tanggal `YYYY-MM-DD` lokal) | `201 EventOut` | Semua user |
| `POST /events/join` | `{code}` (huruf kecil/strip diabaikan) | `{event: EventOut, alreadyMember}` | Semua user |
| `POST /events/{id}/extend` | `{endDate}` | `EventOut` | Organizer, belum arsip |
| `PUT /events/{id}/dates` | `{startDate, endDate}` | `EventOut + outOfRangeItems` | Organizer, belum arsip. Tanggal mulai terkunci kalau Event sudah berjalan; tanggal selesai harus belum lewat. Item itinerary di luar tanggal baru tidak dihapus server (app menandai merah, organizer menghapus) |
| `PUT /events/{id}/members/{uid}/role` | `{role: organizer\|member}` | `EventOut` | Organizer utama saja. Menjadikan anggota co-organizer / kembali member. Navigasi organizer tidak berubah |
| `PUT /events/{id}/nav-organizer` | `{uid?}` | `EventOut` | Organizer utama saja. Tujuan "Ke lokasi organizer" anggota (`navOrganizerId`, harus organizer); `uid` kosong = kembali ke organizer utama |
| `POST /events/{id}/frames` | `{name, imageUrl}` | `{id, name, imageUrl}` | Organizer, belum arsip. Simpan frame foto kustom (gambar sudah di Cloudinary). Rasio hasil foto mengikuti rasio gambar frame |
| `DELETE /events/{id}/frames/{fid}` | – | 204 | Organizer. Hapus frame kustom |
| `PUT /events/{id}/freetime/{sid}/meeting` | `{photoUrl?, note?}` | `FreeTimeOut` | Organizer, sesi aktif. Ganti/hapus foto & catatan titik kumpul; pesan lama di chat dihapus, yang baru dikirim (`meetingPoint: true`). Juga bisa diisi saat mulai: `meetingPhotoUrl`, `meetingNote` di `POST .../freetime` |
| `POST /events/{id}/end` | – | `EventOut` (status `archived`) | Organizer, belum arsip |
| `DELETE /events/{id}` | – | `204` | Organizer |
| `DELETE /events/{id}/members/{uid}` | – | `204` | Diri sendiri (keluar) atau organizer (mengeluarkan) |

Setelah buat/gabung, **subscribe FCM topic** `event_{id}`. Setelah keluar/dikeluarkan/Event dihapus, **unsubscribe**.

### Free time

| Method & Path | Body | Respons |
|---|---|---|
| `POST /events/{id}/freetime` | `{durationMinutes, itineraryItemId?, meetingPoint?: {name, lat, lng}, radiusM?}` | `201 FreeTimeOut` |
| `POST /events/{id}/freetime/{sessionId}/end` | – | `FreeTimeOut` + `returnedCount`, `memberCount` |
| `POST /events/{id}/freetime/{sessionId}/remind` | – | `{pushed, notReturnedCount, memberCount}` — organizer, maks 1×/menit (`429 RATE_LIMITED`) |

```json
{ "id": "s1", "eventId": "aB3dE", "startAt": "...", "endAt": "...", "meetingName": "Kaminarimon",
  "meetingLat": 35.711, "meetingLng": 139.796, "radiusM": 1000, "active": true }
```
Isi salah satu: `itineraryItemId` (pakai lokasi item) atau `meetingPoint`. Hanya organizer, saat Event `ongoing`. Sesi aktif sebelumnya otomatis ditutup. Reminder 15/5 menit dijadwalkan di HP dari `endAt`.

### SOS

`POST /sos` · body `{lat, lng, accuracyM?, batteryPct?, eventId?}` →
```json
{ "sentTo": ["eventId1"], "alerts": [ { "eventId": "eventId1", "alertId": "a1", "messageId": "m9" } ] }
```
- `eventId` kosong = semua Event yang sedang berlangsung (SOS guncang HP); diisi = hanya Event itu (tombol SOS di Event).
- Server membuat `events/{id}/sosAlerts/{alertId}` (`uid, name, lat, lng, accuracyM, batteryPct, status: active|resolved, messageId, resolvedBy`) + pesan sistem `sos` + push prioritas tinggi.
- App pengirim sebaiknya menyalakan share lokasi supaya posisi terbaru terlihat (`locations/{uid}`).

`POST /events/{id}/sos/{alertId}/resolve` → `SosAlertOut` (`status: resolved`). Hanya organizer atau pengirim SOS; idempoten. Membuat pesan sistem `sos_resolved` + push.

### Notifikasi setelah menulis ke Firestore

| Method & Path | Body | Respons |
|---|---|---|
| `POST /notify/message` | `{eventId, messageId}` | `{pushed, messageId}` |
| `POST /notify/itinerary` | `{eventId, itemId, change: created\|updated\|deleted, title?, startTime?}` | `{pushed, messageId}` |

- `/notify/message` hanya boleh dipanggil pengirim pesan. Pengumuman dikirim dengan prioritas tinggi.
- `/notify/itinerary` hanya organizer. Server **selalu** memposting pesan sistem `itinerary_{change}`; push hanya dikirim kalau Event berlangsung dan item-nya hari ini (zona waktu Event). Untuk `deleted`, kirim `title` (dan `startTime`) karena item sudah tidak ada.

### Tempat, cuaca, rute, lokasi

| Method & Path | Query | Respons |
|---|---|---|
| `GET /places/nearby` | `lat, lng, radius=1000 (100–5000), category=all\|food\|cafe\|park\|museum\|shopping\|attraction, lang, limit=50, sort=distance\|notable` | `[PlaceOut]` |
| `GET /places/gallery` | `lat, lng, radius=300 (50–2000), limit=8 (≤30)` | `[GalleryPhoto]` foto Wikimedia Commons di sekitar titik |
| `GET /weather` | `lat, lng` | `WeatherOut` |
| `GET /route` | `fromLat, fromLng, toLat, toLng` | `RouteOut` |
| `GET /geocode/search` | `q, lang, limit=5` | `[GeocodeResult]` |
| `GET /geocode/reverse` | `lat, lng, lang` | `ReverseGeocodeOut` (+ jalan, area, nomor darurat) |
| `GET /events/{id}/leaderboard` | `date=YYYY-MM-DD?` (default hari ini, zona Event) | `{date, entries: [{uid, name, steps, distanceM, rank}], me}` |

```json
// PlaceOut
{ "id": "osm:node/123", "name": "Senso-ji", "originalName": "浅草寺", "category": "attraction",
  "lat": 35.7115, "lng": 139.7966, "distanceM": 110, "cuisine": null, "openingHours": "06:00-17:00", "website": null,
  "photoUrl": "https://commons.wikimedia.org/wiki/Special:FilePath/Sensoji.jpg?width=640", "wikidata": "Q1061049", "source": "osm" }

// GalleryPhoto (tampilkan atribusi author/license + link sourceUrl)
{ "title": "Lentera raksasa", "imageUrl": "https://upload.wikimedia.org/...", "sourceUrl": "https://commons.wikimedia.org/wiki/File:...",
  "author": "Jane", "license": "CC BY 2.0" }

// WeatherOut (condition: clear, partly_cloudy, cloudy, fog, drizzle, rain, snow, thunderstorm, unknown)
{ "timezone": "Asia/Tokyo",
  "current": { "time": "2026-12-02T14:00", "temperatureC": 12.5, "apparentTemperatureC": 11, "humidity": 60,
               "precipitationMm": 0, "windSpeedKmh": 9, "weatherCode": 1, "condition": "partly_cloudy", "isDay": true },
  "hourly": [ { "time": "2026-12-02T15:00", "temperatureC": 12, "precipitationProbability": 10, "weatherCode": 3, "condition": "cloudy" } ],
  "recommendation": "outdoor" }

// RouteOut (polyline = encoded polyline precision 5)
{ "distanceM": 1560, "durationS": 1248, "polyline": "e~xxE...", "approximate": false }

// ReverseGeocodeOut (untuk caption "10K Steps in Japan 🇯🇵")
{ "city": "Taito", "region": "Tokyo", "country": "Japan", "countryCode": "JP", "flag": "🇯🇵", "displayName": "Taito, Tokyo, Japan",
  "road": "Kaminarimon-dori", "suburb": "Asakusa",
  "emergency": { "countryCode": "JP", "police": "110", "ambulance": "119", "fire": "119", "general": "112", "known": true } }
```

Catatan:
- `places/nearby` memakai server Overpass publik yang kadang lambat atau penuh (timeout 10 detik per server). Kalau semua gagal, kategori `all/attraction/museum/park` memakai **cadangan Wikipedia** (`source: "wikipedia"`, tempat terkenal saja); kategori lain → `502 PLACES_UNAVAILABLE`. Hasil di-cache 30 menit per area ±100 m.
- `photoUrl` dari tag OSM `wikimedia_commons`/`image` atau Wikidata (P18); bisa `null`. `sort=notable` mendahulukan tempat yang punya Wikidata/foto.
- `emergency`: tabel nomor darurat per negara di server; `known: false` = belum ada di tabel, semua nomor 112.
- `route` tidak pernah gagal karena server rute: kalau gagal, dikembalikan garis lurus dengan `approximate: true` (tampilkan sebagai garis putus-putus).
- `geocode/search`: beri debounce ±500 ms di Android. Server membatasi ke 1 request/detik ke Nominatim.

### AI (Gemini)

| Method & Path | Body | Respons |
|---|---|---|
| `POST /ai/recommend` | `{eventId, lat, lng, query, minutesAvailable?, preferences?, lang}` | `RecommendOut` |
| `POST /ai/place-insight` | `{name, lat, lng, category?, lang}` | `PlaceInsightOut` |
| `POST /ai/transcribe` | `{eventId, messageId}` | `{messageId, transcript, language}` — pengirim voice; disimpan ke `messages/{id}.transcript` |

```json
// RecommendOut
{ "summary": "Dengan 90 menit, mulai dari Senso-ji lalu ...", "minutesAvailable": 90, "weatherCondition": "clear",
  "recommendations": [ { "placeId": "osm:node/123", "name": "Senso-ji", "category": "attraction", "lat": 35.71, "lng": 139.79,
                         "distanceM": 110, "reason": "Ikonik, 2 menit jalan kaki", "estMinutes": 30, "indoor": false } ] }

// PlaceInsightOut (confidence "low" = AI kurang yakin soal tempat ini → tampilkan disclaimer)
{ "summary": "...", "history": "...", "funFacts": ["..."], "mustTry": ["ningyo-yaki"], "mustBuy": ["..."],
  "tips": ["..."], "photoSpots": [ { "name": "Gerbang Kaminarimon", "tip": "Berdiri tepat di bawah lentera" } ],
  "idealMinutes": 90, "bestTime": "Pagi 06.00–08.30", "confidence": "high" }
```
- `minutesAvailable` kosong → server memakai sisa waktu free time aktif (default 60 menit).
- Rekomendasi hanya berisi tempat yang benar-benar ada di data OSM.
- Kalau `503 AI_NOT_CONFIGURED` / `502` / `429`: tampilkan daftar `places/nearby` biasa sebagai fallback.
- Respons bisa 5–20 detik (Overpass + Gemini) → tampilkan loading. Server mencoba beberapa model (`GEMINI_MODELS`) kalau model pertama penuh.
- `recommendations[].photoUrl` ikut diisi (Wikimedia) bila ada.
- `transcribe`: audio harus dari Cloudinary milik server (`res.cloudinary.com/<cloud>/`), maks 3 MB. Kalau sudah ada transkrip, langsung dikembalikan tanpa memanggil AI.

### Rekap Perjalanan

`GET /events/{id}/recap?lang=id` (anggota, Event sudah `archived`, kalau belum → `409 EVENT_NOT_ARCHIVED`)

```json
{ "eventId": "aB3dE", "generatedAt": "...",
  "stats": { "days": 5, "memberCount": 20, "totalSteps": 312000, "totalDistanceM": 228000, "photoCount": 140,
             "messageCount": 530, "voiceMessageCount": 61, "freeTimeSessionCount": 4, "checkinOnTimeRate": 0.94 },
  "me": { "steps": 12430, "distanceM": 8900, "milestones": [5000, 10000] },
  "itineraryPath": [ { "title": "Skytree", "lat": 35.71, "lng": 139.81, "startTime": "..." } ],
  "highlights": [ { "photoId": "p2", "imageUrl": "https://...", "caption": "10K Steps in Japan 🇯🇵", "milestone": 10000 } ],
  "story": "Selama 5 hari di Tokyo, rombongan ..." }
```
Dibuat sekali saat pertama dibuka lalu disimpan. `story` bisa `null` kalau AI tidak tersedia.

### Live push-to-talk (F5b)

`POST /voice/token` · body `{eventId}` → `{appId, channel, uid, token, expiresAt}`

Join channel Agora `channel` dengan `uid` & `token`. Minta token baru sebelum `expiresAt` (default 4 jam). Cek `integrations.agora` di `/health` sebelum menampilkan fitur.

### Upload file (Cloudinary)

`POST /uploads/signature` · body `{kind: photo|voice|avatar|frame, eventId?}` → `UploadSignatureOut`

| `kind` | `eventId` | Siapa | Folder | Format |
|---|---|---|---|---|
| `photo` | wajib | anggota, Event belum arsip | `<root>/events/{id}/photos` | jpg, jpeg, png, webp, heic |
| `voice` | wajib | anggota, Event belum arsip | `<root>/events/{id}/voices` | m4a, **mp4** (m4a dideteksi Cloudinary sebagai mp4), aac, mp3, ogg, opus, wav |
| `frame` | wajib | **organizer**, Event belum arsip (`403 ORGANIZER_ONLY` kalau bukan) | `<root>/events/{id}/frames` | png, webp (transparan) |
| `avatar` | – | user sendiri | `<root>/users/{uid}` | jpg, jpeg, png, webp |

```json
{ "uploadUrl": "https://api.cloudinary.com/v1_1/<cloud>/image/upload", "cloudName": "<cloud>", "apiKey": "123...",
  "resourceType": "image", "timestamp": 1764651600, "folder": "smart-travel/events/aB3dE/photos",
  "allowedFormats": "jpg,jpeg,png,webp,heic", "signature": "a1b2..." }
```

Lalu upload langsung dari HP (multipart `POST uploadUrl`) dengan field: `file`, `api_key`, `timestamp`, `folder`, `allowed_formats`, `signature` (semua nilai persis dari respons). Ambil `secure_url` dari respons Cloudinary dan simpan ke Firestore (`photos/{id}.imageUrl`, `messages/{id}.audioUrl`, atau `frames/{id}.imageUrl`). Signature berlaku ±1 jam. Voice message memakai `resourceType: video` (aturan Cloudinary untuk audio).

## 5. Push Notification (FCM data message)

Topic: `event_{eventId}`. Payload **hanya ID & tipe**; ambil detail dari Firestore lalu susun teks sesuai bahasa user. Abaikan notifikasi dari diri sendiri (`senderId == uid`).

| `type` | Field lain | Kapan |
|---|---|---|
| `message` | `messageType` (text/voice/announcement/photo/place), `messageId`, `senderId`, `wasLive?` | Setelah `/notify/message` |
| `itinerary` | `change`, `itemId`, `messageId` | Item hari ini berubah saat Event berlangsung |
| `freetime` | `action` (start/end/remind), `sessionId` | Free time dimulai/diakhiri; `remind` = organizer mengingatkan (abaikan kalau sudah check-in) |
| `sos` | `action` (new/resolved), `alertId`, `messageId`, `senderId` | SOS baru (prioritas tinggi) / ditandai aman |
| `event` | `change` (extended/dates/organizer/nav_organizer/ended/deleted), `messageId?` | Event diperpanjang/diubah tanggalnya/ganti organizer utama/diakhiri/dihapus |

Semua payload juga berisi `eventId`.

## 6. Kode Pesan Sistem

Pesan `type: "system"` di `events/{id}/messages` disimpan sebagai `systemCode` + `systemParams`; Android menerjemahkannya.

| `systemCode` | `systemParams` | Dibuat oleh |
|---|---|---|
| `member_joined` | `name` | Server (join) |
| `member_left` / `member_removed` | `name` | Server |
| `event_extended` | `endDate` | Server |
| `event_dates_changed` | `startDate`, `endDate` | Server |
| `organizer_added` / `organizer_removed` | `name` | Server |
| `nav_organizer_changed` | `name` | Server |
| `event_ended` | – | Server |
| `freetime_started` | `minutes`, `meetingName`, `endAt`, `sessionId` | Server |
| `freetime_ended` | `returned`, `total`, `sessionId` | Server |
| `itinerary_created` / `itinerary_updated` / `itinerary_deleted` | `title`, `itemId`, `startTime` | Server (`/notify/itinerary`) |
| `sos` | `name`, `lat`, `lng`, `accuracyM`, `batteryPct`, `alertId` | Server (`/sos`) |
| `sos_resolved` | `name`, `resolverName`, `alertId` | Server (`/resolve`) |
| `checkin` | `name`, `sessionId` | **App** |
| `milestone` | `name`, `steps`, `photoId?` | **App** |

Event yang selesai karena tanggalnya lewat tidak punya pesan `event_ended` (tidak ada server terjadwal). App menampilkan banner "Event selesai" dari `endAt`.

## 7. Field Firestore Tambahan (dipakai app)

| Dokumen | Field baru | Keterangan |
|---|---|---|
| `users/{uid}` | `username` | Ditulis server (`PUT /users/me`) |
| `users/{uid}/private/profile` | `phone`, `language` | |
| `events/{id}/members/{uid}` | `phone` | Disalin server dari profil |
| `events/{id}/itinerary/{itemId}` | `category`, `tags[]`, `createdAt` | `category`: attraction/food/cafe/museum/park/shopping/transport/other |
| `events/{id}/messages/{msgId}` | `type: "place"` + `placeId, placeName, placeLat, placeLng, placeCategory, imageUrl`; `photoId`; `replyTo {type, photoId, imageUrl}`; `transcript`, `transcriptLang` (server) | Ajak teman, balas story, transkrip voice |
| `events/{id}/photos/{id}` | `caption, placeName, milestone, steps, distanceKm, likedBy[]` | Album, stories, frame milestone |
| `events/{id}/locations/{uid}` | `batteryPct` | Ditampilkan di layar SOS |
| `events/{id}/sosAlerts/{alertId}` | (baru) | Hanya server |
| `events/{id}/frames/{frameId}` | (baru) `name` (≤40), `imageUrl` (Cloudinary), `createdBy`, `createdAt` | Frame foto kustom: dibuat/dihapus organizer langsung ke Firestore (rules), dibaca semua anggota |
| `activities/{id}` | `durationSec` | Leaderboard & rekap dihitung server |
| `usernames/{username}` | `uid` | Hanya server |
