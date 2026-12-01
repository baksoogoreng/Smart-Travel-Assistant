package com.jejakkelana.app;

import android.app.Application;

import com.jejakkelana.app.notification.Notifier;

import org.maplibre.android.MapLibre;

/** Inisialisasi global: peta (MapLibre) dan channel notifikasi. */
public class JejakApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        MapLibre.getInstance(this);
        Notifier.createChannels(this);
    }
}
