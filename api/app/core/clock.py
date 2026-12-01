"""Sumber waktu tunggal (UTC) supaya mudah di-mock saat test."""

from datetime import datetime, timezone


def now() -> datetime:
    return datetime.now(timezone.utc)
