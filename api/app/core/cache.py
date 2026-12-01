"""TTL cache in-memory yang thread-safe. Semua cache terdaftar supaya bisa dikosongkan saat test.

Catatan: cache per proses. Jalankan uvicorn dengan 1 worker (default) supaya cache & rate limit efektif.
"""

import threading
from typing import Any, Callable

from cachetools import TTLCache

_registry: list["SafeTTLCache"] = []


class SafeTTLCache:
    def __init__(self, maxsize: int, ttl: float):
        self._cache: TTLCache = TTLCache(maxsize=maxsize, ttl=ttl)
        self._lock = threading.Lock()
        _registry.append(self)

    def get_or_set(self, key: Any, factory: Callable[[], Any]) -> Any:
        with self._lock:
            if key in self._cache:
                return self._cache[key]
        value = factory()  # dipanggil di luar lock supaya request lain tidak tertahan
        with self._lock:
            self._cache[key] = value
        return value

    def get(self, key: Any, default: Any = None) -> Any:
        with self._lock:
            return self._cache.get(key, default)

    def set(self, key: Any, value: Any) -> None:
        with self._lock:
            self._cache[key] = value

    def clear(self) -> None:
        with self._lock:
            self._cache.clear()


def clear_all_caches() -> None:
    for cache in _registry:
        cache.clear()
