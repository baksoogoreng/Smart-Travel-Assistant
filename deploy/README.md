# Deploy ke VPS

FastAPI + Caddy dalam Docker Compose. Caddy menangani HTTPS otomatis untuk domainmu.

## Yang perlu diganti

| Tempat | Isi | Contoh |
|---|---|---|
| `deploy/.env` → `API_DOMAIN` | Domain/subdomain API | `api.domainkamu.com` |
| DNS domain | Record **A** ke IP VPS | `api` → `203.0.113.10` |
| `api/.env` | Secret backend (Gemini, Firebase, Agora) | lihat `api/.env.example` |
| Android `remoteApiUrl` di `app/build.gradle.kts` | URL API online (dipakai release, dan debug secara default) | `https://api.domainkamu.com/` |

## Langkah

```bash
# di VPS (sudah ada Docker + plugin compose)
git clone <repo> && cd Smart-Travel-Assistant
cp api/.env.example api/.env          # isi secret
cp deploy/.env.example deploy/.env    # ganti API_DOMAIN
cd deploy
docker compose up -d --build
```

Cek: `curl https://api.domainkamu.com/health` → `{"status":"ok"}`

- Port **80 dan 443** harus terbuka di firewall VPS. Port 80 dipakai Let's Encrypt untuk verifikasi.
- DNS harus sudah mengarah ke VPS sebelum `compose up`. Kalau belum, Caddy gagal membuat sertifikat (akan dicoba ulang otomatis).

## Update

```bash
git pull
cd deploy && docker compose up -d --build
```

Log: `docker compose logs -f api`

## Belum pakai domain?

Pakai Render dulu (lihat `api/README.md`). URL-nya juga HTTPS (`https://<nama>.onrender.com`), jadi cukup ganti `remoteApiUrl` di Android saat pindah ke VPS.
