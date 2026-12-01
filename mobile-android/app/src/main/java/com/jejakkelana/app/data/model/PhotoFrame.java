package com.jejakkelana.app.data.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;

/** events/{id}/frames/{frameId} — frame foto kustom dari organizer (PNG/WebP transparan 4:5, ditimpa di atas foto). */
public class PhotoFrame {
    @DocumentId
    public String id;
    public String name;
    public String imageUrl;
    public String createdBy;
    public Timestamp createdAt;

    public PhotoFrame() {
    }
}
