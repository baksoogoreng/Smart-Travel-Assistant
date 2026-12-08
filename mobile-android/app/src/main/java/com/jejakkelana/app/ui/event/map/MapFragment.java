package com.jejakkelana.app.ui.event.map;

import android.content.Intent;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.jejakkelana.app.data.model.ItineraryItem;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.model.MemberLocation;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.FragmentMapBinding;
import com.jejakkelana.app.sensor.CompassSensor;
import com.jejakkelana.app.ui.common.Avatars;
import com.jejakkelana.app.ui.common.MapKit;
import com.jejakkelana.app.ui.common.MapLifecycle;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.common.WheelNavView;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.ui.event.explore.PlaceRef;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.Geo;
import com.jejakkelana.app.util.LocationHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jejakkelana.app.ui.event.explore.PlaceDetailActivity;

import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;
import org.maplibre.geojson.Feature;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tab Peta (F6, F7): anggota yang share lokasi, titik kumpul + area eksplorasi, status anggota,
 * pengingat (organizer), navigasi jalan kaki + panah kompas. Saat arsip: rute itinerary.
 */
public class MapFragment extends Fragment {

    public static final String EXTRA_NAV_TARGET = "navTarget";
    private static final String MEETING_ID = "__meeting";

    private FragmentMapBinding b;
    private EventViewModel vm;
    private MapLibreMap map;
    private Style style;
    private MemberStatusAdapter adapter;
    private int filter = 0; // 0 semua, 1 belum kembali, 2 di luar area
    private boolean showItinerary = true;
    private boolean firstFit = true;
    private double[] me;
    private CompassSensor compass;
    private float azimuth;
    // navigasi aktif
    private double[] navTarget;
    private String navName;
    private List<double[]> routePts;
    private PlaceRef pendingNav;
    private boolean pendingMeeting;
    /** Nomor marker itinerary yang sedang digambar (id item -> nomor). */
    private final Map<String, Integer> itemNumbers = new HashMap<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentMapBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(EventViewModel.class);
        Ui.padTopForStatusBar(b.topOverlay);
        b.backButton.setOnClickListener(v -> requireActivity().finish());
        adapter = new MemberStatusAdapter(new MemberStatusAdapter.Listener() {
            @Override
            public void onRow(MemberStatusAdapter.Row row) {
                focusMember(row.uid);
            }

            @Override
            public void onAction(MemberStatusAdapter.Row row) {
                contact(row);
            }

            @Override
            public boolean onLongRow(MemberStatusAdapter.Row row) {
                return memberMenu(row);
            }
        });
        b.members.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.members.setAdapter(adapter);
        b.filters.setOnCheckedStateChangeListener((g, ids) -> {
            int id = ids.isEmpty() ? R.id.filterAll : ids.get(0);
            filter = id == R.id.filterNotBack ? 1 : id == R.id.filterOutside ? 2 : 0;
            render();
        });
        b.layersButton.setOnClickListener(v -> {
            showItinerary = !showItinerary;
            Ui.toast(requireContext(), showItinerary ? R.string.map_itinerary_on : R.string.map_itinerary_off);
            render();
        });
        b.locateButton.setOnClickListener(v -> locate(true));
        b.notSharingBanner.setOnClickListener(v -> {
            ((EventHubActivity) requireActivity()).toggleSharing(true);
            b.getRoot().postDelayed(this::render, 500);
        });
        b.remindButton.setOnClickListener(v -> remind());
        b.navStop.setOnClickListener(v -> stopNavigation());
        b.goMeeting.setOnClickListener(v -> navigateToMeeting());
        b.goOrganizer.setOnClickListener(v -> navigateToOrganizer());
        ViewCompat.setOnApplyWindowInsetsListener(b.wheelSpace, (v, insets) -> {
            Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            lp.height = WheelNavView.coverHeight(b.getRoot()) + nav.bottom;
            v.setLayoutParams(lp);
            return insets;
        });

        MapLifecycle.attach(getViewLifecycleOwner(), b.map, state);
        MapKit.load(b.map, true, (m, s) -> {
            map = m;
            style = s;
            MapKit.onFeatureClick(m, (layer, id) -> {
                if (MapKit.LAYER_PEOPLE.equals(layer)) focusMember(id);
                else if (MapKit.LAYER_POINTS.equals(layer)) onPointClick(id);
            });
            render();
            if (pendingNav != null) navigateTo(pendingNav);
            if (pendingMeeting) navigateToMeeting();
        });

        vm.event().observe(getViewLifecycleOwner(), e -> render());
        vm.members().observe(getViewLifecycleOwner(), l -> render());
        vm.locations().observe(getViewLifecycleOwner(), l -> render());
        vm.freeTime().observe(getViewLifecycleOwner(), s -> render());
        vm.checkins().observe(getViewLifecycleOwner(), c -> render());
        vm.itinerary().observe(getViewLifecycleOwner(), l -> render());
        UserDirectory.version().observe(getViewLifecycleOwner(), v -> render());
        vm.clock().observe(getViewLifecycleOwner(), t -> bindTimer());
        locate(false);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) startCompass();
    }

    @Override
    public void onPause() {
        stopCompass();
        super.onPause();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) stopCompass();
        else {
            startCompass();
            render();
        }
    }

    private void startCompass() {
        if (navTarget == null || compass != null || !CompassSensor.isSupported(requireContext())) return;
        compass = new CompassSensor(requireContext(), deg -> {
            azimuth = deg;
            bindNavCard();
        });
        compass.start();
    }

    private void stopCompass() {
        if (compass != null) compass.stop();
        compass = null;
    }

    private void locate(boolean center) {
        if (!(getActivity() instanceof EventHubActivity)) return;
        ((EventHubActivity) requireActivity()).withLocation(() -> LocationHelper.current(requireContext(), loc -> {
            if (b == null || loc == null) return;
            setMe(loc);
            if (center && map != null) MapKit.center(map, me[0], me[1], 16, true);
        }));
    }

    private void setMe(Location loc) {
        me = new double[]{loc.getLatitude(), loc.getLongitude()};
        if (style != null) MapKit.setMe(style, me);
        bindNavCard();
    }

    // ---------- render ----------

    private void render() {
        if (b == null) return;
        Event e = vm.currentEvent();
        boolean archived = e != null && e.isArchived();
        FreeTimeSession s = vm.runningFreeTime();
        List<MemberStatusAdapter.Row> rows = MemberStatus.build(requireContext(), vm);
        List<Member> members = vm.members().getValue();
        int total = members == null ? 0 : members.size();

        int sharing = 0, notBack = 0, outside = 0, returned = 0;
        String firstOutside = null;
        double firstOutsideDist = 0;
        for (MemberStatusAdapter.Row r : rows) {
            if (r.status != MemberStatusAdapter.OFFLINE) sharing++;
            if (r.status == MemberStatusAdapter.RETURNED) returned++;
            else if (!r.organizer) notBack++;
            if (r.status == MemberStatusAdapter.OUTSIDE) {
                outside++;
                if (firstOutside == null) {
                    firstOutside = r.uid;
                    MemberLocation l = vm.locationOf(r.uid);
                    if (l != null && s != null) firstOutsideDist = Geo.distanceM(l.lat, l.lng, s.meetingLat, s.meetingLng);
                }
            }
        }
        b.sharingCount.setText(archived ? getString(R.string.map_archived_sub) : getString(R.string.map_sharing_count, sharing, total));
        b.filterAll.setText(getString(R.string.map_filter_all, sharing));
        b.filterNotBack.setText(getString(R.string.map_filter_not_back, notBack));
        b.filterOutside.setText(getString(R.string.map_filter_outside, outside));
        Ui.show(b.filterNotBack, s != null);
        Ui.show(b.filterOutside, s != null && s.radiusM != null);
        Ui.show(b.filtersScroll, !archived);
        Ui.show(b.outsideAlert, firstOutside != null);
        if (firstOutside != null) {
            b.outsideAlert.setText(getString(R.string.map_outside_alert, UserDirectory.name(firstOutside, ""), Fmt.distance(requireContext(), firstOutsideDist)));
        }
        Ui.show(b.notSharingBanner, !archived && !Prefs.isSharing(requireContext(), vm.eventId()));

        // sheet
        int travelers = vm.travelers().size();
        b.returnedCount.setText(s != null ? getString(R.string.map_returned_count, returned, travelers) : "");
        Ui.show(b.progressBar, s != null);
        if (s != null && travelers > 0) {
            setWeight(b.progressReturned, returned);
            setWeight(b.progressOutside, outside);
            setWeight(b.progressRest, Math.max(0, travelers - returned - outside));
        }
        int notBackTravelers = 0;
        for (MemberStatusAdapter.Row r : rows) if (!r.organizer && r.status != MemberStatusAdapter.RETURNED) notBackTravelers++;
        boolean canRemind = s != null && vm.isOrganizer() && notBackTravelers > 0;
        Ui.show(b.remindButton, canRemind);
        if (canRemind) b.remindButton.setText(getString(R.string.map_remind, notBackTravelers));
        Ui.show(b.sheet, !archived);

        List<MemberStatusAdapter.Row> filtered = new ArrayList<>();
        for (MemberStatusAdapter.Row r : rows) {
            if (filter == 1 && (r.status == MemberStatusAdapter.RETURNED || r.organizer)) continue;
            if (filter == 2 && r.status != MemberStatusAdapter.OUTSIDE) continue;
            filtered.add(r);
        }
        adapter.submit(filtered);
        bindTimer();
        bindBackToGroup();
        drawMap(rows, s, archived);
    }

    private void setWeight(View v, float w) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.weight = w;
        v.setLayoutParams(lp);
    }

    private void bindTimer() {
        if (b == null) return;
        FreeTimeSession s = vm.runningFreeTime();
        Ui.show(b.timer, s != null);
        if (s != null) b.timer.setText(Fmt.countdown(s.secondsLeft()));
    }

    private void drawMap(List<MemberStatusAdapter.Row> rows, @Nullable FreeTimeSession s, boolean archived) {
        if (style == null) return;
        List<double[]> fit = new ArrayList<>();
        List<Feature> people = new ArrayList<>();
        if (!archived) {
            for (MemberStatusAdapter.Row r : rows) {
                if (r.uid.equals(Fs.uid())) continue; // saya digambar sebagai titik biru
                MemberLocation l = vm.locationOf(r.uid);
                if (l == null || (filter == 1 && (r.status == MemberStatusAdapter.RETURNED || r.organizer))
                        || (filter == 2 && r.status != MemberStatusAdapter.OUTSIDE)) continue;
                String name = UserDirectory.name(r.uid, "?");
                int color = r.status == MemberStatusAdapter.OUTSIDE ? ContextCompat.getColor(requireContext(), R.color.jk_red)
                        : r.status == MemberStatusAdapter.OFFLINE ? 0xFF9AA9B2 : Avatars.colorFor(r.uid);
                String title = r.status == MemberStatusAdapter.OFFLINE
                        ? getString(R.string.map_marker_offline, name, Fmt.ago(requireContext(), l.ageSeconds())) : name;
                people.add(MapKit.point(l.lat, l.lng, r.uid, Avatars.initial(name), MapKit.hex(color), title, null));
                fit.add(new double[]{l.lat, l.lng});
            }
        }
        MapKit.setFeatures(style, MapKit.SRC_PEOPLE, people);

        List<Feature> points = new ArrayList<>();
        if (s != null && !archived) {
            points.add(MapKit.point(s.meetingLat, s.meetingLng, MEETING_ID, "",
                    MapKit.hex(ContextCompat.getColor(requireContext(), R.color.jk_primary)),
                    getString(R.string.map_meeting_label, s.meetingName), 15f));
            fit.add(new double[]{s.meetingLat, s.meetingLng});
            if (s.radiusM != null) MapKit.setCircleArea(style, s.meetingLat, s.meetingLng, s.radiusM);
            else MapKit.clear(style, MapKit.SRC_AREA);
        } else {
            MapKit.clear(style, MapKit.SRC_AREA);
        }
        Event e = vm.currentEvent();
        List<double[]> path = new ArrayList<>();
        itemNumbers.clear();
        if ((showItinerary || archived) && e != null) {
            int i = 1;
            for (ItineraryItem it : vm.itineraryList()) {
                boolean today = it.start() != null && it.start().atZone(e.zone()).toLocalDate().equals(e.today());
                if (!it.hasLocation() || (!archived && !today)) continue;
                itemNumbers.put(it.id, i);
                points.add(MapKit.point(it.lat, it.lng, it.id, String.valueOf(i++),
                        MapKit.hex(ContextCompat.getColor(requireContext(), R.color.jk_teal_mid)), archived ? it.title : null, 9f));
                path.add(new double[]{it.lat, it.lng});
            }
        }
        MapKit.setFeatures(style, MapKit.SRC_POINTS, points);
        if (navTarget == null) MapKit.setLine(style, MapKit.SRC_ROUTE, archived ? path : null);
        if (me != null) {
            MapKit.setMe(style, me);
            fit.add(me);
        }
        if (archived) fit.addAll(path);
        if (firstFit && !fit.isEmpty()) {
            firstFit = false;
            MapKit.fit(map, fit, Ui.dp(requireContext(), 60), false);
        }
    }

    private void focusMember(String uid) {
        MemberLocation l = vm.locationOf(uid);
        if (l == null || map == null) {
            Ui.toast(requireContext(), R.string.status_detail_never);
            return;
        }
        MapKit.center(map, l.lat, l.lng, 17, true);
    }

    private void contact(MemberStatusAdapter.Row r) {
        boolean urgent = r.status == MemberStatusAdapter.OUTSIDE || r.status == MemberStatusAdapter.OFFLINE;
        if (urgent && r.phone != null) {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + r.phone)));
        } else {
            ((EventHubActivity) requireActivity()).selectTab(EventHubActivity.TAB_CHAT);
        }
    }

    private void remind() {
        FreeTimeSession s = vm.runningFreeTime();
        if (s == null) return;
        b.remindButton.setEnabled(false);
        Api.call(ApiClient.get().remindFreeTime(vm.eventId(), s.id), out -> {
            if (b == null) return;
            b.remindButton.setEnabled(true);
            Ui.toast(requireContext(), getString(R.string.map_remind_sent, out.notReturnedCount));
        }, err -> {
            if (b != null) b.remindButton.setEnabled(true);
            Ui.error(getContext(), err);
        });
    }

    // ---------- navigasi jalan kaki + kompas ----------

    public void navigateToMeeting() {
        if (style == null) {
            pendingMeeting = true;
            return;
        }
        pendingMeeting = false;
        FreeTimeSession s = vm.runningFreeTime();
        if (s != null) {
            startNavigation(s.meetingLat, s.meetingLng, s.meetingName);
            return;
        }
        ItineraryItem it = vm.activeMeetingItem();
        if (it != null) {
            startNavigation(it.lat, it.lng, placeName(it));
            return;
        }
        Ui.toast(requireContext(), R.string.map_no_meeting);
    }

    /** Ke organizer tujuan navigasi (organizer utama atau yang ditunjuk). */
    public void navigateToOrganizer() {
        Event e = vm.currentEvent();
        if (e == null) return;
        navigateToMember(e.navTargetId());
    }

    private static String placeName(ItineraryItem it) {
        return it.placeName != null && !it.placeName.isEmpty() ? it.placeName : it.title;
    }

    // ---------- kembali ke rombongan ----------

    private void bindBackToGroup() {
        if (b == null) return;
        Event e = vm.currentEvent();
        if (e == null || e.isArchived() || navTarget != null) {
            Ui.show(b.backToGroup, false);
            return;
        }
        // titik kumpul: free time dulu, lalu meeting point dari jadwal
        FreeTimeSession s = vm.runningFreeTime();
        ItineraryItem it = s == null ? vm.activeMeetingItem() : null;
        boolean showMeeting = s != null || it != null;
        Ui.show(b.goMeeting, showMeeting);
        if (showMeeting) {
            String name = s != null ? s.meetingName : placeName(it);
            double lat = s != null ? s.meetingLat : it.lat, lng = s != null ? s.meetingLng : it.lng;
            String sub = name;
            if (me != null) sub = getString(R.string.fmt_dot_join, sub, Fmt.distance(requireContext(), Geo.distanceM(me[0], me[1], lat, lng)));
            if (s != null) sub = getString(R.string.fmt_dot_join, sub, getString(R.string.map_nav_meet_at, Fmt.time(requireContext(), s.end(), e.zone())));
            b.goMeetingSub.setText(sub);
        }
        // organizer (bukan saya sendiri)
        String orgId = e.navTargetId();
        boolean showOrg = orgId != null && !orgId.equals(Fs.uid());
        Ui.show(b.goOrganizer, showOrg);
        if (showOrg) {
            String name = UserDirectory.name(orgId, getString(R.string.role_organizer));
            Avatars.bind(b.organizerAvatar, orgId, name);
            MemberLocation l = vm.locationOf(orgId);
            String sub = name;
            if (l == null || !l.isLive()) sub = getString(R.string.fmt_dot_join, name, getString(R.string.map_organizer_no_location));
            else if (me != null) sub = getString(R.string.fmt_dot_join, name, Fmt.distance(requireContext(), Geo.distanceM(me[0], me[1], l.lat, l.lng)));
            b.goOrganizerSub.setText(sub);
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) b.goMeeting.getLayoutParams();
        lp.setMarginEnd(showOrg ? Ui.dp(requireContext(), 8) : 0);
        b.goMeeting.setLayoutParams(lp);
        Ui.show(b.backToGroup, showMeeting || showOrg);
    }

    // ---------- marker & daftar anggota ----------

    /** Klik marker titik kumpul / destinasi itinerary di peta. */
    private void onPointClick(String id) {
        if (MEETING_ID.equals(id)) {
            navigateToMeeting();
            return;
        }
        ItineraryItem it = null;
        for (ItineraryItem x : vm.itineraryList()) if (x.id != null && x.id.equals(id)) it = x;
        if (it == null || !it.hasLocation()) return;
        final ItineraryItem item = it;
        Event e = vm.currentEvent();
        ZoneId zone = e != null ? e.zone() : ZoneId.systemDefault();
        Integer n = itemNumbers.get(id);
        String title = n != null ? getString(R.string.map_item_title, n, item.title) : item.title;
        String time = item.start() == null ? "" : item.end() == null
                ? Fmt.time(requireContext(), item.start(), zone)
                : getString(R.string.fmt_range, Fmt.time(requireContext(), item.start(), zone), Fmt.time(requireContext(), item.end(), zone));
        String msg = placeName(item);
        if (!time.isEmpty()) msg = getString(R.string.fmt_dot_join, time, msg);
        if (me != null) msg = getString(R.string.fmt_dot_join, msg, Fmt.distance(requireContext(), Geo.distanceM(me[0], me[1], item.lat, item.lng)));
        if (item.isMeetingPoint) msg = msg + "\n" + getString(R.string.itin_meeting_point, placeName(item));
        // Rute antar destinasi tidak perlu (rombongan bergerak bersama, jaraknya jauh untuk jalan kaki);
        // navigasi hanya kalau item ini meeting point.
        MaterialAlertDialogBuilder dlg = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setMessage(msg)
                .setNegativeButton(R.string.close, null)
                .setNeutralButton(R.string.map_item_detail, (d, w) -> {
                    PlaceRef p = PlaceRef.of(item.id, placeName(item), item.category, item.lat, item.lng, null);
                    startActivity(PlaceDetailActivity.intent(requireContext(), vm.eventId(), p, null));
                });
        if (item.isMeetingPoint) dlg.setPositiveButton(R.string.map_go_meeting, (d, w) -> startNavigation(item.lat, item.lng, placeName(item)));
        dlg.show();
    }

    /** Organizer: tekan lama nama anggota -> navigasi ke lokasinya (tanpa perlu SOS). */
    private boolean memberMenu(MemberStatusAdapter.Row row) {
        if (!vm.isOrganizer() || vm.isArchived() || row.uid.equals(Fs.uid())) return false;
        String name = UserDirectory.name(row.uid, getString(R.string.someone));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(name)
                .setItems(new String[]{getString(R.string.map_member_navigate, name)}, (d, w) -> navigateToMember(row.uid))
                .show();
        return true;
    }

    public void navigateTo(PlaceRef p) {
        if (style == null) {
            pendingNav = p;
            return;
        }
        pendingNav = null;
        startNavigation(p.lat, p.lng, p.name);
    }

    /** Ke lokasi live anggota (mis. organizer). */
    public void navigateToMember(String uid) {
        MemberLocation l = vm.locationOf(uid);
        if (l == null) {
            Ui.toast(requireContext(), R.string.status_detail_never);
            return;
        }
        startNavigation(l.lat, l.lng, UserDirectory.name(uid, ""));
    }

    private void startNavigation(double lat, double lng, String name) {
        navTarget = new double[]{lat, lng};
        navName = name;
        routePts = null;
        Ui.show(b.navCard, true);
        Ui.show(b.backToGroup, false);
        bindNavCard();
        ((EventHubActivity) requireActivity()).withLocation(() -> LocationHelper.current(requireContext(), loc -> {
            if (b == null || navTarget == null) return;
            if (loc == null) {
                Ui.toast(requireContext(), R.string.err_location_unavailable);
                return;
            }
            setMe(loc);
            Api.call(ApiClient.get().route(me[0], me[1], lat, lng), r -> {
                if (b == null || style == null || navTarget == null) return;
                routePts = Geo.decodePolyline(r.polyline);
                MapKit.setLine(style, MapKit.SRC_ROUTE, routePts);
                List<double[]> fit = new ArrayList<>(routePts);
                fit.add(me);
                MapKit.fit(map, fit, Ui.dp(requireContext(), 70), true);
                bindNavCard();
            }, err -> Ui.error(getContext(), err));
        }));
        startCompass();
    }

    private void bindNavCard() {
        if (b == null || navTarget == null) return;
        b.navTitle.setText(getString(R.string.map_nav_to, navName));
        if (me == null) {
            b.navMeta.setText(R.string.loading);
            return;
        }
        double d = Geo.distanceM(me[0], me[1], navTarget[0], navTarget[1]);
        FreeTimeSession s = vm.runningFreeTime();
        Event e = vm.currentEvent();
        String meta = getString(R.string.place_route_summary, Fmt.distance(requireContext(), d), Fmt.walkMinutes(d));
        if (s != null && e != null && navName != null && navName.equals(s.meetingName)) {
            meta = getString(R.string.fmt_dot_join, meta, getString(R.string.map_nav_meet_at, Fmt.time(requireContext(), s.end(), e.zone())));
        }
        b.navMeta.setText(meta);
        float bearing = (float) Geo.bearing(me[0], me[1], navTarget[0], navTarget[1]);
        b.compassArrow.setRotation(bearing - azimuth);
    }

    private void stopNavigation() {
        navTarget = null;
        routePts = null;
        Ui.show(b.navCard, false);
        stopCompass();
        if (style != null) MapKit.clear(style, MapKit.SRC_ROUTE);
        render();
    }

    @Override
    public void onDestroyView() {
        stopCompass();
        b = null;
        map = null;
        style = null;
        super.onDestroyView();
    }
}
