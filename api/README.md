# API — FastAPI

Backend tipis untuk hal yang harus berjalan di server: Gemini, data tempat/cuaca/rute, push notification (FCM), join/buat Event, rekap, dan token Agora. Data utama (chat, itinerary, lokasi) dibaca/ditulis langsung oleh app ke Firestore.

## Struktur

```
api/
├── app/
│   ├── main.py            # inisialisasi FastAPI + daftar router
│   ├── core/
│   │   ├── config.py      # pengaturan dari env (.env)
│   │   ├── firebase.py    # inisialisasi firebase-admin
│   │   └── auth.py        # dependency: verifikasi Firebase ID token
│   ├── routers/           # satu file per kelompok endpoint (lihat PRD §11)
│   └── services/          # klien ke layanan luar (Gemini, Overpass, OSRM, ...)
└── tests/
```

## Jalankan Lokal

> Di Ubuntu/WSL, `python3 -m venv` butuh paket `python3.12-venv` (`sudo apt install python3.12-venv`). Alternatif: `uv venv .venv && uv pip install -r requirements-dev.txt`.

```bash
cd api
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements-dev.txt
cp .env.example .env          # lalu isi
uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```

- Dokumentasi interaktif: http://localhost:8000/docs
- Dari HP fisik lewat USB: jalankan `adb reverse tcp:8000 tcp:8000`, lalu app mengakses `http://localhost:8000/`. Detail ada di README root bagian "URL API di Android".
- Untuk tes di luar ruangan (GPS, free time), HP tidak tersambung ke laptop, jadi pakai server online (VPS/Render).

Test:
```bash
pytest
```

## Autentikasi

Semua endpoint (kecuali `/health`) membutuhkan header:
```
Authorization: Bearer <Firebase ID token>
```
Di Android: `FirebaseAuth.getInstance().getCurrentUser().getIdToken(false)`.

## Docker

`Dockerfile` bisa dipakai untuk VPS maupun Render.

```bash
cd api
docker build -t sta-api .
docker run -d --name sta-api --restart unless-stopped \
  --env-file .env -p 127.0.0.1:8000:8000 sta-api
```

## Deploy ke VPS

Pakai Docker Compose (API + Caddy untuk HTTPS otomatis) di folder [`deploy/`](../deploy/README.md). Domain cukup diisi di `deploy/.env` (`API_DOMAIN`).

**HTTPS wajib**, karena Android 9+ menolak HTTP biasa secara default.

## Deploy ke Render (gratis)

1. New → Web Service → pilih repo ini, **Root Directory:** `api`
2. Build command: `pip install -r requirements.txt`
3. Start command: `uvicorn app.main:app --host 0.0.0.0 --port $PORT`
4. Isi environment variables dari `.env.example` (pakai `FIREBASE_CREDENTIALS_JSON` untuk service account).
5. Agar tidak tidur saat demo, ping `GET /health` tiap 10 menit lewat cron-job.org.
