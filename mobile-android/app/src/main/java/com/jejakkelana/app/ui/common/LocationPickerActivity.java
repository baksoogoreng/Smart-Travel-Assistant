package com.jejakkelana.app.ui.common;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.databinding.ActivityLocationPickerBinding;
import com.jejakkelana.app.util.Device;
import com.jejakkelana.app.util.LocaleUtil;
import com.jejakkelana.app.util.LocationHelper;

import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;

import java.util.List;

/**
 * Pilih lokasi di peta (meeting point free time, lokasi item itinerary). Organizer tidak harus berada
 * di lokasi itu: geser peta atau cari tempat, pin di tengah = lokasi terpilih. Nama diisi otomatis dari
 * reverse geocode (bisa diubah).
 */
public class LocationPickerActivity extends AppCompatActivity {

    public static final String EXTRA_LAT = "lat";
    public static final String EXTRA_LNG = "lng";
    public static final String EXTRA_NAME = "name";
    private static final String EXTRA_TITLE = "title";

    private ActivityLocationPickerBinding b;
    private MapLibreMap map;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingReverse;
    private Runnable pendingSearch;
    /** Nama hasil reverse geocode untuk posisi pin sekarang. */
    @Nullable
    private String autoName;
    /** User mengetik nama sendiri: jangan ditimpa reverse geocode. */
    private boolean nameEdited;
    private boolean suppressWatchers;
    private int reverseSeq;

    private final ActivityResultLauncher<String[]> locationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), r -> {
                if (Device.hasLocation(this)) goToMyLocation();
                else Ui.toast(this, R.string.err_permission);
            });

    /** @param lat/lng posisi awal (opsional); tanpa itu peta dibuka di lokasi HP. */
    public static Intent intent(Context c, String title, @Nullable Double lat, @Nullable Double lng, @Nullable String name) {
        Intent i = new Intent(c, LocationPickerActivity.class).putExtra(EXTRA_TITLE, title);
        if (lat != null && lng != null) i.putExtra(EXTRA_LAT, (double) lat).putExtra(EXTRA_LNG, (double) lng);
        if (name != null) i.putExtra(EXTRA_NAME, name);
        return i;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivityLocationPickerBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Ui.padTopForStatusBar(b.top);
        Ui.padBottomForNavBar(b.bottom);

        Intent in = getIntent();
        b.title.setText(in.getStringExtra(EXTRA_TITLE));
        String initialName = in.getStringExtra(EXTRA_NAME);
        if (initialName != null && !initialName.isEmpty()) {
            suppressWatchers = true;
            b.name.setText(initialName);
            suppressWatchers = false;
            nameEdited = true;
        }
        b.backButton.setOnClickListener(v -> finish());
        b.myLocation.setOnClickListener(v -> {
            if (Device.hasLocation(this)) goToMyLocation();
            else locationPermission.launch(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION});
        });
        b.confirm.setOnClickListener(v -> confirm());
        b.name.addTextChangedListener(new SimpleWatcher(s -> {
            if (!suppressWatchers) nameEdited = !s.trim().isEmpty();
        }));
        b.search.addTextChangedListener(new SimpleWatcher(s -> {
            if (!suppressWatchers) scheduleSearch(s.trim());
        }));

        MapLifecycle.attach(this, b.map, savedInstanceState);
        MapKit.load(b.map, true, (m, style) -> {
            map = m;
            map.addOnCameraMoveStartedListener(reason -> {
                if (pendingReverse != null) handler.removeCallbacks(pendingReverse);
                b.placeName.setText(R.string.picker_loading_name);
            });
            map.addOnCameraIdleListener(this::scheduleReverse);
            if (in.hasExtra(EXTRA_LAT)) {
                MapKit.center(map, in.getDoubleExtra(EXTRA_LAT, 0), in.getDoubleExtra(EXTRA_LNG, 0), 16, false);
            } else if (Device.hasLocation(this)) {
                goToMyLocation();
            } else {
                MapKit.center(map, 0, 110, 2, false);
                Ui.toast(this, R.string.picker_search_first);
            }
        });
    }

    private void goToMyLocation() {
        LocationHelper.current(this, loc -> {
            if (map == null) return;
            if (loc == null) {
                Ui.toast(this, R.string.err_location_unavailable);
                return;
            }
            MapKit.center(map, loc.getLatitude(), loc.getLongitude(), 16, true);
        });
    }

    // ---------- nama otomatis (reverse geocode, debounce) ----------

    private void scheduleReverse() {
        if (map == null) return;
        if (pendingReverse != null) handler.removeCallbacks(pendingReverse);
        LatLng t = map.getCameraPosition().target;
        if (t == null) return;
        int seq = ++reverseSeq;
        pendingReverse = () -> Api.call(ApiClient.get().geocodeReverse(t.getLatitude(), t.getLongitude(), LocaleUtil.apiLang(this)), r -> {
            if (b == null || seq != reverseSeq) return;
            autoName = r == null ? null : r.road != null ? r.road : r.suburb != null ? r.suburb : r.city;
            b.placeName.setText(autoName != null ? autoName : getString(R.string.picker_unnamed));
        }, err -> {
            if (b != null && seq == reverseSeq) {
                autoName = null;
                b.placeName.setText(R.string.picker_unnamed);
            }
        });
        handler.postDelayed(pendingReverse, 450);
    }

    // ---------- cari tempat ----------

    private void scheduleSearch(String q) {
        if (pendingSearch != null) handler.removeCallbacks(pendingSearch);
        if (q.length() < 3) {
            Ui.show(b.suggestions, false);
            return;
        }
        pendingSearch = () -> Api.call(ApiClient.get().geocodeSearch(q, LocaleUtil.apiLang(this), 5), this::showSuggestions, null);
        handler.postDelayed(pendingSearch, 600);
    }

    private void showSuggestions(@Nullable List<Dto.GeocodeResult> list) {
        if (b == null) return;
        b.suggestions.removeAllViews();
        if (list == null || list.isEmpty()) {
            Ui.show(b.suggestions, false);
            return;
        }
        for (Dto.GeocodeResult r : list) {
            TextView tv = (TextView) LayoutInflater.from(this).inflate(R.layout.item_suggestion, b.suggestions, false);
            tv.setText(r.displayName != null ? r.displayName : r.name);
            tv.setOnClickListener(v -> {
                Ui.show(b.suggestions, false);
                Ui.hideKeyboard(this);
                if (!nameEdited && r.name != null) {
                    suppressWatchers = true;
                    b.name.setText(r.name);
                    suppressWatchers = false;
                    nameEdited = true;
                }
                if (map != null) MapKit.center(map, r.lat, r.lng, 16, true);
            });
            b.suggestions.addView(tv);
        }
        Ui.show(b.suggestions, true);
    }

    private void confirm() {
        if (map == null) return;
        LatLng t = map.getCameraPosition().target;
        if (t == null) return;
        String typed = b.name.getText() == null ? "" : b.name.getText().toString().trim();
        String name = !typed.isEmpty() ? typed : autoName != null ? autoName : getString(R.string.freetime_meeting_default);
        setResult(Activity.RESULT_OK, new Intent()
                .putExtra(EXTRA_LAT, t.getLatitude())
                .putExtra(EXTRA_LNG, t.getLongitude())
                .putExtra(EXTRA_NAME, name));
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** Hasil picker, atau null kalau dibatalkan. */
    @Nullable
    public static double[] latLng(@Nullable Intent data) {
        if (data == null || !data.hasExtra(EXTRA_LAT)) return null;
        return new double[]{data.getDoubleExtra(EXTRA_LAT, 0), data.getDoubleExtra(EXTRA_LNG, 0)};
    }

    private static final class SimpleWatcher implements TextWatcher {
        interface OnText {
            void on(String s);
        }

        private final OnText cb;

        SimpleWatcher(OnText cb) {
            this.cb = cb;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int st, int c, int a) {
        }

        @Override
        public void onTextChanged(CharSequence s, int st, int bf, int c) {
            cb.on(s.toString());
        }

        @Override
        public void afterTextChanged(Editable s) {
        }
    }
}
