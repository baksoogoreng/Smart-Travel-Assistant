package com.jejakkelana.app.data.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;

/** freeTimeSessions/{sid}/checkins/{uid} */
public class Checkin {
    public static final String OUT = "out";
    public static final String RETURNED = "returned";

    @DocumentId
    public String uid;
    public String status;
    public Timestamp checkedInAt;
    public String method;

    public Checkin() {
    }

    @Exclude
    public boolean isReturned() {
        return RETURNED.equals(status);
    }
}
