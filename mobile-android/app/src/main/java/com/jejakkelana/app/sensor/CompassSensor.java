package com.jejakkelana.app.sensor;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/** Arah HP (azimuth 0–360°) dari TYPE_ROTATION_VECTOR (magnetometer + accelerometer + gyro). */
public class CompassSensor implements SensorEventListener {

    public interface Listener {
        void onAzimuth(float degrees);
    }

    private final SensorManager sm;
    private final Listener listener;
    private final float[] rotation = new float[9];
    private final float[] orientation = new float[3];
    private float smoothed = Float.NaN;

    public CompassSensor(Context c, Listener listener) {
        this.sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        this.listener = listener;
    }

    public static boolean isSupported(Context c) {
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        return sm != null && sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null;
    }

    public void start() {
        Sensor s = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (s != null) sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
    }

    public void stop() {
        if (sm != null) sm.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        SensorManager.getRotationMatrixFromVector(rotation, e.values);
        SensorManager.getOrientation(rotation, orientation);
        float az = (float) ((Math.toDegrees(orientation[0]) + 360) % 360);
        if (Float.isNaN(smoothed)) {
            smoothed = az;
        } else {
            float diff = ((az - smoothed + 540) % 360) - 180; // jalur terpendek
            smoothed = (smoothed + diff * 0.15f + 360) % 360;
        }
        listener.onAzimuth(smoothed);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
