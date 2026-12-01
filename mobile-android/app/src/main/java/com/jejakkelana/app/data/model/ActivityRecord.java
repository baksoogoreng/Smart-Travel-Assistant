package com.jejakkelana.app.data.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;

/** activities/{id} — hasil tracking langkah & rute (milik user). */
public class ActivityRecord {
    @DocumentId
    public String id;
    public String uid;
    public String eventId;
    public Timestamp startAt;
    public Timestamp endAt;
    public long steps;
    public long distanceM;
    public long durationSec;
    public String polyline;
    public boolean isEstimated;
    public long placesVisited;

    public ActivityRecord() {
    }
}
