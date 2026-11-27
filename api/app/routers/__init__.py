from fastapi import HTTPException, status


def not_implemented() -> HTTPException:
    """Placeholder untuk endpoint yang belum dikerjakan."""
    return HTTPException(status.HTTP_501_NOT_IMPLEMENTED, "Not implemented yet")
