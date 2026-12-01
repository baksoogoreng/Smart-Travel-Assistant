package com.jejakkelana.app.ui.event.sos;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.MotionEvent;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.databinding.ActivitySosBinding;
import com.jejakkelana.app.databinding.ItemEmergencyNumberBinding;
import com.jejakkelana.app.notification.Notifier;
import com.jejakkelana.app.service.LocationShareService;
import com.jejakkelana.app.ui.common.MapKit;
import com.jejakkelana.app.ui.common.MapLifecycle;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.util.Device;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.LocaleUtil;
import com.jejakkelana.app.util.LocationHelper;

import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;

import java.util.ArrayList;
import java.util.List;

/**
 * SOS (F12; Figma "SOS – Tahan untuk kirim"). Tahan tombol 3 detik → POST /sos.
 * Mode guncang: hitung mundur 5 detik (bisa dibatalkan) lalu dikirim ke semua Event yang berlangsung.
 * Setelah terkirim, share lokasi Event dinyalakan supaya anggota bisa mengikuti posisi terbaru.
 */
public class SosActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";
    private static final String EXTRA_SHAKE = "shake";
    private static final long HOLD_MS = 3000;
    private static final int SHAKE_COUNTDOWN_S = 5;

    private ActivitySosBinding b;
    @Nullable
    private String eventId;
    private boolean shakeMode;
    private Location location;
    private MapLibreMap map;
    private Style style;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long holdStart;
    private boolean holding;
    private boolean sent;
    private int countdown;
    private final List<Dto.SosAlertRef> alerts = new ArrayList<>();

    private final ActivityResultLauncher<String[]> locationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), r -> locate());

    private final Runnable holdTick = new Runnable() {
        @Override
        public void run() {
            if (!holding) return;
            long ms = System.currentTimeMillis() - holdStart;
            b.holdRing.setProgressCompat((int) Math.min(1000, ms * 1000 / HOLD_MS), false);
            long left = Math.max(0, (HOLD_MS - ms + 999) / 1000);
            b.statusPill.setText(getString(R.string.sos_sending_in, left));
            if (ms >= HOLD_MS) {
                holding = false;
                send();
                return;
            }
            handler.postDelayed(this, 30);
        }
    };

    private final Runnable shakeTick = new Runnable() {
        @Override
        public void run() {
            if (sent || !shakeMode) return;
            if (countdown <= 0) {
                send();
                return;
            }
            b.statusPill.setText(getString(R.string.sos_sending_in, countdown));
            b.holdRing.setProgressCompat((SHAKE_COUNTDOWN_S - countdown) * 1000 / SHAKE_COUNTDOWN_S, true);
            countdown--;
            handler.postDelayed(this, 1000);
        }
    };

    public static Intent intent(Context c, String eventId) {
        return new Intent(c, SosActivity.class).putExtra(EXTRA_EVENT, eventId);
    }

    /** Dari guncangan HP: kirim ke semua Event yang sedang berlangsung. */
    public static Intent shakeIntent(Context c) {
        return new Intent(c, SosActivity.class).putExtra(EXTRA_SHAKE, true);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivitySosBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Ui.padSystemBars(b.content);
        eventId = getIntent().getStringExtra(EXTRA_EVENT);
        shakeMode = getIntent().getBooleanExtra(EXTRA_SHAKE, false);
        Notifier.cancel(this, 7777);
        b.backButton.setOnClickListener(v -> finish());
        b.cancelShake.setOnClickListener(v -> {
            shakeMode = false;
            handler.removeCallbacks(shakeTick);
            finish();
        });
        b.imSafe.setOnClickListener(v -> resolveAll());
        b.shakeSwitch.setChecked(Prefs.shakeSos(this));
        b.shakeSwitch.setOnCheckedChangeListener((v, on) -> {
            Prefs.setShakeSos(this, on);
            LocationShareService.sync(this);
        });

        if (eventId != null) {
            Fs.event(eventId).get().addOnSuccessListener(s -> {
                Event e = s.toObject(Event.class);
                if (e != null) b.subtitle.setText(e.name);
            });
        } else {
            b.subtitle.setText(R.string.sos_all_events);
        }

        b.sosButton.setOnTouchListener((v, ev) -> {
            if (sent || shakeMode) return true;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    holding = true;
                    holdStart = System.currentTimeMillis();
                    b.statusPill.setVisibility(View.VISIBLE);
                    vibrate(40);
                    handler.post(holdTick);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (holding) {
                        holding = false;
                        handler.removeCallbacks(holdTick);
                        b.holdRing.setProgressCompat(0, true);
                        b.statusPill.setVisibility(View.INVISIBLE);
                    }
                    return true;
                default:
                    return false;
            }
        });

        MapLifecycle.attach(this, b.map, savedInstanceState);
        MapKit.load(b.map, false, (m, s) -> {
            map = m;
            style = s;
            showLocation();
        });

        if (Device.hasLocation(this)) locate();
        else locationPermission.launch(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,
                android.Manifest.permission.ACCESS_COARSE_LOCATION});

        if (shakeMode) {
            b.hint.setText(R.string.sos_shake_hint);
            b.sosSub.setText(R.string.sos_shake_sub);
            Ui.show(b.cancelShake, true);
            b.statusPill.setVisibility(View.VISIBLE);
            countdown = SHAKE_COUNTDOWN_S;
            vibrate(400);
            handler.post(shakeTick);
        }
    }

    private void locate() {
        LocationHelper.current(this, loc -> {
            if (loc == null) {
                b.address.setText(R.string.err_location_unavailable);
                return;
            }
            location = loc;
            showLocation();
            b.accuracy.setText(getString(R.string.sos_accuracy, Math.round(loc.getAccuracy())));
            Api.call(ApiClient.get().geocodeReverse(loc.getLatitude(), loc.getLongitude(), LocaleUtil.apiLang(this)), r -> {
                if (r == null) return;
                String area = r.road != null ? r.road : r.suburb;
                String city = r.suburb != null && r.road != null ? r.suburb : r.city;
                b.address.setText(area != null && city != null ? getString(R.string.fmt_comma_join, area, city)
                        : r.displayName != null ? r.displayName : getString(R.string.sos_my_location));
                showEmergency(r.emergency, r.country);
            }, err -> showEmergency(null, null));
        });
    }

    private void showLocation() {
        if (style == null || location == null) return;
        double[] p = {location.getLatitude(), location.getLongitude()};
        MapKit.setFeatures(style, MapKit.SRC_POINTS, java.util.Collections.singletonList(
                MapKit.point(p[0], p[1], "me", null, MapKit.hex(ContextCompat.getColor(this, R.color.jk_red)), null, 9f)));
        MapKit.center(map, p[0], p[1], 15.5, false);
    }

    /** Nomor darurat lokal sesuai negara (dari /geocode/reverse), default 112. */
    private void showEmergency(@Nullable Dto.Emergency e, @Nullable String country) {
        // hapus baris lama (selain toggle guncang di indeks 0)
        while (b.emergencyList.getChildCount() > 1) b.emergencyList.removeViewAt(1);
        String police = e != null ? e.police : "112";
        String ambulance = e != null ? e.ambulance : "112";
        String fire = e != null ? e.fire : "112";
        String where = country != null ? country : "";
        addNumber(where.isEmpty() ? getString(R.string.sos_police) : getString(R.string.sos_police_in, where), police);
        if (ambulance.equals(fire)) {
            addNumber(getString(R.string.sos_ambulance_fire), ambulance);
        } else {
            addNumber(getString(R.string.sos_ambulance), ambulance);
            addNumber(getString(R.string.sos_fire), fire);
        }
        if (e == null || !e.known) addNumber(getString(R.string.sos_general), "112");
    }

    private void addNumber(String title, String number) {
        ItemEmergencyNumberBinding r = ItemEmergencyNumberBinding.inflate(getLayoutInflater(), b.emergencyList, false);
        r.title.setText(title);
        r.call.setText(number);
        r.call.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + number))));
        b.emergencyList.addView(r.getRoot());
    }

    private void send() {
        if (sent) return;
        if (location == null) {
            Ui.toast(this, R.string.err_location_unavailable);
            b.holdRing.setProgressCompat(0, true);
            b.statusPill.setVisibility(View.INVISIBLE);
            return;
        }
        sent = true;
        vibrate(600);
        b.statusPill.setText(R.string.sos_sending);
        Dto.SosIn body = new Dto.SosIn();
        body.lat = location.getLatitude();
        body.lng = location.getLongitude();
        body.accuracyM = (double) location.getAccuracy();
        body.batteryPct = Device.batteryPct(this);
        body.eventId = shakeMode ? null : eventId;
        Api.call(ApiClient.get().sos(body), out -> {
            alerts.clear();
            if (out != null) alerts.addAll(out.alerts);
            int n = out == null ? 0 : out.sentTo.size();
            if (n == 0) {
                sent = false;
                b.statusPill.setText(R.string.sos_no_event);
                return;
            }
            // nyalakan share lokasi supaya posisi terbaru terlihat oleh anggota
            for (String id : out.sentTo) LocationShareService.setSharing(this, id, true);
            b.holdRing.setProgressCompat(1000, true);
            b.sosLabel.setText("✓");
            b.sosSub.setText(R.string.sos_sent_short);
            b.statusPill.setText(getResources().getQuantityString(R.plurals.sos_sent_to, n, n));
            b.hint.setText(R.string.sos_sent_hint);
            Ui.show(b.cancelShake, false);
            Ui.show(b.imSafe, true);
        }, err -> {
            sent = false;
            b.statusPill.setText(R.string.sos_failed);
            Ui.error(this, err);
        });
    }

    private void resolveAll() {
        for (Dto.SosAlertRef a : alerts) {
            Api.call(ApiClient.get().resolveSos(a.eventId, a.alertId), null, err -> Ui.error(this, err));
        }
        Ui.toast(this, R.string.sos_marked_safe);
        finish();
    }

    @SuppressWarnings("deprecation")
    private void vibrate(long ms) {
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (v == null) return;
        v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @SuppressWarnings("unused")
    private String fmt(double m) {
        return Fmt.distance(this, m);
    }
}
