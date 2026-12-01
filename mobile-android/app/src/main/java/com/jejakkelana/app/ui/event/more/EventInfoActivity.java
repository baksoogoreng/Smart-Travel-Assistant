package com.jejakkelana.app.ui.event.more;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.annotation.DrawableRes;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.firestore.ListenerRegistration;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.ActivityEventInfoBinding;
import com.jejakkelana.app.databinding.ItemMenuRowBinding;
import com.jejakkelana.app.ui.common.PageHeader;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventActions;
import com.jejakkelana.app.util.Fmt;

import java.util.HashMap;
import java.util.Map;

/** Info Event & kode undangan; organizer bisa mengubah nama dan destinasi (Firestore langsung, rules). */
public class EventInfoActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";

    private ActivityEventInfoBinding b;
    private String eventId;
    private Event event;
    private boolean organizer;
    private ListenerRegistration reg;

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
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("destination", dest);
        Fs.event(eventId).update(m)
                .addOnSuccessListener(v -> Ui.toast(this, R.string.info_saved))
                .addOnFailureListener(e -> Ui.toast(this, R.string.err_event_archived));
    }

    @Override
    protected void onDestroy() {
        if (reg != null) reg.remove();
        super.onDestroy();
    }
}
