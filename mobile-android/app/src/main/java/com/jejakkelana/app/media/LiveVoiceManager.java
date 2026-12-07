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
            // pastikan mic tidak dibuka setelah join (enableLocalAudio sebelum join kadang diabaikan)
            main.post(() -> {
                if (engine != null && recording == null) releaseMic();
                if (engine != null) engine.setEnableSpeakerphone(true);
                connected.setValue(true);
            });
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
                    // Walkie-talkie, bukan telepon: skenario GAME_STREAMING memakai volume MEDIA + speaker
                    // besar. Skenario default (komunikasi) mengalihkan SEMUA suara app (live & voice message)
                    // ke speaker telinga dengan volume panggilan, sehingga terdengar pelan.
                    engine.setAudioProfile(Constants.AUDIO_PROFILE_DEFAULT, Constants.AUDIO_SCENARIO_GAME_STREAMING);
                    engine.setDefaultAudioRoutetoSpeakerphone(true);
                    engine.enableAudio();
                    // suara anggota lain saat live dikeraskan (100 = asli, maks 400)
                    engine.adjustPlaybackSignalVolume(250);
                }
                // Dengar saja: mic HP tidak dibuka selama tidak bicara, supaya MediaRecorder
                // (voice message biasa di chat) tetap bisa merekam walau Live menyala.
                engine.enableLocalAudio(false);
                engine.muteLocalAudioStream(true);
                ChannelMediaOptions opts = new ChannelMediaOptions();
                opts.channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION;
                opts.clientRoleType = Constants.CLIENT_ROLE_BROADCASTER;
                // jangan publish mic saat join: kalau true, Agora langsung menangkap mic dan
                // MediaRecorder (VN di chat) gagal/bisu sampai ada live talk pertama
                opts.publishMicrophoneTrack = false;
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
        ChannelMediaOptions opts = new ChannelMediaOptions();
        opts.publishMicrophoneTrack = true;
        engine.updateChannelMediaOptions(opts);
        recording = new File(app.getCacheDir(), "live_" + System.currentTimeMillis() + ".aac");
        int rc = engine.startAudioRecording(recordingConfig(recording));
        if (rc != 0) Log.w(TAG, "startAudioRecording = " + rc);
        engine.muteLocalAudioStream(false);
        return true;
    }

    /**
     * Rekam voice message BIASA lewat Agora saat Live tersambung (mic tidak dikirim ke channel).
     * Selama tersambung ke channel, Agora memegang sesi audio HP: MediaRecorder sering gagal start
     * atau hanya merekam hening (Android memberi mic ke aplikasi mode komunikasi). Jalur ini sama
     * dengan push-to-talk yang selalu berhasil. Return false kalau Live tidak tersambung/gagal.
     */
    public boolean startLocalRecording(String eventId) {
        if (engine == null || recording != null || !isConnected(eventId)) return false;
        // Agora 4.x hanya membuka mic kalau track mic dipublikasikan (publish=false → AudioRecord
        // tidak pernah start, file kosong; terbukti di logcat 7 Des). Jadi publish tapi di-mute dulu:
        // mute hanya menghentikan pengiriman, mic tetap merekam ke file. Anggota lain tidak mendengar.
        engine.muteLocalAudioStream(true);
        engine.enableLocalAudio(true);
        ChannelMediaOptions opts = new ChannelMediaOptions();
        opts.publishMicrophoneTrack = true;
        engine.updateChannelMediaOptions(opts);
        engine.muteLocalAudioStream(true);
        recording = new File(app.getCacheDir(), "voice_" + System.currentTimeMillis() + ".aac");
        int rc = engine.startAudioRecording(recordingConfig(recording));
        if (rc != 0) {
            Log.w(TAG, "startAudioRecording (VN) = " + rc);
            recording = null;
            releaseMic();
            return false;
        }
        return true;
    }

    /** Hentikan rekaman VN lewat Agora. Return file (atau null kalau kosong/gagal). */
    @Nullable
    public File stopLocalRecording() {
        return stopTalking();
    }

    /** Hanya suara mic sendiri (bukan suara anggota lain yang sedang live). */
    private static AudioRecordingConfiguration recordingConfig(File f) {
        AudioRecordingConfiguration cfg = new AudioRecordingConfiguration();
        cfg.filePath = f.getAbsolutePath();
        cfg.fileRecordOption = Constants.AUDIO_FILE_RECORDING_MIC;
        cfg.quality = Constants.AUDIO_RECORDING_QUALITY_MEDIUM;
        cfg.sampleRate = 32000;
        return cfg;
    }

    /** Berhenti bicara. Return file rekaman (atau null). */
    @Nullable
    public File stopTalking() {
        if (engine == null) return null;
        engine.stopAudioRecording();
        File f = recording;
        recording = null;
        releaseMic();
        Log.i(TAG, "rekaman selesai: " + (f == null ? "null" : f.getName() + " " + f.length() + " byte"));
        return f != null && f.exists() && f.length() > 1024 ? f : null;
    }

    /** Lepas mic HP dari Agora (tetap mendengar). Dipanggil juga sebelum merekam VN biasa. */
    public void releaseMic() {
        if (engine == null || recording != null) return;
        engine.muteLocalAudioStream(true);
        ChannelMediaOptions opts = new ChannelMediaOptions();
        opts.publishMicrophoneTrack = false;
        if (channelEventId != null) engine.updateChannelMediaOptions(opts);
        engine.enableLocalAudio(false);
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
