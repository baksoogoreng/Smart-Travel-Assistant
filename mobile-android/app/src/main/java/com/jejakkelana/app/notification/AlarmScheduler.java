package com.jejakkelana.app.notification;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * Pengingat lokal (tanpa server): free time 15 & 5 menit sebelum habis, dan
 * pengingat perpanjangan Event untuk organizer pukul 18.00 & 21.00 di hari terakhir.
 * Memakai alarm tidak-eksak supaya tidak perlu izin SCHEDULE_EXACT_ALARM.
 */
public final class AlarmScheduler {

    public static final String KIND_FREETIME_15 = "freetime_15";
    public static final String KIND_FREETIME_5 = "freetime_5";
    public static final String KIND_EXTEND_18 = "extend_18";
    public static final String KIND_EXTEND_21 = "extend_21";

    private AlarmScheduler() {
    }

    public static void schedule(Context c, String kind, String eventId, String refId, long atMillis) {
        if (atMillis <= System.currentTimeMillis()) return;
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending(c, kind, eventId, refId));
    }

    public static void cancel(Context c, String kind, String eventId, String refId) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am != null) am.cancel(pending(c, kind, eventId, refId));
    }

    /** Jadwalkan reminder 15/5 menit sebelum free time berakhir. */
    public static void scheduleFreeTime(Context c, String eventId, String sessionId, long endMillis) {
        schedule(c, KIND_FREETIME_15, eventId, sessionId, endMillis - 15 * 60_000L);
        schedule(c, KIND_FREETIME_5, eventId, sessionId, endMillis - 5 * 60_000L);
    }

    public static void cancelFreeTime(Context c, String eventId, String sessionId) {
        cancel(c, KIND_FREETIME_15, eventId, sessionId);
        cancel(c, KIND_FREETIME_5, eventId, sessionId);
    }

    private static PendingIntent pending(Context c, String kind, String eventId, String refId) {
        Intent i = new Intent(c, AlarmReceiver.class)
                .putExtra(AlarmReceiver.EXTRA_KIND, kind)
                .putExtra(AlarmReceiver.EXTRA_EVENT, eventId)
                .putExtra(AlarmReceiver.EXTRA_REF, refId);
        int code = (kind + eventId + refId).hashCode();
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
