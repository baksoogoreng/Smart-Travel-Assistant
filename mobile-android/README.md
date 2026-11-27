# Mobile Android (Java)

- Package / applicationId: `com.smarttravel.app` (permanen, jangan diganti)
- Nama app: `app_name` di `res/values/strings.xml` (sementara "Melancong")
- minSdk 26 · targetSdk 37 · Java 17 · View Binding · Material 3

## Struktur Package

```
com.smarttravel.app
├── MainActivity            # entry point → nanti router: auth / home
├── data/
│   ├── model/              # Event, Member, Message, ItineraryItem, ... (PRD §10)
│   ├── repository/         # satu repository per domain
│   ├── remote/             # ApiClient (Retrofit), ApiService, AuthInterceptor, Firestore, Cloudinary
│   │   └── dto/            # request/response FastAPI
│   └── local/              # Room + SharedPreferences
├── ui/
│   ├── common/             # komponen bersama
│   ├── auth/               # F1 login/register
│   ├── home/               # F2 daftar Event, buat/gabung
│   ├── settings/           # profil, bahasa, logout
│   └── event/              # Event Hub (bottom nav)
│       ├── chat/           # F4, F5, F5b
│       ├── schedule/       # F3, F7
│       ├── map/            # F6, F7
│       ├── explore/        # F8
│       ├── more/           # menu Lainnya
│       │   ├── activity/   # F9, F10 tracker & milestone
│       │   ├── album/      # F10, F11 kamera & album
│       │   └── members/    # anggota & check-in
│       └── recap/          # F13
├── service/                # foreground service (lokasi, tracking, Dengar Live), FCM service
├── sensor/                 # step counter, kompas, shake detector
├── notification/           # channel, notifikasi lokal, reminder, geofence receiver
└── util/                   # waktu, permission, helper
```

Penjelasan tiap package ada di `package-info.java` masing-masing.

## Konvensi

- **Alur MVVM:** Fragment/Activity → ViewModel (LiveData) → Repository → Firestore/Retrofit/Room. UI tidak memanggil Firestore atau Retrofit langsung.
- **Penamaan:** `ChatFragment` + `ChatViewModel` + `fragment_chat.xml`; item list `item_message_text.xml`; Activity `activity_event_hub.xml`.
- **String:** semua teks UI di `res/values/strings.xml` (Indonesia) **dan** `res/values-en/strings.xml` (English). Lint `HardcodedText` di-set error.
- **Waktu:** `java.time` + zona waktu Event (PRD §10).
- **Satu fitur, satu package:** dengan begitu dua orang bisa kerja paralel tanpa banyak konflik merge.
- **Izin Android** ditambahkan ke `AndroidManifest.xml` saat fiturnya dikerjakan, bukan sekaligus di awal.

## Setup Pertama (setelah clone)

1. Buka folder `mobile-android/` di Android Studio, lalu tunggu Gradle Sync.
2. **Firebase:**
   - Firebase Console → tambah app Android dengan package `com.smarttravel.app`.
   - Unduh `google-services.json` ke `mobile-android/app/`.
   - Aktifkan plugin di `app/build.gradle.kts` (hapus `//` di baris `alias(libs.plugins.google.services)`).
   - Tambahkan SHA-1 debug kalian berdua (`./gradlew signingReport`).
3. **URL API:** ganti `remoteApiUrl` di `app/build.gradle.kts` dengan domain VPS / URL Render.

## Debug di HP Fisik

| Mode | Kapan | Cara |
|---|---|---|
| **Server online** (default) | Tes di luar ruangan: GPS, free time, geofence, push | Tidak perlu apa-apa, debug memakai `remoteApiUrl` |
| **Server lokal lewat USB** | Mengembangkan API di laptop | Lihat di bawah |

Server lokal:
1. Tambahkan di `mobile-android/local.properties` (file pribadi, tidak di-commit):
   ```properties
   api.baseUrl.debug=http://localhost:8000/
   ```
2. Jalankan API di laptop (`uvicorn ... --port 8000`).
3. Sambungkan HP (USB atau Wireless debugging), lalu jalankan:
   ```bash
   adb reverse tcp:8000 tcp:8000
   ```
   Ulangi setiap kali HP dicabut-pasang.

Build debug mengizinkan HTTP hanya ke `localhost`/`127.0.0.1` (`src/debug/res/xml/network_security_config.xml`). Build release wajib HTTPS.

> WSL: jalankan `adb` dari Windows (Android Studio). Uvicorn di WSL tetap terjangkau karena WSL2 meneruskan `localhost` Windows ke WSL.

**Tips:**
- Mock location (Developer options → Select mock location app) untuk simulasi berada di Asakusa.
- Step counter dan kompas hanya bisa dites di HP fisik.
- Push tidak masuk saat app ditutup? Matikan battery optimization untuk app ini (sering terjadi di Xiaomi/Oppo/Vivo).

## Catatan Dependency

- Versi library ada di `gradle/libs.versions.toml`. Android Studio akan menandai versi yang punya update; update secukupnya lalu Sync.
- Agora (live push-to-talk) masih dikomentari di `app/build.gradle.kts`. Aktifkan saat F5b mulai dikerjakan, karena ukurannya cukup besar.
