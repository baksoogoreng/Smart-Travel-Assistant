package com.jejakkelana.app.notification;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.RingtoneManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.jejakkelana.app.R;
import com.jejakkelana.app.util.LocaleUtil;

/** Channel & builder notifikasi. Teks selalu dibuat di HP sesuai bahasa user (PRD §9.3). */
public final class Notifier {

    public static final String CH_MESSAGES = "messages";
    public static final String CH_ANNOUNCEMENTS = "announcements";
    public static final String CH_SOS = "sos";
    public static final String CH_FREETIME = "freetime";
    public static final String CH_EVENT = "event";
    public static final String CH_SERVICE = "service";

    public static final int ID_LOCATION_SERVICE = 1001;
    public static final int ID_TRACKING_SERVICE = 1002;

    private Notifier() {
    }

    public static void createChannels(Context base) {
        Context c = LocaleUtil.wrap(base);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannel(channel(c, CH_MESSAGES, R.string.ch_messages, NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(channel(c, CH_ANNOUNCEMENTS, R.string.ch_announcements, NotificationManager.IMPORTANCE_HIGH));
        NotificationChannel sos = channel(c, CH_SOS, R.string.ch_sos, NotificationManager.IMPORTANCE_HIGH);
        sos.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
        sos.enableVibration(true);
        sos.setVibrationPattern(new long[]{0, 600, 300, 600, 300, 600});
        nm.createNotificationChannel(sos);
        nm.createNotificationChannel(channel(c, CH_FREETIME, R.string.ch_freetime, NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(channel(c, CH_EVENT, R.string.ch_event, NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(channel(c, CH_SERVICE, R.string.ch_service, NotificationManager.IMPORTANCE_LOW));
    }

    private static NotificationChannel channel(Context c, String id, int nameRes, int importance) {
        return new NotificationChannel(id, c.getString(nameRes), importance);
    }

    public static NotificationCompat.Builder builder(Context c, String channel) {
        return new NotificationCompat.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(ContextCompat.getColor(c, R.color.jk_primary))
                .setAutoCancel(true);
    }

    public static PendingIntent activityIntent(Context c, Intent intent, int requestCode) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static boolean canNotify(Context c) {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return NotificationManagerCompat.from(c).areNotificationsEnabled();
    }

    @SuppressWarnings("MissingPermission")
    public static void show(Context c, int id, NotificationCompat.Builder b) {
        if (!canNotify(c)) return;
        NotificationManagerCompat.from(c).notify(id, b.build());
    }

    public static void cancel(Context c, int id) {
        NotificationManagerCompat.from(c).cancel(id);
    }

    /** ID notifikasi stabil per Event + jenis, supaya pesan beruntun saling menimpa. */
    public static int idFor(String eventId, String kind) {
        return (eventId + ":" + kind).hashCode() & 0x0FFFFFFF;
    }
}
