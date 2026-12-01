package com.jejakkelana.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** Pengaturan lokal (SharedPreferences). */
public final class Prefs {

    private static final String FILE = "jejak_prefs";
    private static final String SHAKE_SOS = "shake_sos";
    private static final String SHARING_EVENTS = "sharing_events";
    private static final String TRACKING_EVENT = "tracking_event";
    private static final String LIVE_LISTEN = "live_listen_";
    private static final String DISMISSED_EXTEND = "dismissed_extend_";
    private static final String PENDING_JOIN = "pending_join_code";
    private static final String LAST_MILESTONE = "last_milestone_";

    private Prefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean shakeSos(Context c) {
        return sp(c).getBoolean(SHAKE_SOS, true);
    }

    public static void setShakeSos(Context c, boolean on) {
        sp(c).edit().putBoolean(SHAKE_SOS, on).apply();
    }

    /** Event yang sedang share lokasi (share lokasi berlaku per Event). */
    public static Set<String> sharingEvents(Context c) {
        return new HashSet<>(sp(c).getStringSet(SHARING_EVENTS, new HashSet<>()));
    }

    public static boolean isSharing(Context c, String eventId) {
        return sharingEvents(c).contains(eventId);
    }

    public static void setSharing(Context c, String eventId, boolean on) {
        Set<String> set = sharingEvents(c);
        if (on) set.add(eventId);
        else set.remove(eventId);
        sp(c).edit().putStringSet(SHARING_EVENTS, set).apply();
    }

    public static String trackingEvent(Context c) {
        return sp(c).getString(TRACKING_EVENT, null);
    }

    public static void setTrackingEvent(Context c, String eventId) {
        sp(c).edit().putString(TRACKING_EVENT, eventId).apply();
    }

    public static boolean liveListen(Context c, String eventId) {
        return sp(c).getBoolean(LIVE_LISTEN + eventId, false);
    }

    public static void setLiveListen(Context c, String eventId, boolean on) {
        sp(c).edit().putBoolean(LIVE_LISTEN + eventId, on).apply();
    }

    public static boolean extendReminderDismissed(Context c, String eventId, String date) {
        return date.equals(sp(c).getString(DISMISSED_EXTEND + eventId, ""));
    }

    public static void dismissExtendReminder(Context c, String eventId, String date) {
        sp(c).edit().putString(DISMISSED_EXTEND + eventId, date).apply();
    }

    /** Kode undangan dari deep link yang menunggu login. */
    public static String pendingJoinCode(Context c) {
        return sp(c).getString(PENDING_JOIN, null);
    }

    public static void setPendingJoinCode(Context c, String code) {
        sp(c).edit().putString(PENDING_JOIN, code).apply();
    }

    /** Milestone terakhir yang sudah dirayakan per Event per hari ("2026-12-04:10000"). */
    public static String lastMilestone(Context c, String eventId) {
        return sp(c).getString(LAST_MILESTONE + eventId, "");
    }

    public static void setLastMilestone(Context c, String eventId, String value) {
        sp(c).edit().putString(LAST_MILESTONE + eventId, value).apply();
    }

    public static void clearAll(Context c) {
        sp(c).edit().clear().apply();
    }
}
