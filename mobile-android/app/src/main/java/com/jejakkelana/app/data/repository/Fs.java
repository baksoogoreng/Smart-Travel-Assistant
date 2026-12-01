package com.jejakkelana.app.data.repository;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

/** Referensi Firestore (struktur data PRD §10). */
public final class Fs {

    private Fs() {
    }

    public static FirebaseFirestore db() {
        return FirebaseFirestore.getInstance();
    }

    public static String uid() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        return u == null ? null : u.getUid();
    }

    public static DocumentReference user(String uid) {
        return db().collection("users").document(uid);
    }

    public static DocumentReference privateProfile(String uid) {
        return user(uid).collection("private").document("profile");
    }

    public static DocumentReference event(String eventId) {
        return db().collection("events").document(eventId);
    }

    public static CollectionReference members(String eventId) {
        return event(eventId).collection("members");
    }

    public static CollectionReference itinerary(String eventId) {
        return event(eventId).collection("itinerary");
    }

    public static CollectionReference messages(String eventId) {
        return event(eventId).collection("messages");
    }

    public static CollectionReference locations(String eventId) {
        return event(eventId).collection("locations");
    }

    public static CollectionReference freeTime(String eventId) {
        return event(eventId).collection("freeTimeSessions");
    }

    public static CollectionReference checkins(String eventId, String sessionId) {
        return freeTime(eventId).document(sessionId).collection("checkins");
    }

    public static CollectionReference photos(String eventId) {
        return event(eventId).collection("photos");
    }

    public static CollectionReference frames(String eventId) {
        return event(eventId).collection("frames");
    }

    public static CollectionReference sosAlerts(String eventId) {
        return event(eventId).collection("sosAlerts");
    }

    public static DocumentReference liveFloor(String eventId) {
        return event(eventId).collection("live").document("floor");
    }

    public static DocumentReference recap(String eventId) {
        return event(eventId).collection("recap").document("summary");
    }

    public static CollectionReference activities() {
        return db().collection("activities");
    }
}
