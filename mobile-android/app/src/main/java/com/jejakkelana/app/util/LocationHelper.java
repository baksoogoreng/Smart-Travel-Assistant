package com.jejakkelana.app.util;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;

import androidx.annotation.Nullable;

import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

/** Ambil lokasi sekali (Fused Location Provider). Panggil hanya setelah izin lokasi diberikan. */
public final class LocationHelper {

    public interface Callback {
        void onLocation(@Nullable Location location);
    }

    private LocationHelper() {
    }

    @SuppressLint("MissingPermission")
    public static void current(Context c, Callback cb) {
        if (!Device.hasLocation(c)) {
            cb.onLocation(null);
            return;
        }
        var client = LocationServices.getFusedLocationProviderClient(c);
        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, new CancellationTokenSource().getToken())
                .addOnSuccessListener(loc -> {
                    if (loc != null) {
                        cb.onLocation(loc);
                    } else {
                        client.getLastLocation().addOnSuccessListener(cb::onLocation)
                                .addOnFailureListener(e -> cb.onLocation(null));
                    }
                })
                .addOnFailureListener(e -> cb.onLocation(null));
    }
}
