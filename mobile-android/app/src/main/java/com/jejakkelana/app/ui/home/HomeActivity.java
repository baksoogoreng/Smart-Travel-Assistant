package com.jejakkelana.app.ui.home;

import android.Manifest;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.firebase.auth.FirebaseAuth;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.PublicUser;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.ActivityHomeBinding;
import com.jejakkelana.app.ui.auth.AuthActivity;
import com.jejakkelana.app.ui.common.Avatars;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.settings.SettingsActivity;
import com.jejakkelana.app.util.Device;

/** Home: daftar Event (berlangsung / akan datang / arsip), Buat Event, Gabung Event (F2). */
public class HomeActivity extends AppCompatActivity {

    private ActivityHomeBinding b;
    private HomeViewModel vm;
    private EventListAdapter adapter;

    private final ActivityResultLauncher<String> notifPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }
        EdgeToEdge.enable(this);
        b = ActivityHomeBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Ui.padTopForStatusBar(b.headerContent);
        Ui.padBottomForNavBar(b.list);

        vm = new ViewModelProvider(this).get(HomeViewModel.class);
        adapter = new EventListAdapter(item -> startActivity(EventHubActivity.intent(this, item.event.id, -1)));
        b.list.setLayoutManager(new LinearLayoutManager(this));
        b.list.setAdapter(adapter);
        b.refresh.setColorSchemeResources(R.color.jk_primary);
        b.refresh.setOnRefreshListener(() -> {
            vm.refreshAll();
            b.refresh.setRefreshing(false);
        });

        b.createButton.setOnClickListener(v -> new CreateEventSheet().show(getSupportFragmentManager(), "create"));
        b.joinButton.setOnClickListener(v -> JoinEventSheet.newInstance(null).show(getSupportFragmentManager(), "join"));
        b.avatarButton.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));

        vm.items().observe(this, items -> {
            b.progress.setVisibility(android.view.View.GONE);
            adapter.submit(this, items);
            Ui.show(b.empty, items.isEmpty());
        });
        UserDirectory.version().observe(this, v -> bindProfile());
        vm.start();
        checkProfileComplete();

        if (Build.VERSION.SDK_INT >= 33 && !Device.has(this, Manifest.permission.POST_NOTIFICATIONS)) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (vm != null) vm.refreshAll();
        String code = Prefs.pendingJoinCode(this);
        if (code != null) {
            Prefs.setPendingJoinCode(this, null);
            JoinEventSheet.newInstance(code).show(getSupportFragmentManager(), "join");
        }
    }

    private void bindProfile() {
        String uid = Fs.uid();
        PublicUser u = UserDirectory.get(uid);
        String name = u != null && u.name != null ? u.name : "";
        b.greeting.setText(name.isEmpty() ? getString(R.string.home_greeting_plain) : getString(R.string.home_greeting, name));
        Avatars.bind(b.avatarLetter, b.avatarPhoto, uid, u);
    }

    /** Akun tanpa username (register terputus) diarahkan ke "Lengkapi profil". */
    private void checkProfileComplete() {
        String uid = Fs.uid();
        Fs.user(uid).get().addOnSuccessListener(snap -> {
            PublicUser u = snap.toObject(PublicUser.class);
            if (u != null) UserDirectory.put(u);
            if (u == null || u.username == null || u.username.isEmpty()) {
                startActivity(AuthActivity.intent(this, true));
            }
        });
    }
}
