package com.jejakkelana.app.ui.event.chat;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.Message;
import com.jejakkelana.app.data.remote.ApiError;
import com.jejakkelana.app.data.remote.CloudinaryUploader;
import com.jejakkelana.app.data.repository.EventWrites;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.FragmentChatBinding;
import com.jejakkelana.app.databinding.ViewLiveBannerBinding;
import com.jejakkelana.app.databinding.ViewPinnedMeetingBinding;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.bumptech.glide.Glide;
import com.jejakkelana.app.media.LiveFloor;
import com.jejakkelana.app.media.LiveVoiceManager;
import com.jejakkelana.app.media.VoicePlayer;
import com.jejakkelana.app.media.VoiceRecorder;
import com.jejakkelana.app.notification.ActiveScreen;
import com.jejakkelana.app.ui.common.ErrorText;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.common.WheelNavView;
import com.jejakkelana.app.ui.event.EventHeader;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.ui.event.explore.PlaceDetailActivity;
import com.jejakkelana.app.ui.event.explore.PlaceRef;
import com.jejakkelana.app.ui.event.recap.StoryViewerActivity;
import com.jejakkelana.app.ui.event.sos.SosAlertActivity;
import com.jejakkelana.app.util.Device;
import com.jejakkelana.app.util.Files;
import com.jejakkelana.app.util.Fmt;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tab Chat (F4, F5, F5b): teks, voice message (tahan mic), pengumuman organizer, pesan sistem,
 * foto, ajakan tempat. Menahan mic = rekam voice message biasa. Bicara live lewat layar walkie-talkie.
 */
public class ChatFragment extends Fragment implements MessageAdapter.Listener {

    private static final int PAGE = 200;
    private static final float CANCEL_DX_DP = 110;

    private FragmentChatBinding b;
    private ViewLiveBannerBinding live;
    private ViewPinnedMeetingBinding pinnedMeeting;
    private MaterialSwitch liveSwitch;
    private EventViewModel vm;
    private MessageAdapter adapter;
    private ListenerRegistration messagesReg;
    private ListenerRegistration floorReg;
    private VoiceRecorder recorder;
    private boolean announceNext;
    private float downX;
    private boolean cancelled;
    private long lastMarkRead;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<String> micPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) Ui.toast(requireContext(), R.string.err_permission);
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> pickPhoto =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri == null) return;
                File f = Files.compressImage(requireContext(), uri, 1600);
                if (f == null) {
                    Ui.toast(requireContext(), R.string.err_upload);
                    return;
                }
                uploadPhoto(f);
            });

    private final Runnable recordTicker = new Runnable() {
        @Override
        public void run() {
            if (b == null || recorder == null) return;
            recorder.sample();
            long ms = recorder.elapsedMs();
            b.recordingTime.setText(Fmt.duration(ms / 1000.0));
            if (ms >= VoiceRecorder.MAX_MS) {
                finishRecording(false);
                return;
            }
            handler.postDelayed(this, 200);
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentChatBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(EventViewModel.class);
        EventHeader.setup(this, b.header);
        setupLiveToggle();
        live = ViewLiveBannerBinding.inflate(getLayoutInflater(), b.header.extra, false);
        b.header.extra.addView(live.getRoot());
        live.getRoot().setVisibility(View.GONE);
        live.liveWave.setColors(ContextCompat.getColor(requireContext(), R.color.jk_red), 0x55E5484D);
        // titik kumpul (foto + catatan organizer) di-pin di atas chat selama free time
        pinnedMeeting = ViewPinnedMeetingBinding.inflate(getLayoutInflater(), b.header.extra, false);
        b.header.extra.addView(pinnedMeeting.getRoot());
        pinnedMeeting.getRoot().setOnClickListener(v -> openMeeting());
        vm.freeTime().observe(getViewLifecycleOwner(), s -> bindPinnedMeeting());

        adapter = new MessageAdapter(this);
        LinearLayoutManager lm = new LinearLayoutManager(requireContext());
        lm.setStackFromEnd(true);
        b.messages.setLayoutManager(lm);
        b.messages.setAdapter(adapter);

        b.attach.setOnClickListener(v -> attachMenu());
        b.input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {
            }

            @Override
            public void onTextChanged(CharSequence s, int st, int bf, int c) {
                boolean hasText = s.toString().trim().length() > 0;
                b.micIcon.setImageResource(hasText ? R.drawable.ic_send : R.drawable.ic_mic);
                Ui.show(b.holdHint, !hasText);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        setupMic();
        applyInsets();

        vm.event().observe(getViewLifecycleOwner(), this::bindEvent);
        vm.members().observe(getViewLifecycleOwner(), m -> {
            bindSubtitle();
            Event e = vm.currentEvent();
            adapter.setContext(e == null ? java.time.ZoneId.systemDefault() : e.zone(), m);
        });
        UserDirectory.version().observe(getViewLifecycleOwner(), v -> adapter.notifyDataSetChanged());
        LiveVoiceManager.get(requireContext()).listeners().observe(getViewLifecycleOwner(), n -> bindSubtitle());

        listenMessages();
        listenFloor();
        VoicePlayer.get(requireContext()).setListener((id, playing, progress, pos) -> {
            if (adapter != null) adapter.setPlayback(id, playing, progress);
        });
    }

    /** Input di atas wheel; saat keyboard muncul, wheel disembunyikan (EventHubActivity) dan input naik. */
    private void applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(b.getRoot(), (v, insets) -> {
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            boolean keyboard = ime.bottom > 0;
            ViewGroup.LayoutParams lp = b.wheelSpace.getLayoutParams();
            boolean inHub = requireActivity() instanceof EventHubActivity;
            lp.height = keyboard ? ime.bottom
                    : inHub ? WheelNavView.coverHeight(v) + nav.bottom - Ui.dp(requireContext(), 18) : nav.bottom;
            b.wheelSpace.setLayoutParams(lp);
            return insets;
        });
    }

    private void setupLiveToggle() {
        View toggle = getLayoutInflater().inflate(R.layout.view_live_toggle, b.header.actions, false);
        b.header.actions.addView(toggle);
        liveSwitch = toggle.findViewById(R.id.liveSwitch);
        liveSwitch.setChecked(Prefs.liveListen(requireContext(), vm.eventId()));
        liveSwitch.setOnCheckedChangeListener((v, on) -> setLive(on));
        View walkie = getLayoutInflater().inflate(R.layout.view_walkie_button, b.header.actions, false);
        walkie.setOnClickListener(v -> startActivity(PushToTalkActivity.intent(requireContext(), vm.eventId())));
        b.header.actions.addView(walkie, 0);
        if (liveSwitch.isChecked()) b.getRoot().post(() -> setLive(true));
    }

    private void setLive(boolean on) {
        Prefs.setLiveListen(requireContext(), vm.eventId(), on);
        LiveVoiceManager lv = LiveVoiceManager.get(requireContext());
        if (!on) {
            lv.leave();
            return;
        }
        if (!Device.has(requireContext(), Manifest.permission.RECORD_AUDIO)) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO);
            liveSwitch.setChecked(false);
            return;
        }
        lv.join(vm.eventId(), (ok, err) -> {
            if (!ok && b != null) {
                liveSwitch.setChecked(false);
                Ui.toast(requireContext(), err != null ? ErrorText.of(requireContext(), err) : getString(R.string.err_unknown));
            }
        });
    }

    private void bindEvent(@Nullable Event e) {
        if (e == null || b == null) return;
        b.header.title.setText(e.name);
        bindSubtitle();
        boolean archived = e.isArchived();
        Ui.show(b.inputBar, !archived);
        Ui.show(b.holdHint, !archived);
        Ui.show(b.archivedBanner, archived);
        if (archived && liveSwitch != null) {
            liveSwitch.setChecked(false);
            ((View) liveSwitch.getParent()).setVisibility(View.GONE);
        }
        adapter.setContext(e.zone(), vm.members().getValue());
    }

    private void bindPinnedMeeting() {
        if (b == null || pinnedMeeting == null) return;
        FreeTimeSession s = vm.runningFreeTime();
        boolean show = s != null && s.hasMeetingInfo();
        pinnedMeeting.getRoot().setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        pinnedMeeting.pinnedTitle.setText(getString(R.string.meeting_pinned_title, s.meetingName));
        boolean hasNote = s.meetingNote != null && !s.meetingNote.isEmpty();
        pinnedMeeting.pinnedNote.setText(hasNote ? s.meetingNote : getString(R.string.meeting_pinned_tap));
        boolean hasPhoto = s.meetingPhotoUrl != null && !s.meetingPhotoUrl.isEmpty();
        Ui.show(pinnedMeeting.pinnedPhoto, hasPhoto);
        if (hasPhoto) Glide.with(pinnedMeeting.pinnedPhoto).load(s.meetingPhotoUrl).centerCrop().into(pinnedMeeting.pinnedPhoto);
    }

    /** Buka peta + navigasi ke titik kumpul. */
    private void openMeeting() {
        startActivity(EventHubActivity.intent(requireContext(), vm.eventId(), EventHubActivity.TAB_MAP)
                .putExtra(EventHubActivity.EXTRA_NAVIGATE_MEETING, true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP));
        if (!(requireActivity() instanceof EventHubActivity)) requireActivity().finish();
    }

    private void bindSubtitle() {
        if (b == null) return;
        int count = vm.members().getValue() == null ? 0 : vm.members().getValue().size();
        String members = getResources().getQuantityString(R.plurals.members_count, count, count);
        Integer online = LiveVoiceManager.get(requireContext()).listeners().getValue();
        boolean connected = LiveVoiceManager.get(requireContext()).isConnected(vm.eventId());
        b.header.subtitle.setText(connected && online != null
                ? getString(R.string.fmt_dot_join, getString(R.string.chat_live_online, online + 1), members)
                : members);
    }

    // ---------- pesan ----------

    private void listenMessages() {
        messagesReg = Fs.messages(vm.eventId()).orderBy("createdAt", Query.Direction.DESCENDING).limit(PAGE)
                .addSnapshotListener((q, e) -> {
                    if (q == null || b == null) return;
                    List<Message> list = new ArrayList<>();
                    for (DocumentSnapshot d : q.getDocuments()) {
                        Message m = d.toObject(Message.class);
                        if (m == null) continue;
                        if (m.createdAt == null) m.createdAt = Timestamp.now(); // pesan sendiri yang belum tersinkron
                        list.add(m);
                    }
                    Collections.sort(list, (a, c) -> a.createdAt.compareTo(c.createdAt));
                    adapter.submit(list);
                    Ui.show(b.empty, list.isEmpty());
                    b.messages.scrollToPosition(Math.max(0, list.size() - 1));
                    markReadIfVisible();
                });
    }

    private void listenFloor() {
        floorReg = Fs.liveFloor(vm.eventId()).addSnapshotListener((s, e) -> {
            if (b == null) return;
            boolean someone = !LiveFloor.isFree(s) && !Fs.uid().equals(s.getString("speakerUid"));
            live.getRoot().setVisibility(someone ? View.VISIBLE : View.GONE);
            if (someone) {
                String uid = s.getString("speakerUid");
                boolean org = vm.memberOf(uid) != null && vm.memberOf(uid).isOrganizer();
                live.liveSpeaker.setText(getString(R.string.chat_live_speaking, s.getString("speakerName")));
                Integer n = LiveVoiceManager.get(requireContext()).listeners().getValue();
                String role = getString(org ? R.string.role_organizer : R.string.role_member);
                live.liveMeta.setText(getString(R.string.fmt_dot_join, role, getString(R.string.chat_live_heard_by, n == null ? 0 : n)));
                live.liveWave.setSeed(String.valueOf(System.currentTimeMillis() / 400), 10);
            }
        });
    }

    private void markReadIfVisible() {
        if (!isVisible() || isHidden() || vm.isArchived()) return;
        long now = System.currentTimeMillis();
        if (now - lastMarkRead < 4000) return;
        lastMarkRead = now;
        EventWrites.markRead(vm.eventId());
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) onShown();
    }

    @Override
    public void onPause() {
        ActiveScreen.setOpenChat(null);
        super.onPause();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            ActiveScreen.setOpenChat(null);
            if (recorder != null) finishRecording(true);
        } else {
            onShown();
        }
    }

    private void onShown() {
        ActiveScreen.setOpenChat(vm.eventId());
        lastMarkRead = 0;
        markReadIfVisible();
    }

    private void sendText() {
        String text = b.input.getText() == null ? "" : b.input.getText().toString().trim();
        if (text.isEmpty()) return;
        boolean announce = announceNext && vm.isOrganizer();
        EventWrites.sendText(vm.eventId(), text, announce, null);
        b.input.setText("");
        setAnnounceNext(false);
    }

    private void setAnnounceNext(boolean on) {
        announceNext = on;
        b.input.setHint(on ? R.string.chat_input_announcement : R.string.chat_input_hint);
        b.micButton.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), on ? R.color.jk_amber : R.color.jk_lime));
    }

    private void attachMenu() {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.chat_attach_photo));
        actions.add(() -> pickPhoto.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build()));
        labels.add(getString(R.string.chat_attach_walkie));
        actions.add(() -> startActivity(PushToTalkActivity.intent(requireContext(), vm.eventId())));
        if (vm.isOrganizer()) {
            labels.add(getString(announceNext ? R.string.chat_attach_announcement_off : R.string.chat_attach_announcement));
            actions.add(() -> setAnnounceNext(!announceNext));
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setItems(labels.toArray(new String[0]), (d, i) -> actions.get(i).run())
                .show();
    }

    private void uploadPhoto(File f) {
        Ui.toast(requireContext(), R.string.chat_uploading);
        Context app = requireContext().getApplicationContext();
        String eventId = vm.eventId();
        CloudinaryUploader.upload(CloudinaryUploader.KIND_PHOTO, eventId, f, "image/jpeg", new CloudinaryUploader.Listener() {
            @Override
            public void onUploaded(String url, double d) {
                // foto chat juga masuk album Event
                Map<String, Object> p = new HashMap<>();
                p.put("imageUrl", url);
                p.put("uploaderId", Fs.uid());
                p.put("createdAt", FieldValue.serverTimestamp());
                p.put("likedBy", new ArrayList<String>());
                com.google.firebase.firestore.DocumentReference ref = Fs.photos(eventId).document();
                ref.set(p);
                EventWrites.sendPhoto(eventId, url, ref.getId(), null);
            }

            @Override
            public void onFailed(ApiError error) {
                Ui.error(app, error);
            }
        });
    }

    // ---------- rekam voice (tahan mic) ----------

    @SuppressLint("ClickableViewAccessibility")
    private void setupMic() {
        b.micButton.setOnTouchListener((v, ev) -> {
            boolean hasText = b.input.getText() != null && b.input.getText().toString().trim().length() > 0;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (hasText) return true;
                    if (!Device.has(requireContext(), Manifest.permission.RECORD_AUDIO)) {
                        micPermission.launch(Manifest.permission.RECORD_AUDIO);
                        return true;
                    }
                    // jangan biarkan parent (scroll/gesture hub) merebut sentuhan → ACTION_CANCEL
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    downX = ev.getRawX();
                    cancelled = false;
                    startRecording();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if ((recorder != null) && downX - ev.getRawX() > Ui.dp(requireContext(), CANCEL_DX_DP)) {
                        cancelled = true;
                        finishRecording(true);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (hasText) {
                        sendText();
                    } else if (!cancelled) {
                        finishRecording(false);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    finishRecording(true);
                    return true;
                default:
                    return false;
            }
        });
    }

    /**
     * Tombol mic di chat selalu merekam voice message biasa (F5); bicara live hanya lewat layar
     * walkie-talkie (F5b). Kalau Live sedang tersambung, perekaman lewat Agora (mic tidak dikirim)
     * supaya tidak berebut mic dengan MediaRecorder; ini penyebab VN dulu sering gagal/hening.
     */
    private void startRecording() {
        b.micButton.animate().scaleX(1.25f).scaleY(1.25f).setDuration(120).start();
        Ui.show(b.recordingBar, true);
        b.recordingTime.setText(Fmt.duration(0));
        // Live tersambung → rekam lewat Agora; selain itu MediaRecorder (lihat VoiceRecorder)
        recorder = new VoiceRecorder(requireContext(), vm.eventId());
        if (!recorder.start()) {
            recorder = null;
            resetMicUi();
            Ui.toast(requireContext(), R.string.chat_record_failed);
            return;
        }
        handler.post(recordTicker);
    }

    private void finishRecording(boolean cancel) {
        handler.removeCallbacks(recordTicker);
        if (recorder == null) {
            resetMicUi();
            return;
        }
        double seconds = recorder.elapsedMs() / 1000.0;
        boolean tooShort = recorder.elapsedMs() < VoiceRecorder.MIN_MS;
        File file = null;
        if (cancel) recorder.cancel();
        else file = recorder.stop();
        boolean silent = recorder.wasSilent();
        recorder = null;
        resetMicUi();
        if (cancel) {
            Ui.toast(requireContext(), R.string.chat_record_cancelled);
            return;
        }
        if (file == null) {
            // tap singkat: beri tahu cara merekam, jangan diam saja
            Ui.toast(requireContext(), tooShort ? R.string.chat_record_too_short
                    : silent ? R.string.chat_record_silent : R.string.chat_record_failed);
            return;
        }
        uploadVoice(file, seconds);
    }

    private void resetMicUi() {
        if (b == null) return;
        b.micButton.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
        Ui.show(b.recordingBar, false);
    }

    private void uploadVoice(File file, double seconds) {
        String eventId = vm.eventId();
        boolean announce = announceNext && vm.isOrganizer();
        setAnnounceNext(false);
        String mime = file.getName().endsWith(".aac") ? "audio/aac" : "audio/mp4";
        Context app = requireContext().getApplicationContext();
        CloudinaryUploader.upload(CloudinaryUploader.KIND_VOICE, eventId, file, mime, new CloudinaryUploader.Listener() {
            @Override
            public void onUploaded(String url, double durationSec) {
                EventWrites.sendVoice(eventId, url, durationSec > 0 ? durationSec : seconds, announce, false);
            }

            @Override
            public void onFailed(ApiError error) {
                Ui.error(app, error);
            }
        });
    }

    // ---------- aksi item ----------

    @Override
    public void onPlay(Message m) {
        if (m.audioUrl == null) return;
        boolean mine = Fs.uid().equals(m.senderId);
        VoicePlayer.get(requireContext()).toggle(m.id, m.audioUrl, () -> {
            if (!mine && (m.listenedBy == null || !m.listenedBy.contains(Fs.uid()))) {
                EventWrites.markListened(vm.eventId(), m.id);
            }
        });
    }

    @Override
    public void onLongPress(Message m) {
        boolean mine = Fs.uid().equals(m.senderId);
        boolean canDelete = (mine || vm.isOrganizer()) && !vm.isArchived();
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (m.text != null && !m.text.isEmpty()) {
            labels.add(getString(R.string.chat_copy));
            actions.add(() -> {
                ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("chat", m.text));
            });
        }
        if (vm.isOrganizer() && Message.ANNOUNCEMENT.equals(m.type) && !vm.isArchived()) {
            labels.add(getString(R.string.chat_pin));
            actions.add(() -> EventWrites.pin(vm.eventId(), m.id));
        }
        if (canDelete) {
            labels.add(getString(R.string.chat_delete));
            actions.add(() -> EventWrites.softDelete(vm.eventId(), m.id));
        }
        if (labels.isEmpty()) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setItems(labels.toArray(new String[0]), (d, i) -> actions.get(i).run())
                .show();
    }

    @Override
    public void onSystemAction(Message m) {
        String code = m.systemCode == null ? "" : m.systemCode;
        int tab;
        switch (code) {
            case "sos":
                startActivity(SosAlertActivity.intent(requireContext(), vm.eventId(), m.param("alertId")));
                return;
            case "event_ended":
                tab = EventHubActivity.TAB_HOME;
                break;
            case "freetime_started":
                tab = EventHubActivity.TAB_MAP;
                break;
            default:
                tab = EventHubActivity.TAB_SCHEDULE;
        }
        // chat berada di ChatActivity: kembali ke Event Hub pada tab yang dituju
        startActivity(EventHubActivity.intent(requireContext(), vm.eventId(), tab)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP));
        if (!(requireActivity() instanceof EventHubActivity)) requireActivity().finish();
    }

    @Override
    public void onPlace(Message m) {
        if (m.placeLat == null || m.placeLng == null) return;
        PlaceRef p = PlaceRef.of(m.placeId, m.placeName, m.placeCategory, m.placeLat, m.placeLng, m.imageUrl);
        startActivity(PlaceDetailActivity.intent(requireContext(), vm.eventId(), p, null));
    }

    @Override
    public void onPhoto(Message m) {
        if (m.meetingPoint) {
            openMeeting();
            return;
        }
        if (m.photoId != null) startActivity(StoryViewerActivity.intentForPhoto(requireContext(), vm.eventId(), m.photoId));
    }

    @Override
    public void onDestroyView() {
        if (recorder != null) finishRecording(true);
        if (messagesReg != null) messagesReg.remove();
        if (floorReg != null) floorReg.remove();
        VoicePlayer.get(requireContext()).setListener(null);
        handler.removeCallbacksAndMessages(null);
        b = null;
        super.onDestroyView();
    }

    @SuppressWarnings("unused")
    private static String text(EditText e) {
        return e.getText() == null ? "" : e.getText().toString();
    }
}
