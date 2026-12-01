"""Foto tempat dari Wikimedia (gratis, tanpa key).

- Tempat OSM yang punya tag `wikidata` / `wikimedia_commons` / `image` → foto utama (P18 Wikidata).
- Galeri sekitar koordinat → foto Wikimedia Commons yang diambil di dekat lokasi (geosearch).

Lisensi foto Commons beragam (CC BY/BY-SA/PD): app wajib menampilkan atribusi
("Foto: <author> · Wikimedia Commons") dan link ke `sourceUrl`.
Semua kegagalan diabaikan (foto bersifat pelengkap), hasil di-cache.
"""

import logging
import re
from urllib.parse import quote

import httpx

from app.core.cache import SafeTTLCache
from app.core.config import get_settings

log = logging.getLogger(__name__)

THUMB_WIDTH = 640
_qid_cache = SafeTTLCache(maxsize=4096, ttl=7 * 24 * 3600)
_gallery_cache = SafeTTLCache(maxsize=1024, ttl=24 * 3600)
_TAG_RE = re.compile(r"<[^>]+>")
QID_RE = re.compile(r"^Q\d+$")


def file_url(filename: str, width: int = THUMB_WIDTH) -> str:
    """URL thumbnail stabil untuk file Commons (redirect 302 ke thumb; Glide mengikuti redirect)."""
    name = filename.removeprefix("File:").replace(" ", "_")
    return f"https://commons.wikimedia.org/wiki/Special:FilePath/{quote(name)}?width={width}"


def photo_from_tags(tags: dict) -> str | None:
    """Foto langsung dari tag OSM (tanpa request tambahan)."""
    commons = tags.get("wikimedia_commons") or ""
    if commons.startswith("File:"):
        return file_url(commons)
    image = tags.get("image") or ""
    if image.startswith("File:"):
        return file_url(image)
    if image.startswith("https://commons.wikimedia.org/wiki/File:"):
        return file_url(image.rsplit("/", 1)[-1])
    if image.startswith("https://upload.wikimedia.org/"):
        return image
    return None


def wikidata_images(http: httpx.Client, qids: list[str]) -> dict[str, str]:
    """{QID: url foto} untuk QID yang punya gambar (P18). Batch maks 50 per request."""
    wanted = [q for q in dict.fromkeys(qids) if QID_RE.match(q or "")]
    result: dict[str, str] = {}
    missing = []
    for q in wanted:
        cached = _qid_cache.get(q)
        if cached is None:
            missing.append(q)
        elif cached:
            result[q] = cached
    for i in range(0, len(missing), 50):
        chunk = missing[i : i + 50]
        try:
            res = http.get(
                get_settings().wikidata_url,
                params={"action": "wbgetentities", "ids": "|".join(chunk), "props": "claims", "format": "json"},
                timeout=8,
            )
            res.raise_for_status()
            entities = res.json().get("entities", {})
        except (httpx.HTTPError, ValueError) as exc:
            log.info("Wikidata gagal: %s", exc)
            continue
        for q in chunk:
            url = ""
            try:
                claim = entities[q]["claims"]["P18"][0]["mainsnak"]["datavalue"]["value"]
                url = file_url(claim)
            except (KeyError, IndexError, TypeError):
                pass
            _qid_cache.set(q, url)  # "" = sudah dicek, tidak ada foto
            if url:
                result[q] = url
    return result


def _clean(text: str | None) -> str | None:
    if not text:
        return None
    return _TAG_RE.sub("", text).strip()[:120] or None


def gallery(http: httpx.Client, lat: float, lng: float, radius: int = 300, limit: int = 8) -> list[dict]:
    key = (round(lat, 4), round(lng, 4), radius, limit)
    cached = _gallery_cache.get(key)
    if cached is not None:
        return cached
    photos = _fetch_gallery(http, lat, lng, radius, limit)
    if photos is not None:  # kegagalan tidak di-cache
        _gallery_cache.set(key, photos)
    return photos or []


def _fetch_gallery(http: httpx.Client, lat: float, lng: float, radius: int, limit: int) -> list[dict] | None:
    try:
        res = http.get(
            get_settings().commons_url,
            params={
                "action": "query",
                "generator": "geosearch",
                "ggscoord": f"{lat}|{lng}",
                "ggsradius": radius,
                "ggsnamespace": 6,
                "ggslimit": min(50, limit * 3),
                "prop": "imageinfo",
                "iiprop": "url|extmetadata|mime",
                "iiurlwidth": THUMB_WIDTH,
                "iiextmetadatafilter": "Artist|LicenseShortName|ImageDescription",
                "format": "json",
            },
            timeout=8,
        )
        res.raise_for_status()
        pages = (res.json().get("query") or {}).get("pages") or {}
    except (httpx.HTTPError, ValueError) as exc:
        log.info("Commons geosearch gagal: %s", exc)
        return None
    out = []
    for page in sorted(pages.values(), key=lambda p: p.get("index", 0)):
        info = (page.get("imageinfo") or [{}])[0]
        if not str(info.get("mime", "")).startswith("image/") or info.get("mime") == "image/svg+xml":
            continue
        meta = info.get("extmetadata") or {}
        title = page.get("title", "")
        out.append({
            "title": _clean((meta.get("ImageDescription") or {}).get("value"))
            or title.removeprefix("File:").rsplit(".", 1)[0],
            "imageUrl": info.get("thumburl") or info.get("url"),
            "sourceUrl": info.get("descriptionurl"),
            "author": _clean((meta.get("Artist") or {}).get("value")),
            "license": _clean((meta.get("LicenseShortName") or {}).get("value")),
        })
        if len(out) >= limit:
            break
    return out
