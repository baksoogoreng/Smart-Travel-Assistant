# Perintah harian backend. Jalankan dari folder api/.
PY ?= .venv/bin/python
IMAGE ?= smart-travel-api
PORT ?= 8000

.PHONY: help install dev test lint check docker-build docker-run reset-data

help:
	@echo "make install       buat .venv + install dependency (pakai uv kalau ada)"
	@echo "make dev           jalankan API dengan auto-reload di port $(PORT)"
	@echo "make test          jalankan pytest"
	@echo "make lint          jalankan ruff"
	@echo "make check         lint + test (sama seperti CI)"
	@echo "make docker-build  build image $(IMAGE)"
	@echo "make docker-run    jalankan image dengan .env + secrets/ di port $(PORT)"
	@echo "make reset-data    bersihkan data testing (dry-run; CONFIRM=yes untuk hapus, ONLY=, KEEP_USERS=)"

install:
	@if command -v uv >/dev/null 2>&1; then \
		uv venv .venv && VIRTUAL_ENV=.venv uv pip install -r requirements-dev.txt; \
	else \
		python3 -m venv .venv && .venv/bin/pip install -r requirements-dev.txt; \
	fi
	@test -f .env || (cp .env.example .env && echo "Dibuat .env dari .env.example, silakan isi.")

dev:
	$(PY) -m uvicorn app.main:app --reload --host 0.0.0.0 --port $(PORT)

test:
	$(PY) -m pytest

lint:
	$(PY) -m ruff check app tests scripts

check: lint test

docker-build:
	docker build -t $(IMAGE) .

docker-run:
	docker run --rm -it --env-file .env -v "$(CURDIR)/secrets:/app/secrets:ro" -p $(PORT):8000 $(IMAGE)

# Bersihkan data testing (Firestore + Auth + Cloudinary). Default dry-run. Lihat docs/RESET-AND-PROD.md
ONLY ?= firestore,auth,cloudinary
KEEP_USERS ?=
reset-data:
	$(PY) scripts/reset_data.py --only "$(ONLY)" --keep-users "$(KEEP_USERS)" $(if $(filter yes,$(CONFIRM)),--yes,)
