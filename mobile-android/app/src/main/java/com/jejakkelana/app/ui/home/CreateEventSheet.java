package com.jejakkelana.app.ui.home;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Pair;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.databinding.SheetCreateEventBinding;
import com.jejakkelana.app.notification.Topics;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.util.Fmt;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Buat Event: nama, destinasi, tanggal, zona waktu destinasi (POST /events). */
public class CreateEventSheet extends BottomSheetDialogFragment {

    /** Zona waktu populer untuk trip dari Indonesia; zona HP selalu ada di urutan pertama. */
    private static final String[] COMMON_ZONES = {
            "Asia/Jakarta", "Asia/Makassar", "Asia/Jayapura", "Asia/Singapore", "Asia/Kuala_Lumpur",
            "Asia/Bangkok", "Asia/Ho_Chi_Minh", "Asia/Manila", "Asia/Hong_Kong", "Asia/Shanghai", "Asia/Taipei",
            "Asia/Seoul", "Asia/Tokyo", "Asia/Kolkata", "Asia/Dubai", "Asia/Riyadh", "Europe/Istanbul",
            "Europe/London", "Europe/Paris", "Europe/Amsterdam", "Europe/Rome", "Australia/Perth",
            "Australia/Sydney", "Pacific/Auckland", "America/Los_Angeles", "America/New_York"
    };

    private SheetCreateEventBinding b;
    private LocalDate start;
    private LocalDate end;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = SheetCreateEventBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        Set<String> zones = new LinkedHashSet<>();
        zones.add(ZoneId.systemDefault().getId());
        for (String z : COMMON_ZONES) zones.add(z);
        List<String> list = new ArrayList<>(zones);
        b.timezone.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_list_item_1, list));
        b.timezone.setText(list.get(0), false);
        b.dates.setOnClickListener(v -> pickDates());
        b.datesLayout.setEndIconOnClickListener(v -> pickDates());
        b.submit.setOnClickListener(v -> submit());
    }

    private void pickDates() {
        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setValidator(DateValidatorPointForward.from(System.currentTimeMillis() - 86_400_000L))
                .build();
        MaterialDatePicker<Pair<Long, Long>> picker = MaterialDatePicker.Builder.dateRangePicker()
                .setTitleText(R.string.create_dates)
                .setCalendarConstraints(constraints)
                .build();
        picker.addOnPositiveButtonClickListener(sel -> {
            if (sel == null || sel.first == null || sel.second == null) return;
            start = Instant.ofEpochMilli(sel.first).atZone(ZoneOffset.UTC).toLocalDate();
            end = Instant.ofEpochMilli(sel.second).atZone(ZoneOffset.UTC).toLocalDate();
            b.dates.setText(Fmt.dateRange(requireContext(), start, end));
            b.datesLayout.setError(null);
        });
        picker.show(getChildFragmentManager(), "dates");
    }

    private String text(android.widget.EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }

    private void submit() {
        String name = text(b.name), dest = text(b.destination), tz = b.timezone.getText().toString().trim();
        boolean ok = true;
        if (name.isEmpty()) {
            b.nameLayout.setError(getString(R.string.create_error_name));
            ok = false;
        }
        if (dest.isEmpty()) {
            b.destinationLayout.setError(getString(R.string.create_error_destination));
            ok = false;
        }
        if (start == null || end == null) {
            b.datesLayout.setError(getString(R.string.create_error_dates));
            ok = false;
        }
        if (!ok) return;
        b.submit.setEnabled(false);
        Dto.CreateEventIn body = new Dto.CreateEventIn(name, dest, tz, start.toString(), end.toString());
        Api.call(ApiClient.get().createEvent(body), event -> {
            Topics.subscribe(event.id);
            if (getActivity() != null) {
                startActivity(EventHubActivity.intent(getActivity(), event.id, EventHubActivity.TAB_SCHEDULE));
            }
            dismissAllowingStateLoss();
        }, err -> {
            b.submit.setEnabled(true);
            Ui.error(getContext(), err);
        });
    }
}
