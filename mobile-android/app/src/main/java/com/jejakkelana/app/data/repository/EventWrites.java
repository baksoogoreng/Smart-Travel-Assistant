package com.jejakkelana.app.data.repository;

import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.SetOptions;
import com.jejakkelana.app.data.model.Message;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Tulisan langsung ke Firestore yang dipakai banyak layar & service (docs/API.md §3),
 * lalu memanggil endpoint notify supaya anggota lain mendapat push.
 */
public final class EventWrites {

    private EventWrites() {
    }

    private static Map<String, Object> base(String type) {
        Map<String, Object> m = new HashMap<>();
        m.put("type", type);
        m.put("senderId", Fs.uid());
        m.put("createdAt", FieldValue.serverTimestamp());
        m.put("deleted", false);
        m.put("listenedBy", new ArrayList<String>());
        return m;
    }

    /** Simpan pesan lalu kirim push. Firestore menyimpan pesan walau sedang offline. */
    public static DocumentReference send(String eventId, Map<String, Object> data) {
        return send(eventId, data, null);
    }

    private static DocumentReference send(String eventId, Map<String, Object> data, @Nullable Runnable afterWrite) {
        DocumentReference ref = Fs.messages(eventId).document();
        ref.set(data).addOnSuccessListener(v -> {
            Api.call(ApiClient.get().notifyMessage(new Dto.NotifyMessageIn(eventId, ref.getId())), null, null);
            if (afterWrite != null) afterWrite.run();
        });
        return ref;
    }

    public static DocumentReference sendText(String eventId, String text, boolean announcement,
                                             @Nullable Map<String, Object> replyTo) {
        Map<String, Object> m = base(announcement ? Message.ANNOUNCEMENT : Message.TEXT);
        m.put("text", text);
        if (replyTo != null) m.put("replyTo", replyTo);
        DocumentReference ref = send(eventId, m);
        if (announcement) pin(eventId, ref.getId());
        return ref;
    }

    public static DocumentReference sendVoice(String eventId, String audioUrl, double durationSec,
                                              boolean announcement, boolean wasLive) {
        Map<String, Object> m = base(announcement ? Message.ANNOUNCEMENT : Message.VOICE);
        m.put("audioUrl", audioUrl);
        m.put("durationSec", durationSec);
        m.put("wasLive", wasLive);
        final String[] id = new String[1];
        // transkrip (Gemini) diminta pengirim; hasilnya ditulis server ke messages/{id}.transcript
        DocumentReference ref = send(eventId, m, () ->
                Api.call(ApiClient.get().transcribe(new Dto.TranscribeIn(eventId, id[0])), null, null));
        id[0] = ref.getId();
        if (announcement) pin(eventId, ref.getId());
        return ref;
    }

    public static DocumentReference sendPhoto(String eventId, String imageUrl, @Nullable String photoId, @Nullable String caption) {
        Map<String, Object> m = base(Message.PHOTO);
        m.put("imageUrl", imageUrl);
        if (photoId != null) m.put("photoId", photoId);
        if (caption != null) m.put("text", caption);
        return send(eventId, m);
    }

    public static DocumentReference sendPlace(String eventId, String placeId, String name, double lat, double lng,
                                              @Nullable String category, @Nullable String photoUrl, @Nullable String text) {
        Map<String, Object> m = base(Message.PLACE);
        m.put("placeId", placeId);
        m.put("placeName", name);
        m.put("placeLat", lat);
        m.put("placeLng", lng);
        if (category != null) m.put("placeCategory", category);
        if (photoUrl != null) m.put("imageUrl", photoUrl);
        if (text != null) m.put("text", text);
        return send(eventId, m);
    }

    /** Pesan sistem yang boleh dibuat app: checkin & milestone (rules). Tanpa push. */
    public static void systemMessage(String eventId, String code, Map<String, Object> params) {
        Map<String, Object> m = base(Message.SYSTEM);
        m.put("systemCode", code);
        m.put("systemParams", params);
        Fs.messages(eventId).document().set(m);
    }

    public static void pin(String eventId, String messageId) {
        Fs.event(eventId).update("pinnedAnnouncementId", messageId);
    }

    public static void markRead(String eventId) {
        String uid = Fs.uid();
        if (uid != null) Fs.members(eventId).document(uid).update("lastReadAt", FieldValue.serverTimestamp());
    }

    public static void markListened(String eventId, String messageId) {
        String uid = Fs.uid();
        if (uid != null) Fs.messages(eventId).document(messageId).update("listenedBy", FieldValue.arrayUnion(uid));
    }

    public static void softDelete(String eventId, String messageId) {
        Fs.messages(eventId).document(messageId).update("deleted", true);
    }

    /** Check-in di meeting point (auto dari service lokasi atau manual dari tombol). */
    public static Task<Void> checkIn(String eventId, String sessionId, String method, String myName) {
        Map<String, Object> c = new HashMap<>();
        c.put("status", "returned");
        c.put("checkedInAt", FieldValue.serverTimestamp());
        c.put("method", method);
        Task<Void> t = Fs.checkins(eventId, sessionId).document(Fs.uid()).set(c);
        t.addOnSuccessListener(v -> {
            Map<String, Object> p = new HashMap<>();
            p.put("name", myName);
            p.put("sessionId", sessionId);
            systemMessage(eventId, "checkin", p);
        });
        return t;
    }

    public static void milestone(String eventId, String myName, long steps, @Nullable String photoId) {
        Map<String, Object> p = new HashMap<>();
        p.put("name", myName);
        p.put("steps", steps);
        if (photoId != null) p.put("photoId", photoId);
        systemMessage(eventId, "milestone", p);
    }

    public static void writeLocation(String eventId, double lat, double lng, float accuracy, @Nullable Integer battery) {
        String uid = Fs.uid();
        if (uid == null) return;
        Map<String, Object> m = new HashMap<>();
        m.put("lat", lat);
        m.put("lng", lng);
        m.put("accuracy", accuracy);
        m.put("updatedAt", FieldValue.serverTimestamp());
        m.put("sharing", true);
        if (battery != null) m.put("batteryPct", battery);
        Fs.locations(eventId).document(uid).set(m, SetOptions.merge());
    }

    public static void stopLocation(String eventId) {
        String uid = Fs.uid();
        if (uid != null) Fs.locations(eventId).document(uid).delete();
    }

    public static void like(String eventId, String photoId, boolean liked) {
        String uid = Fs.uid();
        if (uid == null) return;
        Fs.photos(eventId).document(photoId).update("likedBy",
                liked ? FieldValue.arrayUnion(uid) : FieldValue.arrayRemove(uid));
    }
}
