# PRD — JejakKelana

> Connected Smart Travel Platform: aplikasi Android untuk mengelola perjalanan berkelompok, menggabungkan koordinasi grup, eksplorasi berbasis AI, dan fitur berbasis sensor HP.

| | |
|---|---|
| Versi dokumen | 0.12 (draft) |
| Tanggal | 8 Desember 2026 |
| Tim | 2 orang |
| Timeline | 7 hari (1 minggu) |
| Platform | Android native (Java) |
| Bahasa UI | Indonesia & Inggris (bisa diganti di pengaturan) |
| Prinsip biaya | 100% free tier, tanpa kartu kredit |

**Perubahan v0.2:** istilah "grup" diganti **Event**; semua fitur terpusat di dalam satu Event; ada **chat Event** (teks, voice message, pengumuman, dan pesan sistem dalam satu ruang); voice message bisa dikirim semua anggota ke seluruh Event; foto album hanya bisa dihapus pengunggah dan organizer; ditambah dukungan dua bahasa.

**Perubahan v0.3:** itinerary hanya diisi organizer, tetapi bisa diubah kapan saja termasuk saat Event berlangsung (perubahan dadakan memicu notifikasi); Event otomatis menjadi **arsip** setelah selesai (read-only) dan menampilkan **Rekap Perjalanan**.

**Perubahan v0.4:** organizer bisa **memperpanjang Event** kapan saja selama Event masih berjalan; Event yang sudah arsip **tidak bisa dibuka lagi**; di hari terakhir organizer mendapat **pengingat perpanjangan**.

**Perubahan v0.5:** ditambah **Live Push-to-Talk hybrid** (F5b, stretch goal): suara dialirkan realtime lewat Agora ke anggota yang sedang online, sekaligus otomatis tersimpan sebagai voice message di chat untuk yang offline.

**Perubahan v0.6:** endpoint `POST /events` (buat Event lewat server); profil user dipisah menjadi publik dan privat, tanpa token FCM; aturan payload push notification hanya berisi ID; konvensi waktu (UTC + zona waktu IANA).

**Perubahan v0.7 (backend selesai):** aksi organizer yang butuh validasi + push dipindah ke API (perpanjang/akhiri/hapus Event, keluar/keluarkan anggota, mulai/akhiri free time, SOS), menggantikan `/notify/freetime`, `/notify/sos`, `/notify/event`; endpoint baru `GET /geocode/reverse` (caption "10K Steps in Japan 🇯🇵") dan `POST /uploads/signature` (signed upload Cloudinary, API secret tetap di server); `/notify/itinerary` sekarang juga memposting pesan sistem; rute jalan kaki memakai server OSRM FOSSGIS (server demo OSRM hanya untuk mobil); Overpass memakai beberapa server cadangan. Kontrak lengkap di `docs/API.md`.

**Perubahan v0.8:** nama aplikasi ditetapkan **JejakKelana** (sebelumnya placeholder "Melancong"); skema deep link menjadi `jejakkelana://join/{code}`. Package Android diganti dari `com.smarttravel.app` menjadi **`com.jejakkelana.app`** (sebelum didaftarkan ke Firebase; setelah itu permanen).

**Perubahan v0.9 (desain Figma diadopsi + fitur dari desain):**
- **Struktur tab** mengikuti Figma (bottom nav "Wheel"): **Home** (agenda hari ini + Explore/AI) · Chat · Jadwal · Peta · Lainnya. Saat arsip, Home berganti **Rekap**. Explore tidak lagi tab tersendiri.
- **Register**: username unik (`@username`) + nama panggilan; profil ditulis lewat `PUT /users/me`. Nomor HP opsional untuk tombol Telepon.
- **Tempat**: tanpa rating (tidak ada sumber gratis); kartu & detail tempat memakai **foto Wikimedia** (Wikidata/Commons, atribusi ditampilkan), galeri foto sekitar, dan cadangan Wikipedia saat Overpass gagal. Place insight ditambah **spot foto wajib**, **waktu ideal**, **waktu terbaik**.
- **Ajak teman**: tempat bisa dibagikan ke chat (pesan bertipe `place`).
- **Voice**: transkrip otomatis voice message/pengumuman (Gemini, `POST /ai/transcribe`); layar **walkie-talkie** penuh dengan opsi "Kirim sebagai pengumuman".
- **SOS**: tombol SOS per Event (tahan 3 detik) + guncang (semua Event); kirim baterai; layar penerima (jarak, baterai, navigasi, telepon, chat); **Tandai sudah aman** (organizer/pengirim, `sosAlerts`); **nomor darurat lokal** per negara.
- **Peta Live organizer**: filter Semua/Belum kembali/Di luar area, status anggota (Di luar area, Lokasi mati, Dalam area, Sudah kembali), peringatan keluar area, **Ingatkan anggota yang belum kembali** (`/remind`).
- **Aktivitas**: milestone 5K/10K/20K, tempat dikunjungi, **peringkat langkah di grup** (`/leaderboard`). ("Kembali ke rombongan" pindah ke tab Peta di v0.12.)
- **Kamera**: mode Foto/Milestone/Bersama, pilihan frame (milestone & kota), caption otomatis.
- **Rekap**: stories per hari & milestone (tap kiri/kanan, tahan untuk jeda), **balas** (pesan chat dengan `replyTo`) dan **like** story, simpan ke galeri, album polaroid dengan filter.
- **Geofence** check-in & keluar area dihitung di foreground service share lokasi (tanpa izin lokasi background).

**Perubahan v0.10 (review tim setelah uji di HP, 1 Des):**
- **Navigasi:** wheel menjadi **Jadwal · Foto · Home · Peta · Lainnya** (Home di tengah; Rekap saat arsip). Chat keluar dari wheel menjadi **tombol chat melayang** (bulat, badge belum dibaca) di semua tab dan dibuka layar penuh. Slot Chat diganti tab **Foto** (album + kamera). Wheel bisa diusap ke bawah / turun otomatis saat scroll dan muncul lagi lewat pegangan; tersembunyi saat keyboard terbuka.
- **Home:** kartu **langkah hari ini** pindah dari Lainnya ke Home, dengan tombol ke halaman Aktivitas.
- **Free time:** radius area eksplorasi default **5 km** (pilihan: tanpa batas, 1, 2, 5 km).
- **Tipografi:** semua teks memakai **Inter**, kecuali aksen (logo, kata miring di Rekap).
- **Frame foto kustom:** selain template bawaan (tanpa frame, milestone 5K/10K/20K, frame kota), **organizer bisa menambah frame** (PNG/WebP transparan 4:5, maks 5 MB) yang langsung bisa dipakai semua anggota di kamera, dan menghapusnya (tekan lama). Disimpan di `events/{id}/frames`, file di Cloudinary lewat `POST /uploads/signature` `kind: frame` (khusus organizer).
- **Aset final** dari desainer dipasang: ikon launcher, logo, ikon notifikasi, ilustrasi empty state.
- **Operasional:** script `make reset-data` untuk membersihkan data testing (Firestore, Auth, Cloudinary) sebelum produksi; panduan di `docs/RESET-AND-PROD.md`.

**Perubahan v0.11 (revisi 7 Des):**
- **Edit Event:** organizer bisa mengubah **tanggal** Event (maju/mundur) selain nama & destinasi, lewat `PUT /events/{id}/dates`. Tanggal mulai terkunci saat Event berjalan. Item itinerary yang jatuh di luar tanggal baru **ditandai merah** di tab Jadwal ("Di luar tanggal") dan **harus dihapus** (atau dipindah lewat Ubah). Kartu itinerary organizer punya ikon ubah; tahan kartu = Ubah/Hapus.
- **Co-organizer & navigasi organizer:** organizer utama (pembuat Event) bisa menjadikan anggota **organizer** (co-organizer) atau mengembalikannya jadi member. Tombol "Ke lokasi organizer" **selalu ke organizer utama**, kecuali organizer utama sendiri **mengarahkannya** ke organizer lain (misal ia harus pergi mendadak dan org 2 ada di lokasi), dan bisa dikembalikan kapan saja. Organizer utama tidak bisa dikeluarkan.
- **Meeting point dipilih di peta:** saat mulai free time, selain item itinerary dan lokasi organizer sekarang, organizer bisa **memilih titik di peta** (geser peta / cari tempat). Pemilih peta yang sama dipakai untuk lokasi item itinerary.
- **Foto & catatan titik kumpul:** saat mulai free time (atau selama sesi berjalan), organizer bisa menambah **foto titik kumpul** (kamera/galeri) dan **catatan** ("depan lampion merah"). Keduanya otomatis dikirim ke chat dan **di-pin** (kartu "Titik kumpul" di Jadwal + bar di atas chat), terpisah dari pin pengumuman. Organizer bisa mengganti/menghapus foto dan catatan; pesan lama di chat ikut terhapus.
- **Teks AI:** respons Gemini dibersihkan server (tanpa markdown, emoji, huruf bergaya Unicode; nama lokal ditulis Latin) supaya tampil dengan font Inter.
- **Album ≠ chat:** foto dari kamera hanya masuk album; ke chat hanya kalau dibagikan manual dari story/album.
- **Voice message lepas dari Live:** tombol mic di chat selalu merekam voice message biasa (F5), tidak perlu bicara live dulu. Bicara live hanya dari layar walkie-talkie. Agora hanya membuka mic saat sedang bicara, dan koneksi live dilepas saat walkie-talkie ditutup kalau toggle Dengar Live mati.
- **Perekaman voice message (fix):** selama Live tersambung, voice message direkam lewat Agora (mic tidak dikirim ke channel), bukan MediaRecorder, supaya tidak berebut mic (penyebab VN sering gagal/hening sampai PTT dipakai dulu). Rekaman PTT & VN hanya berisi suara mic sendiri. Rekaman yang hening total tidak dikirim dan user diberi tahu.

**Perubahan v0.12 (revisi uji tim, 8 Des):**
- **Marker destinasi bisa diketuk:** di tab Peta, ketuk marker bernomor (destinasi itinerary hari ini) → kartu info (jam, tempat, jarak) + **Detail**. **Tidak ada navigasi antar destinasi**: rute di app selalu jalan kaki dan rombongan berpindah destinasi bersama, jadi navigasi hanya untuk kembali ke rombongan. Pengecualian: item bertanda meeting point punya tombol **Ke titik kumpul**. Ketuk marker titik kumpul free time → langsung navigasi.
- **"Kembali ke rombongan" pindah ke tab Peta** (dari halaman Aktivitas): dua kartu di atas daftar anggota, **Ke titik kumpul** dan **Ke organizer** (organizer utama atau yang ditunjuk). Disembunyikan selama navigasi berjalan.
- **Organizer navigasi ke anggota tanpa SOS:** di tab Peta, organizer **tekan lama nama anggota** di daftar → opsi **Navigasi ke {nama}** (rute ke lokasi live terakhir anggota).
- **Meeting point per jadwal:** meeting point tidak hanya untuk free time. Item itinerary bertanda meeting point yang **sedang berlangsung** bisa dinavigasi: label "📍 Meeting point" di kartu Jadwal bisa diketuk (**Navigasi ›**), dan kartu **Ke titik kumpul** di Peta memakainya. Urutan titik kumpul: free time berjalan → meeting point jadwal yang sedang berlangsung → meeting point jadwal berikutnya hari ini.

---

## 1. Ringkasan Produk

JejakKelana menghubungkan **organizer** (travel leader) dan **member** (traveler) dalam satu **Event** perjalanan. Setelah login, pengguna membuat Event atau bergabung lewat kode undangan. Semua aktivitas trip ada di dalam Event itu: chat dan voice message, itinerary, peta anggota, sesi free time, AI explorer, tracking langkah dan rute, album foto, serta SOS.

Fokus produk adalah **group travel management**. Peta, AI, dan sensor adalah pembeda, bukan produk utamanya.

## 2. Problem Statement

**Organizer**
- Informasi jadwal tersebar di grup chat, banyak member yang ketinggalan pengumuman.
- Saat free time, sulit tahu siapa yang sudah kembali dan siapa yang masih jauh.
- Pengumuman mendadak ("bus berangkat 15 menit lagi") harus diketik atau ditelepon satu per satu.

**Member**
- Saat free time di tempat asing, bingung mau ke mana dalam waktu terbatas.
- Takut tersesat atau terlambat kembali ke meeting point.
- Kenangan perjalanan (foto, rute, pencapaian) tercecer di berbagai aplikasi.

## 3. Target Pengguna

- **Organizer:** tour leader, ketua rombongan study tour, panitia trip kampus/kantor, atau teman yang jadi koordinator liburan bareng.
- **Member:** peserta trip berumur 17–40 tahun yang terbiasa pakai smartphone dan sering bepergian berkelompok ke tempat yang belum dikenal.

## 4. Value Proposition

> "Satu aplikasi supaya rombongan tetap terhubung, tetap tepat waktu, dan tetap seru saat menjelajah."

- Organizer: kendali jadwal, kehadiran, dan komunikasi dalam satu layar.
- Member: rekomendasi AI yang sadar konteks (lokasi, sisa waktu, cuaca), navigasi kembali ke meeting point, dan kenangan perjalanan yang otomatis terdokumentasi.

## 5. Alur Aplikasi

### 5.1 Alur utama

```
Splash
  │
  ├─ belum login ──► Login / Register ─┐
  │                                    │
  └─ sudah login ──────────────────────┴──► Home (Daftar Event Saya)
                                              │
                    ┌─────────────────────────┼──────────────────────────┐
                    ▼                         ▼                          ▼
            [+ Buat Event]           [Gabung Event]              Profil & Pengaturan
            isi nama, destinasi,     masukkan kode 6 karakter     (nama, foto, bahasa
            tanggal → jadi           atau buka link undangan      ID/EN, shake-SOS,
            ORGANIZER                → jadi MEMBER                logout)
                    │                         │
                    └────────────┬────────────┘
                                 ▼
                         EVENT HUB (satu Event)
```

- **Home** berisi kartu Event yang sedang berjalan, akan datang, dan **arsip**. Setiap kartu menampilkan nama, tanggal, role saya, dan badge pesan belum dibaca.
- Status Event mengikuti tanggal: **Akan datang** (sebelum tanggal mulai) → **Berlangsung** → **Arsip** (setelah tanggal selesai berakhir, atau saat organizer menekan "Akhiri Event"). Selama belum arsip, organizer bisa memperpanjang tanggal selesai. Event yang sudah diarsipkan bersifat final: dibuka dalam mode baca saja, menampilkan Rekap Perjalanan (F13), dan tidak bisa dibuka kembali.
- Satu akun bisa ikut banyak Event. Role melekat **per Event**: bisa jadi organizer di Event A dan member di Event B.
- Link undangan (`https://…/join/JKV7Q2` atau deep link `jejakkelana://join/JKV7Q2`) yang dibuka di HP langsung membuka layar Gabung Event dengan kode terisi. Kalau belum login, pengguna login dulu, lalu dikembalikan ke layar gabung.

### 5.2 Struktur Event Hub

Semua fitur ada di dalam Event. Tampilannya memakai bottom navigation dengan 5 tab:

```
┌──────────────────────────────────────────────┐
│ ← Tokyo Trip 2026        [📍Share: ON] [SOS] │  ← top bar: toggle lokasi & SOS selalu terlihat
│ ⏱ Free time: sisa 42 menit · Kaminarimon     │  ← banner hanya muncul saat sesi free time aktif
├──────────────────────────────────────────────┤
│                                              │
│              (isi tab aktif)                 │
│                                              │
├──────────────────────────────────────────────┤
│  💬 Chat  │ 🗓 Jadwal │ 🗺 Peta │ ✨ Explore │ ☰ Lainnya │
└──────────────────────────────────────────────┘
```

> **v0.10:** urutan wheel final: **Jadwal · Foto · Home** (tengah; agenda, langkah hari ini, Explore/AI) **· Peta · Lainnya**. Chat dibuka dari **tombol melayang** di semua tab. Diagram di atas adalah rancangan awal; tabel di bawah sudah mengikuti versi final.

| Tab | Isi |
|---|---|
| **Jadwal** | Itinerary/rundown. Organizer: tambah/edit/hapus, tandai meeting point, **Mulai Free Time** |
| **Foto** | Album Event (filter semua/milestone/punyaku/per hari) + kamera ber-frame + unggah dari galeri |
| **Home** | Agenda hari ini, **langkah hari ini** (→ Aktivitas), Explore/AI: tempat sekitar, tanya AI, place insight, cuaca |
| **Peta** | Peta anggota yang share lokasi, meeting point, lokasi itinerary, rute pulang + kompas saat free time |
| **Lainnya** | Anggota & status check-in, Info Event & kode undangan, Pengaturan, Keluar Event (organizer: Perpanjang Event, Akhiri Event, Hapus Event) |
| 💬 *tombol melayang* | Chat Event layar penuh: teks, voice message (tahan tombol mic), pengumuman organizer (di-pin di atas), pesan sistem otomatis |

**Mode arsip:** saat Event sudah diarsipkan, tab pertama berganti menjadi **Rekap**. Chat tetap bisa dibuka tapi kolom input disembunyikan. Tab Peta menampilkan rute perjalanan, dan tab Explore disembunyikan. Toggle Share Lokasi, SOS, dan banner free time tidak tampil.

### 5.3 Pesan sistem di Chat

Supaya semua kejadian penting tercatat di satu tempat, app/server otomatis memposting pesan sistem ke chat:
- "Rani memulai free time 120 menit. Kumpul di Kaminarimon pukul 15.30."
- "Dimas sudah check-in di meeting point."
- "Dimas mencapai 10.000 langkah! 🎉" (dengan foto milestone kalau diunggah)
- "🚨 SOS dari Dimas" (dengan tombol lihat lokasi)
- "Itinerary diperbarui: Makan siang dipindah ke 12.30."
- "Budi bergabung ke Event."
- "Event diperpanjang sampai 3 Desember."
- "Event telah selesai. Lihat rekap perjalanan →"

## 6. User Roles & Hak Akses (per Event)

| Kemampuan | Organizer | Member |
|---|:---:|:---:|
| Edit info Event, hapus Event, lihat/bagikan kode undangan | ✅ | 👁️ lihat & bagikan kode |
| Perpanjang Event (selama belum arsip) | ✅ | ❌ |
| Akhiri Event lebih awal (langsung jadi arsip) | ✅ | ❌ |
| Buka kembali Event yang sudah arsip | ❌ | ❌ |
| Keluarkan anggota | ✅ | ❌ |
| Kelola itinerary, rundown, meeting point (termasuk saat Event berlangsung) | ✅ | 👁️ lihat |
| Usulkan item itinerary lewat app | — | ❌ (usulan disampaikan lewat chat atau langsung ke organizer) |
| Mulai/akhiri sesi free time | ✅ | ❌ |
| Kirim pengumuman (pesan di-pin + push prioritas tinggi) | ✅ | ❌ |
| Kirim chat teks ke seluruh Event | ✅ | ✅ |
| Kirim voice message ke seluruh Event | ✅ | ✅ |
| Lihat peta lokasi anggota yang share | ✅ | ✅ |
| Aktif/nonaktifkan share lokasi diri sendiri | ✅ | ✅ |
| Lihat status check-in semua anggota | ✅ | ✅ (hanya lihat) |
| Check-in di meeting point | ✅ | ✅ |
| AI Explore, tracking langkah & rute, foto milestone | ✅ | ✅ |
| Unggah foto ke album | ✅ | ✅ |
| Tambah/hapus frame foto kustom (dipakai semua anggota) | ✅ | ❌ (pakai saja) |
| Hapus foto album | ✅ semua foto | ✅ hanya foto sendiri |
| Hapus pesan chat | ✅ semua pesan | ✅ hanya pesan sendiri |
| Tombol SOS | ✅ | ✅ |
| Lihat Rekap Perjalanan (Event arsip) | ✅ | ✅ |

Saat Event sudah diarsipkan, semua aksi tulis di atas tertutup untuk semua role, kecuali menghapus foto album sesuai hak akses.

**Live location:** setiap anggota bebas menyalakan/mematikan share lokasinya kapan saja. Lokasi hanya terlihat oleh anggota Event yang sama.

## 7. Fitur — Scope MVP (wajib selesai minggu ini)

Semua fitur di plan tetap masuk, tapi dibuat dalam versi yang realistis untuk 1 minggu.

### F1. Auth, Profil & Pengaturan
- Register/login dengan email + password (Firebase Auth). Google Sign-In opsional kalau sempat.
- Profil: nama, foto profil.
- Pengaturan: **bahasa (Indonesia / English / ikuti sistem)**, aktif/nonaktif shake-to-SOS, logout.

### F2. Home & Event
- Home: daftar Event saya (berjalan / akan datang / selesai).
- **Buat Event:** nama trip, destinasi, tanggal mulai–selesai, dan zona waktu destinasi (default zona waktu HP). Pembuat menjadi organizer, sistem membuat **kode undangan 6 karakter**.
- Zona waktu dipakai untuk menentukan kapan Event berakhir. Contoh: trip ke Jepang yang dibuat dari Indonesia selesai pukul 23.59 waktu Tokyo, bukan WIB.
- **Perpanjang Event:** selama Event belum arsip (akan datang atau berlangsung), organizer bisa mengganti tanggal selesai ke tanggal yang lebih lambat. Semua anggota mendapat push notification dan pesan sistem "Event diperpanjang sampai …".
- **Ubah tanggal Event (v0.11):** di Info Event, organizer bisa memajukan/memundurkan tanggal (tanggal mulai terkunci saat Event berjalan, tanggal selesai belum boleh lewat). Item itinerary di luar tanggal baru ditandai merah dan wajib dihapus. Untuk selesai hari ini juga tetap lewat Akhiri Event.
- **Pengingat hari terakhir:** di hari terakhir Event, organizer mendapat notifikasi **pukul 18.00 dan 21.00** waktu Event: "Event berakhir malam ini pukul 23.59. Perlu diperpanjang?" dengan tombol **Perpanjang** (membuka pemilih tanggal) dan **Tidak**. Di Event Hub organizer juga muncul banner yang sama sepanjang hari terakhir.
  - Notifikasi dijadwalkan secara lokal di HP organizer (AlarmManager), jadi tidak butuh server. Jadwal dihitung ulang setiap kali tanggal selesai berubah, dan dibatalkan kalau organizer memilih Tidak atau Event diakhiri lebih awal.
  - Member juga mendapat info ringan di hari terakhir lewat banner "Hari terakhir trip", tanpa notifikasi.
- **Gabung Event:** masukkan kode atau buka link undangan. Yang bergabung menjadi member.
- Bagikan undangan lewat share sheet Android (WhatsApp, dll).
- Organizer bisa mengeluarkan anggota dan menghapus Event. Member bisa keluar dari Event.

### F3. Itinerary & Rundown (tab Jadwal)
- Hanya organizer yang mengisi itinerary: judul, waktu mulai–selesai, lokasi (pilih di peta atau cari lewat Nominatim), catatan. Member tidak punya fitur usulan di app; usulan disampaikan lewat chat atau langsung ke organizer.
- Satu item bisa ditandai sebagai **meeting point**. Selama item itu berlangsung, label meeting point di kartu Jadwal bisa diketuk untuk navigasi, dan tab Peta memakainya sebagai tujuan "Ke titik kumpul".
- Organizer bisa **menambah, mengubah, dan menghapus item kapan saja, termasuk saat Event berlangsung** (misal karena hujan atau ada permintaan dadakan dari member).
- Member melihat itinerary yang otomatis ter-update secara real-time (Firestore listener).
- Setiap perubahan otomatis diposting sebagai pesan sistem di chat ("Makan siang dipindah dari 12.00 ke 12.30").
- Saat Event berlangsung, perubahan pada item **hari ini** juga mengirim push notification, supaya member yang sedang tidak membuka app tetap tahu. Item yang diubah diberi label "Diperbarui" selama beberapa jam.
- Item yang sedang berjalan dan item berikutnya ditandai di daftar ("Sekarang", "Berikutnya").
- **Offline:** itinerary di-cache di HP (Firestore offline persistence), jadi tetap bisa dibuka tanpa internet.

### F4. Chat Event (tab Chat)
- Satu ruang chat per Event untuk semua anggota, realtime lewat Firestore.
- Jenis pesan: **teks**, **voice**, **pengumuman** (hanya organizer), **foto** (dibagikan dari album/milestone), dan **sistem**.
- Pengumuman tampil dengan gaya berbeda, dan yang terbaru di-pin di atas chat.
- Push notification untuk setiap pesan baru. Pengumuman dan SOS memakai channel prioritas tinggi. Notifikasi tidak muncul kalau pengguna sedang membuka chat Event tersebut.
- Badge jumlah pesan belum dibaca di Home dan di tab Chat.

### F5. Voice Message ("Walkie-Talkie") di Chat
- Tombol mic di kolom chat: **tahan untuk merekam** (gaya push-to-talk), lepas untuk mengirim, geser untuk membatalkan. Maksimal 60 detik.
- Bisa dikirim **semua anggota** ke seluruh Event. Organizer bisa menandai voice message sebagai pengumuman.
- Audio diunggah ke Cloudinary, pesan bertipe `voice` disimpan di chat, lalu push notification dikirim.
- Diputar langsung di bubble chat (play/pause, durasi, progress) dan bisa diulang kapan saja.
- Indikator "didengar oleh N orang".
- Perekaman: MediaRecorder saat Live mati; lewat Agora saat Live tersambung (satu pemegang mic). Rekaman hening total ditolak.
- *Bukan* live streaming audio. Pesan tetap sampai walaupun penerima sedang offline, lalu diputar setelah ia online.

### F5b. Live Push-to-Talk (hybrid) — *stretch goal*
Lapisan tambahan di atas F5. F5 wajib selesai dulu. **v0.11:** bicara live hanya dari layar walkie-talkie; tombol mic di chat selalu voice message biasa. Kalau F5b gagal atau tidak sempat, fitur suara tetap berjalan lewat voice message biasa.

**Konsep hybrid:** satu kali tahan tombol mic menghasilkan dua hal sekaligus:
1. **Live:** suara langsung terdengar (jeda ±0,3–1 detik) oleh anggota yang sedang tersambung ke channel live Event.
2. **Tersimpan:** suara yang sama direkam di HP pengirim. Saat tombol dilepas, rekaman diunggah dan masuk ke chat sebagai voice message biasa (F5), lengkap dengan push notification. Anggota yang offline atau HP-nya terkunci tetap bisa mendengarkan nanti.

**Siapa yang mendengar live**
- Anggota yang sedang membuka Event otomatis tersambung ke channel live, selama Event berlangsung.
- Toggle **🎧 Dengar Live** di header tab Chat menjaga koneksi tetap hidup saat app di background atau layar mati, lewat foreground service dengan notifikasi permanen ("Mendengarkan channel Tokyo Trip 2026").
- Kalau toggle mati dan app di background, anggota tidak mendengar live, tapi tetap menerima voice message tersimpan + push notification.
- Untuk pesan yang sudah didengar live, push notification-nya dibuat senyap di HP penerima dan pesan langsung ditandai "sudah didengar".

**Aturan bicara (walkie-talkie / half-duplex)**
- Hanya **satu orang bicara dalam satu waktu**. Saat seseorang menahan tombol, app "mengambil giliran" lewat transaksi Firestore (`events/{id}/live/floor`).
- Anggota lain melihat indikator "🔴 Rani sedang bicara…" dan tombol mic mereka dinonaktifkan sementara.
- Giliran dilepas saat tombol dilepas, atau otomatis setelah 60 detik. Kalau HP pengirim tiba-tiba putus, giliran dianggap kosong setelah 65 detik.
- Organizer bisa menyela (override) giliran member, misalnya untuk pengumuman darurat.

**Teknis**
- **Agora Voice SDK** (Android Java). Satu Event = satu channel `event_{eventId}`.
- Semua peserta bergabung ke channel dengan mic dalam keadaan mute. Saat tombol ditahan, mic di-unmute.
- Rekaman untuk versi tersimpan memakai fitur perekaman lokal bawaan Agora (`startAudioRecording`), karena MediaRecorder tidak bisa memakai mic bersamaan dengan Agora.
- Token channel dibuat oleh FastAPI (`POST /voice/token`) setelah memastikan user adalah anggota Event yang belum arsip.
- Saat Event menjadi arsip, channel live ditutup dan toggle Dengar Live dimatikan.

**Kenapa hybrid:** live push-to-talk murni tidak bisa menjangkau anggota yang offline atau HP-nya terkunci, karena push notification butuh beberapa detik untuk membangunkan app. Dengan versi tersimpan, tidak ada pengumuman yang hilang.

### F6. Live Location & Peta Anggota (tab Peta)
- Toggle **Share Lokasi** di top bar Event. Saat aktif, foreground service mengirim lokasi setiap ±20 detik atau setiap berpindah 15 meter.
- Peta menampilkan marker anggota yang sedang share (nama, foto, kapan terakhir update), marker meeting point, dan lokasi item itinerary.
- Marker destinasi itinerary bisa diketuk → info + Detail (tanpa navigasi antar destinasi; rute selalu jalan kaki). Marker titik kumpul / item meeting point → navigasi.
- **Kembali ke rombongan:** kartu **Ke titik kumpul** (free time berjalan, atau meeting point jadwal yang sedang berlangsung/berikutnya hari ini) dan **Ke organizer** (organizer utama atau yang ditunjuk).
- **Organizer:** tekan lama nama anggota di daftar status → **Navigasi ke {nama}**, tanpa menunggu SOS.
- Notifikasi permanen selama share aktif, supaya pengguna sadar lokasinya sedang dibagikan.
- Share lokasi berlaku per Event. Menyalakan di Event A tidak berarti terlihat di Event B.

### F7. Sesi Free Time
- Organizer memulai sesi dari tab Jadwal: durasi (misal 120 menit), meeting point, dan radius area eksplorasi (opsional).
- Pesan sistem + push ke semua anggota: "Free time dimulai, kembali pukul 15.30". Banner hitung mundur muncul di Event Hub.
- **Reminder otomatis** 15 menit dan 5 menit sebelum habis. Dijadwalkan di HP masing-masing (AlarmManager/WorkManager), jadi tetap jalan walau server sedang tidur.
- **Geofencing:** notifikasi kalau anggota keluar dari radius area yang disepakati.
- **Navigasi pulang:** rute jalan kaki ke meeting point (OSRM) digambar di tab Peta, ditambah panah kompas.
- **Check-in:** otomatis saat anggota masuk geofence meeting point (radius 50 m), atau manual lewat tombol. Daftar *sudah kembali / belum* ada di Lainnya → Anggota.

### F8. AI Free Time Explorer (tab Explore, Gemini)
- **Nearby places:** tempat di sekitar (restoran, kafe, taman, museum, belanja, atraksi) dari OpenStreetMap (Overpass API), difilter per kategori, ditampilkan di peta mini.
- **Tanya AI dengan bahasa natural:** "Aku punya 90 menit di Asakusa, enaknya ke mana?". Backend mengirim konteks ke Gemini (lokasi, sisa waktu free time, cuaca dari Open-Meteo, daftar tempat sekitar) lalu Gemini memilih dan mengurutkan rekomendasi dari daftar tersebut. Hasilnya berupa teks dan marker di peta.
- **AI Place Insight:** tap sebuah tempat untuk melihat sejarah singkat, fakta menarik, makanan yang wajib dicoba, oleh-oleh, dan tips lokal.
- Hasil rekomendasi bisa **dibagikan ke chat Event** ("Ada yang mau ikut ke sini?").
- Jawaban AI mengikuti bahasa yang dipilih di pengaturan.
- **Widget cuaca** dengan saran aktivitas indoor/outdoor.

> Gemini hanya memilih dari tempat yang benar-benar ada di data OSM, supaya AI tidak mengarang tempat (halusinasi).

### F9. Activity Tracker: Langkah + Jejak Rute (gaya Strava)
- Di Lainnya → Aktivitas: tombol **Mulai Tracking** untuk menghitung langkah (step counter sensor) dan merekam jejak GPS.
- Selama tracking: jumlah langkah, jarak, durasi, dan polyline rute live di peta.
- Selesai: ringkasan aktivitas tersimpan (rute, langkah, jarak, durasi) dan bisa dilihat ulang.
- Aktivitas terhubung ke Event, dan total langkah per hari per Event dipakai untuk milestone.
- Fallback kalau HP tidak punya step counter: estimasi langkah dari jarak GPS (jarak ÷ 0,75 m), dengan label "estimasi".

### F10. Milestone & Foto Ber-frame
- Milestone di 5.000, 10.000, dan 20.000 langkah: muncul notifikasi "Selamat! 10K langkah menjelajah Tokyo!", pesan sistem di chat, dan fitur foto milestone terbuka.
- Kamera (CameraX) dengan frame/twibbon overlay sesuai milestone, plus caption otomatis: jumlah langkah, nama kota, tanggal (contoh: "10K Steps in Japan 🇯🇵").
- **Template bawaan** selalu ada: tanpa frame, milestone 5K/10K/20K (sesuai langkah yang dicapai), frame kota (biru).
- **Frame kustom organizer (v0.10):** organizer menambah frame dari kotak "+ Tambah" di kamera (PNG/WebP transparan rasio 4:5, disarankan 1080×1350, maks 5 MB, nama maks 40 karakter). Frame langsung muncul di kamera semua anggota; bagian transparan diisi foto. Organizer menghapus frame dengan tekan lama (foto yang sudah diambil tidak berubah).
- Foto disimpan ke galeri HP dan bisa diunggah ke album Event dan dibagikan ke chat.

### F11. Album Event (Travel Memories)
- Grid foto bersama per Event: foto milestone dan foto biasa dari kamera.
- Setiap foto mencatat pengunggah, waktu, dan lokasi.
- **Hapus foto:** hanya pengunggah foto tersebut dan organizer Event.

### F12. Tombol SOS
- Tombol SOS selalu ada di top bar Event: tahan 3 detik, atau **guncang HP** 3 kali (accelerometer, bisa dimatikan di pengaturan).
- Semua anggota Event menerima push darurat dan pesan sistem SOS di chat beserta lokasi pengirim saat itu.
- Kalau pengguna ikut beberapa Event yang sedang berjalan, SOS dari guncangan dikirim ke semua Event aktif tersebut.

### F13. Arsip Event & Rekap Perjalanan
**Kapan Event menjadi arsip**
- Otomatis setelah tanggal selesai lewat (pukul 23.59 di zona waktu Event), atau lebih awal kalau organizer menekan **Akhiri Event** (dengan dialog konfirmasi, karena tidak bisa dibatalkan).
- **Arsip bersifat final.** Event yang sudah arsip tidak bisa diperpanjang atau dibuka kembali oleh siapa pun. Kalau rombongan masih lanjut, organizer membuat Event baru.
- Tidak butuh server terjadwal (cron). Status dihitung dari `endAt` setiap kali Event dibuka, dan Firestore Security Rules menolak semua tulisan baru setelah `endAt`. Saat organizer menekan Akhiri Event, `endAt` diganti menjadi waktu sekarang.

**Yang terjadi saat Event menjadi arsip**
- Chat menjadi read-only: semua pesan, voice message, dan pengumuman tetap bisa dibaca dan diputar, tapi tidak bisa mengirim pesan baru.
- Itinerary, anggota, dan info Event tidak bisa diubah. Kode undangan tidak berlaku lagi.
- Share lokasi otomatis berhenti, data lokasi terakhir anggota dihapus, dan tracking yang masih berjalan dihentikan lalu disimpan.
- Album tetap bisa dilihat dan foto bisa diunduh ke HP. Menghapus foto tetap diizinkan sesuai hak akses (pengunggah dan organizer). Unggahan baru ditutup.
- Event pindah ke bagian **Arsip** di Home.

**Isi Rekap Perjalanan**
- Ringkasan: nama trip, destinasi, tanggal, jumlah hari, dan jumlah anggota.
- Statistik grup: total langkah dan jarak seluruh anggota, jumlah foto, jumlah voice message, dan jumlah sesi free time.
- Statistik pribadi: langkah, jarak, milestone yang dicapai, dan rute saya di peta.
- Peta perjalanan: semua lokasi itinerary yang dikunjungi, dihubungkan sesuai urutan waktu.
- Kedisiplinan check-in: persentase anggota yang kembali tepat waktu di setiap free time.
- Highlight: foto-foto milestone dan beberapa foto album terbaru.
- **Cerita perjalanan dari AI:** Gemini menulis ringkasan singkat dari itinerary dan statistik, dalam bahasa pembaca (misal "Selama 5 hari di Tokyo, rombongan berjalan 312 ribu langkah...").
- Rekap bisa dibagikan sebagai gambar (screenshot kartu rekap) lewat share sheet Android.

**Cara rekap dibuat**
- Saat Event arsip dibuka pertama kali, app memanggil `GET /events/{id}/recap`. Server menghitung statistik dengan firebase-admin, meminta cerita dari Gemini, lalu menyimpannya di `events/{id}/recap/summary`.
- Pembukaan berikutnya langsung membaca dokumen tersebut, jadi Gemini hanya dipanggil sekali per bahasa.
- Privasi: rute anggota lain tidak ditampilkan; yang terlihat hanya rute milik sendiri dan total angka grup.

### Ditunda ke versi berikutnya (di luar MVP)
- Push-to-talk ke sebagian anggota saja (sub-grup/bus 1, bus 2)
- AI itinerary generator dan penyesuaian jadwal otomatis
- Group polls, expense tracking/split bill
- Group achievements (leaderboard langkah harian sudah ada sejak v0.9)
- Barometer (elevasi pendakian), light sensor
- Peta offline (download tiles)
- Mode admin/web dashboard untuk agen travel
- Reply/reaction pesan teks, chat pribadi antar-anggota (balas & like **story** sudah ada sejak v0.9)

## 8. Integrasi Sensor & Hardware

Syarat: minimal 3 sensor termasuk GPS dan maps. MVP memakai 6, semuanya karena ada kebutuhannya, bukan sekadar memenuhi jumlah.

| # | Sensor / Hardware | Dipakai di | Cara kerja | Manfaat | Kesulitan |
|---|---|---|---|---|---|
| 1 | **GPS** (Fused Location Provider) | F6, F7, F8, F9, F12 | Lokasi berkala lewat foreground service; Geofencing API untuk area & meeting point | Live location, check-in otomatis, rute | Sedang |
| 2 | **Step Counter** (`TYPE_STEP_COUNTER`) | F9, F10 | Nilai kumulatif sejak boot; simpan baseline saat tracking mulai, langkah = nilai sekarang − baseline | Langkah akurat dan hemat baterai | Mudah–Sedang |
| 3 | **Kamera** (CameraX) | F10, F11 | Preview + capture, frame digabung lewat Canvas/Bitmap | Foto milestone, album | Sedang |
| 4 | **Mikrofon** (MediaRecorder; Agora untuk live) | F5, F5b | Rekam AAC/m4a saat tombol ditahan; pada mode live, suara juga dialirkan realtime | Pesan suara tanpa mengetik, pengumuman langsung terdengar | Mudah (F5), Sulit (F5b) |
| 5 | **Magnetometer + Accelerometer** (`TYPE_ROTATION_VECTOR`) | F7 | Hitung azimuth HP dibanding bearing ke meeting point untuk memutar panah | Arah pulang tanpa harus membaca peta | Sedang |
| 6 | **Accelerometer** (shake detection) | F12 | Deteksi 3 guncangan kuat dalam 2 detik | SOS cepat dalam keadaan panik | Mudah |

**Catatan per perangkat:** tidak semua HP punya step counter atau magnetometer. Cek dengan `SensorManager.getDefaultSensor()`, lalu sembunyikan fitur yang tidak didukung atau pakai fallback.

## 9. Tech Stack

### 9.1 Alasan memilih stack ini

Dengan 2 orang dan 1 minggu, membuat backend lengkap sendiri (auth, database, websocket realtime) akan menghabiskan waktu yang seharusnya dipakai untuk fitur. Jadi:

- **Firebase (Spark plan, gratis tanpa kartu)** menangani auth, database realtime, dan push notification. SDK Android-nya resmi mendukung Java. Chat, live location, dan itinerary jadi realtime tanpa perlu menulis server websocket.
- **Backend Python (FastAPI)** yang tipis, khusus untuk hal yang *harus* di server: menyimpan API key Gemini, memanggil API eksternal, dan mengirim push notification.
- **Peta full open-source:** OpenStreetMap + MapLibre, gratis tanpa API key.

> Kenapa tidak opsi A (Node + Postgres + Socket.IO)? Opsi itu bagus untuk jangka panjang, tapi terlalu banyak yang harus dibangun dalam seminggu. Kalau proyek berlanjut, Firestore bisa dimigrasikan ke Postgres nanti.

### 9.2 Mobile (Android)

| Kebutuhan | Pilihan |
|---|---|
| Bahasa | Java 17, Android Gradle Plugin terbaru |
| SDK | minSdk 26 (Android 8.0), targetSdk 35 |
| Arsitektur | MVVM: Activity/Fragment → ViewModel (LiveData) → Repository |
| UI | XML layouts + Material Components 3, Navigation Component, Bottom Navigation, RecyclerView (chat dengan beberapa view type) |
| Peta | **MapLibre Native Android** + tiles **OpenFreeMap** (gratis, tanpa key). Cadangan: osmdroid |
| Lokasi | Google Play Services Location (FusedLocationProviderClient, GeofencingClient), gratis |
| Kamera | CameraX |
| Audio | MediaRecorder (rekam), Media3 ExoPlayer (putar), **Agora Voice SDK** (live push-to-talk, F5b) |
| Network | Retrofit 2 + OkHttp + Gson |
| Firebase | Auth, Cloud Firestore, Cloud Messaging (FCM) |
| Lokal | Room (riwayat tracking & rute), SharedPreferences (pengaturan) |
| Background | Foreground Service (`location` type) untuk share lokasi & tracking, WorkManager/AlarmManager untuk reminder |
| Gambar | Glide |
| Deep link | Intent filter `jejakkelana://join/{code}` (App Links opsional) |
| Multi-bahasa | `res/values/strings.xml` (Indonesia, default) + `res/values-en/strings.xml`; ganti bahasa di dalam app lewat `AppCompatDelegate.setApplicationLocales()` |

### 9.3 Dukungan dua bahasa (Indonesia & Inggris)

Aman dan tidak memakan banyak waktu, **asalkan disiplin dari hari pertama**:
- Semua teks UI wajib di `strings.xml`, tidak boleh ada teks yang ditulis langsung di layout/Java. Format angka dan waktu pakai `getString(R.string.x, arg)`.
- Pilihan bahasa di pengaturan: Indonesia / English / ikuti sistem. Dengan `AppCompatDelegate.setApplicationLocales()` (AppCompat 1.6+), pilihan disimpan otomatis dan langsung berlaku tanpa restart app, mulai Android 8.
- **Push notification dibuat di HP, bukan di server.** Server hanya mengirim FCM *data message* berisi ID dan tipe (misal `type=freetime_start, eventId=…, sessionId=…`). App lalu mengambil detailnya dari Firestore dan menyusun teks notifikasi sesuai bahasa pengguna. Dengan begitu satu notifikasi tampil dalam bahasa masing-masing penerima.
- **Pesan sistem di chat** disimpan sebagai kode + parameter (misal `{"code":"checkin","name":"Dimas"}`), lalu diterjemahkan saat ditampilkan.
- **AI:** app mengirim `lang` (`id`/`en`) ke backend, dan prompt Gemini meminta jawaban dalam bahasa tersebut.
- Isi chat, nama Event, dan itinerary yang diketik pengguna tidak diterjemahkan.
- Estimasi tambahan kerja: sekitar setengah hari untuk menerjemahkan semua string di hari ke-7.

### 9.4 Backend (Python)

| Kebutuhan | Pilihan |
|---|---|
| Framework | **FastAPI** + Uvicorn |
| AI | Gemini API (`google-genai` SDK), model Gemini Flash (free tier) |
| Auth | Verifikasi Firebase ID token di setiap request (`firebase-admin`) |
| Push | `firebase-admin` → FCM data message ke topic `event_{eventId}` |
| Token live voice | Library token builder resmi Agora untuk Python (App ID + App Certificate di `.env`) |
| HTTP client | `httpx` (Overpass, Open-Meteo, OSRM, Nominatim) |
| Cache | In-memory TTL cache (`cachetools`) untuk hasil places/cuaca |
| Deploy | **Render free web service** (tidur setelah 15 menit idle, cold start ±50 detik; saat demo jaga tetap aktif dengan ping dari cron-job.org) |

### 9.5 Layanan Eksternal (semua gratis)

| Fungsi | Layanan | Catatan batasan |
|---|---|---|
| Auth, DB realtime | Firebase Auth + Firestore (Spark) | 50K read & 20K write/hari |
| Push notification | FCM | Gratis tanpa batas praktis |
| Storage foto & audio | **Cloudinary** free (signed upload: signature dari `POST /uploads/signature`) | ±25 kredit/bulan. Firebase Storage tidak dipakai karena project baru wajib Blaze plan (butuh kartu kredit) |
| AI | Gemini API free tier | Ada rate limit per menit/hari, perlu cache & throttle |
| Peta tiles | OpenFreeMap | Tanpa key |
| Tempat sekitar | Overpass API (OSM) | Server publik sering penuh: API mencoba beberapa server (`OVERPASS_URLS`) + cache 30 menit |
| Geocoding/cari lokasi | Nominatim | Maks 1 request/detik, wajib User-Agent |
| Rute jalan kaki | OSRM FOSSGIS `routing.openstreetmap.de/routed-foot` | Fair use. Kalau gagal, API membalas garis lurus (`approximate: true`) |
| Cuaca | Open-Meteo | Tanpa key |
| Live voice (F5b) | **Agora** free tier | Kuota menit gratis per bulan (±10.000 menit; cek angka terbaru di dashboard Agora). Tanpa kartu kredit |

### 9.6 Arsitektur

```
┌────────────────────── Android App (Java) ──────────────────────┐
│ UI (Fragments) → ViewModel → Repository                        │
│   ├─ Firebase SDK ──────────► Firebase Auth / Firestore / FCM  │
│   ├─ Retrofit ──────────────► FastAPI (Render)                 │
│   ├─ Cloudinary upload ─────► Cloudinary (foto, audio)         │
│   ├─ MapLibre ──────────────► OpenFreeMap tiles                │
│   ├─ Agora Voice SDK ───────► Agora (channel live per Event)   │
│   └─ Sensors, CameraX, MediaRecorder, Fused Location, Room     │
└────────────────────────────────────────────────────────────────┘

FastAPI ──► Gemini API
        ──► Overpass / Open-Meteo / OSRM / Nominatim
        ──► FCM (firebase-admin)  → data message ke HP anggota
        ──► Firestore (firebase-admin, baca konteks Event)
```

Pembagian tugas:
- **Langsung dari app ke Firestore:** edit nama/destinasi Event, itinerary, chat, lokasi, check-in, metadata foto, aktivitas. Data dilindungi Firestore Security Rules.
- **Lewat FastAPI:** semua yang butuh validasi server, secret, atau push: buat/gabung/perpanjang/akhiri/hapus Event, keluar/keluarkan anggota, mulai/akhiri free time, SOS, push chat & itinerary, AI, tempat sekitar, cuaca, rute, geocoding, rekap, token Agora, dan signature upload. Tabel lengkap di `docs/API.md` §3.

**Alur kirim pesan chat (teks/voice):**
1. (Voice saja) App merekam audio, meminta signature ke `POST /uploads/signature`, lalu mengunggah ke Cloudinary dan mendapat `audioUrl`.
2. App menulis dokumen pesan ke `events/{id}/messages`. Semua anggota yang membuka chat langsung melihatnya lewat listener.
3. App memanggil `POST /notify/message` dengan `messageId`. Server mengirim FCM data message ke topic `event_{id}`.
4. HP penerima menampilkan notifikasi lokal dalam bahasanya, kecuali pengirim sendiri atau kalau chat Event itu sedang terbuka.

**Aturan isi push notification:** payload FCM **hanya berisi ID dan tipe**, contohnya `{"type":"message","eventId":"…","messageId":"…"}`. Tidak boleh ada isi pesan, nama tempat, atau koordinat lokasi (termasuk untuk SOS). Setelah menerima push, app mengambil isinya dari Firestore, dan Security Rules memastikan hanya anggota yang bisa membacanya. Alasannya:
- Topic FCM tidak punya kontrol akses. App mana pun yang tahu ID Event bisa ikut subscribe.
- Member yang dikeluarkan dari Event tidak otomatis berhenti dari topic.

Kalau HP penerima gagal mengambil data (misalnya bukan anggota lagi), notifikasi tidak ditampilkan. Saat keluar atau dikeluarkan dari Event, app memanggil unsubscribe topic begitu menyadari keanggotaannya sudah hilang.

**Alur live push-to-talk (F5b):**
1. Saat membuka Event (atau saat Dengar Live aktif), app meminta token ke `POST /voice/token`, lalu bergabung ke channel Agora `event_{id}` dengan mic mute.
2. Pengirim menahan tombol: app mengambil giliran di `live/floor` (transaksi Firestore), unmute mic, dan mulai rekaman lokal.
3. Anggota yang tersambung langsung mendengar suara, dan melihat indikator "sedang bicara" dari listener `live/floor`.
4. Tombol dilepas: mic di-mute, giliran dilepas, rekaman diunggah ke Cloudinary, lalu dilanjutkan seperti alur pesan voice biasa (langkah 2–4 di atas). Pesan diberi tanda `wasLive = true`.

## 10. Model Data (Firestore)

```
users/{uid}                        (profil publik: boleh dibaca user lain yang login)
  name, photoUrl, createdAt
  private/profile                  (hanya pemilik akun)
    email, language, eventIds[]    (eventIds untuk menampilkan daftar Event di Home)

inviteCodes/{code}                 eventId          (hanya dibaca server)

events/{eventId}
  name, destination, timezone, startAt, endAt, inviteCode, organizerId, createdAt
  endedEarly (bool), pinnedAnnouncementId
  (status dihitung: now < startAt → upcoming, now < endAt → ongoing, selain itu → archived)
  recap/summary            stats{}, perMember{uid: {steps, distanceM, milestones[]}},
                           checkinRate, highlightPhotoIds[], story{id, en}, generatedAt
  members/{uid}            role ("organizer"|"member"), joinedAt, lastReadAt, agoraUid (int)
  live/floor               speakerUid, speakerName, startedAt      (giliran bicara live)
  itinerary/{itemId}       title, startTime, endTime, lat, lng, placeName, notes, isMeetingPoint, updatedAt
  messages/{msgId}         type ("text"|"voice"|"announcement"|"photo"|"system"),
                           senderId, text, audioUrl, durationSec, imageUrl,
                           systemCode, systemParams{}, listenedBy[], wasLive, createdAt, deleted
  locations/{uid}          lat, lng, accuracy, updatedAt, sharing (bool)
  freeTimeSessions/{id}    startAt, endAt, meetingLat, meetingLng, meetingName, radiusM, active, createdBy, createdAt
    checkins/{uid}         status ("out"|"returned"), checkedInAt, method ("auto"|"manual")
  photos/{id}              imageUrl, uploaderId, lat, lng, caption, milestone, createdAt
  frames/{id}              name, imageUrl, createdBy, createdAt     (frame foto kustom organizer)

activities/{activityId}    (data tracking milik user)
  uid, eventId, startAt, endAt, steps, distanceM, polyline (encoded), isEstimated
```

**Konvensi waktu**
- Semua waktu disimpan sebagai **Firestore Timestamp (UTC)**. Untuk waktu saat menulis, pakai `FieldValue.serverTimestamp()`, bukan jam HP.
- Zona waktu Event disimpan dengan format **IANA** (`Asia/Tokyo`, `Asia/Jakarta`), bukan offset seperti `+09:00`, supaya aman terhadap daylight saving.
- Konversi ke waktu lokal hanya saat ditampilkan:
  - jadwal dan itinerary memakai zona waktu Event;
  - jam pesan chat memakai zona waktu HP.
- Tanggal yang dipilih pengguna (mulai/selesai Event) diubah ke Timestamp oleh server: `startAt` = 00.00 dan `endAt` = 23.59.59 di zona waktu Event.
- Di Android pakai `java.time` (`ZonedDateTime`, `ZoneId`), yang tersedia native mulai API 26. Di Python pakai `zoneinfo`.
- Di API, waktu dikirim sebagai string ISO 8601 dengan offset atau `Z` (contoh `2026-12-05T14:59:59Z`).

**Security Rules (garis besar):**
- Profil publik `users/{uid}` (nama, foto) bisa dibaca semua user yang login. `users/{uid}/private/*` (email, bahasa, daftar Event) hanya bisa dibaca dan ditulis pemiliknya. Tidak ada token FCM yang disimpan, karena notifikasi memakai topic per Event.
- User hanya bisa membaca/menulis data Event tempat ia menjadi anggota (`members/{uid}` ada).
- **Arsip:** semua create/update di bawah `events/{id}` ditolak kalau `request.time >= endAt`. Pengecualian: hapus foto oleh pengunggah/organizer, update `lastReadAt` milik sendiri, dan pembersihan `locations` oleh pemiliknya. `endAt` hanya bisa diubah lewat API (`/extend`, `/end`), dan API menolaknya kalau Event sudah arsip, jadi arsip tidak bisa dibuka kembali.
- **Hanya lewat API** (ditolak kalau ditulis langsung dari app): buat/hapus Event, ubah `endAt`/`timezone`, tambah/hapus anggota, `freeTimeSessions`, dan pesan sistem selain `checkin` & `milestone`.
- `recap` hanya ditulis oleh server (firebase-admin).
- `live/floor`: anggota hanya boleh mengisi `speakerUid` dengan uid-nya sendiri, dan hanya kalau giliran kosong atau `startedAt` sudah lebih dari 65 detik. Pengecualian: organizer boleh mengambil alih kapan saja. Hanya pemegang giliran (atau organizer) yang boleh mengosongkannya.
- `itinerary` dan pesan bertipe `announcement` hanya bisa ditulis organizer.
- Pesan chat dibuat dengan `senderId == auth.uid`. Pesan hanya bisa dihapus (soft delete) oleh pengirim atau organizer.
- `photos/{id}` hanya bisa dihapus oleh `uploaderId` atau organizer.
- `frames/{id}` hanya dibuat/dihapus organizer selama Event belum arsip (URL wajib Cloudinary), dibaca semua anggota.
- `locations/{uid}` dan `checkins/{uid}` hanya bisa ditulis oleh pemiliknya.
- `inviteCodes` tidak bisa dibaca dari app; join dilakukan lewat endpoint server.

## 11. Endpoint API (FastAPI)

Kontrak lengkap (body, respons, kode error, payload push, kode pesan sistem) ada di **`docs/API.md`**. Semua endpoint kecuali `/health` wajib header `Authorization: Bearer <Firebase ID token>`.

| Method | Path | Fungsi |
|---|---|---|
| GET | `/health` | Cek server + status integrasi (tanpa auth) |
| POST | `/events` | Buat Event + organizer + kode undangan unik |
| POST | `/events/join` | Gabung dengan kode, pesan sistem "X bergabung" |
| POST | `/events/{id}/extend` | Perpanjang Event (organizer, belum arsip) + push |
| POST | `/events/{id}/end` | Akhiri Event lebih awal → arsip + push |
| DELETE | `/events/{id}` | Hapus Event beserta isinya (organizer) |
| DELETE | `/events/{id}/members/{uid}` | Keluar dari Event / organizer mengeluarkan anggota |
| POST | `/events/{id}/freetime` | Mulai free time (meeting point dari itinerary atau manual) + push |
| POST | `/events/{id}/freetime/{sid}/end` | Akhiri free time, kembalikan jumlah yang sudah kembali |
| GET | `/events/{id}/recap?lang` | Rekap perjalanan (Event arsip), dibuat sekali lalu disimpan |
| POST | `/sos` | SOS ke semua Event yang sedang berlangsung |
| POST | `/notify/message` | Push pesan chat setelah ditulis ke Firestore |
| POST | `/notify/itinerary` | Pesan sistem perubahan itinerary + push untuk item hari ini |
| GET | `/places/nearby` | Tempat sekitar (Overpass, multi-server, cache) |
| GET | `/weather` | Cuaca + saran indoor/outdoor (Open-Meteo) |
| GET | `/route` | Rute jalan kaki (OSRM FOSSGIS, fallback garis lurus) |
| GET | `/geocode/search` | Cari lokasi (Nominatim) |
| GET | `/geocode/reverse` | Kota, negara, emoji bendera dari koordinat |
| POST | `/ai/recommend` | Rekomendasi Gemini dari daftar tempat OSM |
| POST | `/ai/place-insight` | Sejarah, fakta, makanan, oleh-oleh, tips |
| POST | `/voice/token` | Token Agora live push-to-talk |
| POST | `/uploads/signature` | Signature upload Cloudinary (foto, voice, avatar, frame kustom organizer) |
| GET/PUT | `/users/me` | Profil + username unik + nomor HP + bahasa |
| GET | `/users/username-available` | Cek username sebelum register (tanpa auth) |
| POST | `/events/{id}/sos/{alertId}/resolve` | Tandai SOS sudah aman |
| POST | `/events/{id}/freetime/{sid}/remind` | Ingatkan anggota yang belum kembali |
| GET | `/events/{id}/leaderboard` | Peringkat langkah per hari |
| GET | `/places/gallery` | Foto Wikimedia di sekitar tempat |
| POST | `/ai/transcribe` | Transkrip voice message |

Subscribe/unsubscribe topic FCM `event_{eventId}` dilakukan dari app saat membuat, bergabung, atau keluar dari Event.

## 12. Otomatisasi

| Pemicu | Aksi otomatis |
|---|---|
| Anggota baru bergabung | Pesan sistem di chat |
| Organizer mengubah itinerary | Tampilan anggota ter-update realtime + pesan sistem; kalau item hari ini dan Event berlangsung, ditambah push notification |
| Pesan chat/voice/pengumuman baru | Push notification (pengumuman: prioritas tinggi) |
| Tombol mic dilepas setelah bicara live | Rekaman otomatis diunggah dan masuk chat sebagai voice message; penerima yang sudah mendengar live mendapat notifikasi senyap |
| Organizer mulai free time | Pesan sistem + push + banner + reminder lokal terjadwal di setiap HP |
| 15 & 5 menit sebelum free time habis | Notifikasi lokal + tombol "Navigasi ke meeting point" |
| Anggota masuk radius meeting point | Check-in otomatis + pesan sistem |
| Anggota keluar radius area eksplorasi | Notifikasi peringatan ke anggota tersebut |
| Free time habis | Organizer melihat ringkasan siapa yang belum kembali |
| Langkah mencapai 5K/10K/20K | Notifikasi milestone + pesan sistem + buka frame foto |
| SOS ditekan/guncangan | Push darurat + pesan sistem SOS berisi lokasi |
| Hari terakhir Event, pukul 18.00 & 21.00 | Notifikasi lokal ke organizer: "Perlu diperpanjang?" + banner di Event Hub |
| Organizer memperpanjang Event | Push ke semua anggota + pesan sistem; jadwal pengingat hari terakhir dihitung ulang |
| Tanggal selesai lewat / organizer menekan Akhiri Event | Event jadi arsip: chat read-only, share lokasi & tracking berhenti, pesan sistem "Event selesai", rekap dibuat saat pertama dibuka |

## 13. Contoh User Journey (Trip Jepang)

1. **Rani** login, menekan **Buat Event** "Tokyo Trip 2026", lalu membagikan kode `JKV7Q2` di grup WhatsApp. Rani menjadi organizer.
2. **Dimas** install aplikasi, register, menekan **Gabung Event**, dan memasukkan kode. Event muncul di Home Dimas, dan di chat muncul "Dimas bergabung ke Event." Dimas memakai bahasa English, jadi semua UI dan notifikasinya berbahasa Inggris.
3. Di tab **Jadwal**, Rani menyusun itinerary: Tokyo Skytree 09.00–12.00, makan siang, Asakusa free time 13.30–15.30, meeting point di Kaminarimon. Dimas langsung melihatnya.
4. Di Asakusa, Rani menekan **Mulai Free Time (120 menit, radius 1 km)**. Semua anggota mendapat notifikasi dan banner hitung mundur muncul.
5. Dimas menyalakan **Share Lokasi** di top bar dan **Mulai Tracking** di Aktivitas. Di tab **Explore** ia bertanya: *"I have 90 minutes, I want local snacks and souvenirs, not too far."* Gemini merekomendasikan 4 tempat di peta, lengkap dengan alasan dan estimasi waktu. Dimas membagikan salah satunya ke chat, lalu dua teman ikut.
6. Dimas tap *Nakamise Street* untuk melihat **AI Place Insight**: sejarah jalannya dan saran mencoba *ningyo-yaki*.
7. Langkah Dimas mencapai **10.000**: muncul notifikasi milestone. Ia memotret dengan frame "10K Steps in Japan 🇯🇵" dan mengunggahnya ke album. Di chat muncul "Dimas mencapai 10.000 langkah! 🎉".
8. Pukul 15.10, Rani menahan tombol mic di chat: *"Teman-teman, bus berangkat 15 menit lagi, kembali ke Kaminarimon ya."* Dimas, yang menyalakan Dengar Live, langsung mendengar suara Rani dari HP-nya walaupun HP sedang di saku. Member lain yang HP-nya terkunci menerima push notification beberapa detik kemudian dan memutar versi tersimpannya di chat. Seorang member menahan tombol mic dan menjawab live: "Oke, otw!"
9. Dimas membuka tab **Peta** → **Navigasi ke Meeting Point**: rute jalan kaki tampil, panah kompas menunjuk arah.
10. Begitu Dimas sampai, **check-in otomatis** terjadi dan tercatat di chat. Rani membuka Lainnya → Anggota: 18/20 sudah kembali. Dua member lain terlihat di tab Peta.
11. Di akhir hari, Dimas melihat ringkasan aktivitasnya: rute di peta, 12.430 langkah, 8,9 km.
12. Hari ke-3 hujan deras. Seorang member bilang ke Rani lewat chat bahwa ia ingin ke museum saja. Rani mengubah item "Taman Ueno" menjadi "Tokyo National Museum". Semua anggota mendapat push "Jadwal diperbarui", dan di chat muncul pesan sistemnya.
13. Hari ke-5 seharusnya hari terakhir, tapi penerbangan pulang diundur sehari. Pukul 18.00 Rani mendapat notifikasi "Event berakhir malam ini. Perlu diperpanjang?". Ia menekan **Perpanjang**, memilih tanggal 6, dan semua anggota menerima pesan "Event diperpanjang sampai 6 Desember".
14. Setelah hari terakhir yang baru lewat, Event otomatis menjadi **arsip**. Dimas membukanya dari bagian Arsip di Home dan melihat **Rekap Perjalanan**: 5 hari, 20 anggota, 312 ribu langkah total, 94% check-in tepat waktu, foto highlight, dan cerita singkat dari AI. Ia membagikan kartu rekapnya ke Instagram Story. Chat masih bisa dibaca, tapi tidak bisa mengirim pesan baru.

## 14. USP (Pembeda)

| Aplikasi | Fokus | Yang tidak dimiliki dibanding JejakKelana |
|---|---|---|
| Google Maps | Navigasi individu | Tidak ada konsep rombongan, role organizer, sesi free time, atau check-in |
| TripAdvisor | Ulasan tempat | Tidak tahu sisa waktu dan konteks grup; tidak ada koordinasi |
| Wanderlog | Perencanaan itinerary | Lemah di hari-H: tidak ada live location grup, voice announcement, atau check-in |
| WhatsApp grup | Chat | Informasi tenggelam, tidak ada peta grup, itinerary, atau pengingat terstruktur |
| Strava | Aktivitas olahraga | Tidak terkait trip dan rombongan wisata |

**Inti pembeda:** JejakKelana menangani *hari-H perjalanan rombongan* dalam satu Event. Chat, jadwal, peta, dan AI saling terhubung, jadi organizer tetap pegang kendali, member bebas menjelajah dengan AI yang sadar sisa waktu, dan semuanya kembali tepat waktu.

## 15. Kebutuhan Non-Fungsional

- **Baterai:** lokasi hanya dikirim saat share/tracking aktif, interval ±20 detik dengan prioritas `BALANCED_POWER_ACCURACY` (high accuracy hanya saat tracking rute). Sensor di-unregister saat tidak dipakai.
- **Privasi:** share lokasi selalu opt-in, per Event, dan bisa dimatikan kapan saja, ditandai notifikasi permanen. Lokasi hanya terlihat oleh anggota Event.
- **Izin Android:** diminta saat fitur dipakai (bukan saat app pertama dibuka), lengkap dengan penjelasan: `ACCESS_FINE_LOCATION`, `ACCESS_BACKGROUND_LOCATION` (untuk geofence), `FOREGROUND_SERVICE_LOCATION`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` (Dengar Live di background), `ACTIVITY_RECOGNITION`, `CAMERA`, `RECORD_AUDIO`, `POST_NOTIFICATIONS`.
- **Live voice:** Dengar Live di background menghabiskan baterai dan data lebih banyak (koneksi audio terbuka terus). Toggle ini default mati, dan app menampilkan peringatan singkat saat pertama dinyalakan.
- **Jaringan buruk:** Firestore offline persistence menyimpan tulisan sementara (termasuk pesan chat teks) dan sync otomatis saat online. Upload audio/foto di-retry lewat WorkManager.
- **Kuota free tier:** throttle update lokasi, cache respons Overpass/cuaca/AI di backend, batasi request AI per user per menit, dan muat chat per halaman (misal 50 pesan terakhir).
- **Multi-bahasa:** tidak ada teks UI yang ditulis langsung di kode; notifikasi dan pesan sistem dirakit di HP sesuai bahasa pengguna.

## 16. Rencana 7 Hari (2 orang)

**Orang A: Android core & sensor**
**Orang B: Backend, AI, notifikasi, dan chat**

| Hari | Orang A (Android) | Orang B (Backend + Android) |
|---|---|---|
| 1 | Setup project, struktur MVVM, Firebase Auth (login/register), Home + Event Hub kosong dengan bottom nav | Setup Firebase project, Firestore rules, FastAPI skeleton + verifikasi token, deploy Render |
| 2 | Buat Event, Gabung Event (kode + deep link), daftar anggota; itinerary CRUD + list realtime | `/events/join`, `/geocode`, `/weather`, `/places/nearby`; FCM topic + handler data message di Android |
| 3 | MapLibre: tab Peta, live location (foreground service + toggle), marker anggota | Chat Event: RecyclerView multi-tipe, kirim/terima teks, pengumuman di-pin, pesan sistem, `/notify/message` |
| 4 | Free time: mulai sesi, banner, geofence, check-in, reminder lokal, `/route` + kompas | `/ai/recommend` + `/ai/place-insight` (Gemini structured output), tab Explore (chat AI, marker, insight, cuaca) |
| 5 | Activity tracker: step counter + rekam rute + Room + ringkasan | Voice message: tahan-rekam, upload Cloudinary, bubble player, "didengar oleh" |
| 6 | Milestone + CameraX frame + album (upload & hapus sesuai hak akses); SOS (tombol + shake) | **Live push-to-talk (F5b):** `/voice/token`, join channel Agora, giliran bicara, rekaman lokal → voice message; `/sos`, `/notify/itinerary` |
| 7 | Perpanjang Event + pengingat hari terakhir, mode arsip (UI read-only, stop lokasi/tracking) + layar Rekap; integrasi & testing di 2 HP fisik | `/events/{id}/recap` (statistik + cerita Gemini), rules arsip, Dengar Live di background, unread badge, terjemahan `values-en`, data demo, dokumentasi |

**Prioritas kalau waktu habis** (dipotong dari bawah): share rekomendasi AI ke chat → cerita AI di Rekap → Dengar Live di background → live push-to-talk (F5b) secara keseluruhan. Semua fitur di atasnya tetap wajib.

**Tips demo:** gunakan *mock location* (Developer Options) untuk mensimulasikan berada di Asakusa. Siapkan dua Event demo: satu yang **sedang berlangsung** (itinerary dan beberapa pesan chat sudah terisi) dan satu yang **sudah arsip** (lengkap dengan aktivitas dan foto), supaya Rekap bisa langsung ditunjukkan tanpa menunggu tanggal lewat.

## 17. Risiko & Mitigasi

| Risiko | Dampak | Mitigasi |
|---|---|---|
| Waktu 1 minggu sangat ketat | Fitur tidak selesai | Urutan prioritas: F1–F4, F6–F8 → F5, F9 → F10–F13. Kerjakan versi paling sederhana dulu |
| Live push-to-talk tidak selesai atau tidak stabil | Fitur live tidak bisa didemokan | F5b dibangun di atas F5 yang sudah jalan; matikan F5b lewat satu flag konfigurasi dan voice message tetap berfungsi |
| Suara live putus-putus di jaringan seluler lemah | Pengalaman buruk | Versi tersimpan selalu dikirim; saat demo gunakan Wi-Fi/hotspot yang stabil |
| Dua orang menekan tombol bersamaan | Suara bertabrakan | Giliran bicara lewat transaksi Firestore; yang kalah melihat "X sedang bicara" |
| Chat menambah beban kerja | Hari 3 molor | Mulai dari teks saja; reply, reaction, dan edit pesan ditunda |
| Render cold start ±50 detik | AI/notif terasa lambat | Ping `/health` tiap 10 menit via cron-job.org menjelang & saat demo |
| Rate limit Gemini free tier | AI gagal saat demo | Cache respons, batasi request, tampilkan pesan ramah dan fallback ke daftar nearby biasa |
| Overpass/OSRM/Nominatim lambat atau membatasi | Peta kosong | Cache di backend, beberapa server Overpass (`OVERPASS_URLS`), rute fallback garis lurus. Saat uji 30 Nov 2026 server Overpass utama sering penuh (respons 5–15 detik lewat server cadangan) |
| HP tidak punya step counter/magnetometer | Fitur tidak jalan | Deteksi sensor, fallback estimasi GPS, sembunyikan kompas |
| Background location dibatasi (Android 10+ / pabrikan HP) | Lokasi berhenti terkirim | Foreground service + notifikasi, sarankan pengguna mematikan battery optimization |
| Kuota read/write Firestore | Ditolak setelah batas harian | Interval lokasi ≥20 detik + filter jarak 15 m, paginasi chat |
| Hari ke-7 terlalu padat (arsip + rekap + terjemahan) | Fitur akhir tidak selesai | Rekap versi minimal dulu (statistik angka); cerita AI dan peta perjalanan ditambahkan kalau sempat |
| Organizer melewatkan pengingat hari terakhir (HP mati/notifikasi dimatikan) | Event terarsip padahal trip masih lanjut | Dua kali pengingat + banner di Event Hub sepanjang hari terakhir; dialog konfirmasi tegas; kalau tetap terlewat, buat Event baru |
| Jam HP pengguna salah | Event terlihat arsip terlalu cepat/lambat di app | Penegakan utama ada di Security Rules yang memakai waktu server (`request.time`) |
| Teks hardcode lolos | Sebagian UI tidak ikut ganti bahasa | Aturan tim: semua teks di `strings.xml`; aktifkan lint `HardcodedText` sebagai error |

## 18. Struktur Repo (Monorepo)

```
Smart-Travel-Assistant/
├── mobile-android/        # Android Studio project (Java), package com.jejakkelana.app
├── api/                   # FastAPI (detail: api/README.md)
│   ├── app/
│   │   ├── main.py, schemas.py
│   │   ├── core/          # config, auth, firebase, errors, deps, cache, ratelimit
│   │   ├── routers/       # events, sos, notify, places, weather, route, geocode, ai, voice, uploads
│   │   └── services/      # lifecycle, coordination, ai, recap, places, weather, routing, geocode, push, ...
│   ├── tests/             # pytest tanpa jaringan (Firestore/FCM/Gemini palsu)
│   ├── secrets/           # service account Firebase (tidak di-commit)
│   ├── Dockerfile, Makefile, .env.example
├── firebase/              # firestore.rules, indexes, emulator config
├── deploy/                # Docker Compose (API + Caddy HTTPS, mode dev)
├── docs/                  # PRD.md, API.md, concept-brief.txt
└── README.md
```

> Jangan commit `.env` atau service account key Firebase ke repo.

## 19. Pengembangan Berikutnya

- Push-to-talk per sub-grup dan transkrip otomatis voice message (speech-to-text)
- AI itinerary generator dan penyesuaian jadwal otomatis saat terlambat
- Polling di chat, expense tracking & split bill
- Statistik trip & leaderboard langkah Event, group achievements
- Peta offline untuk daerah tanpa sinyal
- Web dashboard untuk agen travel (B2B): kelola banyak rombongan sekaligus
- Monetisasi: paket premium untuk agen travel, kemitraan dengan merchant lokal

## 20. Keputusan & Open Questions

**Sudah diputuskan**
- Bahasa UI: Indonesia & Inggris, bisa diganti di pengaturan.
- Hapus foto album: pengunggah dan organizer.
- Voice message: dikirim ke seluruh Event, oleh semua anggota.
- Semua fitur terpusat di dalam satu Event; komunikasi (teks, voice, pengumuman) ada di satu chat Event.
- Itinerary hanya diisi organizer. Member tidak bisa mengusulkan item lewat app, tapi organizer bisa mengubah itinerary kapan saja, termasuk saat Event berlangsung.
- Event otomatis menjadi arsip setelah selesai: chat read-only dan ada Rekap Perjalanan.
- Organizer bisa memperpanjang Event kapan saja selama belum arsip, dan mendapat pengingat perpanjangan di hari terakhir. Event yang sudah arsip tidak bisa dibuka kembali.
- Voice memakai pendekatan hybrid: live push-to-talk (Agora) untuk anggota yang online + voice message tersimpan untuk semua. Live push-to-talk berstatus stretch goal dengan voice message sebagai cadangan.
- Chat diakses dari tombol melayang di semua tab (bukan tab wheel); tab Foto menggantikan slot Chat (v0.10).
- Frame foto: template bawaan + frame kustom yang ditambahkan organizer (v0.10).
- Data testing dibersihkan dengan `make reset-data` sebelum rilis (v0.10).

**Masih terbuka**
- Field Firestore tambahan v0.9 dirangkum di `docs/API.md` §7.
