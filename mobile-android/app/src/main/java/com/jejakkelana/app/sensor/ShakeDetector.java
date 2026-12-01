package com.jejakkelana.app.sensor;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;

/** Deteksi 3 guncangan kuat dalam 2 detik (accelerometer) untuk SOS cepat (F12). */
public class ShakeDetector implements SensorEventListener {

    public interface Listener {
        void onShake();
    }

    private static final float THRESHOLD_G = 2.6f;
    private static final long WINDOW_MS = 2000;
    private static final long MIN_GAP_MS = 250;
    private static final long COOLDOWN_MS = 8000;

    private final SensorManager sm;
    private final Listener listener;
    private final long[] hits = new long[3];
    private int count;
    private long lastHit;
    private long lastTrigger;

    public ShakeDetector(Context c, Listener listener) {
        this.sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        this.listener = listener;
    }

    public static boolean isSupported(Context c) {
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        return sm != null && sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null;
    }

    public void start() {
        Sensor s = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (s != null) sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
    }

    public void stop() {
        if (sm != null) sm.unregisterListener(this);
        count = 0;
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float gx = e.values[0] / SensorManager.GRAVITY_EARTH;
        float gy = e.values[1] / SensorManager.GRAVITY_EARTH;
        float gz = e.values[2] / SensorManager.GRAVITY_EARTH;
        double g = Math.sqrt(gx * gx + gy * gy + gz * gz);
        if (g < THRESHOLD_G) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastHit < MIN_GAP_MS || now - lastTrigger < COOLDOWN_MS) return;
        lastHit = now;
        hits[count % 3] = now;
        count++;
        if (count >= 3) {
            long oldest = Math.min(hits[0], Math.min(hits[1], hits[2]));
            if (now - oldest <= WINDOW_MS) {
                count = 0;
                lastTrigger = now;
                listener.onShake();
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
