# Smart Travel Assistant (nama app sementara: Melancong)

Aplikasi Android untuk manajemen perjalanan berkelompok: Event, chat & voice, itinerary, live location, sesi free time, AI explorer (Gemini), activity tracker, dan album. Detail lengkap ada di [docs/PRD.md](docs/PRD.md).

## Struktur Repo

```
Smart-Travel-Assistant/
├── mobile-android/     # Android app (Java) — dibuat lewat Android Studio
├── api/                # Backend FastAPI (Python): AI, places, cuaca, rute, push, token voice
├── firebase/           # Firestore Security Rules, indexes, konfigurasi emulator
├── deploy/             # Docker Compose + Caddy untuk deploy API ke VPS
└── docs/               # PRD dan concept brief
```

| Folder | Isi | Penanggung jawab |
|---|---|---|
| `mobile-android/` | Android app (Java, MVVM) | Orang A (+ Orang B untuk chat, voice, Explore) |
| `api/` | FastAPI | Orang B |
| `firebase/` | Rules & konfigurasi Firebase | Orang B |
| `docs/` | PRD | Bersama |

## Tech Stack Singkat

- **Mobile:** Java, minSdk 26, MVVM, MapLibre + OpenFreeMap, CameraX, Firebase (Auth, Firestore, FCM), Agora (live voice), Room, Retrofit
- **Backend:** FastAPI, Gemini API, firebase-admin, httpx (Overpass, Open-Meteo, OSRM, Nominatim), deploy di Render
- **Storage:** Cloudinary (foto & audio)

## Mulai

### 1. Firebase
1. Buat project di [Firebase Console](https://console.firebase.google.com) (paket Spark/gratis).
2. Aktifkan **Authentication → Email/Password** dan **Cloud Firestore**.
3. Tambahkan Android app (package name sama dengan project Android) lalu unduh `google-services.json` ke `mobile-android/app/`.
4. Buat service account key (Project settings → Service accounts) untuk backend. **Jangan di-commit.**
5. Isi project id di `firebase/.firebaserc`, lalu deploy rules: lihat [firebase/README.md](firebase/README.md).

### 2. Backend
Lihat [api/README.md](api/README.md).

### 3. Mobile
Project Android ada di `mobile-android/` (package `com.smarttravel.app`). Setup Firebase, URL API, dan cara debug di HP fisik ada di [mobile-android/README.md](mobile-android/README.md).

> **WSL:** kalau Android Studio jalan di Windows, Gradle bisa lambat jika project ada di filesystem WSL (`\\wsl$\...`). Kalau terasa berat, clone repo di filesystem Windows (misal `C:\dev\`) untuk pengerjaan Android.

## Konvensi Tim

- Branch: `main` (selalu bisa jalan) ← `feat/<nama-fitur>`, `fix/<nama>`
- Commit: `feat: ...`, `fix: ...`, `docs: ...`, `chore: ...`
- Semua perubahan rencana/keputusan produk dicatat di [docs/PRD.md](docs/PRD.md).
- Semua teks UI Android wajib di `strings.xml` (dukungan Indonesia & Inggris).
- **Waktu:** simpan sebagai Firestore Timestamp (UTC, pakai `serverTimestamp()`), zona waktu Event dalam format IANA (`Asia/Tokyo`), konversi ke lokal hanya saat ditampilkan (`java.time` di Android). Di API pakai ISO 8601. Detail di PRD §10.
- **Push notification:** payload hanya berisi ID dan tipe, tanpa isi pesan/lokasi. Detail di PRD §9.6.
- Secret (`.env`, service account, keystore) tidak pernah di-commit.

### Soal `google-services.json`

File ini dibuat Firebase Console untuk app Android. Isinya identitas project Firebase (project id, app id, API key) yang dibaca plugin Gradle saat build. Tanpa file ini, Auth, Firestore, dan FCM tidak bisa tersambung.

- **Boleh di-commit** ke `mobile-android/app/google-services.json`. File ini bukan rahasia, karena isinya memang ikut tertanam di APK. Dengan di-commit, kedua anggota tim tidak perlu saling kirim file.
- Keamanan data tetap dijaga oleh Security Rules, bukan dengan menyembunyikan file ini.
- Supaya API key tidak dipakai app lain: di Google Cloud Console → Credentials, batasi key Android ke package name + SHA-1 app.
- Daftarkan **SHA-1 debug keystore kedua anggota tim** di Firebase (Project settings → Your apps). Cek SHA-1 dengan `./gradlew signingReport`.
- Yang **tidak boleh** di-commit: service account key untuk backend (`*-firebase-adminsdk-*.json`).
