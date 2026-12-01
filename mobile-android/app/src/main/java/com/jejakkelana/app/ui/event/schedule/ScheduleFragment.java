package com.jejakkelana.app.ui.event.schedule;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.jejakkelana.app.data.model.ItineraryItem;
import com.jejakkelana.app.data.model.Message;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.repository.EventWrites;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.FragmentScheduleBinding;
import com.jejakkelana.app.databinding.ItemDayTabBinding;
import com.jejakkelana.app.databinding.ViewFreetimeBannerBinding;
import com.jejakkelana.app.databinding.ViewHeaderChipsBinding;
import com.jejakkelana.app.notification.AlarmScheduler;
import com.jejakkelana.app.service.LocationShareService;
import com.jejakkelana.app.ui.common.MapKit;
import com.jejakkelana.app.ui.common.MapLifecycle;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventHeader;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.ui.event.more.members.MembersActivity;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.Geo;
import com.jejakkelana.app.util.LocationHelper;

import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;
import org.maplibre.geojson.Feature;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Tab Jadwal (F3, F7): itinerary per hari, peta rute, pesan organizer, free time & check-in. */
public class ScheduleFragment extends Fragment {

    private FragmentScheduleBinding b;
    private ViewHeaderChipsBinding chips;
    private ViewFreetimeBannerBinding banner;
    private EventViewModel vm;
    private ItineraryAdapter adapter;
    private LocalDate selectedDay;
    private MapLibreMap map;
    private Style style;
    private List<ItineraryItem> dayItems = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentScheduleBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(EventViewModel.class);
        if (requireActivity() instanceof com.jejakkelana.app.ui.event.EventHubActivity) {
            ((com.jejakkelana.app.ui.event.EventHubActivity) requireActivity()).bindWheelScroll(b.scroll);
        }
        EventHeader.setup(this, b.header);
        EventHeader.addSos(this, b.header, vm);
        b.header.headerBush.setVisibility(View.VISIBLE);
        chips = ViewHeaderChipsBinding.inflate(getLayoutInflater(), b.header.extra, false);
        b.header.extra.addView(chips.getRoot());
        banner = EventHeader.addFreeTimeBanner(this, b.header);
        chips.shareChip.setOnClickListener(v -> {
            boolean on = !Prefs.isSharing(requireContext(), vm.eventId());
            ((EventHubActivity) requireActivity()).toggleSharing(on);
            b.getRoot().postDelayed(this::bindChips, 400);
        });
        chips.membersChip.setOnClickListener(v -> startActivity(MembersActivity.intent(requireContext(), vm.eventId())));

        adapter = new ItineraryAdapter(this::onItem);
        b.items.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.items.setAdapter(adapter);
        b.addItem.setOnClickListener(v -> startActivity(ItineraryEditActivity.intent(requireContext(), vm.eventId(), null, selectedDay)));
        b.seeMap.setOnClickListener(v -> ((EventHubActivity) requireActivity()).selectTab(EventHubActivity.TAB_MAP));
        b.freeTimeButton.setOnClickListener(v -> onFreeTimeButton());
        b.checkinBar.setOnClickListener(v -> startActivity(MembersActivity.intent(requireContext(), vm.eventId())));
        b.checkinMe.setOnClickListener(v -> manualCheckin());
        b.organizerNote.setOnClickListener(v -> ((EventHubActivity) requireActivity()).selectTab(EventHubActivity.TAB_CHAT));

        MapLifecycle.attach(getViewLifecycleOwner(), b.map, state);
        MapKit.load(b.map, false, (m, s) -> {
            map = m;
            style = s;
            drawDayMap();
        });

        vm.event().observe(getViewLifecycleOwner(), this::bindEvent);
        vm.me().observe(getViewLifecycleOwner(), m -> bindRole());
        vm.members().observe(getViewLifecycleOwner(), m -> {
            bindChips();
            bindCheckins();
        });
        vm.itinerary().observe(getViewLifecycleOwner(), l -> bindDay());
        vm.freeTime().observe(getViewLifecycleOwner(), s -> {
            bindFreeTime();
            bindCheckins();
        });
        vm.checkins().observe(getViewLifecycleOwner(), c -> bindCheckins());
        vm.pinned().observe(getViewLifecycleOwner(), this::bindPinned);
        vm.clock().observe(getViewLifecycleOwner(), t -> EventHeader.bindBanner(banner, vm.currentEvent(), vm.freeTime().getValue()));
        UserDirectory.version().observe(getViewLifecycleOwner(), v -> bindPinned(vm.pinned().getValue()));
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) bindChips();
    }

    private void bindEvent(@Nullable Event e) {
        if (e == null || b == null) return;
        b.header.title.setText(e.name);
        b.header.subtitle.setText(getString(R.string.fmt_dot_join, e.destination, Fmt.dateRange(requireContext(), e.startDate(), e.endDate())));
        ZoneId z = e.zone();
        String offset = "GMT" + z.getRules().getOffset(Instant.now()).getId().replace("Z", "+0");
        b.scheduleSub.setText(getString(R.string.schedule_sub, e.dayCount(), z.getId(), offset));
        if (selectedDay == null || selectedDay.isBefore(e.startDate()) || selectedDay.isAfter(e.endDate())) {
            LocalDate today = e.today();
            selectedDay = today.isBefore(e.startDate()) || today.isAfter(e.endDate()) ? e.startDate() : today;
        }
        buildDayTabs(e);
        bindDay();
        bindRole();
        bindChips();
        bindFreeTime();
        View sos = b.header.actions.findViewById(R.id.sosPill);
        if (sos != null) Ui.show(sos, !e.isArchived());
        Ui.show(chips.getRoot(), !e.isArchived());
    }

    private void buildDayTabs(Event e) {
        b.days.removeAllViews();
        for (LocalDate d = e.startDate(); !d.isAfter(e.endDate()); d = d.plusDays(1)) {
            final LocalDate day = d;
            ItemDayTabBinding tab = ItemDayTabBinding.inflate(getLayoutInflater(), b.days, false);
            tab.day.setText(getString(R.string.schedule_day, e.dayIndex(d)));
            String dow = d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Fmt.locale(requireContext()));
            tab.date.setText(getString(R.string.fmt_comma_join, dow, String.valueOf(d.getDayOfMonth())));
            boolean sel = d.equals(selectedDay);
            tab.getRoot().setSelected(sel);
            tab.getRoot().setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(requireContext(),
                    sel ? R.color.jk_primary : R.color.jk_surface)));
            tab.getRoot().setOnClickListener(v -> {
                selectedDay = day;
                buildDayTabs(e);
                bindDay();
            });
            b.days.addView(tab.getRoot());
        }
    }

    private void bindRole() {
        if (b == null) return;
        boolean org = vm.isOrganizer() && !vm.isArchived();
        Ui.show(b.addItem, org);
        bindFreeTime();
        bindDay();
    }

    private void bindChips() {
        if (b == null || chips == null) return;
        boolean sharing = Prefs.isSharing(requireContext(), vm.eventId());
        chips.shareChip.setText(sharing ? R.string.share_location_on : R.string.share_location_off);
        chips.shareChip.setCompoundDrawablesRelativeWithIntrinsicBounds(sharing ? R.drawable.bg_dot_live : R.drawable.bg_dot_off, 0, 0, 0);
        int n = vm.members().getValue() == null ? 0 : vm.members().getValue().size();
        chips.membersChip.setText(getResources().getQuantityString(R.plurals.members_count, n, n));
    }

    private void bindDay() {
        Event e = vm.currentEvent();
        if (b == null || e == null || selectedDay == null) return;
        dayItems = new ArrayList<>();
        for (ItineraryItem it : vm.itineraryList()) {
            if (it.start() != null && it.start().atZone(e.zone()).toLocalDate().equals(selectedDay)) dayItems.add(it);
        }
        adapter.submit(dayItems, e.zone());
        Ui.show(b.emptyDay, dayItems.isEmpty());
        b.emptyDay.setText(vm.isOrganizer() && !e.isArchived() ? R.string.schedule_empty_day_organizer : R.string.schedule_empty_day);
        drawDayMap();
    }

    /** Peta rute bernomor untuk hari terpilih + estimasi jarak jalan kaki (garis lurus antar titik). */
    private void drawDayMap() {
        if (style == null || b == null) return;
        List<double[]> pts = new ArrayList<>();
        List<Feature> features = new ArrayList<>();
        Instant now = Instant.now();
        int i = 1;
        for (ItineraryItem it : dayItems) {
            if (it.hasLocation()) {
                pts.add(new double[]{it.lat, it.lng});
                int color = ContextCompat.getColor(requireContext(),
                        it.isNow(now) ? R.color.jk_primary : it.isDone(now) ? R.color.jk_lime_dark : R.color.jk_teal_mid);
                features.add(MapKit.point(it.lat, it.lng, it.id, String.valueOf(i), MapKit.hex(color), null, null));
            }
            i++;
        }
        MapKit.setFeatures(style, MapKit.SRC_POINTS, features);
        MapKit.setLine(style, MapKit.SRC_ROUTE, pts);
        if (!pts.isEmpty()) MapKit.fit(map, pts, Ui.dp(requireContext(), 28), false);
        b.dayRouteSummary.setText(pts.isEmpty() ? getString(R.string.schedule_day_route_none)
                : getString(R.string.schedule_day_route, pts.size(), Fmt.distance(requireContext(), Geo.pathLength(pts))));
    }

    private void bindPinned(@Nullable Message m) {
        if (b == null) return;
        boolean show = m != null && !vm.isArchived();
        Ui.show(b.organizerNote, show);
        if (!show) return;
        String body = m.text != null ? m.text : m.transcript != null ? m.transcript : getString(R.string.notif_announcement_voice, UserDirectory.name(m.senderId, ""));
        b.organizerNoteText.setText(getString(R.string.schedule_organizer_note, body));
    }

    private void bindFreeTime() {
        if (b == null) return;
        Event e = vm.currentEvent();
        FreeTimeSession s = vm.runningFreeTime();
        EventHeader.bindBanner(banner, e, vm.freeTime().getValue());
        boolean org = vm.isOrganizer() && e != null && e.isOngoing();
        Ui.show(b.freeTimeButton, org);
        b.freeTimeButton.setText(s != null ? R.string.freetime_end : R.string.freetime_start);
    }

    private void bindCheckins() {
        if (b == null) return;
        FreeTimeSession s = vm.runningFreeTime();
        Ui.show(b.checkinBar, s != null);
        boolean isMember = !vm.isOrganizer();
        boolean returned = vm.hasReturned(Fs.uid());
        Ui.show(b.checkinMe, s != null && isMember);
        if (s == null) return;
        int total = vm.travelers().size();
        int back = 0;
        for (com.jejakkelana.app.data.model.Member m : vm.travelers()) if (vm.hasReturned(m.uid)) back++;
        b.checkinText.setText(getString(R.string.checkin_bar, back, total));
        b.checkinMe.setEnabled(!returned);
        b.checkinMe.setText(returned ? R.string.checkin_done : R.string.checkin_manual);
    }

    private void onItem(ItineraryItem it) {
        if (vm.isOrganizer() && !vm.isArchived()) {
            startActivity(ItineraryEditActivity.intent(requireContext(), vm.eventId(), it.id, null));
        } else if (it.hasLocation()) {
            com.jejakkelana.app.ui.event.explore.PlaceRef p = com.jejakkelana.app.ui.event.explore.PlaceRef.of(
                    it.id, it.placeName != null ? it.placeName : it.title, it.category, it.lat, it.lng, null);
            startActivity(com.jejakkelana.app.ui.event.explore.PlaceDetailActivity.intent(requireContext(), vm.eventId(), p, null));
        }
    }

    private void onFreeTimeButton() {
        FreeTimeSession s = vm.runningFreeTime();
        if (s == null) {
            new StartFreeTimeSheet().show(getChildFragmentManager(), "freetime");
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.freetime_end_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.freetime_end, (d, w) ->
                        Api.call(ApiClient.get().endFreeTime(vm.eventId(), s.id), out -> {
                            AlarmScheduler.cancelFreeTime(requireContext(), vm.eventId(), s.id);
                            if (out != null && out.returnedCount != null && out.memberCount != null) {
                                Ui.toast(requireContext(), getString(R.string.freetime_ended_result, out.returnedCount, out.memberCount));
                            }
                        }, err -> Ui.error(requireContext(), err)))
                .show();
    }

    /** Check-in manual (cadangan kalau GPS tidak akurat). */
    private void manualCheckin() {
        FreeTimeSession s = vm.runningFreeTime();
        if (s == null) return;
        String me = UserDirectory.name(Fs.uid(), getString(R.string.someone));
        ((EventHubActivity) requireActivity()).withLocation(() -> LocationHelper.current(requireContext(), loc -> {
            if (b == null) return;
            if (loc != null) {
                double d = Geo.distanceM(loc.getLatitude(), loc.getLongitude(), s.meetingLat, s.meetingLng);
                if (d > LocationShareService.CHECKIN_RADIUS_M * 4) {
                    new MaterialAlertDialogBuilder(requireContext())
                            .setMessage(getString(R.string.checkin_far, Fmt.distance(requireContext(), d)))
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.checkin_manual, (dd, w) -> EventWrites.checkIn(vm.eventId(), s.id, "manual", me))
                            .show();
                    return;
                }
            }
            EventWrites.checkIn(vm.eventId(), s.id, "manual", me);
        }));
    }

    @Override
    public void onDestroyView() {
        b = null;
        map = null;
        style = null;
        super.onDestroyView();
    }

    @SuppressWarnings("unused")
    private static String upper(String s) {
        return s.toUpperCase(Locale.ROOT);
    }

    @SuppressWarnings("unused")
    private void unused(TextView t) {
    }
}
