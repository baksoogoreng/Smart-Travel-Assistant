package com.jejakkelana.app.media;

import androidx.annotation.Nullable;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.jejakkelana.app.data.repository.Fs;

import java.util.HashMap;
import java.util.Map;

/**
 * Giliran bicara live (events/{id}/live/floor): hanya satu orang bicara dalam satu waktu.
 * Giliran dianggap kosong kalau startedAt > 65 detik lalu; organizer boleh mengambil alih (PRD F5b).
 */
public final class LiveFloor {

    public static final long STALE_MS = 65_000;

    public interface Result {
        void onResult(boolean granted, @Nullable String currentSpeakerName);
    }

    private LiveFloor() {
    }

    public static boolean isFree(@Nullable DocumentSnapshot s) {
        if (s == null || !s.exists() || s.getString("speakerUid") == null) return true;
        Timestamp t = s.getTimestamp("startedAt");
        return t != null && System.currentTimeMillis() - t.toDate().getTime() > STALE_MS;
    }

    public static void take(String eventId, String myName, boolean organizer, Result cb) {
        String uid = Fs.uid();
        DocumentReference ref = Fs.liveFloor(eventId);
        Fs.db().runTransaction(tx -> {
            DocumentSnapshot s = tx.get(ref);
            if (!organizer && !isFree(s) && !uid.equals(s.getString("speakerUid"))) {
                return s.getString("speakerName");
            }
            Map<String, Object> m = new HashMap<>();
            m.put("speakerUid", uid);
            m.put("speakerName", myName);
            m.put("startedAt", FieldValue.serverTimestamp());
            tx.set(ref, m);
            return null;
        }).addOnSuccessListener(busyName -> cb.onResult(busyName == null, busyName))
                .addOnFailureListener(e -> cb.onResult(false, null));
    }

    public static void release(String eventId) {
        Map<String, Object> m = new HashMap<>();
        m.put("speakerUid", null);
        m.put("speakerName", null);
        m.put("startedAt", null);
        Fs.liveFloor(eventId).set(m);
    }
}
