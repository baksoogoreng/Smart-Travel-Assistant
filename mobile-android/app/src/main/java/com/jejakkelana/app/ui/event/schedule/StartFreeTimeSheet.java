package com.jejakkelana.app.ui.event.schedule;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.Chip;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.ItineraryItem;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.databinding.SheetStartFreetimeBinding;
import com.jejakkelana.app.notification.AlarmScheduler;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.LocationHelper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Organizer memulai free time: durasi, meeting point (item itinerary / lokasi saya), radius (F7). */
public class StartFreeTimeSheet extends BottomSheetDialogFragment {

    private static final int[] DURATIONS = {30, 60, 90, 120, 180};
    private static final int[] RADII = {0, 1000, 2000, 5000};
    private static final int MY_LOCATION = -1;

    private SheetStartFreetimeBinding b;
    private EventViewModel vm;
    private final List<ItineraryItem> candidates = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = SheetStartFreetimeBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(EventViewModel.class);
        for (int d : DURATIONS) addChip(b.durations, getString(R.string.ai_time_minutes, d), d, d == 120);
        for (int r : RADII) {
            addChip(b.radius, r == 0 ? getString(R.string.freetime_radius_none) : Fmt.distance(requireContext(), r), r, r == 5000);
        }

        // kandidat meeting point: item itinerary hari ini yang punya lokasi (meeting point dulu)
        Event e = vm.currentEvent();
        Instant now = Instant.now();
        for (ItineraryItem it : vm.itineraryList()) {
            if (!it.hasLocation() || e == null || it.start() == null) continue;
            if (!it.start().atZone(e.zone()).toLocalDate().equals(e.today())) continue;
            if (it.isMeetingPoint) candidates.add(0, it);
            else candidates.add(it);
        }
        int i = 0;
        for (ItineraryItem it : candidates) {
            RadioButton rb = new MaterialRadioButton(requireContext());
            rb.setId(View.generateViewId());
            rb.setTag(i++);
            String label = it.placeName != null ? it.placeName : it.title;
            rb.setText(getString(R.string.freetime_meeting_item, label, Fmt.time(requireContext(), it.start(), e.zone())));
            b.meetingGroup.addView(rb);
        }
        RadioButton mine = new MaterialRadioButton(requireContext());
        mine.setId(View.generateViewId());
        mine.setTag(MY_LOCATION);
        mine.setText(R.string.freetime_meeting_here);
        b.meetingGroup.addView(mine);
        b.meetingGroup.check(((RadioButton) b.meetingGroup.getChildAt(0)).getId());
        b.meetingGroup.setOnCheckedChangeListener((g, id) -> {
            View v = g.findViewById(id);
            Ui.show(b.meetingNameLayout, v != null && (int) v.getTag() == MY_LOCATION);
        });
        Ui.show(b.meetingNameLayout, candidates.isEmpty());
        b.submit.setOnClickListener(v -> submit());
    }

    private void addChip(com.google.android.material.chip.ChipGroup group, String text, int value, boolean checked) {
        Chip c = new Chip(requireContext());
        c.setText(text);
        c.setCheckable(true);
        c.setTag(value);
        group.addView(c);
        if (checked) c.setChecked(true);
    }

    private int checkedValue(com.google.android.material.chip.ChipGroup g, int fallback) {
        View v = g.findViewById(g.getCheckedChipId());
        return v == null ? fallback : (int) v.getTag();
    }

    private void submit() {
        Dto.StartFreeTimeIn body = new Dto.StartFreeTimeIn();
        body.durationMinutes = checkedValue(b.durations, 120);
        int r = checkedValue(b.radius, 0);
        body.radiusM = r == 0 ? null : r;
        View sel = b.meetingGroup.findViewById(b.meetingGroup.getCheckedRadioButtonId());
        int idx = sel == null ? MY_LOCATION : (int) sel.getTag();
        b.submit.setEnabled(false);
        if (idx != MY_LOCATION) {
            body.itineraryItemId = candidates.get(idx).id;
            send(body);
            return;
        }
        String name = b.meetingName.getText() == null ? "" : b.meetingName.getText().toString().trim();
        if (name.isEmpty()) name = getString(R.string.freetime_meeting_default);
        final String meetingName = name;
        ((EventHubActivity) requireActivity()).withLocation(() -> LocationHelper.current(requireContext(), loc -> {
            if (b == null) return;
            if (loc == null) {
                b.submit.setEnabled(true);
                Ui.toast(requireContext(), R.string.err_location_unavailable);
                return;
            }
            body.meetingPoint = new Dto.MeetingPointIn(meetingName, loc.getLatitude(), loc.getLongitude());
            send(body);
        }));
    }

    private void send(Dto.StartFreeTimeIn body) {
        Api.call(ApiClient.get().startFreeTime(vm.eventId(), body), s -> {
            Instant end = Fmt.parseInstant(s.endAt);
            if (end != null && getContext() != null) {
                AlarmScheduler.scheduleFreeTime(requireContext(), vm.eventId(), s.id, end.toEpochMilli());
            }
            dismissAllowingStateLoss();
        }, err -> {
            if (b != null) b.submit.setEnabled(true);
            Ui.error(getContext(), err);
        });
    }

    @Override
    public void onDestroyView() {
        b = null;
        super.onDestroyView();
    }
}
