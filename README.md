# JejakKelana

Repo: Smart Travel Assistant · Package Android: `com.jejakkelana.app`

Aplikasi Android untuk manajemen perjalanan berkelompok: Event, chat & voice, itinerary, live location, sesi free time, AI explorer (Gemini), activity tracker, dan album. Detail produk di [docs/PRD.md](docs/PRD.md), kontrak API untuk tim mobile di [docs/API.md](docs/API.md), setup akun layanan di [docs/SETUP-SERVICES.md](docs/SETUP-SERVICES.md), bersihkan data testing & rilis produksi di [docs/RESET-AND-PROD.md](docs/RESET-AND-PROD.md).

## Struktur Repo

```
Smart-Travel-Assistant/
├── mobile-android/     # Android app (Java) — dibuat lewat Android Studio
├── api/                # Backend FastAPI (Python): Event, free time, SOS, push, AI, places, cuaca, rute, rekap
├── firebase/           # Firestore Security Rules, indexes, konfigurasi emulator
├── deploy/             # Docker Compose + Caddy untuk deploy API ke VPS
└── docs/               # PRD, kontrak API, setup akun layanan, reset data & produksi, concept brief
```

| Folder | Isi | Penanggung jawab |
|---|---|---|
| `mobile-android/` | Android app (Java, MVVM) | Orang A (+ Orang B untuk chat, voice, Explore) |
| `api/` | FastAPI | Orang B |
| `firebase/` | Rules & konfigurasi Firebase | Orang B |
| `docs/` | PRD, kontrak API | Bersama |

## Tech Stack Singkat

- **Mobile:** Java, minSdk 26, MVVM, MapLibre + OpenFreeMap, CameraX, Firebase (Auth, Firestore, FCM), Agora (live voice), Room, Retrofit
- **Backend:** FastAPI, Gemini API, firebase-admin, httpx (Overpass, Open-Meteo, OSRM, Nominatim), Docker (VPS + Caddy atau Render)
- **Storage:** Cloudinary (foto & audio, signed upload lewat API)

## Mulai

### 1. Akun layanan
Buat akun & key, lalu isi `api/.env`: **[docs/SETUP-SERVICES.md](docs/SETUP-SERVICES.md)**. Isinya langkah Firebase (wajib), Gemini dan Cloudinary (wajib untuk AI & upload), Agora (opsional), plus daftar variabel `.env` yang wajib. Semua gratis tanpa kartu kredit.

Setelah project Firebase jadi, deploy rules: lihat [firebase/README.md](firebase/README.md).

### 2. Backend
```bash
cd api
make install   # venv + dependency + .env
make dev       # http://localhost:8000/docs
```
Konfigurasi, deploy (VPS/Docker/Render), dan cara menambah endpoint: [api/README.md](api/README.md). Kontrak endpoint: [docs/API.md](docs/API.md).

### 3. Mobile
Project Android ada di `mobile-android/` (package `com.jejakkelana.app`). Setup Firebase, URL API, dan cara debug di HP fisik ada di [mobile-android/README.md](mobile-android/README.md).

> **WSL:** kalau Android Studio jalan di Windows, Gradle bisa lambat jika project ada di filesystem WSL (`\\wsl$\...`). Kalau terasa berat, clone repo di filesystem Windows (misal `C:\dev\`) untuk pengerjaan Android.

## Konvensi Tim

- Branch: `main` (selalu bisa jalan) ← `feat/<nama-fitur>`, `fix/<nama>`
- Commit: `feat: ...`, `fix: ...`, `docs: ...`, `chore: ...`
- Semua perubahan rencana/keputusan produk dicatat di [docs/PRD.md](docs/PRD.md); perubahan endpoint dicatat di [docs/API.md](docs/API.md).
- Semua teks UI Android wajib di `strings.xml` (dukungan Indonesia & Inggris).
- **Waktu:** simpan sebagai Firestore Timestamp (UTC, pakai `serverTimestamp()`), zona waktu Event dalam format IANA (`Asia/Tokyo`), konversi ke lokal hanya saat ditampilkan (`java.time` di Android). Di API pakai ISO 8601. Detail di PRD §10.
- **Push notification:** payload hanya berisi ID dan tipe, tanpa isi pesan/lokasi. Detail di PRD §9.6.
- Backend: `make check` (lint + test) harus lulus sebelum push.
- Secret (`.env`, `api/secrets/`, keystore) tidak pernah di-commit.

### Soal `google-services.json`

File ini dibuat Firebase Console untuk app Android. Isinya identitas project Firebase (project id, app id, API key) yang dibaca plugin Gradle saat build. Tanpa file ini, Auth, Firestore, dan FCM tidak bisa tersambung.

- **Boleh di-commit** ke `mobile-android/app/google-services.json`. File ini bukan rahasia, karena isinya memang ikut tertanam di APK. Dengan di-commit, kedua anggota tim tidak perlu saling kirim file.
- Keamanan data tetap dijaga oleh Security Rules, bukan dengan menyembunyikan file ini.
- Supaya API key tidak dipakai app lain: di Google Cloud Console → Credentials, batasi key Android ke package name + SHA-1 app.
- Daftarkan **SHA-1 debug keystore kedua anggota tim** di Firebase (Project settings → Your apps). Cek SHA-1 dengan `./gradlew signingReport`.
- Yang **tidak boleh** di-commit: service account key untuk backend (`*-firebase-adminsdk-*.json`).
