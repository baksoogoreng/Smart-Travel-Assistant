package com.jejakkelana.app.ui.event.more;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.annotation.DrawableRes;
import androidx.appcompat.app.AppCompatActivity;

import androidx.core.util.Pair;

import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.ItineraryItem;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.ActivityEventInfoBinding;
import com.jejakkelana.app.databinding.ItemMenuRowBinding;
import com.jejakkelana.app.ui.common.PageHeader;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventActions;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.util.Fmt;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

/**
 * Info Event & kode undangan. Organizer bisa mengubah nama & destinasi (Firestore langsung, rules)
 * serta tanggal Event (PUT /events/{id}/dates). Item itinerary yang jadi di luar tanggal baru
 * ditandai merah di tab Jadwal dan harus dihapus.
 */
public class EventInfoActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";

    private ActivityEventInfoBinding b;
    private String eventId;
    private Event event;
    private boolean organizer;
    private ListenerRegistration reg;
    /** Tanggal di form (belum tentu tersimpan). */
    private LocalDate start, end;

    public static Intent intent(Context c, String eventId) {
        return new Intent(c, EventInfoActivity.class).putExtra(EXTRA_EVENT, eventId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivityEventInfoBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        eventId = getIntent().getStringExtra(EXTRA_EVENT);
        PageHeader.bind(this, b.header, getString(R.string.more_info), null);
        Ui.padBottomForNavBar(b.content);
        b.copy.setOnClickListener(v -> EventActions.copyCode(this, event));
        b.share.setOnClickListener(v -> EventActions.shareInvite(this, event));
        b.save.setOnClickListener(v -> save());
        b.dates.setOnClickListener(v -> pickDates());
        b.datesLayout.setEndIconOnClickListener(v -> pickDates());

        Fs.members(eventId).document(Fs.uid()).get().addOnSuccessListener(s -> {
            Member m = s.toObject(Member.class);
            organizer = m != null && m.isOrganizer();
            bind();
        });
        reg = Fs.event(eventId).addSnapshotListener((s, e) -> {
            if (s == null || !s.exists()) return;
            boolean first = event == null;
            event = s.toObject(Event.class);
            bind();
            if (first && event != null) {
                b.name.setText(event.name);
                b.destination.setText(event.destination);
                start = event.startDate();
                end = event.endDate();
                bindDates();
            }
        });
    }

    private void bind() {
        if (event == null) return;
        PageHeader.setSubtitle(b.header, event.name);
        boolean archived = event.isArchived();
        b.code.setText(event.inviteCode);
        b.link.setText(EventActions.inviteLink(event.inviteCode));
        Ui.show(b.codeCard, !archived);
        Ui.show(b.editBox, organizer && !archived);

        b.details.removeAllViews();
        detail(R.drawable.ic_pin, R.string.create_destination, event.destination);
        detail(R.drawable.ic_calendar, R.string.info_dates, Fmt.dateRange(this, event.startDate(), event.endDate()));
        detail(R.drawable.ic_clock, R.string.create_timezone, event.timezone);
        detail(R.drawable.ic_flag, R.string.info_status, getString(Event.ARCHIVED.equals(event.status()) ? R.string.status_archived
                : Event.ONGOING.equals(event.status()) ? R.string.status_ongoing : R.string.status_upcoming));
        detail(R.drawable.ic_person, R.string.role_organizer, UserDirectory.name(event.organizerId, "–"));
    }

    private void bindDates() {
        if (start != null && end != null) b.dates.setText(Fmt.dateRange(this, start, end));
        b.datesHint.setText(event != null && event.isOngoing() ? R.string.info_dates_hint_ongoing : R.string.info_dates_hint);
    }

    private void pickDates() {
        if (event == null) return;
        LocalDate today = event.today();
        // Event berjalan: tanggal mulai terkunci, tanggal selesai minimal hari ini
        LocalDate min = event.isOngoing() ? event.startDate() : today;
        CalendarConstraints c = new CalendarConstraints.Builder()
                .setValidator(DateValidatorPointForward.from(utcMillis(min)))
                .setOpenAt(utcMillis(start))
                .build();
        MaterialDatePicker<Pair<Long, Long>> p = MaterialDatePicker.Builder.dateRangePicker()
                .setTitleText(R.string.create_dates)
                .setSelection(new Pair<>(utcMillis(start), utcMillis(end)))
                .setCalendarConstraints(c)
                .build();
        p.addOnPositiveButtonClickListener(sel -> {
            if (sel == null || sel.first == null || sel.second == null) return;
            LocalDate s = Instant.ofEpochMilli(sel.first).atZone(ZoneOffset.UTC).toLocalDate();
            LocalDate e = Instant.ofEpochMilli(sel.second).atZone(ZoneOffset.UTC).toLocalDate();
            b.datesLayout.setError(null);
            if (event.isOngoing() && !s.equals(event.startDate())) {
                b.datesLayout.setError(getString(R.string.info_dates_start_locked));
                s = event.startDate();
            }
            if (e.isBefore(today)) {
                b.datesLayout.setError(getString(R.string.info_dates_end_past));
                return;
            }
            start = s;
            end = e.isBefore(s) ? s : e;
            bindDates();
        });
        p.show(getSupportFragmentManager(), "dates");
    }

    private static long utcMillis(LocalDate d) {
        return d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    private boolean datesChanged() {
        return event != null && start != null && end != null
                && (!start.equals(event.startDate()) || !end.equals(event.endDate()));
    }

    private void detail(@DrawableRes int icon, int label, String value) {
        ItemMenuRowBinding r = ItemMenuRowBinding.inflate(getLayoutInflater(), b.details, false);
        r.icon.setImageResource(icon);
        r.title.setText(value);
        r.subtitle.setText(label);
        Ui.show(r.chevron, false);
        b.details.addView(r.getRoot());
    }

    private void save() {
        String name = b.name.getText() == null ? "" : b.name.getText().toString().trim();
        String dest = b.destination.getText() == null ? "" : b.destination.getText().toString().trim();
        if (name.isEmpty()) {
            b.nameLayout.setError(getString(R.string.create_error_name));
            return;
        }
        if (dest.isEmpty()) {
            b.destinationLayout.setError(getString(R.string.create_error_destination));
            return;
        }
        b.save.setEnabled(false);
        boolean infoChanged = !name.equals(event.name) || !dest.equals(event.destination);
        Runnable afterInfo = () -> {
            if (datesChanged()) {
                confirmDates();
            } else {
                b.save.setEnabled(true);
                Ui.toast(this, R.string.info_saved);
            }
        };
        if (!infoChanged) {
            afterInfo.run();
            return;
        }
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("destination", dest);
        Fs.event(eventId).update(m)
                .addOnSuccessListener(v -> afterInfo.run())
                .addOnFailureListener(e -> {
                    b.save.setEnabled(true);
                    Ui.toast(this, R.string.err_event_archived);
                });
    }

    /** Hitung item itinerary yang akan di luar tanggal baru, minta konfirmasi, lalu simpan lewat API. */
    private void confirmDates() {
        Fs.itinerary(eventId).get().addOnCompleteListener(t -> {
            int outside = 0;
            if (t.isSuccessful() && t.getResult() != null) {
                for (DocumentSnapshot d : t.getResult().getDocuments()) {
                    ItineraryItem it = d.toObject(ItineraryItem.class);
                    if (it == null || it.start() == null) continue;
                    LocalDate day = it.start().atZone(event.zone()).toLocalDate();
                    if (day.isBefore(start) || day.isAfter(end)) outside++;
                }
            }
            if (outside == 0) {
                sendDates();
                return;
            }
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.info_dates_confirm_title)
                    .setMessage(getResources().getQuantityString(R.plurals.info_dates_confirm, outside, outside))
                    .setNegativeButton(R.string.cancel, (d, w) -> b.save.setEnabled(true))
                    .setOnCancelListener(d -> b.save.setEnabled(true))
                    .setPositiveButton(R.string.info_dates_confirm_ok, (d, w) -> sendDates())
                    .show();
        });
    }

    private void sendDates() {
        Api.call(ApiClient.get().changeDates(eventId, new Dto.ChangeDatesIn(start.toString(), end.toString())), out -> {
            b.save.setEnabled(true);
            if (out != null && out.outOfRangeItems > 0) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.info_dates_saved)
                        .setMessage(getResources().getQuantityString(R.plurals.info_dates_cleanup, out.outOfRangeItems, out.outOfRangeItems))
                        .setNegativeButton(R.string.close, null)
                        .setPositiveButton(R.string.info_dates_open_schedule, (d, w) -> {
                            startActivity(EventHubActivity.intent(this, eventId, EventHubActivity.TAB_SCHEDULE)
                                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                            finish();
                        })
                        .show();
            } else {
                Ui.toast(this, R.string.info_dates_saved);
            }
        }, err -> {
            b.save.setEnabled(true);
            Ui.error(this, err);
        });
    }

    @Override
    protected void onDestroy() {
        if (reg != null) reg.remove();
        super.onDestroy();
    }
}
