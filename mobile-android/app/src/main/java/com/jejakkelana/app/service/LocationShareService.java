package com.jejakkelana.app.service;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.os.Build;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.firebase.firestore.DocumentSnapshot;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.Checkin;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.jejakkelana.app.data.repository.EventWrites;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.notification.Notifier;
import com.jejakkelana.app.sensor.ShakeDetector;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.sos.SosActivity;
import com.jejakkelana.app.util.Device;
import com.jejakkelana.app.util.Geo;
import com.jejakkelana.app.util.LocaleUtil;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Share lokasi (F6) sebagai foreground service, berlaku per Event (Prefs.sharingEvents).
 * Sekaligus menangani free time (F7) tanpa izin lokasi background:
 * - check-in otomatis saat masuk radius 50 m meeting point,
 * - peringatan saat keluar radius area eksplorasi,
 * - SOS dengan guncang HP (kalau diaktifkan di pengaturan).
 */
public class LocationShareService extends Service {

    public static final String ACTION_SYNC = "sync";
    public static final String ACTION_STOP_ALL = "stop_all";
    public static final float CHECKIN_RADIUS_M = 50f;

    private static final long INTERVAL_MS = 20_000;
    private static final float MIN_DISTANCE_M = 15f;
    private static final long SESSION_REFRESH_MS = 60_000;

    private FusedLocationProviderClient fused;
    private ShakeDetector shake;
    private final Map<String, SessionCache> sessions = new HashMap<>();
    private final Set<String> warnedOutside = new HashSet<>();
    private final Set<String> checkedIn = new HashSet<>();

    private static class SessionCache {
        FreeTimeSession session;
        Event event;
        long fetchedAt;
    }

    /** Nyalakan/matikan share lokasi untuk satu Event. */
    public static void setSharing(Context c, String eventId, boolean on) {
        Prefs.setSharing(c, eventId, on);
        if (!on) EventWrites.stopLocation(eventId);
        sync(c);
    }

    public static void stopForEvent(Context c, String eventId) {
        if (Prefs.isSharing(c, eventId)) setSharing(c, eventId, false);
    }

    public static void sync(Context c) {
        Intent i = new Intent(c, LocationShareService.class).setAction(ACTION_SYNC);
        if (Prefs.sharingEvents(c).isEmpty()) {
            c.stopService(new Intent(c, LocationShareService.class));
        } else if (Device.hasLocation(c)) {
            ContextCompat.startForegroundService(c, i);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        fused = LocationServices.getFusedLocationProviderClient(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP_ALL.equals(intent.getAction())) {
            for (String e : Prefs.sharingEvents(this)) {
                Prefs.setSharing(this, e, false);
                EventWrites.stopLocation(e);
            }
            stopSelf();
            return START_NOT_STICKY;
        }
        Set<String> events = Prefs.sharingEvents(this);
        if (events.isEmpty() || !Device.hasLocation(this) || Fs.uid() == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startInForeground(events.size());
        startUpdates();
        updateShake();
        return START_STICKY;
    }

    private void startInForeground(int count) {
        Context c = LocaleUtil.wrap(this);
        Intent stop = new Intent(this, LocationShareService.class).setAction(ACTION_STOP_ALL);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder b = Notifier.builder(c, Notifier.CH_SERVICE)
                .setContentTitle(c.getString(R.string.service_location_title))
                .setContentText(c.getResources().getQuantityString(R.plurals.service_location_body, count, count))
                .setOngoing(true)
                .setAutoCancel(false)
                .addAction(R.drawable.ic_lock, c.getString(R.string.action_stop_sharing), stopPi);
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION : 0;
        ServiceCompat.startForeground(this, Notifier.ID_LOCATION_SERVICE, b.build(), type);
    }

    @SuppressLint("MissingPermission")
    private void startUpdates() {
        fused.removeLocationUpdates(callback);
        LocationRequest req = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, INTERVAL_MS)
                .setMinUpdateDistanceMeters(MIN_DISTANCE_M)
                .setMinUpdateIntervalMillis(10_000)
                .build();
        fused.requestLocationUpdates(req, callback, Looper.getMainLooper());
    }

    private final LocationCallback callback = new LocationCallback() {
        @Override
        public void onLocationResult(@NonNull LocationResult result) {
            Location loc = result.getLastLocation();
            if (loc == null) return;
            Integer battery = Device.batteryPct(LocationShareService.this);
            for (String eventId : Prefs.sharingEvents(LocationShareService.this)) {
                EventWrites.writeLocation(eventId, loc.getLatitude(), loc.getLongitude(), loc.getAccuracy(), battery);
                checkFreeTime(eventId, loc);
            }
        }
    };

    /** Ambil sesi free time aktif (cache 1 menit) lalu cek check-in & radius area. */
    private void checkFreeTime(String eventId, Location loc) {
        SessionCache cache = sessions.get(eventId);
        long now = System.currentTimeMillis();
        if (cache == null || now - cache.fetchedAt > SESSION_REFRESH_MS) {
            SessionCache fresh = new SessionCache();
            fresh.fetchedAt = now;
            sessions.put(eventId, fresh);
            Fs.event(eventId).get().addOnSuccessListener(es -> {
                fresh.event = es.toObject(Event.class);
                if (fresh.event != null && fresh.event.isArchived()) {
                    setSharing(this, eventId, false);
                    return;
                }
                Fs.freeTime(eventId).whereEqualTo("active", true).get().addOnSuccessListener(q -> {
                    for (DocumentSnapshot d : q.getDocuments()) {
                        FreeTimeSession s = d.toObject(FreeTimeSession.class);
                        if (s != null && s.isRunning()) fresh.session = s;
                    }
                    evaluate(eventId, fresh, loc);
                });
            });
            return;
        }
        evaluate(eventId, cache, loc);
    }

    private void evaluate(String eventId, SessionCache cache, Location loc) {
        FreeTimeSession s = cache.session;
        if (s == null || !s.isRunning()) return;
        String key = eventId + "/" + s.id;
        double toMeeting = Geo.distanceM(loc.getLatitude(), loc.getLongitude(), s.meetingLat, s.meetingLng);
        Context c = LocaleUtil.wrap(this);

        if (toMeeting <= CHECKIN_RADIUS_M && !checkedIn.contains(key)) {
            checkedIn.add(key);
            Fs.checkins(eventId, s.id).document(Fs.uid()).get().addOnSuccessListener(snap -> {
                Checkin ck = snap.exists() ? snap.toObject(Checkin.class) : null;
                if (ck != null && ck.isReturned()) return;
                String me = UserDirectory.name(Fs.uid(), c.getString(R.string.someone));
                EventWrites.checkIn(eventId, s.id, "auto", me);
                Notifier.show(c, Notifier.idFor(eventId, "checkin"), Notifier.builder(c, Notifier.CH_FREETIME)
                        .setContentTitle(c.getString(R.string.notif_checkin_auto_title))
                        .setContentText(c.getString(R.string.notif_checkin_auto_body, s.meetingName)));
            });
        }

        if (s.radiusM != null && s.radiusM > 0) {
            boolean outside = toMeeting > s.radiusM;
            if (outside && warnedOutside.add(key)) {
                Intent open = EventHubActivity.intent(c, eventId, EventHubActivity.TAB_MAP)
                        .putExtra(EventHubActivity.EXTRA_NAVIGATE_MEETING, true);
                NotificationCompat.Builder b = Notifier.builder(c, Notifier.CH_FREETIME)
                        .setContentTitle(c.getString(R.string.notif_outside_area_title))
                        .setContentText(c.getString(R.string.notif_outside_area_body, s.meetingName))
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setContentIntent(Notifier.activityIntent(c, open, key.hashCode()));
                Notifier.show(c, Notifier.idFor(eventId, "outside"), b);
            } else if (!outside) {
                warnedOutside.remove(key);
            }
        }
    }

    private void updateShake() {
        boolean want = Prefs.shakeSos(this) && ShakeDetector.isSupported(this);
        if (want && shake == null) {
            shake = new ShakeDetector(this, this::onShake);
            shake.start();
        } else if (!want && shake != null) {
            shake.stop();
            shake = null;
        }
    }

    /** Guncangan saat app di background: notifikasi full-screen yang membuka hitung mundur SOS. */
    private void onShake() {
        Context c = LocaleUtil.wrap(this);
        Intent open = SosActivity.shakeIntent(c);
        NotificationCompat.Builder b = Notifier.builder(c, Notifier.CH_SOS)
                .setContentTitle(c.getString(R.string.notif_shake_title))
                .setContentText(c.getString(R.string.notif_shake_body))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(Notifier.activityIntent(c, open, 77))
                .setFullScreenIntent(Notifier.activityIntent(c, open, 78), true);
        Notifier.show(c, 7777, b);
    }

    @Override
    public void onDestroy() {
        fused.removeLocationUpdates(callback);
        if (shake != null) shake.stop();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
