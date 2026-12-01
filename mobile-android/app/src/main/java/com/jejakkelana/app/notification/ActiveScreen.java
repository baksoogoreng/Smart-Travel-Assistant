package com.jejakkelana.app.notification;

/** Layar yang sedang terbuka, supaya notifikasi chat tidak muncul saat chat Event itu sedang dibuka. */
public final class ActiveScreen {

    private static volatile String openChatEventId;

    private ActiveScreen() {
    }

    public static void setOpenChat(String eventId) {
        openChatEventId = eventId;
    }

    public static boolean isChatOpen(String eventId) {
        return eventId != null && eventId.equals(openChatEventId);
    }
}
