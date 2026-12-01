package com.jejakkelana.app.ui.event.more.members;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.ActivityMembersBinding;
import com.jejakkelana.app.ui.common.PageHeader;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventActions;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.ui.event.map.MemberStatus;
import com.jejakkelana.app.ui.event.map.MemberStatusAdapter;

import java.util.ArrayList;
import java.util.List;

/** Anggota & status check-in (F7). Organizer bisa mengeluarkan anggota. */
public class MembersActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";

    private ActivityMembersBinding b;
    private EventViewModel vm;
    private MemberStatusAdapter adapter;

    public static Intent intent(Context c, String eventId) {
        return new Intent(c, MembersActivity.class).putExtra(EXTRA_EVENT, eventId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivityMembersBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        String eventId = getIntent().getStringExtra(EXTRA_EVENT);
        PageHeader.bind(this, b.header, getString(R.string.more_members), null);
        Ui.padBottomForNavBar(b.list);

        vm = new ViewModelProvider(this).get(EventViewModel.class);
        vm.start(eventId);
        adapter = new MemberStatusAdapter(new MemberStatusAdapter.Listener() {
            @Override
            public void onRow(MemberStatusAdapter.Row row) {
                actions(row);
            }

            @Override
            public void onAction(MemberStatusAdapter.Row row) {
                actions(row);
            }
        });
        b.list.setLayoutManager(new LinearLayoutManager(this));
        b.list.setAdapter(adapter);

        vm.members().observe(this, l -> render());
        vm.locations().observe(this, l -> render());
        vm.checkins().observe(this, l -> render());
        vm.freeTime().observe(this, l -> render());
        vm.me().observe(this, l -> render());
        UserDirectory.version().observe(this, v -> render());
        vm.event().observe(this, e -> {
            if (e != null) PageHeader.setSubtitle(b.header, e.name);
        });
    }

    private void render() {
        List<MemberStatusAdapter.Row> rows = MemberStatus.build(this, vm);
        adapter.submit(rows);
        FreeTimeSession s = vm.runningFreeTime();
        Ui.show(b.summary, s != null);
        if (s != null) {
            int back = 0;
            List<Member> travelers = vm.travelers();
            for (Member m : travelers) if (vm.hasReturned(m.uid)) back++;
            b.summary.setText(getString(R.string.checkin_bar, back, travelers.size()));
        }
    }

    private void actions(MemberStatusAdapter.Row row) {
        String name = UserDirectory.name(row.uid, getString(R.string.someone));
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (row.phone != null && !row.uid.equals(Fs.uid())) {
            labels.add(getString(R.string.members_call_name, name));
            actions.add(() -> startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + row.phone))));
        }
        if (vm.locationOf(row.uid) != null) {
            labels.add(getString(R.string.members_see_map));
            actions.add(() -> startActivity(EventHubActivity.intent(this, vm.eventId(), EventHubActivity.TAB_MAP)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)));
        }
        Event e = vm.currentEvent();
        if (vm.isOrganizer() && !row.organizer && e != null && !e.isArchived()) {
            labels.add(getString(R.string.kick_confirm));
            actions.add(() -> EventActions.kick(this, vm.eventId(), row.uid, name));
        }
        if (labels.isEmpty()) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(name)
                .setItems(labels.toArray(new String[0]), (d, i) -> actions.get(i).run())
                .show();
    }
}
