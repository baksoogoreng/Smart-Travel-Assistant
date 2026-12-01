package com.jejakkelana.app.service;

import android.annotation.SuppressLint;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.Build;
import android.os.Handler;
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
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.local.AppDatabase;
import com.jejakkelana.app.data.local.TrackPoint;
import com.jejakkelana.app.data.model.ActivityRecord;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.repository.EventWrites;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.notification.Notifier;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.camera.MilestoneCameraActivity;
import com.jejakkelana.app.util.Device;
import com.jejakkelana.app.util.Geo;
import com.jejakkelana.app.util.LocaleUtil;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Activity tracker (F9): langkah dari step counter + jejak GPS, sebagai foreground service.
 * Milestone 5K/10K/20K (F10) dihitung dari total langkah hari ini di Event ini.
 * Tanpa step counter: langkah diperkirakan dari jarak GPS (÷ 0,75 m) dan ditandai "estimasi".
 */
public class TrackingService extends Service implements SensorEventListener {

    public static final String EXTRA_EVENT = "eventId";
    public static final String ACTION_STOP = "stop";
    public static final long[] MILESTONES = {5_000, 10_000, 20_000};
    private static final double STEP_LENGTH_M = 0.75;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FusedLocationProviderClient fused;
    private SensorManager sensors;
    private TrackingState state = new TrackingState();
    private float stepBaseline = -1;
    private long startedAtMs;
    private long previousDailySteps;
    private Event event;

    public static void start(Context c, String eventId) {
        Prefs.setTrackingEvent(c, eventId);
        ContextCompat.startForegroundService(c, new Intent(c, TrackingService.class).putExtra(EXTRA_EVENT, eventId));
    }

    public static void stop(Context c) {
        c.startService(new Intent(c, TrackingService.class).setAction(ACTION_STOP));
    }

    public static boolean hasStepCounter(Context c) {
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        return sm != null && sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        fused = LocationServices.getFusedLocationProviderClient(this);
        sensors = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            finish();
            return START_NOT_STICKY;
        }
        String eventId = intent != null ? intent.getStringExtra(EXTRA_EVENT) : null;
        if (eventId == null) eventId = Prefs.trackingEvent(this); // restart oleh sistem
        if (eventId == null || !Device.hasLocation(this) || Fs.uid() == null) {
            Prefs.setTrackingEvent(this, null);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (state.tracking && eventId.equals(state.eventId)) return START_STICKY;
        begin(eventId);
        return START_STICKY;
    }

    private void begin(String eventId) {
        state = new TrackingState();
        state.eventId = eventId;
        state.tracking = true;
        startedAtMs = System.currentTimeMillis();
        startInForeground();

        final String eid = eventId;
        io.execute(() -> {
            // lanjutkan rute kalau service sempat dimatikan sistem
            List<double[]> pts = new ArrayList<>();
            for (TrackPoint p : AppDatabase.get(this).tracks().points(eid)) {
                pts.add(new double[]{p.lat, p.lng});
                if (startedAtMs > p.time) startedAtMs = p.time;
            }
            handler.post(() -> {
                state.points = pts;
                state.distanceM = Geo.pathLength(pts);
                publish();
            });
        });
        Fs.event(eventId).get().addOnSuccessListener(s -> event = s.toObject(Event.class));
        loadPreviousDailySteps(eventId);

        Sensor stepSensor = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        if (Build.VERSION.SDK_INT >= 29 && !Device.has(this, android.Manifest.permission.ACTIVITY_RECOGNITION)) {
            stepSensor = null; // tanpa izin, langkah diperkirakan dari jarak GPS
        }
        state.estimated = stepSensor == null;
        if (stepSensor != null) sensors.registerListener(this, stepSensor, SensorManager.SENSOR_DELAY_NORMAL);
        startLocation();
        handler.post(ticker);
    }

    private void startInForeground() {
        Context c = LocaleUtil.wrap(this);
        Intent open = EventHubActivity.intent(c, state.eventId, EventHubActivity.TAB_HOME)
                .putExtra(EventHubActivity.EXTRA_OPEN_ACTIVITY, true);
        NotificationCompat.Builder b = Notifier.builder(c, Notifier.CH_SERVICE)
                .setContentTitle(c.getString(R.string.service_tracking_title))
                .setContentText(c.getString(R.string.service_tracking_body))
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(Notifier.activityIntent(c, open, 501));
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION : 0;
        ServiceCompat.startForeground(this, Notifier.ID_TRACKING_SERVICE, b.build(), type);
    }

    /** Total langkah aktivitas sebelumnya hari ini (zona waktu Event) untuk milestone. */
    private void loadPreviousDailySteps(String eventId) {
        Fs.activities().whereEqualTo("uid", Fs.uid()).get().addOnSuccessListener(q -> {
            ZoneId zone = event != null ? event.zone() : ZoneId.systemDefault();
            LocalDate today = Instant.now().atZone(zone).toLocalDate();
            long sum = 0;
            for (DocumentSnapshot d : q.getDocuments()) {
                ActivityRecord a = d.toObject(ActivityRecord.class);
                if (a == null || !eventId.equals(a.eventId) || a.startAt == null) continue;
                if (a.startAt.toDate().toInstant().atZone(zone).toLocalDate().equals(today)) sum += a.steps;
            }
            previousDailySteps = sum;
            publish();
        });
    }

    @SuppressLint("MissingPermission")
    private void startLocation() {
        LocationRequest req = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000)
                .setMinUpdateDistanceMeters(5)
                .build();
        fused.requestLocationUpdates(req, locationCallback, Looper.getMainLooper());
    }

    private final LocationCallback locationCallback = new LocationCallback() {
        @Override
        public void onLocationResult(@NonNull LocationResult result) {
            for (Location loc : result.getLocations()) {
                if (loc.getAccuracy() > 40) continue; // abaikan titik yang terlalu kasar
                double[] p = {loc.getLatitude(), loc.getLongitude()};
                if (!state.points.isEmpty()) {
                    double[] last = state.points.get(state.points.size() - 1);
                    double d = Geo.distanceM(last[0], last[1], p[0], p[1]);
                    if (d < 3) continue;
                    state.distanceM += d;
                }
                state.points.add(p);
                final String eid = state.eventId;
                final long t = loc.getTime();
                io.execute(() -> AppDatabase.get(TrackingService.this).tracks().insert(new TrackPoint(eid, p[0], p[1], t)));
            }
            if (state.estimated) state.steps = Math.round(state.distanceM / STEP_LENGTH_M);
            publish();
        }
    };

    @Override
    public void onSensorChanged(SensorEvent e) {
        float total = e.values[0];
        if (stepBaseline < 0) stepBaseline = total - state.steps;
        state.steps = (long) (total - stepBaseline);
        publish();
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!state.tracking) return;
            publish();
            handler.postDelayed(this, 1000);
        }
    };

    private void publish() {
        state.durationSec = (System.currentTimeMillis() - startedAtMs) / 1000;
        long before = state.dailySteps;
        state.dailySteps = previousDailySteps + state.steps;
        checkMilestone(before, state.dailySteps);
        TrackingState.post(state.copy());
    }

    private void checkMilestone(long before, long now) {
        if (state.eventId == null) return;
        for (long m : MILESTONES) {
            if (before < m && now >= m) celebrate(m);
        }
    }

    private void celebrate(long milestone) {
        String eventId = state.eventId;
        ZoneId zone = event != null ? event.zone() : ZoneId.systemDefault();
        String key = Instant.now().atZone(zone).toLocalDate() + ":" + milestone;
        String done = Prefs.lastMilestone(this, eventId);
        if (done.contains(key)) return;
        Prefs.setLastMilestone(this, eventId, done.isEmpty() ? key : done + "," + key);

        Context c = LocaleUtil.wrap(this);
        String me = UserDirectory.name(Fs.uid(), c.getString(R.string.someone));
        EventWrites.milestone(eventId, me, milestone, null);
        Intent open = MilestoneCameraActivity.intent(c, eventId, milestone);
        String where = event != null && event.destination != null ? event.destination : "";
        NotificationCompat.Builder b = Notifier.builder(c, Notifier.CH_EVENT)
                .setContentTitle(c.getString(R.string.notif_milestone_title, milestone / 1000))
                .setContentText(c.getString(R.string.notif_milestone_body, where))
                .setContentIntent(Notifier.activityIntent(c, open, (int) milestone))
                .addAction(R.drawable.ic_camera, c.getString(R.string.action_take_photo),
                        Notifier.activityIntent(c, open, (int) milestone + 1));
        Notifier.show(c, Notifier.idFor(eventId, "milestone"), b);
    }

    /** Simpan aktivitas ke Firestore (activities/{id}) lalu hentikan service. */
    private void finish() {
        if (state.tracking && state.eventId != null && Fs.uid() != null) {
            state.tracking = false;
            Map<String, Object> a = new HashMap<>();
            a.put("uid", Fs.uid());
            a.put("eventId", state.eventId);
            a.put("startAt", new Timestamp(new Date(startedAtMs)));
            a.put("endAt", Timestamp.now());
            a.put("steps", state.steps);
            a.put("distanceM", Math.round(state.distanceM));
            a.put("durationSec", (System.currentTimeMillis() - startedAtMs) / 1000);
            a.put("polyline", Geo.encodePolyline(state.points));
            a.put("isEstimated", state.estimated);
            if (state.steps > 0 || state.distanceM > 20) Fs.activities().add(a);
            final String eid = state.eventId;
            io.execute(() -> AppDatabase.get(this).tracks().clear(eid));
        }
        state.tracking = false;
        TrackingState.post(state.copy());
        Prefs.setTrackingEvent(this, null);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(ticker);
        fused.removeLocationUpdates(locationCallback);
        if (sensors != null) sensors.unregisterListener(this);
        io.shutdown();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
