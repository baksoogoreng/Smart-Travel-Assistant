package com.jejakkelana.app.data.model;

import com.google.firebase.firestore.DocumentId;

/** users/{uid} — profil publik. */
public class PublicUser {
    @DocumentId
    public String uid;
    public String name;
    public String username;
    public String photoUrl;

    public PublicUser() {
    }
}
