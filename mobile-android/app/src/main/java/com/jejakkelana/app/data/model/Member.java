package com.jejakkelana.app.data.model;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;

/** events/{id}/members/{uid} */
public class Member {
    public static final String ORGANIZER = "organizer";
    public static final String MEMBER = "member";

    @DocumentId
    public String uid;
    public String role;
    public Timestamp joinedAt;
    public Timestamp lastReadAt;
    public String phone;
    public Long agoraUid;

    public Member() {
    }

    @Exclude
    public boolean isOrganizer() {
        return ORGANIZER.equals(role);
    }
}
