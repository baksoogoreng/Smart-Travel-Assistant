<div align="center">

<img src="mobile-android/app/src/main/res/drawable-nodpi/logo_jejakkelana_blue.webp" alt="JejakKelana" width="420">

**Satu aplikasi supaya rombongan tetap terhubung, tepat waktu, dan seru saat menjelajah.**

Aplikasi Android untuk perjalanan berkelompok: jadwal, chat & voice, live location, sesi free time,
rekomendasi tempat dari AI, activity tracker, album, dan SOS dalam satu Event.

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Java](https://img.shields.io/badge/Java-17-E76F00)
![FastAPI](https://img.shields.io/badge/FastAPI-Python_3.12-009688?logo=fastapi&logoColor=white)
![Firebase](https://img.shields.io/badge/Firebase-Auth_·_Firestore_·_FCM-DD2C00?logo=firebase&logoColor=white)
![Gemini](https://img.shields.io/badge/AI-Gemini-4285F4)
[![API CI](https://github.com/baksoogoreng/Smart-Travel-Assistant/actions/workflows/api-ci.yml/badge.svg)](https://github.com/baksoogoreng/Smart-Travel-Assistant/actions/workflows/api-ci.yml)

Repo: Smart Travel Assistant · Package Android: `com.jejakkelana.app`

</div>

---

## Fast Walkthrough

Contoh satu trip, dari berangkat sampai pulang:

| Momen | Yang terjadi di app |
|---|---|
| **Sebelum berangkat** | Organizer membuat Event dan membagikan kode undangan 6 karakter. Anggota bergabung lewat kode atau link. |
| **Jadwal berubah mendadak** | Organizer mengubah itinerary. Perubahan tercatat di chat, dan anggota mendapat notifikasi kalau itu jadwal hari ini. |
| **Free time 90 menit** | Hitung mundur berjalan di HP semua anggota. Bingung mau ke mana? Tanya AI. |
| **Waktunya kumpul** | Pengingat muncul 15 dan 5 menit sebelum habis, lengkap dengan rute dan kompas. Check-in otomatis dalam radius 50 m dari titik kumpul. |
| **Keadaan darurat** | Tahan tombol SOS 3 detik atau guncang HP 3 kali. Lokasi dan baterai terkirim ke rombongan. |
| **Trip selesai** | Event menjadi arsip dan berubah jadi rekap: statistik, stories, album, dan cerita dari AI. |

## Daftar Isi

- [Masalahnya](#masalahnya)
- [Fitur](#fitur)
- [Cara kerjanya](#cara-kerjanya)
- [Tech stack](#tech-stack)
- [Menjalankan sendiri](#menjalankan-sendiri)
- [Struktur repo](#struktur-repo)
- [Dokumentasi](#dokumentasi)
- [Konvensi tim](#konvensi-tim)
- [Keterbatasan dan rencana](#keterbatasan-dan-rencana)
- [Developer](#developer)

---

## Masalahnya

- **Organizer** harus mengulang info jadwal di grup chat, dan sulit tahu siapa yang belum kembali saat free time.
- **Anggota** bingung mau ke mana di tempat asing, takut tersesat, dan takut terlambat kembali.
- **Kenangan perjalanan** (foto, rute, pencapaian) tercecer di banyak aplikasi.

JejakKelana mengumpulkan semuanya di dalam satu **Event**. Pembuatnya menjadi **organizer**, yang bergabung menjadi
**member**. Peran berlaku per Event, jadi satu akun bisa menjadi organizer di satu trip dan member di trip lain.

## Fitur

| Fitur | Isi |
|---|---|
| **Jadwal** | Itinerary realtime, meeting point, tetap bisa dibuka saat offline |
| **Chat & voice** | Teks, foto, voice message dengan transkrip, pengumuman yang di-pin, dan walkie-talkie live |
| **Peta** | Live location anggota (bisa dimatikan kapan saja), navigasi ke titik kumpul atau organizer |
| **Free time** | Hitung mundur, batas area, pengingat, check-in otomatis, dan daftar yang belum kembali |
| **AI explorer** | Tempat sekitar, cuaca, tanya AI dengan bahasa sehari-hari, dan cerita di balik sebuah tempat |
| **Aktivitas** | Langkah, rute, milestone 5K/10K/20K, dan peringkat langkah di grup |
| **Foto** | Kamera dengan frame milestone, kota, atau buatan organizer, dan album bersama |
| **SOS** | Push darurat ke semua anggota, plus nomor darurat lokal |
| **Rekap** | Statistik, stories, dan cerita perjalanan yang ditulis AI |
| **Dua bahasa** | Indonesia dan Inggris, termasuk notifikasi dan jawaban AI |

<details>
<summary><b>6 sensor & hardware HP yang dipakai</b></summary>

| Sensor | Dipakai untuk |
|---|---|
| GPS | Live location, check-in, batas area, rute, SOS |
| Step counter | Langkah dan milestone (kalau tidak ada: estimasi dari jarak) |
| Kamera | Foto ber-frame dan album |
| Mikrofon | Voice message dan walkie-talkie |
| Rotation vector | Panah kompas ke tujuan |
| Accelerometer | Guncang 3 kali untuk SOS |

</details>

---

## Cara kerjanya

```mermaid
flowchart LR
    App["Aplikasi Android<br/>Java, MVVM"]
    FB["Firebase<br/>Auth, Firestore, FCM"]
    API["Backend<br/>FastAPI"]
    CL["Cloudinary<br/>foto & audio"]
    AG["Agora<br/>live voice"]
    AI["Gemini"]
    OSM["Overpass, Nominatim,<br/>OSRM, Open-Meteo"]

    App <-->|"chat, jadwal, lokasi"| FB
    App -->|"aksi penting, AI, SOS"| API
    App -->|"upload"| CL
    App <-->|"suara"| AG
    API -->|"data & push"| FB
    API --> AI
    API --> OSM
```

- **Data harian langsung ke Firestore.** Chat, jadwal, dan lokasi tersinkron realtime, dan aksesnya dijaga Security Rules.
- **Aksi penting lewat backend.** Buat Event, free time, SOS, dan AI butuh validasi, secret, atau push notification.
- **AI tidak mengarang tempat.** Gemini memilih dari daftar tempat nyata di sekitar pengguna, dengan mempertimbangkan sisa waktu dan cuaca.

## Tech stack

| Bagian | Teknologi |
|---|---|
| **Mobile** | Java 17, minSdk 26, MVVM, MapLibre + OpenFreeMap, CameraX, Firebase (Auth, Firestore, FCM), Agora (live voice), Room, Retrofit |
| **Backend** | FastAPI, Gemini API, firebase-admin, httpx (Overpass, Open-Meteo, OSRM, Nominatim) |
| **Storage** | Cloudinary (foto & audio, signed upload lewat API) |
| **Deploy** | Docker, di VPS dengan Caddy (HTTPS otomatis) atau di Render |

---

## Menjalankan sendiri

### 1. Akun layanan

Buat akun dan key, lalu isi `api/.env`. Semua gratis tanpa kartu kredit. Panduan dan daftar variabel yang wajib:
**[docs/SETUP-SERVICES.md](docs/SETUP-SERVICES.md)**.

| Layanan | Status |
|---|---|
| Firebase | Wajib |
| Gemini, Cloudinary | Wajib untuk fitur AI dan upload |
| Agora | Opsional, untuk live voice |

Setelah project Firebase jadi, deploy rules-nya: [firebase/README.md](firebase/README.md).

### 2. Backend

```bash
cd api
make install   # venv + dependency + .env
make dev       # http://localhost:8000/docs
```

Cek integrasi yang sudah aktif di `http://localhost:8000/health`. Konfigurasi, deploy (VPS/Docker/Render), dan cara
menambah endpoint: [api/README.md](api/README.md).

### 3. Mobile

1. Buka folder `mobile-android/` di Android Studio dan tunggu Gradle Sync.
2. Supaya app memakai API lokal, tambahkan ini di `mobile-android/local.properties`:
   ```properties
   api.baseUrl.debug=http://localhost:8000/
   ```
3. Sambungkan HP lewat USB, jalankan `adb reverse tcp:8000 tcp:8000`, lalu Run.

Setup Firebase, URL API, dan cara debug di HP fisik: [mobile-android/README.md](mobile-android/README.md).

> **WSL:** kalau Android Studio jalan di Windows, Gradle bisa lambat jika project ada di filesystem WSL
> (`\\wsl$\...`). Kalau terasa berat, clone repo di filesystem Windows (misal `C:\dev\`) untuk pengerjaan Android.

<details>
<summary><b>Soal <code>google-services.json</code></b></summary>

<br>

File ini dibuat Firebase Console untuk app Android. Isinya identitas project Firebase (project id, app id, API key)
yang dibaca plugin Gradle saat build. Tanpa file ini, Auth, Firestore, dan FCM tidak bisa tersambung.

- **Boleh di-commit** ke `mobile-android/app/google-services.json`. File ini bukan rahasia, karena isinya memang ikut
  tertanam di APK. Dengan di-commit, kedua anggota tim tidak perlu saling kirim file.
- Keamanan data tetap dijaga oleh Security Rules, bukan dengan menyembunyikan file ini.
- Supaya API key tidak dipakai app lain: di Google Cloud Console → Credentials, batasi key Android ke package name +
  SHA-1 app.
- Daftarkan **SHA-1 debug keystore kedua anggota tim** di Firebase (Project settings → Your apps). Cek SHA-1 dengan
  `./gradlew signingReport`.
- Yang **tidak boleh** di-commit: service account key untuk backend (`*-firebase-adminsdk-*.json`).

</details>

---

## Struktur repo

```text
Smart-Travel-Assistant/
├── mobile-android/     # Android app (Java), dibuat lewat Android Studio
├── api/                # Backend FastAPI: Event, free time, SOS, push, AI, places, cuaca, rute, rekap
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

## Dokumentasi

| Dokumen | Isi |
|---|---|
| [docs/PRD.md](docs/PRD.md) | Detail produk, alur, hak akses, dan model data |
| [docs/API.md](docs/API.md) | Kontrak endpoint untuk tim mobile |
| [docs/SETUP-SERVICES.md](docs/SETUP-SERVICES.md) | Setup akun layanan dan `.env` |
| [docs/RESET-AND-PROD.md](docs/RESET-AND-PROD.md) | Bersihkan data testing, rilis produksi, dan build APK |
| [api/README.md](api/README.md) | Backend: konfigurasi, deploy, dan menambah endpoint |
| [mobile-android/README.md](mobile-android/README.md) | Mobile: setup, daftar layar, struktur kode, dan checklist uji |
| [firebase/README.md](firebase/README.md) | Emulator dan deploy rules |
| [deploy/README.md](deploy/README.md) | Deploy ke VPS |

---

## Konvensi tim

- **Branch:** `main` (selalu bisa jalan) ← `feat/<nama-fitur>`, `fix/<nama>`
- **Commit:** `feat: ...`, `fix: ...`, `docs: ...`, `chore: ...`
- **Dokumentasi:** semua perubahan rencana/keputusan produk dicatat di [docs/PRD.md](docs/PRD.md), perubahan endpoint
  dicatat di [docs/API.md](docs/API.md).
- **Teks UI Android** wajib di `strings.xml` (dukungan Indonesia & Inggris).
- **Waktu:** simpan sebagai Firestore Timestamp (UTC, pakai `serverTimestamp()`), zona waktu Event dalam format IANA
  (`Asia/Tokyo`), konversi ke lokal hanya saat ditampilkan (`java.time` di Android). Di API pakai ISO 8601. Detail di
  PRD §10.
- **Push notification:** payload hanya berisi ID dan tipe, tanpa isi pesan/lokasi. Detail di PRD §9.6.
- **Backend:** `make check` (lint + test) harus lulus sebelum push.
- **Secret** (`.env`, `api/secrets/`, keystore) tidak pernah di-commit.

---

## Keterbatasan dan rencana

- **Hanya HP ARM64.** Build saat ini hanya menyertakan `arm64-v8a`. Step counter dan kompas juga perlu diuji di HP fisik.
- **Rute hanya jalan kaki,** jadi navigasi dipakai untuk kembali ke rombongan, bukan berpindah antar destinasi.
- **Peta butuh internet.** Peta offline belum tersedia.
- **API berjalan dengan 1 worker,** karena cache dan rate limit disimpan di memori proses.

Rencana berikutnya: peta offline, walkie-talkie per sub-grup, AI itinerary generator, polling grup, dan split bill.
Daftar lengkapnya ada di [PRD §7](docs/PRD.md).

---

## Developer

<table>
  <tr>
    <td align="center" width="220">
      <a href="https://github.com/baksoogoreng">
        <img src="https://github.com/baksoogoreng.png?size=200" width="100" alt="Tasya Aulia Darmawan"><br>
        <b>Tasya Aulia Darmawan</b>
      </a><br>
      <a href="https://github.com/baksoogoreng">@baksoogoreng</a>
    </td>
    <td align="center" width="220">
      <a href="https://github.com/idzaanafin">
        <img src="https://github.com/idzaanafin.png?size=200" width="100" alt="Ahmad Idza Anafin"><br>
        <b>Ahmad Idza Anafin</b>
      </a><br>
      <a href="https://github.com/idzaanafin">@idzaanafin</a>
    </td>
  </tr>
</table>
