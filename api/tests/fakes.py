"""Pengganti in-memory untuk Firestore, FCM, dan Gemini (hanya subset yang dipakai app)."""

import copy
import uuid
from typing import Any, Callable

from google.api_core.exceptions import AlreadyExists, NotFound
from google.cloud.firestore_v1.transforms import SERVER_TIMESTAMP, ArrayRemove, ArrayUnion, Increment
from pydantic import BaseModel

from app.core import clock
from app.core.errors import unavailable

# ---------------- Firestore ----------------

def _resolve(value: Any, existing: Any) -> Any:
    if value is SERVER_TIMESTAMP:
        return clock.now()
    if isinstance(value, ArrayUnion):
        base = list(existing or [])
        return base + [v for v in value.values if v not in base]
    if isinstance(value, ArrayRemove):
        return [v for v in (existing or []) if v not in value.values]
    if isinstance(value, Increment):
        return (existing or 0) + value.value
    if isinstance(value, dict):
        ex = existing if isinstance(existing, dict) else {}
        return {k: _resolve(v, ex.get(k)) for k, v in value.items()}
    return copy.deepcopy(value)


def _deep_merge(base: dict, new: dict) -> dict:
    out = copy.deepcopy(base)
    for k, v in new.items():
        if isinstance(v, dict) and isinstance(out.get(k), dict):
            out[k] = _deep_merge(out[k], v)
        else:
            out[k] = v
    return out


class FakeSnapshot:
    def __init__(self, ref: "FakeDocRef", data: dict | None):
        self.reference = ref
        self.id = ref.id
        self._data = data

    @property
    def exists(self) -> bool:
        return self._data is not None

    def to_dict(self) -> dict | None:
        return copy.deepcopy(self._data)

    def get(self, field: str) -> Any:
        return (self._data or {}).get(field)


class FakeDocRef:
    def __init__(self, db: "FakeFirestore", path: str):
        self._db = db
        self.path = path
        self.id = path.rsplit("/", 1)[-1]

    def collection(self, name: str) -> "FakeCollection":
        return FakeCollection(self._db, f"{self.path}/{name}")

    def get(self) -> FakeSnapshot:
        return FakeSnapshot(self, self._db.store.get(self.path))

    def set(self, data: dict, merge: bool = False) -> None:
        existing = self._db.store.get(self.path) or {}
        resolved = _resolve(data, existing if merge else {})
        self._db.store[self.path] = _deep_merge(existing, resolved) if merge else resolved

    def update(self, data: dict) -> None:
        if self.path not in self._db.store:
            raise NotFound(self.path)
        existing = self._db.store[self.path]
        for k, v in data.items():
            existing[k] = _resolve(v, existing.get(k))

    def create(self, data: dict) -> None:
        if self.path in self._db.store:
            raise AlreadyExists(self.path)
        self.set(data)

    def delete(self) -> None:
        self._db.store.pop(self.path, None)


class FakeQuery:
    OPS: dict[str, Callable[[Any, Any], bool]] = {
        "==": lambda a, b: a == b,
        "!=": lambda a, b: a != b,
        "<": lambda a, b: a is not None and a < b,
        "<=": lambda a, b: a is not None and a <= b,
        ">": lambda a, b: a is not None and a > b,
        ">=": lambda a, b: a is not None and a >= b,
        "in": lambda a, b: a in b,
        "array_contains": lambda a, b: b in (a or []),
    }

    def __init__(self, collection: "FakeCollection", filters: list | None = None):
        self._collection = collection
        self._filters = filters or []

    def where(self, *, filter) -> "FakeQuery":  # noqa: A002 - sama dengan API Firestore
        return FakeQuery(self._collection, [*self._filters, filter])

    def stream(self):
        for snap in self._collection.stream():
            data = snap.to_dict()
            if all(self.OPS[f.op_string](data.get(f.field_path), f.value) for f in self._filters):
                yield snap


class FakeCollection:
    def __init__(self, db: "FakeFirestore", path: str):
        self._db = db
        self.path = path

    def document(self, doc_id: str | None = None) -> FakeDocRef:
        return FakeDocRef(self._db, f"{self.path}/{doc_id or uuid.uuid4().hex[:20]}")

    def where(self, *, filter) -> FakeQuery:  # noqa: A002
        return FakeQuery(self).where(filter=filter)

    def stream(self):
        depth = self.path.count("/") + 1
        for path in sorted(self._db.store):
            if path.startswith(self.path + "/") and path.count("/") == depth:
                yield FakeDocRef(self._db, path).get()


class FakeBatch:
    def __init__(self):
        self._ops: list[Callable[[], None]] = []

    def set(self, ref: FakeDocRef, data: dict, merge: bool = False) -> None:
        self._ops.append(lambda: ref.set(data, merge=merge))

    def update(self, ref: FakeDocRef, data: dict) -> None:
        self._ops.append(lambda: ref.update(data))

    def delete(self, ref: FakeDocRef) -> None:
        self._ops.append(ref.delete)

    def commit(self) -> None:
        for op in self._ops:
            op()


class FakeFirestore:
    def __init__(self):
        self.store: dict[str, dict] = {}

    def collection(self, name: str) -> FakeCollection:
        return FakeCollection(self, name)

    def document(self, path: str) -> FakeDocRef:
        return FakeDocRef(self, path)

    def batch(self) -> FakeBatch:
        return FakeBatch()

    def recursive_delete(self, ref: FakeDocRef) -> None:
        for path in [p for p in self.store if p == ref.path or p.startswith(ref.path + "/")]:
            del self.store[path]

    # helper test
    def docs(self, collection_path: str) -> dict[str, dict]:
        return {s.id: s.to_dict() for s in FakeCollection(self, collection_path).stream()}


# ---------------- FCM ----------------

class FakePush:
    def __init__(self):
        self.sent: list[dict] = []

    def send_to_event(self, event_id: str, data: dict, *, high_priority: bool = False) -> bool:
        payload = {k: str(v) for k, v in data.items() if v is not None}
        payload.setdefault("eventId", event_id)
        self.sent.append({"topic": f"event_{event_id}", "data": payload, "high": high_priority})
        return True


# ---------------- Gemini ----------------

class FakeGemini:
    """`responder(prompt, schema) -> dict` menentukan jawaban palsu."""

    def __init__(self):
        self.available = True
        self.calls: list[tuple[str, str]] = []
        self.responder: Callable[[str, type[BaseModel]], dict] = lambda p, s: {}

    def generate_json(self, prompt: str, schema: type[BaseModel], **_: Any) -> BaseModel:
        if not self.available:
            raise unavailable("AI_NOT_CONFIGURED", "AI belum dikonfigurasi.")
        self.calls.append((schema.__name__, prompt))
        return schema.model_validate(self.responder(prompt, schema))
