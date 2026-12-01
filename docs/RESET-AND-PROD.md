# Bersihkan Data Testing & Pindah ke Produksi

Panduan ini untuk dijalankan sendiri. Urutannya: **(1) pahami data dev vs prod → (2) bersihkan data testing → (3) deploy produksi → (4) build APK release.**

## 1. Data dev vs prod

Saat ini app (debug) dan API lokal memakai **project Firebase yang sama** (`jejakkelana-d251e`) dan akun Cloudinary yang sama. Jadi semua akun, Event, chat, dan foto hasil testing akan ikut terlihat di produksi kalau tidak dibersihkan.

| Opsi | Cara | Kapan cocok |
|---|---|---|
| **A. Satu project, bersihkan sebelum rilis** (rekomendasi) | Jalankan `make reset-data` sebelum demo/rilis | Final project, tim kecil, free tier. Tidak perlu `google-services.json` kedua |
| B. Project Firebase terpisah untuk prod | Buat project baru, daftarkan app lagi, build flavor dev/prod dengan `google-services.json` berbeda | Kalau app dipakai orang sungguhan sambil terus dites. Lebih repot |

**Pisahkan file Cloudinary** (berlaku untuk opsi A juga): di `api/.env` **lokal** isi `CLOUDINARY_ROOT_FOLDER=smart-travel-dev`, dan di `.env` **server prod** biarkan `smart-travel`. Upload dari API lokal lalu masuk ke folder dev, dan script reset hanya menghapus folder yang tertulis di `.env` yang dipakai.

## 2. Bersihkan data testing: `make reset-data`

Script: `api/scripts/reset_data.py`. Yang dihapus:

| Bagian | Isi | Catatan |
|---|---|---|
| `firestore` | **Semua** koleksi: `events` (beserta chat, itinerary, foto, frame, lokasi, SOS, free time, rekap), `users`, `usernames`, `inviteCodes`, `activities` | Rules & index **tidak** terhapus |
| `auth` | Semua akun Firebase Auth (kecuali `KEEP_USERS`) | Username ikut bebas lagi |
| `cloudinary` | Semua foto, voice, avatar, frame di folder `CLOUDINARY_ROOT_FOLDER` | File di luar folder itu aman |

Topic FCM tidak perlu dibersihkan (otomatis hilang kalau tidak ada subscriber).

### Langkah (dari WSL, folder `api/`)

```bash
cd api

# 1) DRY-RUN dulu: hanya menghitung, tidak menghapus apa pun
make reset-data
```

Contoh output:

```
MODE      : DRY-RUN (tidak ada yang dihapus)
Target    : Firebase project 'jejakkelana-d251e' | Cloudinary 'cl2qlp5k' folder 'smart-travel'
Bagian    : firestore, auth, cloudinary
  Firestore /events: 3 dokumen (beserta subkoleksinya)
  ...
  Auth: 1 akun akan dihapus
  Cloudinary image: 1 file di folder 'smart-travel/'
```

**Cek baris `Target`** (project Firebase & folder Cloudinary) sebelum lanjut.

```bash
# 2) Hapus semuanya (TIDAK BISA DI-UNDO)
make reset-data CONFIRM=yes

# Variasi:
make reset-data ONLY=firestore,cloudinary CONFIRM=yes        # akun Auth dibiarkan
make reset-data KEEP_USERS=kamu@gmail.com,teman@gmail.com CONFIRM=yes   # akun ini tidak dihapus
```

> Kalau memakai `KEEP_USERS`, profil Firestore mereka (`users/{uid}`, username) **tetap terhapus**, jadi saat login lagi app akan meminta melengkapi profil (username & nama). Kalau ingin benar-benar bersih, jangan pakai `KEEP_USERS`.

Sesudahnya:
- Di HP: **logout** (Pengaturan → Keluar) atau uninstall lalu install ulang. Akun yang sudah dihapus tidak bisa dipakai lagi dan harus register ulang.
- Data Room lokal (titik rute tracking) ada di HP masing-masing, jadi hilang saat app di-uninstall.

### Menjalankan di server produksi

Script ikut masuk image Docker. Di VPS (folder `deploy/`):

```bash
docker compose exec api python scripts/reset_data.py            # dry-run
docker compose exec api python scripts/reset_data.py --yes      # hapus
docker compose exec api python scripts/reset_data.py --only firestore --keep-users a@x.com --yes
```

Di Render: buka **Shell** service lalu jalankan `python scripts/reset_data.py` (dan `--yes`).

## 3. Checklist migrasi ke produksi

1. **Bersihkan data testing** (bagian 2), di WSL atau di server.
2. **Deploy API** sesuai [`deploy/README.md`](../deploy/README.md) (VPS + Caddy HTTPS) atau Render ([`api/README.md`](../api/README.md#render-gratis)):
   - `api/.env` server berisi key yang sama (Gemini, Cloudinary, Agora), `APP_ENV=production`, `CLOUDINARY_ROOT_FOLDER=smart-travel`.
   - Upload `secrets/firebase-service-account.json` (scp), **jangan** di-commit.
   - Cek `https://<domain>/health` → semua integrasi `true`.
3. **Deploy rules terbaru**: `cd firebase && firebase deploy --only firestore` (v0.10 menambah aturan `frames`).
4. **Ganti `remoteApiUrl`** di `mobile-android/app/build.gradle.kts` → `https://<domain>/` (pakai `/` di akhir).
5. **Build APK release** (bagian 4), install di HP, uji alur utama (`mobile-android/README.md` → Checklist Uji). Di release **tidak perlu `adb reverse`**.
6. Opsional: batasi API key Android di Google Cloud Console (package `com.jejakkelana.app` + SHA-1 **release**), dan daftarkan SHA-1 release di Firebase.

## 4. Build APK release

1. Android Studio → **Build → Generate Signed App Bundle / APK → APK**.
2. Buat keystore baru (sekali saja). **Simpan file `.jks` + password di luar repo** (`.gitignore` sudah memblokir `*.jks`/`*.keystore`). Kehilangan keystore berarti update APK tidak bisa dipasang menimpa versi lama.
3. Pilih build variant **release**. APK ada di `app/release/`.
4. SHA-1 keystore release: `keytool -list -v -keystore jejakkelana.jks` → tambahkan di Firebase Console (Project settings → app Android).

### Apa saja yang ada di dalam APK release?

| Ada di APK | Rahasia? | Kenapa aman |
|---|---|---|
| URL API (`remoteApiUrl`) | Tidak | Publik; semua endpoint butuh token login Firebase |
| `google-services.json` (API key Firebase, project id) | Tidak | Memang dirancang publik; akses data dijaga **Firestore Rules** + pembatasan API key |
| Agora App ID | Tidak | Diambil dari server bersama token; tanpa App Certificate tidak bisa membuat token |

| **Tidak** ada di APK | Disimpan di |
|---|---|
| Gemini API key, Cloudinary API secret, Agora App Certificate | `api/.env` di server |
| Service account Firebase (akses admin) | `api/secrets/` di server |
| `local.properties` (URL API lokal) | Hanya laptop; release selalu pakai `remoteApiUrl` |

HTTP polos (`http://localhost`) hanya diizinkan di build **debug** (`src/debug/`). Release wajib HTTPS.
