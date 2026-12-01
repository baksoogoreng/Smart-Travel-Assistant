package com.jejakkelana.app.data.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** events/{id}/itinerary/{itemId}. Hanya organizer yang menulis. */
public class ItineraryItem {
    /** Kategori menentukan ikon & warna thumbnail. */
    public static final String[] CATEGORIES = {"attraction", "food", "cafe", "museum", "park", "shopping", "transport", "other"};

    @DocumentId
    public String id;
    public String title;
    public Timestamp startTime;
    public Timestamp endTime;
    public Double lat;
    public Double lng;
    public String placeName;
    public String notes;
    public boolean isMeetingPoint;
    public String category;
    public List<String> tags = new ArrayList<>();
    public Timestamp createdAt;
    public Timestamp updatedAt;

    public ItineraryItem() {
    }

    public boolean hasLocation() {
        return lat != null && lng != null;
    }

    public Instant start() {
        return startTime == null ? null : startTime.toDate().toInstant();
    }

    public Instant end() {
        return endTime == null ? null : endTime.toDate().toInstant();
    }

    /** "Sekarang" bila waktu sekarang di antara mulai–selesai. */
    public boolean isNow(Instant now) {
        return start() != null && end() != null && !now.isBefore(start()) && now.isBefore(end());
    }

    public boolean isDone(Instant now) {
        Instant e = end() != null ? end() : start();
        return e != null && !now.isBefore(e);
    }

    /** Label "Diperbarui" selama 3 jam setelah diubah. */
    public boolean recentlyUpdated(Instant now) {
        if (updatedAt == null || createdAt == null) return false;
        Instant u = updatedAt.toDate().toInstant();
        return u.isAfter(createdAt.toDate().toInstant().plusSeconds(60)) && now.isBefore(u.plusSeconds(3 * 3600));
    }
}
