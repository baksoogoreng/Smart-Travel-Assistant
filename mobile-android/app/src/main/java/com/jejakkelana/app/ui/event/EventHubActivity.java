package com.jejakkelana.app.ui.event;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.ViewModelProvider;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.databinding.ActivityEventHubBinding;
import com.jejakkelana.app.notification.AlarmScheduler;
import com.jejakkelana.app.notification.Topics;
import com.jejakkelana.app.sensor.ShakeDetector;
import com.jejakkelana.app.service.LocationShareService;
import com.jejakkelana.app.service.TrackingService;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.common.WheelNavView;
import com.jejakkelana.app.ui.event.explore.ExploreFragment;
import com.jejakkelana.app.ui.event.map.MapFragment;
import com.jejakkelana.app.ui.event.more.MoreFragment;
import com.jejakkelana.app.ui.event.recap.RecapFragment;
import com.jejakkelana.app.ui.event.schedule.ScheduleFragment;
import com.jejakkelana.app.ui.event.sos.SosActivity;
import com.jejakkelana.app.util.Device;

import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Event Hub (PRD §5.2, v0.9). Wheel: Jadwal · Foto · Home (tengah; Rekap saat arsip) · Peta · Lainnya.
 * Chat dibuka dari tombol melayang di semua tab (ChatActivity, layar penuh tanpa wheel).
 * Wheel bisa diusap ke bawah / otomatis turun saat konten di-scroll, dan muncul lagi lewat pegangan.
 */
public class EventHubActivity extends AppCompatActivity {

    public static final String EXTRA_EVENT = "eventId";
    public static final String EXTRA_TAB = "tab";
    public static final String EXTRA_NAVIGATE_MEETING = "navigateMeeting";
    public static final String EXTRA_OPEN_EXTEND = "openExtend";
    public static final String EXTRA_OPEN_ACTIVITY = "openActivity";
    public static final String EXTRA_OPEN_CHAT = "openChat";

    public static final int TAB_SCHEDULE = 0;
    public static final int TAB_PHOTO = 1;
    public static final int TAB_HOME = 2;
    public static final int TAB_MAP = 3;
    public static final int TAB_MORE = 4;
    /** Bukan tab wheel: membuka layar chat di atas tab Home. */
    public static final int TAB_CHAT = 100;
    private static final String[] TAGS = {"schedule", "photo", "home", "map", "more"};

    private ActivityEventHubBinding b;
    private EventViewModel vm;
    private String eventId;
    private int currentTab = -1;
    private Boolean archivedMode;
    private ShakeDetector shake;
    private Runnable afterLocationGranted;
    private boolean wheelShown = true;
    private boolean keyboardShown;

    private final ActivityResultLauncher<String[]> locationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), this::onLocationResult);

    public static Intent intent(Context c, String eventId, int tab) {
        return new Intent(c, EventHubActivity.class).putExtra(EXTRA_EVENT, eventId).putExtra(EXTRA_TAB, tab);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivityEventHubBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        eventId = getIntent().getStringExtra(EXTRA_EVENT);
        if (eventId == null) {
            finish();
            return;
        }
        vm = new ViewModelProvider(this).get(EventViewModel.class);
        vm.start(eventId);
        Topics.subscribe(eventId);

        b.wheel.setOnItemSelected(this::showTab);
        b.wheel.setOnSwipeDown(() -> setWheelShown(false));
        b.wheelHandle.setOnClickListener(v -> setWheelShown(true));
        b.chatFab.setOnClickListener(v -> openChat());
        // keyboard muncul → wheel & tombol chat disembunyikan supaya input tidak tertutup
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(b.container, (v, insets) -> {
            keyboardShown = insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime());
            int nav = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            ((android.widget.FrameLayout.LayoutParams) b.wheelHandle.getLayoutParams()).bottomMargin = nav + Ui.dp(this, 10);
            applyWheelState(false);
            return insets;
        });
        vm.unread().observe(this, n -> {
            boolean show = n != null && n > 0;
            b.chatBadge.setVisibility(show ? android.view.View.VISIBLE : android.view.View.GONE);
            if (show) b.chatBadge.setText(n > 98 ? "99+" : String.valueOf(n));
        });
        vm.event().observe(this, this::onEvent);
        vm.removed().observe(this, gone -> {
            if (Boolean.TRUE.equals(gone)) {
                Topics.unsubscribe(eventId);
                LocationShareService.stopForEvent(this, eventId);
                Ui.toast(this, R.string.event_removed);
                finish();
            }
        });
        vm.me().observe(this, m -> scheduleLastDayReminders(vm.currentEvent()));
        if (savedInstanceState != null) currentTab = savedInstanceState.getInt(EXTRA_TAB, -1);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        int tab = intent.getIntExtra(EXTRA_TAB, -1);
        if (tab == TAB_CHAT) openChat();
        else if (tab >= 0) b.wheel.setSelected(tab, true);
        dispatchExtras();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(EXTRA_TAB, currentTab);
    }

    private void onEvent(@Nullable Event e) {
        if (e == null) return;
        b.progress.setVisibility(android.view.View.GONE);
        boolean archived = e.isArchived();
        if (archivedMode == null || archivedMode != archived) {
            archivedMode = archived;
            setupWheel(archived);
            if (archived) onArchived();
        }
        if (currentTab < 0) {
            int requested = getIntent().getIntExtra(EXTRA_TAB, -1);
            b.wheel.setSelected(requested >= 0 && requested < TAGS.length ? requested : TAB_HOME, true);
            if (requested == TAB_CHAT) {
                getIntent().removeExtra(EXTRA_TAB);
                openChat();
            }
            dispatchExtras();
        }
        scheduleLastDayReminders(e);
    }

    private void setupWheel(boolean archived) {
        List<WheelNavView.Item> items = Arrays.asList(
                WheelNavView.item(this, R.drawable.ic_calendar, getString(R.string.tab_schedule)),
                WheelNavView.item(this, R.drawable.ic_image, getString(R.string.tab_photo)),
                archived ? WheelNavView.item(this, R.drawable.ic_sparkle, getString(R.string.tab_recap))
                        : WheelNavView.item(this, R.drawable.ic_home, getString(R.string.tab_home)),
                WheelNavView.item(this, R.drawable.ic_map, getString(R.string.tab_map)),
                WheelNavView.item(this, R.drawable.ic_menu, getString(R.string.tab_more)));
        b.wheel.setItems(items);
        // fragment tab pertama berubah (Home ↔ Rekap)
        Fragment old = getSupportFragmentManager().findFragmentByTag(TAGS[TAB_HOME]);
        if (old != null) getSupportFragmentManager().beginTransaction().remove(old).commitNowAllowingStateLoss();
        if (currentTab >= 0) {
            int tab = currentTab;
            currentTab = -1;
            b.wheel.setSelected(tab, true);
        }
    }

    private void showTab(int index) {
        if (index == currentTab) return;
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        for (int i = 0; i < TAGS.length; i++) {
            Fragment f = getSupportFragmentManager().findFragmentByTag(TAGS[i]);
            if (i == index) {
                if (f == null) tx.add(R.id.container, create(i), TAGS[i]);
                else tx.show(f);
            } else if (f != null) {
                tx.hide(f);
            }
        }
        tx.commitAllowingStateLoss();
        currentTab = index;
        b.wheel.setSelected(index, false);
        String label = b.wheel.labelAt(index);
        b.wheelHandleLabel.setText(label == null ? "" : label);
        setWheelShown(true);
    }

    private Fragment create(int tab) {
        switch (tab) {
            case TAB_PHOTO:
                return new com.jejakkelana.app.ui.event.more.album.AlbumFragment();
            case TAB_SCHEDULE:
                return new ScheduleFragment();
            case TAB_MAP:
                return new MapFragment();
            case TAB_MORE:
                return new MoreFragment();
            default:
                return Boolean.TRUE.equals(archivedMode) ? new RecapFragment() : new ExploreFragment();
        }
    }

    public void selectTab(int tab) {
        if (tab == TAB_CHAT) openChat();
        else b.wheel.setSelected(tab, true);
    }

    public void openChat() {
        startActivity(com.jejakkelana.app.ui.event.chat.ChatActivity.intent(this, eventId));
    }

    // ---------- wheel hilang-timbul ----------

    /** Dipanggil tab saat konten di-scroll: turun → sembunyikan wheel, naik → tampilkan. */
    public void onContentScrolled(int dy) {
        if (dy > Ui.dp(this, 6)) setWheelShown(false);
        else if (dy < -Ui.dp(this, 6)) setWheelShown(true);
    }

    /** Pasang auto-hide wheel ke NestedScrollView sebuah tab. */
    public void bindWheelScroll(androidx.core.widget.NestedScrollView scroll) {
        scroll.setOnScrollChangeListener((androidx.core.widget.NestedScrollView.OnScrollChangeListener)
                (v, x, y, ox, oy) -> onContentScrolled(y - oy));
    }

    public void bindWheelScroll(androidx.recyclerview.widget.RecyclerView list) {
        list.addOnScrollListener(new androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@androidx.annotation.NonNull androidx.recyclerview.widget.RecyclerView rv, int dx, int dy) {
                onContentScrolled(dy);
            }
        });
    }

    public void setWheelShown(boolean shown) {
        if (shown == wheelShown) return;
        wheelShown = shown;
        applyWheelState(true);
    }

    private void applyWheelState(boolean animate) {
        boolean visible = wheelShown && !keyboardShown;
        float wheelY = visible ? 0 : b.wheel.getHeight() + Ui.dp(this, 8);
        // tombol chat di atas wheel saat tampil, turun ke pojok saat wheel tersembunyi
        int nav = androidx.core.view.ViewCompat.getRootWindowInsets(b.root) == null ? 0
                : androidx.core.view.ViewCompat.getRootWindowInsets(b.root)
                .getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
        float fabBase = nav + Ui.dp(this, 18);
        float fabLift = visible ? WheelNavView.coverHeight(b.root) - Ui.dp(this, 46) : 0;
        if (animate) {
            b.wheel.animate().translationY(wheelY).setDuration(220).start();
            b.chatFab.animate().translationY(-(fabBase + fabLift)).setDuration(220).start();
        } else {
            b.wheel.setTranslationY(wheelY);
            b.chatFab.setTranslationY(-(fabBase + fabLift));
        }
        b.wheelHandle.setVisibility(!wheelShown && !keyboardShown ? android.view.View.VISIBLE : android.view.View.GONE);
        b.chatFab.setVisibility(keyboardShown ? android.view.View.GONE : android.view.View.VISIBLE);
    }

    /** Aksi dari notifikasi: navigasi ke meeting point, perpanjang Event, buka Aktivitas. */
    private void dispatchExtras() {
        Intent i = getIntent();
        if (i.getBooleanExtra(EXTRA_NAVIGATE_MEETING, false)) {
            i.removeExtra(EXTRA_NAVIGATE_MEETING);
            b.getRoot().post(() -> {
                Fragment f = getSupportFragmentManager().findFragmentByTag(TAGS[TAB_MAP]);
                if (f instanceof MapFragment) ((MapFragment) f).navigateToMeeting();
            });
        }
        Object target = i.getSerializableExtra(MapFragment.EXTRA_NAV_TARGET);
        if (target instanceof com.jejakkelana.app.ui.event.explore.PlaceRef) {
            i.removeExtra(MapFragment.EXTRA_NAV_TARGET);
            b.wheel.setSelected(TAB_MAP, true);
            b.getRoot().post(() -> {
                Fragment f = getSupportFragmentManager().findFragmentByTag(TAGS[TAB_MAP]);
                if (f instanceof MapFragment) ((MapFragment) f).navigateTo((com.jejakkelana.app.ui.event.explore.PlaceRef) target);
            });
        }
        if (i.getBooleanExtra(EXTRA_OPEN_EXTEND, false)) {
            i.removeExtra(EXTRA_OPEN_EXTEND);
            b.getRoot().post(() -> EventActions.extend(this, vm));
        }
        if (i.getBooleanExtra(EXTRA_OPEN_ACTIVITY, false)) {
            i.removeExtra(EXTRA_OPEN_ACTIVITY);
            startActivity(com.jejakkelana.app.ui.event.more.activity.TrackerActivity.intent(this, eventId));
        }
        if (i.getBooleanExtra(EXTRA_OPEN_CHAT, false)) {
            i.removeExtra(EXTRA_OPEN_CHAT);
            openChat();
        }
    }

    /** Event arsip: share lokasi & tracking untuk Event ini dihentikan (PRD F13). */
    private void onArchived() {
        LocationShareService.stopForEvent(this, eventId);
        if (eventId.equals(Prefs.trackingEvent(this))) TrackingService.stop(this);
        AlarmScheduler.cancel(this, AlarmScheduler.KIND_EXTEND_18, eventId, "");
        AlarmScheduler.cancel(this, AlarmScheduler.KIND_EXTEND_21, eventId, "");
    }

    /** Pengingat perpanjangan untuk organizer pukul 18.00 & 21.00 di hari terakhir (lokal, PRD F2). */
    private void scheduleLastDayReminders(@Nullable Event e) {
        if (e == null || e.isArchived() || !vm.isOrganizer()) return;
        if (Prefs.extendReminderDismissed(this, eventId, e.endDate().toString())) return;
        ZonedDateTime day = e.endDate().atStartOfDay(e.zone());
        AlarmScheduler.schedule(this, AlarmScheduler.KIND_EXTEND_18, eventId, "", day.withHour(18).toInstant().toEpochMilli());
        AlarmScheduler.schedule(this, AlarmScheduler.KIND_EXTEND_21, eventId, "", day.withHour(21).toInstant().toEpochMilli());
    }

    // ---------- izin lokasi bersama ----------

    /** Minta izin lokasi (dan notifikasi) lalu jalankan aksi. */
    public void withLocation(Runnable action) {
        if (Device.hasLocation(this)) {
            action.run();
            return;
        }
        afterLocationGranted = action;
        String[] perms = Build.VERSION.SDK_INT >= 33
                ? new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS}
                : new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
        locationPermission.launch(perms);
    }

    private void onLocationResult(Map<String, Boolean> result) {
        if (Device.hasLocation(this) && afterLocationGranted != null) {
            afterLocationGranted.run();
        } else {
            Ui.toast(this, R.string.err_permission);
        }
        afterLocationGranted = null;
    }

    public void toggleSharing(boolean on) {
        if (on) withLocation(() -> LocationShareService.setSharing(this, eventId, true));
        else LocationShareService.setSharing(this, eventId, false);
    }

    // ---------- SOS guncang saat app terbuka ----------

    @Override
    protected void onResume() {
        super.onResume();
        if (Prefs.shakeSos(this) && ShakeDetector.isSupported(this) && !vm.isArchived()) {
            shake = new ShakeDetector(this, () -> startActivity(SosActivity.shakeIntent(this)));
            shake.start();
        }
    }

    @Override
    protected void onPause() {
        if (shake != null) shake.stop();
        shake = null;
        super.onPause();
    }

    public EventViewModel viewModel() {
        return vm;
    }
}
