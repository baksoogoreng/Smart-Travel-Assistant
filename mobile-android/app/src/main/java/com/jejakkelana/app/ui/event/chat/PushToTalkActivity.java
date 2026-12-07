package com.jejakkelana.app.ui.event.chat;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.firestore.ListenerRegistration;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.remote.ApiError;
import com.jejakkelana.app.data.remote.CloudinaryUploader;
import com.jejakkelana.app.data.repository.EventWrites;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.ActivityPushToTalkBinding;
import com.jejakkelana.app.media.LiveFloor;
import com.jejakkelana.app.media.LiveVoiceManager;
import com.jejakkelana.app.media.VoiceRecorder;
import com.jejakkelana.app.ui.common.Avatars;
import com.jejakkelana.app.ui.common.ErrorText;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.util.Device;
import com.jejakkelana.app.util.Fmt;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Walkie-talkie layar penuh (F5b). Tahan tombol → ambil giliran + bicara live (Agora) + rekam;
 * lepas → rekaman diunggah sebagai voice message (opsional sebagai pengumuman untuk organizer).
 * Kalau Agora tidak tersedia, tetap jalan sebagai voice message biasa.
 */
public class PushToTalkActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";

    private ActivityPushToTalkBinding b;
    private String eventId;
    private boolean organizer;
    private int memberCount;
    private boolean liveAvailable;
    private boolean talking;
    private boolean usingRecorder;
    private VoiceRecorder recorder;
    private long startedAt;
    private float downX;
    private boolean cancelled;
    private ListenerRegistration floorReg;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<String> micPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) connect();
                else Ui.toast(this, R.string.err_permission);
            });

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!talking) return;
            if (recorder != null) recorder.sample();
            long ms = System.currentTimeMillis() - startedAt;
            b.timer.setText(Fmt.duration(ms / 1000.0));
            b.ring.setProgressCompat((int) Math.min(60, ms / 1000), true);
            float pulse = 1f + (float) Math.abs(Math.sin(ms / 300.0)) * 0.06f;
            b.pulseInner.setScaleX(pulse);
            b.pulseInner.setScaleY(pulse);
            if (ms >= VoiceRecorder.MAX_MS) {
                stop(false);
                return;
            }
            handler.postDelayed(this, 100);
        }
    };

    public static Intent intent(Context c, String eventId) {
        return new Intent(c, PushToTalkActivity.class).putExtra(EXTRA_EVENT, eventId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC); // tombol volume = volume media
        b = ActivityPushToTalkBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Ui.padTopForStatusBar(b.headerContent);
        Ui.padBottomForNavBar(b.announceRow);
        eventId = getIntent().getStringExtra(EXTRA_EVENT);
        b.backButton.setOnClickListener(v -> finish());
        b.ring.setProgressCompat(0, false);

        Fs.members(eventId).get().addOnSuccessListener(q -> {
            List<Member> list = new ArrayList<>();
            for (com.google.firebase.firestore.DocumentSnapshot d : q.getDocuments()) {
                Member m = d.toObject(Member.class);
                if (m != null) list.add(m);
            }
            memberCount = list.size();
            for (Member m : list) if (m.uid.equals(Fs.uid())) organizer = m.isOrganizer();
            Ui.show(b.announceRow, organizer);
            bindAvatars(list);
            bindStatus();
        });

        LiveVoiceManager.get(this).listeners().observe(this, n -> bindStatus());
        setupTalkButton();
        if (Device.has(this, Manifest.permission.RECORD_AUDIO)) connect();
        else micPermission.launch(Manifest.permission.RECORD_AUDIO);

        floorReg = Fs.liveFloor(eventId).addSnapshotListener((s, e) -> {
            if (talking) return;
            boolean busy = !LiveFloor.isFree(s) && !Fs.uid().equals(s.getString("speakerUid"));
            if (busy) {
                b.status.setText(getString(R.string.chat_live_speaking, s.getString("speakerName")));
                b.talkButton.setAlpha(organizer ? 1f : 0.5f);
            } else {
                bindStatus();
                b.talkButton.setAlpha(1f);
            }
        });
    }

    private void connect() {
        LiveVoiceManager.get(this).join(eventId, (ok, err) -> {
            liveAvailable = ok;
            if (!ok && err != null) Ui.toast(this, getString(R.string.ptt_live_unavailable, ErrorText.of(this, err)));
            bindStatus();
        });
    }

    private void bindAvatars(List<Member> list) {
        b.avatars.removeAllViews();
        int size = Ui.dp(this, 30);
        for (int i = 0; i < Math.min(3, list.size()); i++) {
            Member m = list.get(i);
            TextView tv = new TextView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            if (i > 0) lp.setMarginStart(-Ui.dp(this, 8));
            tv.setLayoutParams(lp);
            tv.setBackgroundResource(R.drawable.bg_circle);
            tv.setGravity(android.view.Gravity.CENTER);
            tv.setTextColor(0xFFFFFFFF);
            tv.setTextSize(12);
            Avatars.bind(tv, m.uid, UserDirectory.name(m.uid, "?"));
            b.avatars.addView(tv);
        }
    }

    private void bindStatus() {
        if (talking) return;
        Integer n = LiveVoiceManager.get(this).listeners().getValue();
        int online = n == null ? 0 : n;
        b.connected.setText(getString(R.string.ptt_connected, liveAvailable ? online + 1 : 0, memberCount));
        Ui.show(b.liveBadge, liveAvailable);
        b.status.setText(R.string.ptt_ready);
        b.statusSub.setText(liveAvailable ? getString(R.string.ptt_ready_sub_live) : getString(R.string.ptt_ready_sub_offline));
        b.timer.setText(R.string.ptt_hold);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupTalkButton() {
        b.talkButton.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (!Device.has(this, Manifest.permission.RECORD_AUDIO)) {
                        micPermission.launch(Manifest.permission.RECORD_AUDIO);
                        return true;
                    }
                    downX = ev.getRawX();
                    cancelled = false;
                    start();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (talking && downX - ev.getRawX() > Ui.dp(this, 110)) {
                        cancelled = true;
                        stop(true);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (talking && !cancelled) stop(ev.getActionMasked() == MotionEvent.ACTION_CANCEL);
                    return true;
                default:
                    return false;
            }
        });
    }

    private void start() {
        if (liveAvailable) {
            String me = UserDirectory.name(Fs.uid(), "");
            LiveFloor.take(eventId, me, organizer, (granted, busy) -> {
                if (!granted) {
                    Ui.toast(this, busy != null ? getString(R.string.chat_live_busy, busy) : getString(R.string.err_unknown));
                    return;
                }
                usingRecorder = false;
                LiveVoiceManager.get(this).startTalking();
                onTalkingStarted();
            });
        } else {
            recorder = new VoiceRecorder(this, eventId);
            if (!recorder.start()) {
                Ui.toast(this, R.string.chat_record_failed);
                recorder = null;
                return;
            }
            usingRecorder = true;
            onTalkingStarted();
        }
    }

    private void onTalkingStarted() {
        talking = true;
        startedAt = System.currentTimeMillis();
        b.status.setText(R.string.ptt_talking);
        Integer n = LiveVoiceManager.get(this).listeners().getValue();
        b.statusSub.setText(liveAvailable ? getString(R.string.ptt_talking_sub, n == null ? 0 : n) : getString(R.string.ptt_ready_sub_offline));
        b.cancelHint.setVisibility(View.VISIBLE);
        b.talkButton.animate().scaleX(1.06f).scaleY(1.06f).setDuration(120).start();
        handler.post(ticker);
    }

    private void stop(boolean cancel) {
        if (!talking) return;
        talking = false;
        handler.removeCallbacks(ticker);
        double seconds = (System.currentTimeMillis() - startedAt) / 1000.0;
        File file;
        boolean wasLive = !usingRecorder;
        if (usingRecorder) {
            if (cancel) {
                recorder.cancel();
                file = null;
            } else {
                file = recorder.stop();
            }
            recorder = null;
        } else {
            file = LiveVoiceManager.get(this).stopTalking();
            LiveFloor.release(eventId);
        }
        b.cancelHint.setVisibility(View.INVISIBLE);
        b.talkButton.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
        b.ring.setProgressCompat(0, true);
        b.pulseInner.setScaleX(1f);
        b.pulseInner.setScaleY(1f);
        bindStatus();
        if (cancel || file == null) {
            Ui.toast(this, cancel ? R.string.chat_record_cancelled : R.string.chat_record_failed);
            return;
        }
        boolean announce = organizer && b.announceSwitch.isChecked();
        String mime = file.getName().endsWith(".aac") ? "audio/aac" : "audio/mp4";
        Context app = getApplicationContext();
        CloudinaryUploader.upload(CloudinaryUploader.KIND_VOICE, eventId, file, mime, new CloudinaryUploader.Listener() {
            @Override
            public void onUploaded(String url, double durationSec) {
                EventWrites.sendVoice(eventId, url, durationSec > 0 ? durationSec : seconds, announce, wasLive);
                Ui.toast(app, R.string.ptt_sent);
            }

            @Override
            public void onFailed(ApiError error) {
                Ui.error(app, error);
            }
        });
    }

    @Override
    protected void onPause() {
        if (talking) stop(true);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (floorReg != null) floorReg.remove();
        // Koneksi live hanya dipertahankan kalau toggle "Dengar Live" di chat menyala.
        if (isFinishing() && !Prefs.liveListen(this, eventId)) LiveVoiceManager.get(this).leave();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
