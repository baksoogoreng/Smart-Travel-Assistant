package com.jejakkelana.app.media;

import android.content.Context;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.SystemClock;

import java.io.File;

/** Rekam voice message (AAC/m4a, maks 60 detik). Butuh izin RECORD_AUDIO. */
public class VoiceRecorder {

    public static final int MAX_MS = 60_000;
    /** Rekaman lebih pendek dari ini dibuang (tap tidak sengaja). */
    public static final int MIN_MS = 700;

    private final Context context;
    private MediaRecorder recorder;
    private File file;
    private long startedAt;

    public VoiceRecorder(Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * Mulai merekam. Coba sumber MIC dulu; kalau gagal (beberapa HP menolak MIC saat audio
     * dalam mode komunikasi, mis. Live menyala) coba VOICE_COMMUNICATION.
     */
    public boolean start() {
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
            return true;
        } catch (Exception e) {
            android.util.Log.w("VoiceRecorder", "start(" + source + ") gagal", e);
            release();
            if (file != null) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            return false;
        }
    }

    public long elapsedMs() {
        return recorder == null ? 0 : SystemClock.elapsedRealtime() - startedAt;
    }

    /** Hentikan rekaman. Return file, atau null kalau terlalu pendek/gagal. */
    public File stop() {
        long elapsed = elapsedMs();
        try {
            if (recorder != null) recorder.stop();
        } catch (Exception e) {
            elapsed = 0; // stop() gagal kalau rekaman terlalu pendek
        }
        release();
        if (elapsed < MIN_MS && file != null) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            return null;
        }
        return file;
    }

    public void cancel() {
        try {
            if (recorder != null) recorder.stop();
        } catch (Exception ignored) {
        }
        release();
        if (file != null) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    public boolean isRecording() {
        return recorder != null;
    }

    private void release() {
        if (recorder != null) {
            recorder.release();
            recorder = null;
        }
    }
}
