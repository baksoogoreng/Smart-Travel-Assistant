# Firebase

- `firestore.rules` — Security Rules (draft mengikuti PRD §10 dan `docs/API.md` §3). **Uji dulu di emulator sebelum deploy.**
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

- Backend memakai firebase-admin, jadi **tidak terikat rules**. Rules hanya membatasi app.
- Aksi berikut hanya lewat API dan ditolak rules kalau ditulis langsung dari app: buat/hapus Event, ubah `endAt`, tambah/hapus anggota (`members`), `freeTimeSessions`, `recap`, `inviteCodes`, dan pesan sistem selain `checkin` & `milestone`.
- `DELETE /events/{id}` menghapus Event beserta semua subkoleksinya (recursive delete) di server.
- Query yang dipakai backend hanya filter satu field, jadi belum butuh composite index.
