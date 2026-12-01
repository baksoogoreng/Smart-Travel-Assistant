package com.jejakkelana.app.data.local;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Titik GPS tracking yang sedang berjalan (disimpan lokal supaya tidak hilang kalau app ditutup). */
@Entity(tableName = "track_points")
public class TrackPoint {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public String eventId;
    public double lat;
    public double lng;
    public long time;

    public TrackPoint(String eventId, double lat, double lng, long time) {
        this.eventId = eventId;
        this.lat = lat;
        this.lng = lng;
        this.time = time;
    }
}
