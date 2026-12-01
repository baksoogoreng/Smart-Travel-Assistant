# API — FastAPI

Backend untuk hal yang harus berjalan di server: siklus hidup Event, free time, SOS, push notification (FCM), AI (Gemini), data tempat/cuaca/rute (OSM, Open-Meteo), rekap perjalanan, token Agora, dan signature upload Cloudinary. Data harian (chat, itinerary, lokasi) dibaca/ditulis app langsung ke Firestore.

- **Kontrak endpoint untuk tim mobile:** [docs/API.md](../docs/API.md)
- **Dokumentasi interaktif:** `http://localhost:8000/docs` saat server jalan

## Mulai Cepat (lokal)

```bash
cd api
make install      # buat .venv + install dependency (pakai uv kalau ada) + buat .env dari .env.example
# isi .env + service account Firebase di secrets/ (panduan: docs/SETUP-SERVICES.md)
make dev          # http://localhost:8000 dengan auto-reload
```

Perintah lain: `make test`, `make lint`, `make check` (lint + test, sama seperti CI), `make docker-build`, `make docker-run`.

Tanpa `make`:
```bash
uv venv .venv && uv pip install -r requirements-dev.txt     # atau: python3 -m venv .venv && .venv/bin/pip install -r requirements-dev.txt
cp .env.example .env
.venv/bin/uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```

Dari HP fisik lewat USB: `adb reverse tcp:8000 tcp:8000`, lalu app memakai `http://localhost:8000/` (lihat `mobile-android/README.md`).

## Konfigurasi

Semua lewat environment variable / file `.env` (contoh lengkap di [.env.example](.env.example)). **Cara membuat akun & mendapatkan tiap key: [docs/SETUP-SERVICES.md](../docs/SETUP-SERVICES.md).** Integrasi yang kosong **tidak membuat server gagal start**: endpoint terkait membalas `503` dengan kode yang jelas, dan `GET /health` menunjukkan status tiap integrasi. Status yang sama juga dicetak di log saat startup.

| Variabel | Wajib | Untuk |
|---|---|---|
| `FIREBASE_CREDENTIALS_PATH` / `FIREBASE_CREDENTIALS_JSON` | ✅ | Verifikasi token, Firestore, FCM |
| `GEMINI_API_KEY` | AI | Rekomendasi, place insight, cerita rekap |
| `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` | Upload | Foto & voice message |
| `AGORA_APP_ID`, `AGORA_APP_CERTIFICATE`, `FEATURE_LIVE_VOICE` | Opsional | Live push-to-talk (F5b) |
| `OVERPASS_URLS`, `NOMINATIM_URL`, `OSRM_URL`, `OPEN_METEO_URL` | Default sudah diisi | Ganti kalau mau pakai server lain |

**Service account Firebase:** simpan di `api/secrets/firebase-service-account.json` (folder ini tidak di-commit). Path relatif `secrets/...` sama untuk lokal maupun Docker, jadi `.env` yang sama bisa dipakai di mana saja. Kalau hosting tidak bisa menyimpan file, isi `FIREBASE_CREDENTIALS_JSON` dengan isi JSON dalam satu baris.

## Deploy

Image Docker yang sama dipakai di mana pun. Yang berbeda hanya cara memberi `.env` dan file service account.

### VPS (Docker Compose)

```bash
git clone <repo> && cd Smart-Travel-Assistant
cp api/.env.example api/.env               # isi secret
cp <file-service-account> api/secrets/firebase-service-account.json
cp deploy/.env.example deploy/.env         # isi API_DOMAIN
cd deploy
docker compose --profile https up -d --build   # API + Caddy (HTTPS otomatis)
```

Detail (DNS, firewall, update, log): [deploy/README.md](../deploy/README.md).

### Docker tanpa Compose

```bash
cd api
docker build -t smart-travel-api .
docker run -d --name smart-travel-api --restart unless-stopped \
  --env-file .env -v "$PWD/secrets:/app/secrets:ro" -p 127.0.0.1:8000:8000 smart-travel-api
```

### Render (gratis)

1. New → Web Service → repo ini, **Root Directory:** `api`, Runtime **Docker** (memakai `Dockerfile`)
2. Environment: isi variabel dari `.env.example`
3. Service account: tambahkan **Secret File** bernama `firebase-service-account.json`, lalu set `FIREBASE_CREDENTIALS_PATH=/etc/secrets/firebase-service-account.json`
4. Render tidur setelah 15 menit idle (cold start ±50 detik). Saat demo, ping `GET /health` tiap 10 menit lewat cron-job.org.

### Pindah environment: checklist

1. `api/.env` (atau env var hosting) terisi
2. Service account ada di `secrets/` (atau `FIREBASE_CREDENTIALS_JSON`)
3. `GET /health` → semua integrasi yang dibutuhkan bernilai `true`
4. Ganti `remoteApiUrl` di `mobile-android/app/build.gradle.kts` kalau domain berubah

Sebelum rilis, bersihkan data testing dengan `make reset-data` (dry-run; `CONFIRM=yes` untuk menghapus). Panduan lengkap reset + migrasi produksi + build APK release: [`docs/RESET-AND-PROD.md`](../docs/RESET-AND-PROD.md).

Jalankan dengan **1 worker** (default di Dockerfile). Cache dan rate limit disimpan di memori proses.

## Struktur

```
api/
├── app/
│   ├── main.py            # create_app(), lifespan, error handler, daftar router
│   ├── schemas.py         # semua request/response model (camelCase)
│   ├── core/              # config, auth (Firebase token), firebase, errors, deps, cache, ratelimit, clock
│   ├── routers/           # 1 file per kelompok endpoint, tipis: validasi → service
│   └── services/          # logika bisnis & klien layanan luar
│       ├── events.py          helper Event: akses, status, pesan sistem
│       ├── lifecycle.py       buat/gabung/perpanjang/akhiri/hapus Event, anggota
│       ├── coordination.py    free time, SOS, notify chat & itinerary
│       ├── ai.py, gemini.py   rekomendasi & place insight
│       ├── recap.py           rekap perjalanan
│       ├── places.py, weather.py, routing.py, geocode.py   OSM & Open-Meteo
│       └── push.py, agora.py, cloudinary.py, http.py
├── scripts/reset_data.py  # bersihkan data testing (make reset-data), ikut masuk image Docker
├── tests/                 # pytest, tanpa jaringan: Firestore/FCM/Gemini palsu (tests/fakes.py), HTTP di-mock
├── secrets/               # service account (tidak di-commit)
├── Dockerfile, Makefile, pyproject.toml, requirements*.txt, .env.example
```

## Menambah Endpoint Baru

1. **Schema** request/response di `app/schemas.py` (camelCase).
2. **Logika** di `app/services/<domain>.py`. Terima `db`, `push`, `http`, `gemini` sebagai parameter (jangan import global) supaya mudah dites. Pakai helper di `services/events.py` (`require_member`, `require_organizer`, `require_not_archived`, `add_system_message`).
3. **Router** di `app/routers/<domain>.py`: ambil dependency dengan `Depends(get_db)`, `Depends(get_push)`, dll. dari `app/core/deps.py`, dan waktu dari `clock.now()`. Router baru didaftarkan di `app/main.py`.
4. **Error:** `raise ApiError(status, "KODE_ERROR", "pesan")` (atau helper di `core/errors.py`), lalu tambahkan kodenya di tabel `docs/API.md`.
5. **Config baru:** tambah field di `core/config.py` + `.env.example` (+ `TEST_ENV` di `tests/conftest.py` kalau mempengaruhi test).
6. **Test** di `tests/` memakai fixture `client`, `db`, `push`, `gemini`, `http_routes`, `now`, `make_event`.
7. **Dokumentasi:** tambahkan ke `docs/API.md`. Kalau aksi itu menggantikan tulisan langsung ke Firestore, perketat `firebase/firestore.rules`.
8. `make check` harus lulus sebelum push (CI menjalankan hal yang sama).
