package com.jejakkelana.app.ui.event.schedule;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.chip.Chip;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.ItineraryItem;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.databinding.ActivityItineraryEditBinding;
import com.jejakkelana.app.ui.common.Category;
import com.jejakkelana.app.ui.common.LocationPickerActivity;
import com.jejakkelana.app.ui.common.PageHeader;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.LocaleUtil;
import com.jejakkelana.app.util.LocationHelper;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tambah/ubah itinerary (hanya organizer, F3). Tulis ke Firestore lalu POST /notify/itinerary
 * supaya server memposting pesan sistem + push (kalau item hari ini).
 */
public class ItineraryEditActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";
    private static final String EXTRA_ITEM = "itemId";
    private static final String EXTRA_DAY = "day";

    private ActivityItineraryEditBinding b;
    private String eventId;
    private String itemId;
    private Event event;
    private ItineraryItem existing;
    private LocalDate date;
    private LocalTime start = LocalTime.of(9, 0);
    private LocalTime end = LocalTime.of(10, 0);
    private Double lat, lng;
    private String placeName;
    private String category = "attraction";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;
    private boolean suppressSearch;

    private final ActivityResultLauncher<Intent> picker =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
                double[] ll = r.getResultCode() == RESULT_OK ? LocationPickerActivity.latLng(r.getData()) : null;
                if (ll == null) return;
                lat = ll[0];
                lng = ll[1];
                placeName = r.getData().getStringExtra(LocationPickerActivity.EXTRA_NAME);
                suppressSearch = true;
                b.place.setText(placeName);
                suppressSearch = false;
                Ui.show(b.suggestions, false);
                showChosenPlace();
            });

    public static Intent intent(Context c, String eventId, @Nullable String itemId, @Nullable LocalDate day) {
        Intent i = new Intent(c, ItineraryEditActivity.class).putExtra(EXTRA_EVENT, eventId).putExtra(EXTRA_ITEM, itemId);
        if (day != null) i.putExtra(EXTRA_DAY, day.toString());
        return i;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivityItineraryEditBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        eventId = getIntent().getStringExtra(EXTRA_EVENT);
        itemId = getIntent().getStringExtra(EXTRA_ITEM);
        String day = getIntent().getStringExtra(EXTRA_DAY);
        if (day != null) date = LocalDate.parse(day);
        PageHeader.bind(this, b.header, getString(itemId == null ? R.string.itin_add_title : R.string.itin_edit_title), null);
        Ui.padBottomForNavBar(b.content);

        for (String c : ItineraryItem.CATEGORIES) {
            Chip chip = new Chip(this);
            chip.setText(Category.label(c));
            chip.setChipIconResource(Category.icon(c));
            chip.setChipIconVisible(true);
            chip.setCheckable(true);
            chip.setTag(c);
            chip.setOnClickListener(v -> category = (String) v.getTag());
            b.categories.addView(chip);
        }
        b.date.setOnClickListener(v -> pickDate());
        b.start.setOnClickListener(v -> pickTime(true));
        b.end.setOnClickListener(v -> pickTime(false));
        b.placeLayout.setEndIconOnClickListener(v -> useMyLocation());
        b.pickOnMap.setOnClickListener(v -> {
            String typed = b.place.getText() == null ? "" : b.place.getText().toString().trim();
            picker.launch(LocationPickerActivity.intent(this, getString(R.string.itin_place), lat, lng,
                    typed.isEmpty() ? null : typed));
        });
        b.place.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int c, int d) {
                if (suppressSearch) return;
                lat = null;
                lng = null;
                Ui.show(b.placeChosen, false);
                scheduleSearch(s.toString().trim());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        b.save.setOnClickListener(v -> save());
        b.delete.setOnClickListener(v -> confirmDelete());

        Fs.event(eventId).get().addOnSuccessListener(s -> {
            event = s.toObject(Event.class);
            if (event == null) {
                finish();
                return;
            }
            if (date == null) date = event.isOngoing() ? event.today() : event.startDate();
            if (itemId != null) loadItem();
            else bind();
        });
    }

    private void loadItem() {
        Fs.itinerary(eventId).document(itemId).get().addOnSuccessListener(s -> {
            existing = s.toObject(ItineraryItem.class);
            if (existing == null) {
                finish();
                return;
            }
            ZonedDateTime st = existing.start().atZone(event.zone());
            date = st.toLocalDate();
            start = st.toLocalTime();
            end = existing.end() != null ? existing.end().atZone(event.zone()).toLocalTime() : start.plusHours(1);
            lat = existing.lat;
            lng = existing.lng;
            placeName = existing.placeName;
            if (existing.category != null) category = existing.category;
            suppressSearch = true;
            b.title.setText(existing.title);
            b.place.setText(existing.placeName);
            b.notes.setText(existing.notes);
            b.tags.setText(existing.tags == null ? "" : String.join(", ", existing.tags));
            b.meetingSwitch.setChecked(existing.isMeetingPoint);
            suppressSearch = false;
            Ui.show(b.delete, true);
            bind();
        });
    }

    private boolean dateOutOfRange() {
        return date.isBefore(event.startDate()) || date.isAfter(event.endDate());
    }

    private void bind() {
        b.date.setText(Fmt.dateWithDay(this, date));
        // item lama yang tanggalnya di luar Event (setelah tanggal Event diubah): pindahkan atau hapus
        b.dateLayout.setError(dateOutOfRange() ? getString(R.string.itin_error_out_of_range) : null);
        b.start.setText(Fmt.time(this, date.atTime(start).atZone(event.zone()).toInstant(), event.zone()));
        b.end.setText(Fmt.time(this, date.atTime(end).atZone(event.zone()).toInstant(), event.zone()));
        for (int i = 0; i < b.categories.getChildCount(); i++) {
            View v = b.categories.getChildAt(i);
            ((Chip) v).setChecked(category.equals(v.getTag()));
        }
        showChosenPlace();
    }

    private void showChosenPlace() {
        boolean has = lat != null && lng != null;
        Ui.show(b.placeChosen, has);
        if (has) b.placeChosen.setText(getString(R.string.itin_place_chosen, placeName != null ? placeName : ""));
    }

    private void pickDate() {
        long min = event.startDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        long max = event.endDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        MaterialDatePicker<Long> p = MaterialDatePicker.Builder.datePicker()
                .setSelection(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                .setCalendarConstraints(new CalendarConstraints.Builder().setStart(min).setEnd(max).setOpenAt(min).build())
                .build();
        p.addOnPositiveButtonClickListener(sel -> {
            LocalDate d = Instant.ofEpochMilli(sel).atZone(ZoneOffset.UTC).toLocalDate();
            if (d.isBefore(event.startDate()) || d.isAfter(event.endDate())) {
                Ui.toast(this, R.string.itin_error_date);
                return;
            }
            date = d;
            bind();
        });
        p.show(getSupportFragmentManager(), "date");
    }

    private void pickTime(boolean isStart) {
        LocalTime t = isStart ? start : end;
        MaterialTimePicker p = new MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(t.getHour())
                .setMinute(t.getMinute())
                .setTitleText(isStart ? R.string.itin_start : R.string.itin_end)
                .build();
        p.addOnPositiveButtonClickListener(v -> {
            LocalTime picked = LocalTime.of(p.getHour(), p.getMinute());
            if (isStart) {
                long dur = java.time.Duration.between(start, end).toMinutes();
                start = picked;
                end = picked.plusMinutes(Math.max(30, dur));
            } else {
                end = picked;
            }
            bind();
        });
        p.show(getSupportFragmentManager(), "time");
    }

    // ---------- cari lokasi (Nominatim lewat API, debounce 600 ms) ----------

    private void scheduleSearch(String q) {
        if (pendingSearch != null) handler.removeCallbacks(pendingSearch);
        if (q.length() < 3) {
            Ui.show(b.suggestions, false);
            return;
        }
        pendingSearch = () -> Api.call(ApiClient.get().geocodeSearch(q, LocaleUtil.apiLang(this), 5), this::showSuggestions, null);
        handler.postDelayed(pendingSearch, 600);
    }

    private void showSuggestions(List<Dto.GeocodeResult> list) {
        b.suggestions.removeAllViews();
        if (list == null || list.isEmpty()) {
            Ui.show(b.suggestions, false);
            return;
        }
        for (Dto.GeocodeResult r : list) {
            TextView tv = (TextView) LayoutInflater.from(this).inflate(R.layout.item_suggestion, b.suggestions, false);
            tv.setText(r.displayName != null ? r.displayName : r.name);
            tv.setOnClickListener(v -> {
                lat = r.lat;
                lng = r.lng;
                placeName = r.name;
                suppressSearch = true;
                b.place.setText(r.name);
                suppressSearch = false;
                Ui.show(b.suggestions, false);
                showChosenPlace();
                Ui.hideKeyboard(this);
            });
            b.suggestions.addView(tv);
        }
        Ui.show(b.suggestions, true);
    }

    private void useMyLocation() {
        LocationHelper.current(this, loc -> {
            if (loc == null) {
                Ui.toast(this, R.string.err_location_unavailable);
                return;
            }
            lat = loc.getLatitude();
            lng = loc.getLongitude();
            String typed = b.place.getText() == null ? "" : b.place.getText().toString().trim();
            placeName = typed.isEmpty() ? getString(R.string.freetime_meeting_here) : typed;
            showChosenPlace();
            Api.call(ApiClient.get().geocodeReverse(lat, lng, LocaleUtil.apiLang(this)), r -> {
                if (r != null && typed.isEmpty()) {
                    placeName = r.road != null ? r.road : (r.suburb != null ? r.suburb : r.city);
                    suppressSearch = true;
                    b.place.setText(placeName);
                    suppressSearch = false;
                    showChosenPlace();
                }
            }, null);
        });
    }

    // ---------- simpan / hapus ----------

    private void save() {
        String title = b.title.getText() == null ? "" : b.title.getText().toString().trim();
        b.titleLayout.setError(null);
        b.endLayout.setError(null);
        if (title.isEmpty()) {
            b.titleLayout.setError(getString(R.string.itin_error_title));
            return;
        }
        if (!end.isAfter(start)) {
            b.endLayout.setError(getString(R.string.itin_error_time));
            return;
        }
        if (dateOutOfRange()) {
            b.dateLayout.setError(getString(R.string.itin_error_out_of_range));
            Ui.toast(this, R.string.itin_error_out_of_range);
            return;
        }
        String typedPlace = b.place.getText() == null ? "" : b.place.getText().toString().trim();
        if (lat == null && !typedPlace.isEmpty()) placeName = typedPlace; // nama tanpa koordinat tetap disimpan

        Map<String, Object> m = new HashMap<>();
        m.put("title", title);
        m.put("startTime", ts(date.atTime(start)));
        m.put("endTime", ts(date.atTime(end)));
        m.put("lat", lat);
        m.put("lng", lng);
        m.put("placeName", placeName == null || placeName.isEmpty() ? null : placeName);
        m.put("notes", b.notes.getText() == null ? null : b.notes.getText().toString().trim());
        m.put("isMeetingPoint", b.meetingSwitch.isChecked());
        m.put("category", category);
        m.put("tags", parseTags());
        m.put("updatedAt", FieldValue.serverTimestamp());

        DocumentReference ref = itemId == null ? Fs.itinerary(eventId).document() : Fs.itinerary(eventId).document(itemId);
        if (itemId == null) m.put("createdAt", FieldValue.serverTimestamp());
        String change = itemId == null ? "created" : "updated";
        b.save.setEnabled(false);
        (itemId == null ? ref.set(m) : ref.update(m)).addOnSuccessListener(v -> {
            Api.call(ApiClient.get().notifyItinerary(new Dto.NotifyItineraryIn(eventId, ref.getId(), change, null, null)), null, null);
            finish();
        }).addOnFailureListener(e -> {
            b.save.setEnabled(true);
            Ui.toast(this, R.string.err_event_archived);
        });
    }

    private Timestamp ts(java.time.LocalDateTime ldt) {
        return new Timestamp(Date.from(ldt.atZone(event.zone()).toInstant()));
    }

    private List<String> parseTags() {
        List<String> out = new ArrayList<>();
        String raw = b.tags.getText() == null ? "" : b.tags.getText().toString();
        for (String t : raw.split(",")) {
            String s = t.trim();
            if (!s.isEmpty() && out.size() < 3) out.add(s);
        }
        return out;
    }

    private void confirmDelete() {
        if (existing == null) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.itin_delete)
                .setMessage(getString(R.string.itin_delete_confirm, existing.title))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    String startIso = existing.start() == null ? null : existing.start().toString();
                    Fs.itinerary(eventId).document(itemId).delete().addOnSuccessListener(v -> {
                        Api.call(ApiClient.get().notifyItinerary(new Dto.NotifyItineraryIn(eventId, itemId, "deleted",
                                existing.title, startIso)), null, null);
                        finish();
                    });
                })
                .show();
    }
}
