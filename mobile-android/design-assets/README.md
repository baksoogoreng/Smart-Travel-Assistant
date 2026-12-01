# Aset Desain (dari Figma "Pemmob")

Folder ini menampung hasil ekspor Figma sebelum dipindah ke `app/src/main/res/`.
**Taruh file ekspor di `design-assets/incoming/`** dengan nama persis seperti kolom "Nama file" di bawah.

## Sudah ada di app (diambil langsung dari Figma lewat MCP)

| Aset Figma | File di app | Catatan |
|---|---|---|
| Frame **Icons** (41 ikon garis) | `res/drawable/ic_*.xml` | Vector, warna diatur lewat `app:tint` |
| `gunung` | `res/drawable/illus_hill.xml` | Vector |
| `rumput agak bulet` (2 varian) | `res/drawable/illus_bush_round*.xml` | Vector |
| `Sticker / Sparkle` (kuning, lime) | `res/drawable/sticker_sparkle_*.xml` | Vector |
| `awan panjang` | `res/drawable-nodpi/illus_cloud.webp` | 600 px, sudah di-trim |
| `jejak kelana biru` (logo) | `res/drawable-nodpi/logo_jejakkelana_blue.webp` | 900 px, sudah di-trim |
| Font Inter (Regular–ExtraBold) | `res/font/inter_*.ttf` | Lisensi OFL (Google Fonts / Fontsource) |

Ikon tambahan yang **tidak ada** di Figma (mail, at, person, close, send, share, download, heart, settings, logout, globe, copy, trash, info, battery, sun/cloud/rain, volume, compass, pause/stop/play, arrow, more) dibuat dengan gaya garis 2 dp yang sama. Kalau temanmu membuatkan versi Figma-nya, cukup timpa file `res/drawable/ic_<nama>.xml`.

## Sudah dipasang dari `incoming/` (1 Des 2026)

| File ekspor | Dipasang sebagai |
|---|---|
| `launcher_foreground.svg` (berisi PNG) | `mipmap-*/ic_launcher*.webp` (adaptive: latar gradasi langit `drawable/ic_launcher_background.xml`) |
| `logo_jejakkelana_{blue,yellow,green}.svg` (berisi PNG) | `drawable-nodpi/logo_jejakkelana_*.webp` |
| `ic_notification.svg` | `drawable/ic_notification.xml` (putih) |
| `empty_home/album/chat.svg` | `drawable/empty_*.xml` (Home, tab Foto, Chat) |
| `illus_grass_sharp.svg` | belum dipakai |

> SVG yang di dalamnya berisi gambar PNG (logo, launcher) tidak bisa diimpor sebagai Vector Asset; dirender ke WebP. Kalau ada versi vektor murni, timpa saja.

## Frame foto kustom (organizer, v0.10)

Organizer bisa menambah frame sendiri dari kamera (kotak **+ Tambah**). Syarat file:
- **PNG atau WebP** dengan **latar transparan** di area foto, rasio **4:5**, disarankan **1080×1350 px**, maks **5 MB**.
- Gambar ditimpa penuh di atas foto (foto di-crop 4:5 dulu). Bagian transparan menampilkan foto.
- Contoh siap edit: `frame-template-1080x1350.png` (biru, area foto transparan, ruang teks di bawah). Di Figma: buat frame 1080×1350, kosongkan area foto, export PNG.

## Daftar awal yang diminta

| Prioritas | Aset | Nama file (taruh di `incoming/`) | Format & ukuran | Dipakai di |
|---|---|---|---|---|
| **Wajib** | Ikon aplikasi (launcher) | `launcher_foreground.svg` + warna latar | SVG 108×108 (area aman 66×66 di tengah) | Ikon di HP, Play Store |
| **Wajib** | Ikon notifikasi (siluet putih, tanpa warna) | `ic_notification.svg` | SVG 24×24, satu warna putih, latar transparan | Status bar notifikasi (sekarang ikon pin sementara) |
| Disarankan | Logo JejakKelana versi vektor | `logo_jejakkelana_blue.svg` | SVG | Login, splash, Home (sekarang WebP 900 px) |
| Opsional | Logo kuning & hijau | `logo_jejakkelana_yellow.svg`, `logo_jejakkelana_green.svg` | SVG | Belum dipakai; bisa untuk splash/arsip |
| Opsional | `rumput tajem` | `illus_grass_sharp.svg` | SVG | Dekorasi header (belum dipakai) |
| Opsional | Ilustrasi empty state (Home kosong, Album kosong, Chat kosong) | `empty_home.svg`, `empty_album.svg`, `empty_chat.svg` | SVG ±240×160 | Sekarang memakai ilustrasi semak |
| Opsional | Frame kota (selain milestone) | `frame_city.png` | PNG 1080×1350, area foto transparan | Kamera mode "Kota" (sekarang digambar otomatis biru) |

### Cara memasang (setelah file ada di `incoming/`)

- **Launcher icon:** Android Studio → klik kanan `res` → *New → Image Asset* → *Launcher Icons (Adaptive and Legacy)* → pilih `launcher_foreground.svg`, isi warna latar `#B7EEFF` (langit) → Finish.
- **SVG lain:** Android Studio → *New → Vector Asset* → *Local file* → simpan dengan nama `ic_notification`, `logo_jejakkelana_blue`, dst. File lama dengan nama yang sama akan ditimpa. Untuk logo, hapus `res/drawable-nodpi/logo_jejakkelana_blue.webp` supaya tidak bentrok nama.
- Tidak perlu mengubah kode: semua layar sudah merujuk nama file di atas.
