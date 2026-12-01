from fastapi import APIRouter, Depends, Query, Response, status

from app.core import clock
from app.core.auth import CurrentUser, get_current_user
from app.core.deps import get_db, get_gemini, get_push
from app.schemas import (
    CreateEventIn,
    EventOut,
    ExtendEventIn,
    FreeTimeOut,
    JoinEventIn,
    JoinEventOut,
    Lang,
    LeaderboardOut,
    RecapOut,
    RemindOut,
    StartFreeTimeIn,
)
from app.services import coordination, lifecycle, recap, stats
from app.services import events as ev

router = APIRouter(prefix="/events", tags=["events"])


@router.post("", response_model=EventOut, status_code=status.HTTP_201_CREATED)
def create_event(body: CreateEventIn, user: CurrentUser = Depends(get_current_user), db=Depends(get_db)):
    """Buat Event. Pembuat jadi organizer, server membuat kode undangan unik."""
    now = clock.now()
    event = lifecycle.create_event(db, user, body, now)
    return ev.event_out(event, now, ev.ORGANIZER)


@router.post("/join", response_model=JoinEventOut)
def join_event(body: JoinEventIn, user: CurrentUser = Depends(get_current_user), db=Depends(get_db)):
    """Gabung Event dengan kode undangan. Kalau sudah anggota, kembalikan Event tanpa error."""
    now = clock.now()
    event, role, already = lifecycle.join_event(db, user, body.code, now)
    return {"event": ev.event_out(event, now, role), "alreadyMember": already}


@router.post("/{event_id}/extend", response_model=EventOut)
def extend_event(
    event_id: str, body: ExtendEventIn, user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), push=Depends(get_push),
):
    """Organizer memperpanjang Event (hanya selama belum arsip)."""
    now = clock.now()
    event = lifecycle.extend_event(db, push, user, event_id, body.endDate, now)
    return ev.event_out(event, now, ev.ORGANIZER)


@router.post("/{event_id}/end", response_model=EventOut)
def end_event(event_id: str, user: CurrentUser = Depends(get_current_user), db=Depends(get_db), push=Depends(get_push)):
    """Organizer mengakhiri Event lebih awal. Event langsung jadi arsip (final)."""
    now = clock.now()
    event = lifecycle.end_event(db, push, user, event_id, now)
    return ev.event_out(event, now, ev.ORGANIZER)


@router.delete("/{event_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_event(event_id: str, user: CurrentUser = Depends(get_current_user), db=Depends(get_db), push=Depends(get_push)):
    """Organizer menghapus Event beserta seluruh isinya."""
    lifecycle.delete_event(db, push, user, event_id)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.delete("/{event_id}/members/{member_id}", status_code=status.HTTP_204_NO_CONTENT)
def remove_member(event_id: str, member_id: str, user: CurrentUser = Depends(get_current_user), db=Depends(get_db)):
    """Keluar dari Event (member_id = uid sendiri) atau organizer mengeluarkan anggota."""
    lifecycle.remove_member(db, user, event_id, member_id, clock.now())
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post("/{event_id}/freetime", response_model=FreeTimeOut, status_code=status.HTTP_201_CREATED)
def start_free_time(
    event_id: str, body: StartFreeTimeIn, user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), push=Depends(get_push),
):
    """Organizer memulai sesi free time (sesi aktif sebelumnya otomatis diakhiri)."""
    return coordination.start_free_time(db, push, user, event_id, body, clock.now())


@router.post("/{event_id}/freetime/{session_id}/end", response_model=FreeTimeOut)
def end_free_time(
    event_id: str, session_id: str, user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), push=Depends(get_push),
):
    """Organizer mengakhiri sesi free time. Respons berisi jumlah yang sudah kembali."""
    return coordination.end_free_time(db, push, user, event_id, session_id, clock.now())


@router.post("/{event_id}/freetime/{session_id}/remind", response_model=RemindOut)
def remind_free_time(
    event_id: str, session_id: str, user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), push=Depends(get_push),
):
    """Organizer mengingatkan anggota yang belum kembali ke meeting point (maks 1x per menit)."""
    return coordination.remind_not_returned(db, push, user, event_id, session_id, clock.now())


@router.get("/{event_id}/leaderboard", response_model=LeaderboardOut)
def leaderboard(
    event_id: str, date: str | None = Query(None, description="YYYY-MM-DD zona waktu Event; default hari ini"),
    user: CurrentUser = Depends(get_current_user), db=Depends(get_db),
):
    """Peringkat langkah anggota per hari (data aktivitas privat dihitung di server)."""
    return stats.leaderboard(db, user, event_id, date, clock.now())


@router.get("/{event_id}/recap", response_model=RecapOut)
def get_recap(
    event_id: str, lang: Lang = Query("id"), user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), gemini=Depends(get_gemini),
):
    """Rekap Perjalanan untuk Event arsip (dibuat saat pertama dibuka, lalu disimpan)."""
    return recap.get_recap(db, gemini, user, event_id, lang, clock.now())
