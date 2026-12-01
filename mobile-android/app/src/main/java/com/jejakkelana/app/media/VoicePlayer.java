package com.jejakkelana.app.media;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

/**
 * Satu pemutar voice untuk seluruh chat (hanya satu pesan diputar dalam satu waktu).
 * Listener menerima progress 0..1 untuk pesan yang sedang diputar.
 */
public final class VoicePlayer {

    public interface Listener {
        void onStateChanged(@Nullable String playingId, boolean playing, float progress, long positionMs);
    }

    private static VoicePlayer instance;

    private final ExoPlayer player;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String currentId;
    private Listener listener;
    private Runnable onCompleted;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            notifyListener();
            if (player.isPlaying()) handler.postDelayed(this, 100);
        }
    };

    private VoicePlayer(Context context) {
        player = new ExoPlayer.Builder(context.getApplicationContext()).build();
        player.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                handler.removeCallbacks(tick);
                if (isPlaying) handler.post(tick);
                notifyListener();
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) {
                    Runnable done = onCompleted;
                    currentId = null;
                    notifyListener();
                    if (done != null) done.run();
                }
            }
        });
    }

    public static VoicePlayer get(Context context) {
        if (instance == null) instance = new VoicePlayer(context);
        return instance;
    }

    public void setListener(@Nullable Listener l) {
        listener = l;
        notifyListener();
    }

    /** Putar / jeda pesan. onCompleted dipanggil saat selesai (untuk menandai "didengar"). */
    public void toggle(String id, String url, @Nullable Runnable onCompleted) {
        if (id.equals(currentId)) {
            if (player.isPlaying()) player.pause();
            else player.play();
            return;
        }
        currentId = id;
        this.onCompleted = onCompleted;
        player.setMediaItem(MediaItem.fromUri(url));
        player.prepare();
        player.play();
    }

    public void stop() {
        player.stop();
        currentId = null;
        notifyListener();
    }

    public boolean isPlaying(String id) {
        return id.equals(currentId) && player.isPlaying();
    }

    @Nullable
    public String currentId() {
        return currentId;
    }

    private void notifyListener() {
        if (listener == null) return;
        long dur = player.getDuration();
        float progress = dur > 0 ? Math.min(1f, player.getCurrentPosition() / (float) dur) : 0f;
        listener.onStateChanged(currentId, player.isPlaying(), progress, player.getCurrentPosition());
    }
}
