# Setup Akun Layanan & `.env`

Panduan membuat akun layanan pihak ketiga dan mengisi `api/.env`. Semua layanan di sini **gratis dan tidak butuh kartu kredit**.

> Tampilan dashboard tiap layanan bisa berubah. Kalau nama menu berbeda, cari kata kuncinya (mis. "API Keys", "Service accounts").

## Ringkasan: apa yang wajib?

| Layanan | Wajib? | Variabel `.env` | Kalau kosong |
|---|---|---|---|
| **Firebase** (service account) | ✅ **Wajib** | `FIREBASE_CREDENTIALS_PATH` (file di `api/secrets/`) | Semua endpoint yang butuh login → `503 FIREBASE_NOT_CONFIGURED`. Yang tetap jalan hanya `/health` |
| **Gemini** | ✅ Wajib untuk fitur AI | `GEMINI_API_KEY` | `/ai/recommend`, `/ai/place-insight` → `503 AI_NOT_CONFIGURED`. Rekap tetap jalan tanpa cerita AI |
| **Cloudinary** | ✅ Wajib untuk upload | `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` | `/uploads/signature` → `503 UPLOADS_NOT_CONFIGURED`. Foto, voice message, dan avatar tidak bisa diunggah |
| **Agora** | Opsional (F5b, stretch goal) | `AGORA_APP_ID`, `AGORA_APP_CERTIFICATE` | `/voice/token` → `503 LIVE_VOICE_NOT_CONFIGURED`. Hanya live push-to-talk yang mati; voice message biasa tetap jalan |
| OSM, Open-Meteo | Tanpa akun | Sudah ada default | — |

Jadi **minimal untuk mulai develop**: Firebase. Untuk **demo lengkap**: Firebase + Gemini + Cloudinary. Agora hanya kalau F5b dikerjakan.

Semua variabel lain di `.env.example` sudah punya nilai default yang benar, tidak perlu diubah.

---

## 1. Firebase (wajib)

Dipakai oleh app (Auth, Firestore, FCM) **dan** backend (verifikasi token, baca/tulis Firestore, kirim push).

### Buat project
1. Buka [console.firebase.google.com](https://console.firebase.google.com) → **Create a project**. Google Analytics boleh dimatikan.
2. Paket default **Spark** (gratis). Jangan upgrade ke Blaze.

### Aktifkan layanan
1. **Build → Authentication → Get started → Sign-in method → Email/Password** → Enable.
2. **Build → Firestore Database → Create database**
   - Lokasi: `asia-southeast2` (Jakarta). **Tidak bisa diganti** setelah dibuat.
   - Mode: **production mode**. Rules dari repo dideploy belakangan (`firebase/README.md`).
3. **Cloud Messaging (FCM)** aktif otomatis, tidak perlu setup.

### Untuk app Android → `google-services.json`
1. Project settings (ikon ⚙️) → **Your apps → Add app → Android**.
2. Package name: `com.jejakkelana.app`.
3. SHA-1 debug: jalankan `./gradlew signingReport` di `mobile-android/` (atau Android Studio → Gradle → `signingReport`). **Tambahkan SHA-1 kedua anggota tim.**
4. Unduh `google-services.json` → taruh di `mobile-android/app/`. File ini **boleh di-commit**.
5. Aktifkan plugin `alias(libs.plugins.google.services)` di `mobile-android/app/build.gradle.kts`.

### Untuk backend → service account (**rahasia**)
1. Project settings → **Service accounts → Generate new private key** → file JSON terunduh.
2. Ganti namanya jadi `firebase-service-account.json`, taruh di `api/secrets/`.
3. `.env` tidak perlu diubah: `FIREBASE_CREDENTIALS_PATH=secrets/firebase-service-account.json` sudah default.
4. **Jangan di-commit, jangan dikirim lewat chat grup.** File ini memberi akses penuh ke seluruh database. Kirim ke partner lewat jalur pribadi; kalau bocor, hapus key-nya di halaman yang sama lalu generate ulang.

> Hosting yang tidak bisa menyimpan file: isi `FIREBASE_CREDENTIALS_JSON` dengan isi JSON dalam satu baris (`jq -c . firebase-service-account.json`).

### Project id
Isi di `firebase/.firebaserc` (lihat di Project settings → General → Project ID).

---

## 2. Gemini API (Google AI Studio)

Dipakai untuk rekomendasi tempat, place insight, dan cerita rekap.

1. Buka [aistudio.google.com/apikey](https://aistudio.google.com/apikey), login akun Google.
2. **Create API key** → pilih project Google Cloud. Boleh pakai project Firebase tadi (project Firebase = project Google Cloud).
3. Salin key ke `.env`:
   ```env
   GEMINI_API_KEY=AIza...
   ```

Catatan:
- Free tier punya batas request per menit/hari per model. Backend sudah membatasi `AI_RATE_LIMIT_PER_MINUTE=10` per user, dan place insight di-cache 24 jam.
- Kalau kena limit Google, endpoint membalas `502 AI_UNAVAILABLE`, dan app menampilkan fallback (daftar tempat tanpa AI).
- `GEMINI_MODELS` berisi daftar model yang dicoba berurutan. Kalau model pertama sedang penuh (503) atau tidak tersedia untuk key kamu (404), server otomatis memakai model berikutnya. Nama model yang tersedia bisa dilihat di AI Studio.
- Di free tier, Google boleh memakai data prompt untuk meningkatkan produknya. Jangan kirim data sensitif (backend hanya mengirim nama tempat, kategori, dan statistik perjalanan).

---

## 3. Cloudinary (upload foto & audio)

Backend hanya membuat **signature**. File diunggah langsung dari HP ke Cloudinary, dan API secret tidak pernah masuk APK.

1. Daftar di [cloudinary.com](https://cloudinary.com/users/register_free) (paket Free).
2. Di **Dashboard** (atau **Settings → API Keys**) ada tiga nilai:
   | Di dashboard | Variabel `.env` |
   |---|---|
   | Cloud name | `CLOUDINARY_CLOUD_NAME` |
   | API Key | `CLOUDINARY_API_KEY` |
   | API Secret (klik ikon mata untuk menampilkan) | `CLOUDINARY_API_SECRET` |
3. Isi `.env`:
   ```env
   CLOUDINARY_CLOUD_NAME=dxxxxxxx
   CLOUDINARY_API_KEY=123456789012345
   CLOUDINARY_API_SECRET=xxxxxxxxxxxxxxxxxxxxxxxxxxx
   ```

Catatan:
- **Tidak perlu membuat upload preset.** Kita memakai signed upload, bukan unsigned.
- File tersimpan di folder `smart-travel/events/<eventId>/photos|voices` dan `smart-travel/users/<uid>`. Ganti root lewat `CLOUDINARY_ROOT_FOLDER` (mis. pisahkan `smart-travel-dev` dan `smart-travel`).
- Audio disimpan Cloudinary sebagai resource type `video`; ini normal.
- Kuota Free dihitung dalam "credits" per bulan (gabungan storage, bandwidth, transformasi), lebih dari cukup untuk project kuliah.

---

## 4. Agora (opsional, live push-to-talk F5b)

Lewati bagian ini kalau F5b tidak dikerjakan. Matikan sepenuhnya dengan `FEATURE_LIVE_VOICE=false`.

1. Daftar di [console.agora.io](https://console.agora.io). Bisa diminta verifikasi nomor HP; tidak perlu kartu kredit.
2. **Projects → Create a new project**
   - Use case: bebas (mis. Social / Voice chat).
   - Authentication: **Secured mode: APP ID + Token** (wajib; backend membuat token).
3. Buka project → **Configure**:
   | Di console | Variabel `.env` |
   |---|---|
   | App ID | `AGORA_APP_ID` |
   | Primary Certificate (aktifkan dulu kalau belum) | `AGORA_APP_CERTIFICATE` |
4. Isi `.env`:
   ```env
   FEATURE_LIVE_VOICE=true
   AGORA_APP_ID=xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
   AGORA_APP_CERTIFICATE=xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
   ```

Catatan:
- Gratis 10.000 menit per bulan.
- App ID juga dikirim ke app lewat respons `POST /voice/token`, jadi tidak perlu ditanam di Android. Certificate **hanya** di server.
- Jangan pilih "Testing mode: APP ID" di production: siapa pun yang tahu App ID bisa masuk channel.

---

## 5. Cek hasilnya

```bash
cd api
make dev
curl http://localhost:8000/health
```

```json
{
  "status": "ok",
  "integrations": { "firebase": true, "gemini": true, "agora": true, "cloudinary": true }
}
```

Nilai `false` = variabel layanan itu belum terisi (atau file service account tidak ditemukan). Status yang sama dicetak di log saat server start.

## Contoh `.env` minimal

```env
# Firebase: cukup taruh file di api/secrets/firebase-service-account.json
FIREBASE_CREDENTIALS_PATH=secrets/firebase-service-account.json

GEMINI_API_KEY=AIza...

CLOUDINARY_CLOUD_NAME=dxxxxxxx
CLOUDINARY_API_KEY=123456789012345
CLOUDINARY_API_SECRET=xxxxxxxxxxxxxxxxxxxxxxxxxxx

# Agora opsional
FEATURE_LIVE_VOICE=false
```

## Berbagi secret di tim

- Satu set akun cukup untuk berdua (satu project Firebase, satu key Gemini, satu akun Cloudinary). Buat dengan akun salah satu anggota, lalu undang anggota lain:
  - Firebase: Project settings → **Users and permissions** → Add member (Editor/Owner).
  - Cloudinary: Settings → **Users** (paket Free mendukung beberapa user).
- Isi `.env` dan service account dikirim lewat jalur pribadi, bukan grup atau repo.
- Di server (VPS/Render), secret diisi sekali di sana. HP tidak pernah membutuhkan secret apa pun selain `google-services.json`.
