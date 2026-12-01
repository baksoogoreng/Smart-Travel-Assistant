package com.jejakkelana.app.data.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;

/** events/{id}/locations/{uid} — lokasi live anggota yang share. */
public class MemberLocation {
    /** Lokasi dianggap "mati" kalau tidak diperbarui selama ini. */
    public static final long STALE_SECONDS = 5 * 60;

    @DocumentId
    public String uid;
    public double lat;
    public double lng;
    public Double accuracy;
    public Long batteryPct;
    public Timestamp updatedAt;
    public boolean sharing;

    public MemberLocation() {
    }

    public long ageSeconds() {
        if (updatedAt == null) return Long.MAX_VALUE;
        return Math.max(0, (System.currentTimeMillis() - updatedAt.toDate().getTime()) / 1000);
    }

    @Exclude
    public boolean isLive() {
        return sharing && ageSeconds() < STALE_SECONDS;
    }
}
