"""Bersihkan data hasil testing: Firestore, Firebase Auth, dan file Cloudinary.

Default DRY-RUN (hanya menghitung, tidak menghapus apa pun). Untuk benar-benar menghapus:

    make reset-data                                  # dry-run, lihat apa yang akan dihapus
    make reset-data CONFIRM=yes                      # hapus semua (Firestore + Auth + Cloudinary)
    make reset-data ONLY=firestore,cloudinary CONFIRM=yes   # pilih bagian
    make reset-data KEEP_USERS=a@x.com,b@y.com CONFIRM=yes  # akun Auth ini tidak dihapus

Target diambil dari api/.env (service account Firebase + CLOUDINARY_*). Cek baris "Target" sebelum CONFIRM.
Tidak bisa di-undo.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

import httpx

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.core.config import get_settings  # noqa: E402

PARTS = ("firestore", "auth", "cloudinary")
CLOUDINARY_TYPES = ("image", "video", "raw")  # voice message tersimpan sebagai "video"


def firebase():
    from firebase_admin import auth, firestore

    from app.core.firebase import get_firebase_app

    app = get_firebase_app()
    return app, firestore.client(app), auth


# ---------- Firestore ----------

def count_docs(col) -> int:
    try:
        return col.count().get()[0][0].value
    except Exception:
        return sum(1 for _ in col.list_documents())


def reset_firestore(db, execute: bool) -> None:
    cols = list(db.collections())
    if not cols:
        print("  Firestore: kosong")
        return
    for col in cols:
        n = count_docs(col)
        print(f"  Firestore /{col.id}: {n} dokumen (beserta subkoleksinya)")
        if execute:
            db.recursive_delete(col)
    if execute:
        print("  Firestore: selesai dihapus")


# ---------- Auth ----------

def reset_auth(auth, app, keep: set[str], execute: bool) -> None:
    uids, kept = [], []
    for u in auth.list_users(app=app).iterate_all():
        if (u.email or "").lower() in keep or u.uid in keep:
            kept.append(u.email or u.uid)
        else:
            uids.append(u.uid)
    print(f"  Auth: {len(uids)} akun akan dihapus" + (f", dipertahankan: {', '.join(kept)}" if kept else ""))
    if execute:
        for i in range(0, len(uids), 1000):
            res = auth.delete_users(uids[i:i + 1000], app=app)
            if res.failure_count:
                print(f"    gagal {res.failure_count} akun: {[e.reason for e in res.errors][:3]}")
        print("  Auth: selesai dihapus")


# ---------- Cloudinary ----------

def cloudinary_client() -> tuple[httpx.Client, str]:
    s = get_settings()
    base = f"https://api.cloudinary.com/v1_1/{s.cloudinary_cloud_name}"
    return httpx.Client(auth=(s.cloudinary_api_key, s.cloudinary_api_secret), timeout=60), base


def count_cloudinary(http: httpx.Client, base: str, rtype: str, prefix: str) -> int:
    total, cursor = 0, None
    while True:
        params = {"prefix": prefix, "max_results": 500}
        if cursor:
            params["next_cursor"] = cursor
        r = http.get(f"{base}/resources/{rtype}/upload", params=params)
        r.raise_for_status()
        data = r.json()
        total += len(data.get("resources", []))
        cursor = data.get("next_cursor")
        if not cursor:
            return total


def delete_folder_tree(http: httpx.Client, base: str, folder: str) -> None:
    """Folder Cloudinary hanya bisa dihapus kalau kosong: hapus anak dulu (dalam → luar)."""
    r = http.get(f"{base}/folders/{folder}", params={"max_results": 500})
    if r.status_code == 404:
        return
    r.raise_for_status()
    for sub in r.json().get("folders", []):
        delete_folder_tree(http, base, sub["path"])
    http.delete(f"{base}/folders/{folder}")


def reset_cloudinary(execute: bool) -> None:
    s = get_settings()
    if not s.cloudinary_configured:
        print("  Cloudinary: belum dikonfigurasi di .env, dilewati")
        return
    root = s.cloudinary_root_folder.strip("/")
    prefix = root + "/"
    http, base = cloudinary_client()
    with http:
        for rtype in CLOUDINARY_TYPES:
            n = count_cloudinary(http, base, rtype, prefix)
            print(f"  Cloudinary {rtype}: {n} file di folder '{root}/'")
            if execute and n:
                while True:  # maks 1000 per panggilan; ulangi sampai habis
                    r = http.delete(f"{base}/resources/{rtype}/upload", params={"prefix": prefix})
                    r.raise_for_status()
                    if not r.json().get("partial"):
                        break
        if execute:
            delete_folder_tree(http, base, root)
            print("  Cloudinary: selesai dihapus")


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--yes", action="store_true", help="benar-benar menghapus (tanpa ini hanya dry-run)")
    p.add_argument("--only", default=",".join(PARTS), help="bagian yang dibersihkan: firestore,auth,cloudinary")
    p.add_argument("--keep-users", default="", help="email/uid Auth yang tidak dihapus, pisahkan koma")
    a = p.parse_args()

    parts = [x.strip() for x in a.only.split(",") if x.strip()]
    unknown = set(parts) - set(PARTS)
    if unknown:
        print(f"Bagian tidak dikenal: {', '.join(unknown)} (pilihan: {', '.join(PARTS)})")
        return 2
    keep = {x.strip().lower() for x in a.keep_users.split(",") if x.strip()}
    s = get_settings()

    app = db = auth = None
    if {"firestore", "auth"} & set(parts):
        if not s.firebase_configured:
            print("Service account Firebase tidak ditemukan (FIREBASE_CREDENTIALS_PATH / _JSON).")
            return 2
        app, db, auth = firebase()

    print("=" * 60)
    print("MODE      :", "HAPUS (tidak bisa di-undo)" if a.yes else "DRY-RUN (tidak ada yang dihapus)")
    print("Target    :", f"Firebase project '{app.project_id if app else '-'}'",
          f"| Cloudinary '{s.cloudinary_cloud_name or '-'}' folder '{s.cloudinary_root_folder}'")
    print("Bagian    :", ", ".join(parts))
    print("=" * 60)

    if "firestore" in parts:
        reset_firestore(db, a.yes)
    if "auth" in parts:
        reset_auth(auth, app, keep, a.yes)
    if "cloudinary" in parts:
        reset_cloudinary(a.yes)

    if not a.yes:
        print("\nDry-run selesai. Jalankan lagi dengan CONFIRM=yes untuk menghapus.")
    else:
        print("\nSelesai. User yang masih login di HP perlu logout/install ulang app.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
