package com.jejakkelana.app.ui.event.sos;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.firebase.firestore.ListenerRegistration;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.model.MemberLocation;
import com.jejakkelana.app.data.model.SosAlert;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.databinding.ActivitySosAlertBinding;
import com.jejakkelana.app.ui.common.Avatars;
import com.jejakkelana.app.ui.common.MapKit;
import com.jejakkelana.app.ui.common.MapLifecycle;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.explore.PlaceRef;
import com.jejakkelana.app.ui.event.map.MapFragment;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.Geo;
import com.jejakkelana.app.util.LocaleUtil;
import com.jejakkelana.app.util.LocationHelper;

import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Layar penerima SOS (Figma "SOS – Diterima"): posisi terbaru pengirim (sosAlerts + locations live),
 * jarak, baterai, navigasi, telepon, chat, dan "Tandai sudah aman" (organizer / pengirim).
 */
public class SosAlertActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";
    private static final String EXTRA_ALERT = "alertId";

    private ActivitySosAlertBinding b;
    private String eventId;
    private SosAlert alert;
    private MemberLocation live;
    private double[] me;
    private boolean organizer;
    private String phone;
    private MapLibreMap map;
    private Style style;
    private ListenerRegistration alertReg, locReg;
    private String lastGeocoded;

    public static Intent intent(Context c, String eventId, String alertId) {
        return new Intent(c, SosAlertActivity.class).putExtra(EXTRA_EVENT, eventId).putExtra(EXTRA_ALERT, alertId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivitySosAlertBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Ui.padTopForStatusBar(b.top);
        Ui.padBottomForNavBar(b.content);
        eventId = getIntent().getStringExtra(EXTRA_EVENT);
        String alertId = getIntent().getStringExtra(EXTRA_ALERT);
        if (eventId == null || alertId == null || alertId.isEmpty()) {
            finish();
            return;
        }
        b.backButton.setOnClickListener(v -> finish());
        b.chat.setOnClickListener(v -> startActivity(EventHubActivity.intent(this, eventId, EventHubActivity.TAB_CHAT)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)));
        b.call.setOnClickListener(v -> {
            if (phone != null) startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone)));
        });
        b.navigate.setOnClickListener(v -> navigate());
        b.resolve.setOnClickListener(v -> resolve(alertId));
        b.pulse.animate().scaleX(1.12f).scaleY(1.12f).setDuration(900).withEndAction(this::pulseBack).start();

        Fs.members(eventId).document(Fs.uid()).get().addOnSuccessListener(s -> {
            Member m = s.toObject(Member.class);
            organizer = m != null && m.isOrganizer();
            bind();
        });
        MapLifecycle.attach(this, b.map, savedInstanceState);
        MapKit.load(b.map, false, (m, s) -> {
            map = m;
            style = s;
            bind();
        });
        LocationHelper.current(this, loc -> {
            if (loc != null) me = new double[]{loc.getLatitude(), loc.getLongitude()};
            bind();
        });
        alertReg = Fs.sosAlerts(eventId).document(alertId).addSnapshotListener((s, e) -> {
            if (s == null || !s.exists()) return;
            alert = s.toObject(SosAlert.class);
            if (alert != null && locReg == null) listenLocation(alert.uid);
            bind();
        });
    }

    private void pulseBack() {
        if (b == null || isFinishing()) return;
        b.pulse.animate().scaleX(1f).scaleY(1f).setDuration(900).withEndAction(() ->
                b.pulse.animate().scaleX(1.12f).scaleY(1.12f).setDuration(900).withEndAction(this::pulseBack).start()).start();
    }

    private void listenLocation(String uid) {
        locReg = Fs.locations(eventId).document(uid).addSnapshotListener((s, e) -> {
            live = s != null && s.exists() ? s.toObject(MemberLocation.class) : null;
            bind();
        });
        Fs.members(eventId).document(uid).get().addOnSuccessListener(s -> {
            Member m = s.toObject(Member.class);
            phone = m == null ? null : m.phone;
            b.call.setEnabled(phone != null);
        });
    }

    /** Posisi terbaru: lokasi live kalau masih di-share, kalau tidak titik saat SOS dikirim. */
    private double[] position() {
        if (live != null && live.isLive()) return new double[]{live.lat, live.lng};
        return alert == null ? null : new double[]{alert.lat, alert.lng};
    }

    private void bind() {
        if (alert == null) return;
        String name = alert.name != null ? alert.name : getString(R.string.someone);
        Avatars.bind(b.avatar, alert.uid, name);
        b.title.setText(getString(R.string.sos_alert_title, name));
        b.navigate.setText(getString(R.string.sos_navigate_to, name));
        double[] pos = position();

        List<String> meta = new ArrayList<>();
        if (alert.createdAt != null) meta.add(Fmt.time(this, alert.createdAt, ZoneId.systemDefault()));
        if (me != null && pos != null) meta.add(getString(R.string.sos_from_you, Fmt.distance(this, Geo.distanceM(me[0], me[1], pos[0], pos[1]))));
        Long battery = live != null && live.batteryPct != null ? live.batteryPct : alert.batteryPct;
        if (battery != null) meta.add(getString(R.string.sos_battery, battery));
        b.meta.setText(android.text.TextUtils.join(" · ", meta));

        if (pos != null) {
            String updated = live != null && live.isLive() ? Fmt.ago(this, live.ageSeconds()) : getString(R.string.sos_at_send_time);
            String walk = me != null ? getString(R.string.place_walk_minutes, Fmt.walkMinutes(Geo.distanceM(me[0], me[1], pos[0], pos[1]))) : "";
            b.updated.setText(getString(R.string.sos_updated, updated, walk));
            reverseGeocode(pos);
            drawMap(pos);
        }

        boolean resolved = !alert.isActive();
        boolean canResolve = organizer || Fs.uid().equals(alert.uid);
        Ui.show(b.resolve, !resolved && canResolve);
        Ui.show(b.resolvedNote, resolved);
        if (resolved) b.resolvedNote.setText(R.string.sos_resolved_note);
        b.badge.setText(resolved ? R.string.sos_alert_badge_resolved : R.string.sos_alert_badge);
    }

    private void reverseGeocode(double[] pos) {
        String key = Math.round(pos[0] * 1000) + "," + Math.round(pos[1] * 1000);
        if (key.equals(lastGeocoded)) return;
        lastGeocoded = key;
        Api.call(ApiClient.get().geocodeReverse(pos[0], pos[1], LocaleUtil.apiLang(this)), r -> {
            if (r == null) return;
            String a = r.road != null ? r.road : r.suburb;
            String c = r.suburb != null && r.road != null ? r.suburb : r.city;
            b.address.setText(a != null && c != null ? getString(R.string.fmt_comma_join, a, c) : r.displayName);
        }, null);
    }

    private void drawMap(double[] pos) {
        if (style == null) return;
        MapKit.setFeatures(style, MapKit.SRC_PEOPLE, java.util.Collections.singletonList(
                MapKit.point(pos[0], pos[1], alert.uid, Avatars.initial(alert.name),
                        MapKit.hex(ContextCompat.getColor(this, R.color.jk_red)), null, null)));
        List<double[]> fit = new ArrayList<>();
        fit.add(pos);
        if (me != null) {
            MapKit.setMe(style, me);
            MapKit.setLine(style, MapKit.SRC_ROUTE, java.util.Arrays.asList(me, pos));
            fit.add(me);
        }
        MapKit.fit(map, fit, Ui.dp(this, 36), false);
    }

    private void navigate() {
        double[] pos = position();
        if (pos == null || alert == null) return;
        PlaceRef p = PlaceRef.of("sos:" + alert.id, alert.name, null, pos[0], pos[1], null);
        startActivity(EventHubActivity.intent(this, eventId, EventHubActivity.TAB_MAP)
                .putExtra(MapFragment.EXTRA_NAV_TARGET, p)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private void resolve(String alertId) {
        b.resolve.setEnabled(false);
        Api.call(ApiClient.get().resolveSos(eventId, alertId), out -> Ui.toast(this, R.string.sos_marked_safe), err -> {
            b.resolve.setEnabled(true);
            Ui.error(this, err);
        });
    }

    @Override
    protected void onDestroy() {
        if (alertReg != null) alertReg.remove();
        if (locReg != null) locReg.remove();
        super.onDestroy();
    }
}
