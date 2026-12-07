from fastapi import APIRouter, Depends, Query, Response, status
from google.cloud.firestore import SERVER_TIMESTAMP

from app.core import clock
from app.core.auth import CurrentUser, get_current_user
from app.core.deps import get_db, get_gemini, get_push
from app.schemas import (
    ChangeDatesIn,
    ChangeDatesOut,
    CreateEventIn,
    EventOut,
    ExtendEventIn,
    FrameIn,
    FrameOut,
    FreeTimeOut,
    JoinEventIn,
    JoinEventOut,
    Lang,
    LeaderboardOut,
    MeetingInfoIn,
    MemberRoleIn,
    NavOrganizerIn,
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


@router.put("/{event_id}/dates", response_model=ChangeDatesOut)
def change_dates(
    event_id: str, body: ChangeDatesIn, user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), push=Depends(get_push),
):
    """Organizer mengubah tanggal Event. Respons menyebut jumlah item itinerary yang jadi di luar tanggal."""
    now = clock.now()
    event, out_of_range = lifecycle.change_dates(db, push, user, event_id, body.startDate, body.endDate, now)
    return {**ev.event_out(event, now, ev.ORGANIZER), "outOfRangeItems": out_of_range}


@router.put("/{event_id}/members/{member_id}/role", response_model=EventOut)
def set_member_role(
    event_id: str, member_id: str, body: MemberRoleIn, user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), push=Depends(get_push),
):
    """Organizer utama menjadikan anggota organizer (co-organizer) atau kembali jadi member."""
    now = clock.now()
    event = lifecycle.set_member_role(db, push, user, event_id, member_id, body.role, now)
    return ev.event_out(event, now, ev.ORGANIZER)


@router.post("/{event_id}/frames", response_model=FrameOut, status_code=status.HTTP_201_CREATED)
def add_frame(event_id: str, body: FrameIn, user: CurrentUser = Depends(get_current_user), db=Depends(get_db)):
    """Organizer menambah frame foto kustom untuk kamera milestone."""
    event, _ = ev.require_organizer(db, event_id, user.uid)
    ev.require_not_archived(event, clock.now())
    ref = ev.event_ref(db, event_id).collection("frames").document()
    ref.set({"name": body.name.strip(), "imageUrl": body.imageUrl, "createdBy": user.uid, "createdAt": SERVER_TIMESTAMP})
    return {"id": ref.id, "name": body.name.strip(), "imageUrl": body.imageUrl}


@router.delete("/{event_id}/frames/{frame_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_frame(event_id: str, frame_id: str, user: CurrentUser = Depends(get_current_user), db=Depends(get_db)):
    ev.require_organizer(db, event_id, user.uid)
    ev.event_ref(db, event_id).collection("frames").document(frame_id).delete()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.put("/{event_id}/nav-organizer", response_model=EventOut)
def set_nav_organizer(
    event_id: str, body: NavOrganizerIn, user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), push=Depends(get_push),
):
    """Organizer utama mengarahkan navigasi "Ke lokasi organizer" anggota ke organizer lain."""
    now = clock.now()
    event = lifecycle.set_nav_organizer(db, push, user, event_id, body.uid, now)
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


@router.put("/{event_id}/freetime/{session_id}/meeting", response_model=FreeTimeOut)
def update_meeting_info(
    event_id: str, session_id: str, body: MeetingInfoIn, user: CurrentUser = Depends(get_current_user),
    db=Depends(get_db), push=Depends(get_push),
):
    """Organizer menambah/mengganti/menghapus foto & catatan titik kumpul (dikirim ke chat + di-pin)."""
    return coordination.update_meeting_info(db, push, user, event_id, session_id, body, clock.now())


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
