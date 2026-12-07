package com.jejakkelana.app.data.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** events/{eventId} (PRD §10). Status dihitung dari startAt/endAt, bukan disimpan. */
public class Event {
    public static final String UPCOMING = "upcoming";
    public static final String ONGOING = "ongoing";
    public static final String ARCHIVED = "archived";

    @DocumentId
    public String id;
    public String name;
    public String destination;
    public String timezone;
    public Timestamp startAt;
    public Timestamp endAt;
    public String inviteCode;
    public String organizerId;
    /** Tujuan tombol "Ke lokasi organizer" yang diatur organizer utama; null = organizer utama. */
    public String navOrganizerId;
    public boolean endedEarly;
    public String pinnedAnnouncementId;

    public Event() {
    }

    public String status() {
        Instant now = Instant.now();
        if (startAt != null && now.isBefore(startAt.toDate().toInstant())) return UPCOMING;
        if (endAt != null && now.isBefore(endAt.toDate().toInstant())) return ONGOING;
        return ARCHIVED;
    }

    /** Organizer yang dituju anggota saat "Ke lokasi organizer". */
    @Exclude
    public String navTargetId() {
        return navOrganizerId != null ? navOrganizerId : organizerId;
    }

    @Exclude
    public boolean isArchived() {
        return ARCHIVED.equals(status());
    }

    @Exclude
    public boolean isOngoing() {
        return ONGOING.equals(status());
    }

    public ZoneId zone() {
        try {
            return timezone == null ? ZoneId.systemDefault() : ZoneId.of(timezone);
        } catch (Exception e) {
            return ZoneId.systemDefault();
        }
    }

    public LocalDate startDate() {
        return startAt == null ? LocalDate.now() : startAt.toDate().toInstant().atZone(zone()).toLocalDate();
    }

    public LocalDate endDate() {
        return endAt == null ? LocalDate.now() : endAt.toDate().toInstant().atZone(zone()).toLocalDate();
    }

    public LocalDate today() {
        return Instant.now().atZone(zone()).toLocalDate();
    }

    /** Jumlah hari Event (inklusif). */
    public int dayCount() {
        return (int) (endDate().toEpochDay() - startDate().toEpochDay()) + 1;
    }

    /** Hari ke-berapa (1-based) untuk tanggal tertentu. */
    public int dayIndex(LocalDate date) {
        return (int) (date.toEpochDay() - startDate().toEpochDay()) + 1;
    }

    @Exclude
    public boolean isLastDay() {
        return isOngoing() && today().equals(endDate());
    }
}
