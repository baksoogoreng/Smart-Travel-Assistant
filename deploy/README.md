# Deploy dengan Docker Compose

Jalankan semua perintah dari folder `deploy/`. Semua mode butuh:
- `api/.env` (salin dari `api/.env.example`, isi secret)
- `api/secrets/firebase-service-account.json`

| Mode | Perintah | Hasil |
|---|---|---|
| **VPS + HTTPS** (produksi) | `docker compose --profile https up -d --build` | API + Caddy, `https://<API_DOMAIN>` |
| API saja | `docker compose up -d --build` | `http://127.0.0.1:8000` (untuk di belakang reverse proxy lain) |
| Development | `docker compose -f docker-compose.yml -f docker-compose.dev.yml up --build` | Auto-reload saat kode `api/app` berubah |

> Docker Compose v2 dibutuhkan (`docker compose version`). Di WSL lokal yang belum punya plugin compose, pakai `make dev` / `make docker-run` di folder `api/`.

## VPS dengan Domain

| Yang diisi | Di mana | Contoh |
|---|---|---|
| `API_DOMAIN` | `deploy/.env` | `api.domainkamu.com` |
| Record **A** DNS | Panel domain | `api` → IP VPS |
| Secret backend | `api/.env` | Gemini, Cloudinary, Agora |
| Service account | `api/secrets/firebase-service-account.json` | |
| `remoteApiUrl` | `mobile-android/app/build.gradle.kts` | `https://api.domainkamu.com/` |

```bash
# di VPS (Docker + plugin compose sudah terpasang)
git clone <repo> && cd Smart-Travel-Assistant
cp api/.env.example api/.env                 # isi secret
cp deploy/.env.example deploy/.env           # isi API_DOMAIN
# upload service account ke api/secrets/firebase-service-account.json (scp)
cd deploy
docker compose --profile https up -d --build
curl https://api.domainkamu.com/health
```

- Port **80 dan 443** harus terbuka di firewall VPS (80 dipakai Let's Encrypt untuk verifikasi).
- DNS harus sudah mengarah ke VPS sebelum menjalankan compose. Kalau belum, Caddy gagal membuat sertifikat (akan dicoba ulang otomatis).
- Caddy baru start setelah API `healthy` (healthcheck bawaan Dockerfile).

## Operasional

```bash
docker compose logs -f api                     # log API (status integrasi dicetak saat startup)
git pull && docker compose --profile https up -d --build   # update
docker compose --profile https down            # stop
```

Setelah mengubah `api/.env`, jalankan ulang `up -d` supaya container dibuat ulang dengan nilai baru.

```bash
docker compose exec api python scripts/reset_data.py         # cek data testing (dry-run)
docker compose exec api python scripts/reset_data.py --yes   # hapus (lihat docs/RESET-AND-PROD.md)
```

## Belum Pakai Domain?

Pakai Render dulu (lihat `api/README.md`). URL-nya sudah HTTPS (`https://<nama>.onrender.com`), jadi saat pindah ke VPS cukup ganti `remoteApiUrl` di Android.
