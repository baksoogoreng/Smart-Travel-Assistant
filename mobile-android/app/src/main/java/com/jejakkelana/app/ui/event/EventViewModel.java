package com.jejakkelana.app.ui.event;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.jejakkelana.app.data.model.Checkin;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.jejakkelana.app.data.model.ItineraryItem;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.model.MemberLocation;
import com.jejakkelana.app.data.model.Message;
import com.jejakkelana.app.data.model.SosAlert;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * State bersama Event Hub (dipakai semua tab). Semua data realtime dari Firestore listener.
 * Satu instance per EventHubActivity.
 */
public class EventViewModel extends ViewModel {

    private String eventId;
    private final List<ListenerRegistration> regs = new ArrayList<>();
    private ListenerRegistration checkinReg;
    private ListenerRegistration pinnedReg;
    private ListenerRegistration unreadReg;
    private com.google.firebase.Timestamp unreadSince;
    private final MutableLiveData<Integer> unread = new MutableLiveData<>(0);
    private String pinnedId;
    private String checkinSessionId;

    private final MutableLiveData<Event> event = new MutableLiveData<>();
    private final MutableLiveData<Member> me = new MutableLiveData<>();
    private final MutableLiveData<Boolean> removed = new MutableLiveData<>(false);
    private final MutableLiveData<List<Member>> members = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<List<ItineraryItem>> itinerary = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<FreeTimeSession> freeTime = new MutableLiveData<>();
    private final MutableLiveData<List<Checkin>> checkins = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<List<MemberLocation>> locations = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<List<SosAlert>> activeSos = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<Message> pinned = new MutableLiveData<>();
    private final MutableLiveData<Long> clock = new MutableLiveData<>(System.currentTimeMillis());

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            clock.setValue(System.currentTimeMillis());
            handler.postDelayed(this, 1000);
        }
    };

    public void start(String eventId) {
        if (Objects.equals(this.eventId, eventId)) return;
        stop();
        this.eventId = eventId;
        String uid = Fs.uid();

        regs.add(Fs.event(eventId).addSnapshotListener((s, e) -> {
            if (s == null) return;
            if (!s.exists()) {
                removed.setValue(true);
                return;
            }
            Event ev = s.toObject(Event.class);
            event.setValue(ev);
            listenPinned(ev == null ? null : ev.pinnedAnnouncementId);
        }));
        regs.add(Fs.members(eventId).document(uid).addSnapshotListener((s, e) -> {
            if (s == null) return;
            if (!s.exists()) {
                removed.setValue(true);
                return;
            }
            Member m = s.toObject(Member.class);
            me.setValue(m);
            listenUnread(m == null ? null : m.lastReadAt);
        }));
        regs.add(Fs.members(eventId).addSnapshotListener((q, e) -> {
            List<Member> list = toList(q, Member.class);
            for (Member m : list) UserDirectory.get(m.uid); // muat nama
            members.setValue(list);
        }));
        regs.add(Fs.itinerary(eventId).orderBy("startTime", Query.Direction.ASCENDING).addSnapshotListener((q, e) ->
                itinerary.setValue(toList(q, ItineraryItem.class))));
        regs.add(Fs.freeTime(eventId).whereEqualTo("active", true).addSnapshotListener((q, e) -> {
            FreeTimeSession running = null;
            for (FreeTimeSession s : toList(q, FreeTimeSession.class)) {
                if (running == null || s.end().isAfter(running.end())) running = s;
            }
            freeTime.setValue(running);
            listenCheckins(running == null ? null : running.id);
        }));
        regs.add(Fs.locations(eventId).addSnapshotListener((q, e) -> locations.setValue(toList(q, MemberLocation.class))));
        regs.add(Fs.sosAlerts(eventId).whereEqualTo("status", "active").addSnapshotListener((q, e) ->
                activeSos.setValue(toList(q, SosAlert.class))));
        handler.post(tick);
    }

    /** Pesan dari orang lain setelah lastReadAt saya (maks 99) → badge tombol chat. */
    private void listenUnread(@Nullable com.google.firebase.Timestamp since) {
        if (since == null || since.equals(unreadSince)) return;
        unreadSince = since;
        if (unreadReg != null) unreadReg.remove();
        String uid = Fs.uid();
        unreadReg = Fs.messages(eventId).whereGreaterThan("createdAt", since).limit(99).addSnapshotListener((q, e) -> {
            int n = 0;
            if (q != null) {
                for (DocumentSnapshot d : q.getDocuments()) {
                    if (!uid.equals(d.getString("senderId")) && !Boolean.TRUE.equals(d.getBoolean("deleted"))) n++;
                }
            }
            unread.setValue(n);
        });
    }

    public LiveData<Integer> unread() {
        return unread;
    }

    private void listenCheckins(@Nullable String sessionId) {
        if (Objects.equals(sessionId, checkinSessionId)) return;
        checkinSessionId = sessionId;
        if (checkinReg != null) checkinReg.remove();
        checkinReg = null;
        if (sessionId == null) {
            checkins.setValue(new ArrayList<>());
            return;
        }
        checkinReg = Fs.checkins(eventId, sessionId).addSnapshotListener((q, e) -> checkins.setValue(toList(q, Checkin.class)));
    }

    private void listenPinned(@Nullable String messageId) {
        if (Objects.equals(messageId, pinnedId)) return;
        pinnedId = messageId;
        if (pinnedReg != null) pinnedReg.remove();
        pinnedReg = null;
        if (messageId == null) {
            pinned.setValue(null);
            return;
        }
        pinnedReg = Fs.messages(eventId).document(messageId).addSnapshotListener((s, e) -> {
            Message m = s != null && s.exists() ? s.toObject(Message.class) : null;
            pinned.setValue(m != null && !m.deleted ? m : null);
        });
    }

    private static <T> List<T> toList(@Nullable QuerySnapshot q, Class<T> cls) {
        if (q == null) return new ArrayList<>();
        List<T> out = new ArrayList<>();
        for (DocumentSnapshot d : q.getDocuments()) {
            T t = d.toObject(cls);
            if (t != null) out.add(t);
        }
        return out;
    }

    // ---------- akses ----------

    public String eventId() {
        return eventId;
    }

    public LiveData<Event> event() {
        return event;
    }

    public LiveData<Member> me() {
        return me;
    }

    public LiveData<Boolean> removed() {
        return removed;
    }

    public LiveData<List<Member>> members() {
        return members;
    }

    public LiveData<List<ItineraryItem>> itinerary() {
        return itinerary;
    }

    public LiveData<FreeTimeSession> freeTime() {
        return freeTime;
    }

    public LiveData<List<Checkin>> checkins() {
        return checkins;
    }

    public LiveData<List<MemberLocation>> locations() {
        return locations;
    }

    public LiveData<List<SosAlert>> activeSos() {
        return activeSos;
    }

    public LiveData<Message> pinned() {
        return pinned;
    }

    /** Berdetak tiap detik (hitung mundur free time, "x detik lalu"). */
    public LiveData<Long> clock() {
        return clock;
    }

    public boolean isOrganizer() {
        Member m = me.getValue();
        return m != null && m.isOrganizer();
    }

    public boolean isArchived() {
        Event e = event.getValue();
        return e != null && e.isArchived();
    }

    @Nullable
    public Event currentEvent() {
        return event.getValue();
    }

    @Nullable
    public FreeTimeSession runningFreeTime() {
        FreeTimeSession s = freeTime.getValue();
        return s != null && s.isRunning() ? s : null;
    }

    @Nullable
    public MemberLocation locationOf(String uid) {
        List<MemberLocation> list = locations.getValue();
        if (list == null) return null;
        for (MemberLocation l : list) if (uid.equals(l.uid)) return l;
        return null;
    }

    @Nullable
    public Member memberOf(String uid) {
        List<Member> list = members.getValue();
        if (list == null) return null;
        for (Member m : list) if (uid.equals(m.uid)) return m;
        return null;
    }

    public boolean hasReturned(String uid) {
        List<Checkin> list = checkins.getValue();
        if (list == null) return false;
        for (Checkin c : list) if (uid.equals(c.uid) && c.isReturned()) return true;
        return false;
    }

    /** Anggota non-organizer (yang dihitung untuk check-in). */
    public List<Member> travelers() {
        List<Member> out = new ArrayList<>();
        List<Member> list = members.getValue();
        if (list != null) for (Member m : list) if (!m.isOrganizer()) out.add(m);
        return out;
    }

    public List<ItineraryItem> itineraryList() {
        List<ItineraryItem> list = itinerary.getValue();
        return list == null ? Collections.emptyList() : list;
    }

    /**
     * Meeting point dari jadwal (bukan free time): item bertanda meeting point yang sedang
     * berlangsung; kalau tidak ada, yang berikutnya hari ini.
     */
    @Nullable
    public ItineraryItem activeMeetingItem() {
        Event e = currentEvent();
        if (e == null || e.isArchived()) return null;
        java.time.Instant now = java.time.Instant.now();
        ItineraryItem next = null;
        for (ItineraryItem it : itineraryList()) {
            if (!it.isMeetingPoint || !it.hasLocation() || it.start() == null) continue;
            if (it.isNow(now)) return it;
            boolean today = it.start().atZone(e.zone()).toLocalDate().equals(e.today());
            if (today && it.start().isAfter(now) && (next == null || it.start().isBefore(next.start()))) next = it;
        }
        return next;
    }

    private void stop() {
        for (ListenerRegistration r : regs) r.remove();
        regs.clear();
        if (checkinReg != null) checkinReg.remove();
        if (pinnedReg != null) pinnedReg.remove();
        if (unreadReg != null) unreadReg.remove();
        unreadReg = null;
        unreadSince = null;
        checkinReg = null;
        pinnedReg = null;
        pinnedId = null;
        checkinSessionId = null;
        handler.removeCallbacks(tick);
    }

    @Override
    protected void onCleared() {
        stop();
    }
}
