"""Rate limiter sederhana (sliding window, in-memory, per proses)."""

import threading
import time
from collections import defaultdict, deque
from typing import Callable

from app.core.errors import ApiError


class RateLimiter:
    def __init__(self, max_requests: int | Callable[[], int], window_seconds: float = 60):
        self._max = max_requests
        self.window = window_seconds
        self._hits: dict[str, deque[float]] = defaultdict(deque)
        self._lock = threading.Lock()

    @property
    def max_requests(self) -> int:
        return self._max() if callable(self._max) else self._max

    def check(self, key: str) -> None:
        limit = self.max_requests
        if limit <= 0:
            return
        now = time.monotonic()
        with self._lock:
            hits = self._hits[key]
            while hits and now - hits[0] > self.window:
                hits.popleft()
            if len(hits) >= limit:
                retry = int(self.window - (now - hits[0])) + 1
                raise ApiError(429, "RATE_LIMITED", f"Terlalu banyak permintaan. Coba lagi dalam {retry} detik.")
            hits.append(now)

    def reset(self) -> None:
        with self._lock:
            self._hits.clear()
