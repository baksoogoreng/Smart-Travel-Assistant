package com.jejakkelana.app.data.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** events/{id}/messages/{msgId} (PRD §10 + tipe "place"). */
public class Message {
    public static final String TEXT = "text";
    public static final String VOICE = "voice";
    public static final String ANNOUNCEMENT = "announcement";
    public static final String PHOTO = "photo";
    public static final String PLACE = "place";
    public static final String SYSTEM = "system";

    @DocumentId
    public String id;
    public String type;
    public String senderId;
    public String text;
    public String audioUrl;
    public Double durationSec;
    public String imageUrl;
    public String photoId;
    public String systemCode;
    public Map<String, Object> systemParams = new HashMap<>();
    public List<String> listenedBy = new ArrayList<>();
    public boolean wasLive;
    public boolean deleted;
    public Timestamp createdAt;
    public String transcript;
    // tipe place (Ajak teman / bagikan rekomendasi)
    public String placeId;
    public String placeName;
    public Double placeLat;
    public Double placeLng;
    public String placeCategory;
    // balasan ke foto/story
    public Map<String, Object> replyTo;

    /** Foto/catatan titik kumpul dari organizer (dikirim server saat free time). */
    public boolean meetingPoint;
    public String meetingName;

    public Message() {
    }

    @Exclude
    public boolean isVoice() {
        return VOICE.equals(type) || (ANNOUNCEMENT.equals(type) && audioUrl != null);
    }

    public String param(String key) {
        Object v = systemParams == null ? null : systemParams.get(key);
        if (v == null) return "";
        if (v instanceof Double && ((Double) v) % 1 == 0) return String.valueOf(((Double) v).longValue());
        return String.valueOf(v);
    }

    public Double paramDouble(String key) {
        Object v = systemParams == null ? null : systemParams.get(key);
        return v instanceof Number ? ((Number) v).doubleValue() : null;
    }
}
