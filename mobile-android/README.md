# Mobile Android (Java) — JejakKelana

- Package / applicationId: `com.jejakkelana.app` (permanen, jangan diganti)
- Nama app: `app_name` di `res/values/strings.xml`. Nama project Gradle (`SmartTravel`) dan tema (`Theme.SmartTravel`) hanya internal.
- minSdk 26 · targetSdk 37 · Java 17 · View Binding · Material 3 · font Inter
- Desain: Figma "Pemmob" (token warna di `res/values/colors.xml`, gaya di `styles.xml`/`themes.xml`)

## Setup Pertama (setelah clone)

1. Buka folder `mobile-android/` di Android Studio, tunggu Gradle Sync.
2. **Firebase:** `app/google-services.json` sudah ada (project `jejakkelana-d251e`). Tambahkan SHA-1 debug masing-masing anggota di Firebase Console (`./gradlew signingReport`).
3. **URL API**
   - Lokal (USB): tambahkan di `local.properties` → `api.baseUrl.debug=http://localhost:8000/`, jalankan API (`cd api && make dev`), lalu `adb reverse tcp:8000 tcp:8000`.
   - Produksi: ganti `remoteApiUrl` di `app/build.gradle.kts` (sekarang masih `https://api.example.com/`). Build APK release & isi APK: [`docs/RESET-AND-PROD.md`](../docs/RESET-AND-PROD.md).
   - Debug di HP: `adb reverse tcp:8000 tcp:8000` hilang setiap HP dicabut/adb restart. Kalau app "can't reach", jalankan lagi.
4. **Firestore Rules:** deploy dulu `firebase/firestore.rules` (lihat `firebase/README.md`), karena app membaca/menulis Firestore langsung.
5. Build → Run di HP fisik.

## Layar & Desain

| Layar | Kelas | Sumber desain |
|---|---|---|
| Sign In / Register / Lengkapi profil | `ui.auth.AuthActivity` | Figma "Login Register" |
| Home (daftar Event), Buat & Gabung Event | `ui.home.*` | Baru, gaya Figma |
| Profil & Pengaturan | `ui.settings.SettingsActivity` | Baru |
| Event Hub + bottom nav Wheel (Jadwal · Foto · **Home** · Peta · Lainnya; bisa diusap turun / auto-hide saat scroll) + tombol chat melayang | `ui.event.EventHubActivity`, `ui.common.WheelNavView` | Figma "Bottom Nav / Wheel" + review tim |
| Tab Home (Explore + kartu langkah hari ini) | `ui.event.explore.ExploreFragment` | Figma "Home – Explore" |
| Tanya AI | `ui.event.explore.AskAiSheet` | Baru |
| Detail tempat | `ui.event.explore.PlaceDetailActivity` | Figma "Place Detail – Senso-ji" |
| Chat (layar penuh dari tombol melayang) + voice + pengumuman | `ui.event.chat.ChatActivity` + `ChatFragment` | Figma "Chat – Voice Message" |
| Walkie-talkie (live) | `ui.event.chat.PushToTalkActivity` | Figma "Voice – Push to Talk" |
| Tab Jadwal | `ui.event.schedule.ScheduleFragment` | Figma "Itinerary – Organizer" |
| Editor itinerary, Mulai free time | `ItineraryEditActivity`, `StartFreeTimeSheet` | Baru |
| Tab Peta | `ui.event.map.MapFragment` | Figma "Peta Live – Organizer" |
| Tab Lainnya, Info Event, Anggota | `ui.event.more.*` | Baru |
| Tab Foto (album + kamera) | `ui.event.more.album.AlbumFragment` | Gaya Figma "Polaroid" |
| Aktivitas (langkah) | `ui.event.more.activity.TrackerActivity` | Figma "Aktivitas – Langkah" |
| Kamera milestone | `ui.event.camera.MilestoneCameraActivity` | Figma "Kamera – Foto Milestone" |
| Rekap (tab pertama saat arsip), Stories | `ui.event.recap.*` | Figma "Recap – Album", "Recap – Story" |
| SOS, SOS diterima | `ui.event.sos.*` | Figma "SOS – Tahan…", "SOS – Diterima" |

Aset Figma yang sudah/perlu diekspor: [`design-assets/README.md`](design-assets/README.md).

## Struktur Kode

```
com.jejakkelana.app
├── MainActivity, JejakApp     router + deep link jejakkelana://join/{code}; init MapLibre & channel notifikasi
├── data/
│   ├── model/                 dokumen Firestore (PRD §10)
│   ├── remote/                ApiService (Retrofit), Api (helper), ApiError, CloudinaryUploader, dto/Dto
│   ├── repository/            Fs (referensi Firestore), EventWrites (tulis + notify), UserDirectory (cache nama)
│   ├── local/                 Room: titik rute tracking
│   └── Prefs                  pengaturan lokal (share lokasi per Event, shake SOS, …)
├── media/                     VoiceRecorder, VoicePlayer (ExoPlayer), LiveVoiceManager (Agora), LiveFloor
├── service/                   LocationShareService, TrackingService, JejakMessagingService (FCM)
├── sensor/                    ShakeDetector, CompassSensor (step counter di TrackingService)
├── notification/              Notifier (channel), AlarmScheduler/Receiver, Topics, ActiveScreen
├── ui/                        layar (tabel di atas) + common/ (WheelNavView, MapKit, Ui, Avatars, …)
└── util/                      Fmt (waktu/angka), Geo (jarak, polyline), LocationHelper, Files, Gallery, LocaleUtil
```

**Pola:** layar Event memakai `EventViewModel` (listener Firestore realtime: Event, anggota, itinerary, free time, check-in, lokasi, SOS). Aksi yang butuh server lewat `ApiClient.get()` + `Api.call(...)`; tulisan langsung (chat, itinerary, check-in, lokasi, foto) lewat `EventWrites`/`Fs` lalu endpoint `notify` (docs/API.md §3).

## Sensor & Izin

| Sensor | Fitur | Izin |
|---|---|---|
| GPS | Share lokasi, check-in otomatis (50 m), keluar area, tracking, SOS, rute | Lokasi (saat dipakai) |
| Step counter | Langkah & milestone 5K/10K/20K (fallback: jarak ÷ 0,75 m) | Aktivitas fisik |
| Kamera | Foto milestone ber-frame, album | Kamera |
| Mikrofon | Voice message, live push-to-talk | Mikrofon |
| Rotation vector | Panah kompas ke tujuan | – |
| Accelerometer | Guncang 3× untuk SOS | – |

Check-in & peringatan keluar area dihitung di `LocationShareService` (foreground service), jadi **tidak butuh izin lokasi background**.

## String & Bahasa

Semua teks di `values/strings.xml` (ID) dan `values-en/strings.xml` (EN), dibuat dari satu sumber. Saat menambah string, tambahkan **keduanya** dengan nama yang sama (lint `HardcodedText` = error).

## Checklist Uji di HP

1. Register (username unik) → Home → Buat Event → kode undangan → HP kedua Gabung (kode / link `jejakkelana://join/KODE`).
2. Jadwal: tambah itinerary (cari lokasi) → HP kedua menerima pesan sistem + push (item hari ini).
3. Chat: teks, tahan mic (voice + transkrip), pengumuman (organizer), foto, "Ajak teman" dari detail tempat.
4. Share lokasi ON di kedua HP → tab Peta. Organizer: Mulai free time (radius default 5 km) → banner hitung mundur, "Ingatkan", check-in otomatis saat sampai titik kumpul (atau mock location).
5. Home/Explore: rekomendasi, Tanya AI, detail tempat (Kata AI, galeri, rute) → Navigasi ke sini (kompas).
6. Home → kartu Langkah → Aktivitas: Mulai tracking, jalan → langkah & rute; milestone → kamera frame → album & chat.
7. Tab Foto → Ambil foto: pilih template (tanpa/milestone/kota). Organizer: kotak **+ Tambah** → PNG transparan 4:5 → frame muncul di kamera HP kedua; tekan lama untuk hapus. Contoh: `design-assets/frame-template-1080x1350.png`.
8. SOS: tahan 3 detik / guncang 3× → HP lain notifikasi + layar SOS diterima → Tandai aman.
9. Live: toggle Live di chat kedua HP → tahan mic → suara terdengar langsung + tersimpan sebagai voice.
10. Organizer: Lainnya → Akhiri Event → tab Home (tengah) jadi Rekap (statistik, stories, cerita AI, bagikan).
11. Chat: tombol bulat melayang di tiap tab, badge belum dibaca; wheel bisa diusap turun.
12. Pengaturan: ganti bahasa ke English → UI & notifikasi berbahasa Inggris.
13. Tab Peta (v0.12): ketuk marker bernomor → info + Detail (item meeting point: **Ke titik kumpul**); kartu **Ke titik kumpul / Ke organizer** di atas daftar anggota; organizer tekan lama nama anggota → **Navigasi ke {nama}**.
14. Jadwal: tandai item yang sedang berlangsung sebagai meeting point → label "📍 Meeting point · … · Navigasi ›" bisa diketuk; kartu **Ke titik kumpul** di Peta ikut memakainya (tanpa free time).

**Tips:** mock location (Developer options) untuk simulasi di destinasi; step counter & kompas hanya di HP fisik; matikan battery optimization (Xiaomi/Oppo/Vivo) kalau push tidak masuk.
