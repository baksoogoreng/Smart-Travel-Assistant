# api/secrets

Taruh file rahasia di sini. Isi folder ini (kecuali README) **tidak di-commit**.

- `firebase-service-account.json`: Firebase Console → Project settings → Service accounts → Generate new private key.

Path `secrets/firebase-service-account.json` dipakai sama persis saat menjalankan lokal (`make dev` dari folder `api/`)
maupun di Docker (folder ini di-mount ke `/app/secrets`).
