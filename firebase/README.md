# Firebase

- `firestore.rules` — Security Rules (draft mengikuti PRD §10). **Uji dulu di emulator sebelum deploy.**
- `firestore.indexes.json` — composite index (tambahkan saat Firestore meminta index baru).
- `firebase.json` — konfigurasi deploy & emulator.

## Setup

```bash
npm install -g firebase-tools
firebase login
cd firebase
# ganti project id di .firebaserc
```

## Emulator (untuk testing rules)

```bash
firebase emulators:start
```
UI emulator: http://localhost:4000

## Deploy rules & indexes

```bash
firebase deploy --only firestore
```

## Catatan

- Membuat Event dan bergabung lewat kode dilakukan lewat API (`POST /events`, `POST /events/join`), karena koleksi `inviteCodes` dan dokumen `members` tidak bisa ditulis langsung dari app.
- Rekap (`events/{id}/recap`) hanya ditulis server.
- Menghapus Event dari app tidak otomatis menghapus subkoleksi; pembersihan subkoleksi sebaiknya lewat server.
