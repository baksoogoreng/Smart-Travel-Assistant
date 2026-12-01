package com.jejakkelana.app.ui.common;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import org.maplibre.android.maps.MapView;

/** Meneruskan lifecycle Activity/Fragment ke MapView (wajib untuk MapLibre). */
public class MapLifecycle implements DefaultLifecycleObserver {

    private final MapView map;

    private MapLifecycle(MapView map) {
        this.map = map;
    }

    public static void attach(LifecycleOwner owner, MapView map, @Nullable Bundle state) {
        map.onCreate(state);
        owner.getLifecycle().addObserver(new MapLifecycle(map));
    }

    @Override
    public void onStart(@NonNull LifecycleOwner owner) {
        map.onStart();
    }

    @Override
    public void onResume(@NonNull LifecycleOwner owner) {
        map.onResume();
    }

    @Override
    public void onPause(@NonNull LifecycleOwner owner) {
        map.onPause();
    }

    @Override
    public void onStop(@NonNull LifecycleOwner owner) {
        map.onStop();
    }

    @Override
    public void onDestroy(@NonNull LifecycleOwner owner) {
        map.onDestroy();
    }
}
