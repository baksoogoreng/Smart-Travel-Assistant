package com.jejakkelana.app.data.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;

import java.util.ArrayList;
import java.util.List;

/** events/{id}/photos/{photoId} — album & stories. */
public class Photo {
    @DocumentId
    public String id;
    public String imageUrl;
    public String uploaderId;
    public Double lat;
    public Double lng;
    public String caption;
    public Long milestone;
    public String placeName;
    public Long steps;
    public Double distanceKm;
    public List<String> likedBy = new ArrayList<>();
    public Timestamp createdAt;

    public Photo() {
    }

    @Exclude
    public boolean hasMilestone() {
        return milestone != null && milestone > 0;
    }
}
