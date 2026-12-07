package com.jejakkelana.app.ui.event.more.activity;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.firebase.firestore.DocumentSnapshot;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.ActivityRecord;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.jejakkelana.app.data.model.ItineraryItem;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.model.MemberLocation;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.ActivityTrackerBinding;
import com.jejakkelana.app.databinding.ItemMilestoneChipBinding;
import com.jejakkelana.app.databinding.ViewStatBinding;
import com.jejakkelana.app.service.TrackingService;
import com.jejakkelana.app.service.TrackingState;
import com.jejakkelana.app.ui.common.Avatars;
import com.jejakkelana.app.ui.common.MapKit;
import com.jejakkelana.app.ui.common.MapLifecycle;
import com.jejakkelana.app.ui.common.PageHeader;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.ui.event.camera.MilestoneCameraActivity;
import com.jejakkelana.app.ui.event.explore.PlaceRef;
import com.jejakkelana.app.ui.event.map.MapFragment;
import com.jejakkelana.app.util.Device;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.Geo;

import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Aktivitas saya (F9, F10; Figma "Aktivitas – Langkah"): langkah hari ini, milestone, statistik,
 * peringkat grup (GET /events/{id}/leaderboard), rute hari ini, dan navigasi kembali ke rombongan.
 */
public class TrackerActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";

    private ActivityTrackerBinding b;
    private String eventId;
    private EventViewModel vm;
    private MapLibreMap map;
    private Style style;
    /** Aktivitas yang sudah selesai hari ini (Firestore). */
    private long prevSteps, prevDistance, prevDuration;
    private final List<List<double[]>> prevTracks = new ArrayList<>();
    private Integer rank;

    private final ActivityResultLauncher<String[]> permissions =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), this::onPermissions);

    public static Intent intent(Context c, String eventId) {
        return new Intent(c, TrackerActivity.class).putExtra(EXTRA_EVENT, eventId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivityTrackerBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        eventId = getIntent().getStringExtra(EXTRA_EVENT);
        PageHeader.bind(this, b.header, getString(R.string.more_activity), null);
        Ui.padBottomForNavBar(b.content);

        vm = new ViewModelProvider(this).get(EventViewModel.class);
        vm.start(eventId);
        b.toggleTracking.setOnClickListener(v -> toggle());
        b.navMeeting.setOnClickListener(v -> navigateMeeting());
        b.navOrganizer.setOnClickListener(v -> navigateOrganizer());

        MapLifecycle.attach(this, b.map, savedInstanceState);
        MapKit.load(b.map, false, (m, s) -> {
            map = m;
            style = s;
            render();
        });

        TrackingState.live().observe(this, st -> render());
        vm.event().observe(this, e -> {
            loadPrevious();
            render();
        });
        vm.freeTime().observe(this, s -> bindBackToGroup());
        vm.locations().observe(this, l -> bindBackToGroup());
        vm.members().observe(this, l -> bindBackToGroup());
        UserDirectory.version().observe(this, v -> bindBackToGroup());
        loadRank();
    }

    private boolean trackingThis() {
        TrackingState s = TrackingState.current();
        return s.tracking && eventId.equals(s.eventId);
    }

    /** Aktivitas sebelumnya hari ini (zona waktu Event). */
    private void loadPrevious() {
        Event e = vm.currentEvent();
        if (e == null) return;
        Fs.activities().whereEqualTo("uid", Fs.uid()).get().addOnSuccessListener(q -> {
            LocalDate today = e.today();
            prevSteps = prevDistance = prevDuration = 0;
            prevTracks.clear();
            for (DocumentSnapshot d : q.getDocuments()) {
                ActivityRecord a = d.toObject(ActivityRecord.class);
                if (a == null || !eventId.equals(a.eventId) || a.startAt == null) continue;
                if (!a.startAt.toDate().toInstant().atZone(e.zone()).toLocalDate().equals(today)) continue;
                prevSteps += a.steps;
                prevDistance += a.distanceM;
                prevDuration += a.durationSec;
                prevTracks.add(Geo.decodePolyline(a.polyline));
            }
            render();
        });
    }

    private void loadRank() {
        Api.call(ApiClient.get().leaderboard(eventId, null), lb -> {
            if (lb != null && lb.me != null && lb.me.steps > 0) rank = lb.me.rank;
            render();
        }, null);
    }

    private void render() {
        if (b == null) return;
        Event e = vm.currentEvent();
        TrackingState s = TrackingState.current();
        boolean live = trackingThis();
        long steps = prevSteps + (live ? s.steps : 0);
        double distance = prevDistance + (live ? s.distanceM : 0);
        long duration = prevDuration + (live ? s.durationSec : 0);

        if (e != null) {
            String sub = getString(R.string.fmt_dot_join, getString(R.string.schedule_day, e.dayIndex(e.today())),
                    Fmt.dateWithDay(this, e.today()));
            PageHeader.setSubtitle(b.header, live ? getString(R.string.fmt_dot_join, sub, getString(R.string.tracker_active)) : sub);
        }
        b.steps.setText(Fmt.number(this, steps));
        b.ring.setMax(steps >= 10_000 ? 20_000 : 10_000);
        b.ring.setProgressCompat((int) Math.min(b.ring.getMax(), steps), true);
        long nextTarget = steps < 5_000 ? 5_000 : steps < 10_000 ? 10_000 : 20_000;
        boolean hit10k = steps >= 10_000;
        b.targetBadge.setText(hit10k ? getString(R.string.tracker_target_hit, "10K")
                : getString(R.string.tracker_target_left, Fmt.number(this, Math.max(0, nextTarget - steps))));
        b.targetBadge.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, hit10k ? R.color.jk_lime : R.color.jk_chip)));

        b.milestones.removeAllViews();
        for (long m : TrackingService.MILESTONES) {
            ItemMilestoneChipBinding chip = ItemMilestoneChipBinding.inflate(getLayoutInflater(), b.milestones, false);
            boolean reached = steps >= m;
            boolean current = reached && (m == 20_000 || steps < m * 2);
            chip.value.setText(getString(R.string.tracker_k, m / 1000));
            chip.sub.setText(reached ? getString(R.string.tracker_reached) : getString(R.string.tracker_more, Fmt.number(this, m - steps)));
            chip.icon.setImageResource(reached ? R.drawable.ic_check : R.drawable.ic_lock);
            int bg = current ? R.color.jk_primary : R.color.jk_surface;
            int fg = current ? R.color.white : reached ? R.color.jk_text : R.color.jk_text_tertiary;
            chip.getRoot().setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, bg)));
            chip.value.setTextColor(ContextCompat.getColor(this, fg));
            chip.sub.setTextColor(ContextCompat.getColor(this, fg));
            chip.icon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, current ? R.color.white : reached ? R.color.jk_lime_dark : R.color.jk_text_tertiary)));
            b.milestones.addView(chip.getRoot());
        }

        stat(b.statDistance, Fmt.distance(this, distance), R.string.place_stat_distance);
        stat(b.statDuration, Fmt.hoursMinutes(this, duration), R.string.tracker_duration);
        stat(b.statPlaces, String.valueOf(placesVisited(s, live)), R.string.tracker_places);
        stat(b.statRank, rank == null ? "–" : getString(R.string.tracker_rank, rank), R.string.tracker_in_group);
        Ui.show(b.estimatedNote, live && s.estimated);

        long reachedMilestone = steps >= 20_000 ? 20_000 : steps >= 10_000 ? 10_000 : steps >= 5_000 ? 5_000 : 0;
        Ui.show(b.milestoneCard, reachedMilestone > 0 && e != null && !e.isArchived());
        if (reachedMilestone > 0) {
            b.milestoneTitle.setText(getString(R.string.tracker_milestone_open, reachedMilestone / 1000));
            final long ms = reachedMilestone;
            b.milestoneCamera.setOnClickListener(v -> startActivity(MilestoneCameraActivity.intent(this, eventId, ms)));
        }

        boolean archived = e != null && e.isArchived();
        Ui.show(b.toggleTracking, !archived);
        b.toggleTracking.setText(live ? R.string.tracker_stop : R.string.tracker_start);
        b.toggleTracking.setIconResource(live ? R.drawable.ic_stop : R.drawable.ic_play_fill);
        b.toggleTracking.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, live ? R.color.jk_red : R.color.jk_primary)));
        drawRoute(s, live);
        bindBackToGroup();
    }

    private void stat(ViewStatBinding v, String value, int label) {
        v.value.setText(value);
        v.label.setText(label);
    }

    /** Lokasi itinerary hari ini yang dilewati rute (≤ 100 m). */
    private int placesVisited(TrackingState s, boolean live) {
        Event e = vm.currentEvent();
        if (e == null) return 0;
        List<double[]> pts = new ArrayList<>();
        for (List<double[]> t : prevTracks) pts.addAll(t);
        if (live) pts.addAll(s.points);
        int count = 0;
        for (ItineraryItem it : vm.itineraryList()) {
            if (!it.hasLocation() || it.start() == null || !it.start().atZone(e.zone()).toLocalDate().equals(e.today())) continue;
            for (double[] p : pts) {
                if (Geo.distanceM(p[0], p[1], it.lat, it.lng) <= 100) {
                    count++;
                    break;
                }
            }
        }
        return count;
    }

    private void drawRoute(TrackingState s, boolean live) {
        if (style == null) return;
        List<double[]> all = new ArrayList<>();
        for (List<double[]> t : prevTracks) all.addAll(t);
        if (live) all.addAll(s.points);
        MapKit.setLine(style, MapKit.SRC_TRACK, all);
        if (!all.isEmpty()) {
            MapKit.setMe(style, all.get(all.size() - 1));
            MapKit.fit(map, all, Ui.dp(this, 24), false);
        }
    }

    private void bindBackToGroup() {
        if (b == null) return;
        FreeTimeSession s = vm.runningFreeTime();
        Event e = vm.currentEvent();
        Ui.show(b.navMeeting, s != null);
        MemberLocation me = vm.locationOf(Fs.uid());
        if (s != null && e != null) {
            String sub = s.meetingName;
            if (me != null) sub = getString(R.string.fmt_dot_join, sub, Fmt.distance(this, Geo.distanceM(me.lat, me.lng, s.meetingLat, s.meetingLng)));
            b.navMeetingSub.setText(getString(R.string.fmt_dot_join, sub, getString(R.string.map_nav_meet_at, Fmt.time(this, s.end(), e.zone()))));
        }
        String orgId = e == null ? null : e.navTargetId();
        boolean showOrg = orgId != null && !orgId.equals(Fs.uid());
        Ui.show(b.navOrganizer, showOrg);
        if (!showOrg) return;
        String name = UserDirectory.name(orgId, getString(R.string.role_organizer));
        Avatars.bind(b.organizerAvatar, orgId, name);
        b.navOrganizerTitle.setText(getString(R.string.tracker_nav_organizer, name));
        MemberLocation l = vm.locationOf(orgId);
        if (l == null || !l.isLive()) {
            b.navOrganizerSub.setText(R.string.status_detail_never);
        } else {
            String d = me != null ? Fmt.distance(this, Geo.distanceM(me.lat, me.lng, l.lat, l.lng)) : "";
            b.navOrganizerSub.setText(getString(R.string.tracker_organizer_live, d, Fmt.ago(this, l.ageSeconds())));
        }
    }

    private void navigateMeeting() {
        startActivity(EventHubActivity.intent(this, eventId, EventHubActivity.TAB_MAP)
                .putExtra(EventHubActivity.EXTRA_NAVIGATE_MEETING, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private void navigateOrganizer() {
        Event e = vm.currentEvent();
        if (e == null) return;
        String orgId = e.navTargetId();
        MemberLocation l = vm.locationOf(orgId);
        if (l == null) {
            Ui.toast(this, R.string.status_detail_never);
            return;
        }
        PlaceRef p = PlaceRef.of("member:" + orgId, UserDirectory.name(orgId, ""), null, l.lat, l.lng, null);
        startActivity(EventHubActivity.intent(this, eventId, EventHubActivity.TAB_MAP)
                .putExtra(MapFragment.EXTRA_NAV_TARGET, p)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    // ---------- mulai / berhenti tracking ----------

    private void toggle() {
        if (trackingThis()) {
            TrackingService.stop(this);
            b.getRoot().postDelayed(this::loadPrevious, 1500);
            return;
        }
        String other = Prefs.trackingEvent(this);
        if (other != null && !other.equals(eventId)) TrackingService.stop(this);
        List<String> perms = new ArrayList<>();
        perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (Build.VERSION.SDK_INT >= 29) perms.add(Manifest.permission.ACTIVITY_RECOGNITION);
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS);
        permissions.launch(perms.toArray(new String[0]));
    }

    private void onPermissions(Map<String, Boolean> result) {
        if (!Device.hasLocation(this)) {
            Ui.toast(this, R.string.err_permission);
            return;
        }
        if (Build.VERSION.SDK_INT >= 29 && !Device.has(this, Manifest.permission.ACTIVITY_RECOGNITION)) {
            Ui.toast(this, R.string.tracker_no_step_permission);
        }
        TrackingService.start(this, eventId);
    }

    @SuppressWarnings("unused")
    private Member organizer() {
        Event e = vm.currentEvent();
        return e == null ? null : vm.memberOf(e.organizerId);
    }
}
