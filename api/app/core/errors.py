"""Format error seragam: {"detail": {"code": "EVENT_ARCHIVED", "message": "..."}}.

Android cukup membaca `detail.code` untuk menentukan pesan yang ditampilkan.
Error validasi request bawaan FastAPI tetap 422 dengan `detail` berupa list.
"""

from fastapi import Request
from fastapi.responses import JSONResponse


class ApiError(Exception):
    def __init__(self, status_code: int, code: str, message: str):
        super().__init__(message)
        self.status_code = status_code
        self.code = code
        self.message = message


async def api_error_handler(_: Request, exc: ApiError) -> JSONResponse:
    return JSONResponse(
        status_code=exc.status_code,
        content={"detail": {"code": exc.code, "message": exc.message}},
    )


# Shortcut yang sering dipakai
def not_found(code: str, message: str) -> ApiError:
    return ApiError(404, code, message)


def forbidden(code: str, message: str) -> ApiError:
    return ApiError(403, code, message)


def conflict(code: str, message: str) -> ApiError:
    return ApiError(409, code, message)


def unprocessable(code: str, message: str) -> ApiError:
    return ApiError(422, code, message)


def bad_gateway(code: str, message: str) -> ApiError:
    return ApiError(502, code, message)


def unavailable(code: str, message: str) -> ApiError:
    return ApiError(503, code, message)
