package com.jejakkelana.app.data.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;

import java.time.Instant;

/** events/{id}/freeTimeSessions/{sessionId}. Dibuat lewat API. */
public class FreeTimeSession {
    @DocumentId
    public String id;
    public Timestamp startAt;
    public Timestamp endAt;
    public double meetingLat;
    public double meetingLng;
    public String meetingName;
    public Long radiusM;
    /** Foto & catatan titik kumpul dari organizer (di-pin di Jadwal & chat). */
    public String meetingPhotoUrl;
    public String meetingNote;
    public String meetingMessageId;
    public boolean active;
    public String createdBy;

    public FreeTimeSession() {
    }

    public Instant end() {
        return endAt == null ? Instant.now() : endAt.toDate().toInstant();
    }

    @Exclude
    public boolean isRunning() {
        return active && Instant.now().isBefore(end());
    }

    public boolean hasMeetingInfo() {
        return (meetingPhotoUrl != null && !meetingPhotoUrl.isEmpty()) || (meetingNote != null && !meetingNote.isEmpty());
    }

    public long secondsLeft() {
        return Math.max(0, end().getEpochSecond() - Instant.now().getEpochSecond());
    }
}
