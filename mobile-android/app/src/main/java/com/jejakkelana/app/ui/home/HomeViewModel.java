package com.jejakkelana.app.ui.home;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.AggregateSource;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.notification.Topics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Daftar Event saya dari users/{uid}/private/profile.eventIds (F2). */
public class HomeViewModel extends ViewModel {

    public static class Item {
        public Event event;
        public String role;
        public long unread;
    }

    private final MutableLiveData<List<Item>> items = new MutableLiveData<>();
    private final Map<String, ListenerRegistration> eventListeners = new HashMap<>();
    private final Map<String, Item> byId = new HashMap<>();
    private ListenerRegistration profileListener;
    private List<String> order = new ArrayList<>();

    public LiveData<List<Item>> items() {
        return items;
    }

    public void start() {
        String uid = Fs.uid();
        if (uid == null || profileListener != null) return;
        profileListener = Fs.privateProfile(uid).addSnapshotListener((snap, e) -> {
            List<String> ids = new ArrayList<>();
            if (snap != null && snap.exists()) {
                Object raw = snap.get("eventIds");
                if (raw instanceof List) {
                    for (Object o : (List<?>) raw) ids.add(String.valueOf(o));
                }
            }
            order = ids;
            sync(ids);
        });
    }

    private void sync(List<String> ids) {
        for (String id : new ArrayList<>(eventListeners.keySet())) {
            if (!ids.contains(id)) {
                ListenerRegistration r = eventListeners.remove(id);
                if (r != null) r.remove();
                byId.remove(id);
            }
        }
        for (String id : ids) {
            Topics.subscribe(id); // idempoten; memastikan push tetap jalan setelah reinstall
            if (eventListeners.containsKey(id)) continue;
            eventListeners.put(id, Fs.event(id).addSnapshotListener((snap, e) -> onEvent(id, snap)));
        }
        publish();
    }

    private void onEvent(String id, DocumentSnapshot snap) {
        if (snap == null || !snap.exists()) {
            byId.remove(id);
            publish();
            return;
        }
        Item it = byId.get(id);
        if (it == null) {
            it = new Item();
            byId.put(id, it);
        }
        it.event = snap.toObject(Event.class);
        publish();
        refreshMembership(id);
    }

    /** Role saya + jumlah pesan belum dibaca (count aggregate: murah). */
    public void refreshMembership(String id) {
        String uid = Fs.uid();
        if (uid == null) return;
        Fs.members(id).document(uid).get().addOnSuccessListener(m -> {
            Item it = byId.get(id);
            if (it == null || !m.exists()) return;
            Member member = m.toObject(Member.class);
            it.role = member == null ? null : member.role;
            Timestamp since = member == null ? null : member.lastReadAt;
            publish();
            if (since == null) return;
            Fs.messages(id).whereGreaterThan("createdAt", since).count().get(AggregateSource.SERVER)
                    .addOnSuccessListener(c -> {
                        it.unread = c.getCount();
                        publish();
                    });
        });
    }

    public void refreshAll() {
        for (String id : byId.keySet()) refreshMembership(id);
    }

    private void publish() {
        List<Item> out = new ArrayList<>();
        for (String id : order) {
            Item it = byId.get(id);
            if (it != null && it.event != null) out.add(it);
        }
        items.setValue(out);
    }

    @Override
    protected void onCleared() {
        if (profileListener != null) profileListener.remove();
        for (ListenerRegistration r : eventListeners.values()) r.remove();
        eventListeners.clear();
    }
}
