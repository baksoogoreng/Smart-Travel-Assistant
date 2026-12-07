package com.jejakkelana.app.media;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.ApiError;
import com.jejakkelana.app.data.remote.dto.Dto;

import java.io.File;
import java.util.HashSet;
import java.util.Set;

import io.agora.rtc2.internal.AudioRecordingConfiguration;
import io.agora.rtc2.ChannelMediaOptions;
import io.agora.rtc2.Constants;
import io.agora.rtc2.IRtcEngineEventHandler;
import io.agora.rtc2.RtcEngine;
import io.agora.rtc2.RtcEngineConfig;

/**
 * Live push-to-talk (F5b) dengan Agora Voice SDK. Satu Event = satu channel (token dari POST /voice/token).
 * Semua peserta bergabung dengan mic mute; saat tombol ditahan mic di-unmute dan suara direkam lokal
 * (startAudioRecording), lalu diunggah sebagai voice message biasa (hybrid, PRD §F5b).
 */
public final class LiveVoiceManager {

    private static final String TAG = "LiveVoice";
    private static LiveVoiceManager instance;

    public interface JoinCallback {
        void onResult(boolean ok, @Nullable ApiError error);
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private RtcEngine engine;
    private String channelEventId;
    private final Set<Integer> remoteUsers = new HashSet<>();
    private final MutableLiveData<Integer> listeners = new MutableLiveData<>(0);
    private final MutableLiveData<Boolean> connected = new MutableLiveData<>(false);
    private File recording;

    private LiveVoiceManager(Context c) {
        app = c.getApplicationContext();
    }

    public static synchronized LiveVoiceManager get(Context c) {
        if (instance == null) instance = new LiveVoiceManager(c);
        return instance;
    }

    /** Jumlah anggota lain yang sedang tersambung (mendengar live). */
    public LiveData<Integer> listeners() {
        return listeners;
    }

    public LiveData<Boolean> connected() {
        return connected;
    }

    public boolean isConnected(String eventId) {
        return Boolean.TRUE.equals(connected.getValue()) && eventId.equals(channelEventId);
    }

    private final IRtcEngineEventHandler handler = new IRtcEngineEventHandler() {
        @Override
        public void onJoinChannelSuccess(String channel, int uid, int elapsed) {
            main.post(() -> connected.setValue(true));
        }

        @Override
        public void onUserJoined(int uid, int elapsed) {
            main.post(() -> {
                remoteUsers.add(uid);
                listeners.setValue(remoteUsers.size());
            });
        }

        @Override
        public void onUserOffline(int uid, int reason) {
            main.post(() -> {
                remoteUsers.remove(uid);
                listeners.setValue(remoteUsers.size());
            });
        }

        @Override
        public void onLeaveChannel(RtcStats stats) {
            main.post(() -> {
                remoteUsers.clear();
                listeners.setValue(0);
                connected.setValue(false);
            });
        }

        @Override
        public void onError(int err) {
            Log.w(TAG, "Agora error " + err);
        }
    };

    /** Minta token ke API lalu bergabung ke channel Event (mic mute). */
    public void join(String eventId, JoinCallback cb) {
        if (isConnected(eventId)) {
            cb.onResult(true, null);
            return;
        }
        leave();
        Api.call(ApiClient.get().voiceToken(new Dto.VoiceTokenIn(eventId)), token -> {
            try {
                if (engine == null) {
                    RtcEngineConfig cfg = new RtcEngineConfig();
                    cfg.mContext = app;
                    cfg.mAppId = token.appId;
                    cfg.mEventHandler = handler;
                    engine = RtcEngine.create(cfg);
                    engine.setChannelProfile(Constants.CHANNEL_PROFILE_COMMUNICATION);
                    engine.enableAudio();
                }
                // Dengar saja: mic HP tidak dibuka selama tidak bicara, supaya MediaRecorder
                // (voice message biasa di chat) tetap bisa merekam walau Live menyala.
                engine.enableLocalAudio(false);
                engine.muteLocalAudioStream(true);
                ChannelMediaOptions opts = new ChannelMediaOptions();
                opts.channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION;
                opts.clientRoleType = Constants.CLIENT_ROLE_BROADCASTER;
                opts.publishMicrophoneTrack = true;
                opts.autoSubscribeAudio = true;
                engine.joinChannel(token.token, token.channel, token.uid, opts);
                channelEventId = eventId;
                cb.onResult(true, null);
            } catch (Exception e) {
                Log.w(TAG, "Gagal membuat engine Agora", e);
                cb.onResult(false, new ApiError(0, "LIVE_VOICE_FAILED", e.getMessage()));
            }
        }, err -> cb.onResult(false, err));
    }

    /** Mulai bicara: buka mic + unmute + rekam lokal ke file (untuk versi tersimpan). */
    public boolean startTalking() {
        if (engine == null) return false;
        engine.enableLocalAudio(true);
        recording = new File(app.getCacheDir(), "live_" + System.currentTimeMillis() + ".aac");
        AudioRecordingConfiguration cfg = new AudioRecordingConfiguration();
        cfg.filePath = recording.getAbsolutePath();
        int rc = engine.startAudioRecording(cfg);
        if (rc != 0) Log.w(TAG, "startAudioRecording = " + rc);
        engine.muteLocalAudioStream(false);
        return true;
    }

    /** Berhenti bicara. Return file rekaman (atau null). */
    @Nullable
    public File stopTalking() {
        if (engine == null) return null;
        engine.muteLocalAudioStream(true);
        engine.stopAudioRecording();
        engine.enableLocalAudio(false); // lepas mic lagi
        File f = recording;
        recording = null;
        return f != null && f.exists() && f.length() > 1024 ? f : null;
    }

    public void leave() {
        if (engine != null && channelEventId != null) {
            engine.leaveChannel();
        }
        channelEventId = null;
        remoteUsers.clear();
        listeners.setValue(0);
        connected.setValue(false);
    }

    /** Lepas engine sepenuhnya (dipanggil saat tidak dipakai lagi). */
    public void release() {
        leave();
        if (engine != null) {
            RtcEngine.destroy();
            engine = null;
        }
    }
}
