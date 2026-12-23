package com.jejakkelana.app.ui.event.recap;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.firebase.firestore.DocumentSnapshot;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.Photo;
import com.jejakkelana.app.data.repository.EventWrites;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.ActivityStoryViewerBinding;
import com.jejakkelana.app.ui.common.Avatars;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.Gallery;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tampilan stories (Figma "Recap – Story"): tap kiri/kanan pindah, tahan untuk jeda.
 * Balas (pesan chat dengan replyTo), like (likedBy), simpan ke galeri, bagikan ke chat.
 */
public class StoryViewerActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";
    private static final String EXTRA_IDS = "photoIds";
    private static final String EXTRA_START = "start";
    private static final long DURATION_MS = 5000;
    private static final long TICK_MS = 50;

    private ActivityStoryViewerBinding b;
    private String eventId;
    private Event event;
    private final List<Photo> photos = new ArrayList<>();
    private final List<LinearProgressIndicator> bars = new ArrayList<>();
    private int index;
    private long elapsed;
    private boolean paused;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!paused && !photos.isEmpty()) {
                elapsed += TICK_MS;
                if (index < bars.size()) bars.get(index).setProgress((int) (elapsed * 1000 / DURATION_MS));
                if (elapsed >= DURATION_MS) {
                    next();
                    return;
                }
            }
            handler.postDelayed(this, TICK_MS);
        }
    };

    public static Intent intentForPhoto(Context c, String eventId, String photoId) {
        ArrayList<String> ids = new ArrayList<>();
        ids.add(photoId);
        return intentForPhotos(c, eventId, ids, 0);
    }

    public static Intent intentForPhotos(Context c, String eventId, ArrayList<String> photoIds, int start) {
        return new Intent(c, StoryViewerActivity.class)
                .putExtra(EXTRA_EVENT, eventId)
                .putStringArrayListExtra(EXTRA_IDS, photoIds)
                .putExtra(EXTRA_START, start);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivityStoryViewerBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Ui.padTopForStatusBar(b.top);
        Ui.padBottomForNavBar(b.bottom);
        eventId = getIntent().getStringExtra(EXTRA_EVENT);
        ArrayList<String> ids = getIntent().getStringArrayListExtra(EXTRA_IDS);
        index = getIntent().getIntExtra(EXTRA_START, 0);
        if (eventId == null || ids == null || ids.isEmpty()) {
            finish();
            return;
        }
        b.close.setOnClickListener(v -> finish());
        View.OnTouchListener hold = (v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    paused = true;
                    return true;
                case MotionEvent.ACTION_UP:
                    paused = false;
                    if (ev.getEventTime() - ev.getDownTime() < 250) {
                        if (v == b.tapLeft) prev();
                        else next();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    paused = false;
                    return true;
                default:
                    return false;
            }
        };
        b.tapLeft.setOnTouchListener(hold);
        b.tapRight.setOnTouchListener(hold);
        b.reply.setOnFocusChangeListener((v, f) -> paused = f);
        b.reply.setOnEditorActionListener((v, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendReply();
                return true;
            }
            return false;
        });
        b.like.setOnClickListener(v -> toggleLike());
        b.download.setOnClickListener(v -> download());
        b.shareChat.setOnClickListener(v -> shareToChat());

        Fs.event(eventId).get().addOnSuccessListener(s -> {
            event = s.toObject(Event.class);
            if (event != null && event.isArchived()) {
                Ui.show(b.reply, false);
                Ui.show(b.shareChat, false);
            }
            if (!photos.isEmpty()) show();
        });
        loadPhotos(ids);
    }

    private void loadPhotos(List<String> ids) {
        Map<String, Photo> byId = new HashMap<>();
        int[] pending = {ids.size()};
        for (String id : ids) {
            Fs.photos(eventId).document(id).get().addOnCompleteListener(t -> {
                if (t.isSuccessful() && t.getResult() != null) {
                    DocumentSnapshot d = t.getResult();
                    Photo p = d.toObject(Photo.class);
                    if (p != null && p.imageUrl != null) byId.put(id, p);
                }
                if (--pending[0] == 0) {
                    for (String i : ids) if (byId.containsKey(i)) photos.add(byId.get(i));
                    if (photos.isEmpty()) {
                        Ui.toast(this, R.string.story_not_found);
                        finish();
                        return;
                    }
                    index = Math.max(0, Math.min(index, photos.size() - 1));
                    buildBars();
                    show();
                    handler.post(ticker);
                }
            });
        }
    }

    private void buildBars() {
        b.bars.removeAllViews();
        bars.clear();
        for (int i = 0; i < photos.size(); i++) {
            LinearProgressIndicator bar = new LinearProgressIndicator(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.setMarginStart(Ui.dp(this, 4));
            bar.setLayoutParams(lp);
            bar.setMax(1000);
            bar.setTrackThickness(Ui.dp(this, 3));
            bar.setTrackCornerRadius(Ui.dp(this, 2));
            bar.setIndicatorColor(0xFFFFFFFF);
            bar.setTrackColor(0x55FFFFFF);
            b.bars.addView(bar);
            bars.add(bar);
        }
    }

    private void show() {
        if (photos.isEmpty()) return;
        Photo p = photos.get(index);
        elapsed = 0;
        for (int i = 0; i < bars.size(); i++) bars.get(i).setProgress(i < index ? 1000 : 0);
        Glide.with(this).load(p.imageUrl).into(b.photo);
        // milestone: foto sudah ber-frame → tampilkan utuh di atas latar biru
        b.photo.setScaleType(p.hasMilestone() ? android.widget.ImageView.ScaleType.FIT_CENTER
                : android.widget.ImageView.ScaleType.CENTER_CROP);

        String uploader = UserDirectory.name(p.uploaderId, getString(R.string.someone));
        Avatars.bind(b.avatar, p.uploaderId, uploader);
        String day = "";
        String when = "";
        if (event != null && p.createdAt != null) {
            java.time.LocalDate d = p.createdAt.toDate().toInstant().atZone(event.zone()).toLocalDate();
            day = getString(R.string.schedule_day, event.dayIndex(d));
            when = getString(R.string.fmt_dot_join, Fmt.dateWithDay(this, d), Fmt.time(this, p.createdAt, event.zone()));
        }
        b.title.setText(p.hasMilestone() ? getString(R.string.story_title_milestone, uploader)
                : p.placeName != null ? getString(R.string.fmt_dot_join, day, p.placeName) : day);
        b.subtitle.setText(when.isEmpty() ? uploader : getString(R.string.story_subtitle, when, uploader));

        boolean milestone = p.hasMilestone();
        b.stickerCaption.setText(milestone ? getString(R.string.story_milestone_caption, uploader, Fmt.number(this, p.milestone)) : p.caption);
        Ui.show(b.stickerCaption, milestone || (p.caption != null && !p.caption.isEmpty()));
        b.stickerPlace.setText(p.placeName);
        Ui.show(b.stickerPlace, !milestone && p.placeName != null);
        Ui.show(b.stickerSteps, !milestone && p.steps != null && p.steps > 0);
        if (p.steps != null) b.stickerSteps.setText(getString(R.string.story_steps_sticker, Fmt.number(this, p.steps)));
        bindLike(p);
    }

    private void bindLike(Photo p) {
        boolean liked = p.likedBy != null && p.likedBy.contains(Fs.uid());
        b.like.setImageResource(liked ? R.drawable.ic_heart_fill : R.drawable.ic_heart);
        b.like.setImageTintList(ContextCompat.getColorStateList(this, liked ? R.color.jk_red : R.color.white));
    }

    private void next() {
        if (index < photos.size() - 1) {
            index++;
            show();
        } else {
            finish();
        }
    }

    private void prev() {
        if (index > 0) index--;
        show();
    }

    private Photo current() {
        return photos.isEmpty() ? null : photos.get(index);
    }

    private void toggleLike() {
        Photo p = current();
        if (p == null) return;
        boolean liked = p.likedBy != null && p.likedBy.contains(Fs.uid());
        if (p.likedBy == null) p.likedBy = new ArrayList<>();
        if (liked) p.likedBy.remove(Fs.uid());
        else p.likedBy.add(Fs.uid());
        EventWrites.like(eventId, p.id, !liked);
        bindLike(p);
    }

    private void sendReply() {
        Photo p = current();
        String text = b.reply.getText() == null ? "" : b.reply.getText().toString().trim();
        if (p == null || text.isEmpty()) return;
        Map<String, Object> replyTo = new HashMap<>();
        replyTo.put("type", "photo");
        replyTo.put("photoId", p.id);
        replyTo.put("imageUrl", p.imageUrl);
        EventWrites.sendText(eventId, text, false, replyTo);
        b.reply.setText("");
        b.reply.clearFocus();
        Ui.hideKeyboard(this);
        Ui.toast(this, R.string.story_reply_sent);
    }

    private void shareToChat() {
        Photo p = current();
        if (p == null) return;
        EventWrites.sendPhoto(eventId, p.imageUrl, p.id, p.caption);
        Ui.toast(this, R.string.story_shared);
    }


    private void download() {
        Photo p = current();
        if (p == null) return;
        paused = true;
        Glide.with(this).asBitmap().load(p.imageUrl).into(new CustomTarget<Bitmap>() {
            @Override
            public void onResourceReady(@NonNull Bitmap bmp, @Nullable Transition<? super Bitmap> t) {
                boolean ok = Gallery.save(StoryViewerActivity.this, bmp, "jejakkelana_" + p.id);
                Ui.toast(StoryViewerActivity.this, ok ? R.string.story_saved : R.string.err_unknown);
                paused = false;
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
                paused = false;
            }
        });
    }

    @Override
    protected void onPause() {
        paused = true;
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
