package com.jejakkelana.app.data.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;

/** events/{id}/sosAlerts/{alertId}. Dibuat & diselesaikan lewat API. */
public class SosAlert {
    @DocumentId
    public String id;
    public String uid;
    public String name;
    public double lat;
    public double lng;
    public Double accuracyM;
    public Long batteryPct;
    public String status;
    public String messageId;
    public Timestamp createdAt;
    public String resolvedBy;

    public SosAlert() {
    }

    @Exclude
    public boolean isActive() {
        return "active".equals(status);
    }
}
