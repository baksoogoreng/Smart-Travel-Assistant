package com.jejakkelana.app.media;

import android.content.Context;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.SystemClock;

import androidx.annotation.Nullable;

import java.io.File;

/**
 * Rekam voice message (maks 60 detik). Butuh izin RECORD_AUDIO.
 *
 * Dua jalur, supaya tidak ada dua perekam yang berebut mic:
 * - Live (Agora) sedang tersambung → rekam lewat Agora (sama seperti push-to-talk, mic tidak dikirim ke channel).
 * - Live mati → MediaRecorder (AAC/m4a). Rekaman yang ternyata hening total (mic dipegang aplikasi lain)
 *   tidak dikirim; {@link #wasSilent()} bernilai true.
 */
public class VoiceRecorder {

    public static final int MAX_MS = 60_000;
    /** Rekaman lebih pendek dari ini dibuang (tap tidak sengaja). */
    public static final int MIN_MS = 700;
    private static final String TAG = "VoiceRecorder";

    private final Context context;
    @Nullable
    private final String liveEventId;
    private MediaRecorder recorder;
    private boolean viaLive;
    private boolean active;
    private File file;
    private long startedAt;
    private int maxAmplitude;
    private int samples;
    private boolean silent;

    /** @param liveEventId Event yang channel Live-nya mungkin tersambung (null = selalu MediaRecorder). */
    public VoiceRecorder(Context context, @Nullable String liveEventId) {
        this.context = context.getApplicationContext();
        this.liveEventId = liveEventId;
    }

    public boolean start() {
        LiveVoiceManager live = LiveVoiceManager.get(context);
        if (liveEventId != null && live.startLocalRecording(liveEventId)) {
            viaLive = true;
            active = true;
            startedAt = SystemClock.elapsedRealtime();
            android.util.Log.i(TAG, "rekam lewat Agora (Live tersambung)");
            return true;
        }
        // pastikan Agora tidak memegang mic sebelum MediaRecorder dibuka
        live.releaseMic();
        // MIC dulu; beberapa HP menolak MIC saat audio dalam mode komunikasi → VOICE_COMMUNICATION
        return start(MediaRecorder.AudioSource.MIC) || start(MediaRecorder.AudioSource.VOICE_COMMUNICATION);
    }

    private boolean start(int source) {
        try {
            file = new File(context.getCacheDir(), "voice_" + System.currentTimeMillis() + ".m4a");
            recorder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? new MediaRecorder(context) : new MediaRecorder();
            recorder.setAudioSource(source);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(64_000);
            recorder.setAudioSamplingRate(44_100);
            recorder.setMaxDuration(MAX_MS);
            recorder.setOutputFile(file.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            startedAt = SystemClock.elapsedRealtime();
            active = true;
            android.util.Log.i(TAG, "rekam lewat MediaRecorder (sumber " + source + ")");
            return true;
        } catch (Exception e) {
            android.util.Log.w(TAG, "start(" + source + ") gagal", e);
            releaseRecorder();
            if (file != null) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            return false;
        }
    }

    public long elapsedMs() {
        return active ? SystemClock.elapsedRealtime() - startedAt : 0;
    }

    /** Dipanggil berkala selama merekam (±5×/detik) untuk mendeteksi mic yang hening total. */
    public void sample() {
        if (recorder == null) return;
        try {
            maxAmplitude = Math.max(maxAmplitude, recorder.getMaxAmplitude());
            samples++;
        } catch (Exception ignored) {
        }
    }

    /** Hentikan rekaman. Return file, atau null kalau terlalu pendek, hening, atau gagal. */
    @Nullable
    public File stop() {
        long elapsed = elapsedMs();
        File out;
        if (viaLive) {
            out = LiveVoiceManager.get(context).stopLocalRecording();
        } else {
            try {
                if (recorder != null) recorder.stop();
            } catch (Exception e) {
                elapsed = 0; // stop() gagal kalau rekaman terlalu pendek / tidak ada data
            }
            releaseRecorder();
            out = file;
            // sampel pertama getMaxAmplitude selalu 0, jadi perlu beberapa sampel
            silent = elapsed >= MIN_MS && samples >= 4 && maxAmplitude == 0;
            if (silent) android.util.Log.w(TAG, "rekaman hening total, mic dipakai aplikasi lain?");
        }
        active = false;
        android.util.Log.i(TAG, "stop: " + (viaLive ? "agora" : "mediarecorder") + " " + elapsed + "ms, "
                + (out == null ? "file null" : out.length() + " byte") + ", maxAmp=" + maxAmplitude + ", silent=" + silent);
        if (elapsed < MIN_MS || silent || out == null || !out.exists() || out.length() < 1024) {
            if (out != null) {
                //noinspection ResultOfMethodCallIgnored
                out.delete();
            }
            return null;
        }
        return out;
    }

    public void cancel() {
        if (viaLive) {
            File f = LiveVoiceManager.get(context).stopLocalRecording();
            if (f != null) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        } else {
            try {
                if (recorder != null) recorder.stop();
            } catch (Exception ignored) {
            }
            releaseRecorder();
            if (file != null) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
        active = false;
    }

    public boolean isRecording() {
        return active;
    }

    /** true kalau rekaman terakhir (MediaRecorder) tidak menangkap suara sama sekali. */
    public boolean wasSilent() {
        return silent;
    }

    private void releaseRecorder() {
        if (recorder != null) {
            recorder.release();
            recorder = null;
        }
    }
}
