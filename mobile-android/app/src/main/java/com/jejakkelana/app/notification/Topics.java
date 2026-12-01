package com.jejakkelana.app.notification;

import com.google.firebase.messaging.FirebaseMessaging;

/** Topic FCM per Event: event_{eventId} (docs/API.md §5). */
public final class Topics {

    private Topics() {
    }

    public static void subscribe(String eventId) {
        FirebaseMessaging.getInstance().subscribeToTopic("event_" + eventId);
    }

    public static void unsubscribe(String eventId) {
        FirebaseMessaging.getInstance().unsubscribeFromTopic("event_" + eventId);
    }
}
