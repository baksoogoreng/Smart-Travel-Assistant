package com.jejakkelana.app.ui.event.chat;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.model.Message;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.ItemMsgAnnouncementBinding;
import com.jejakkelana.app.databinding.ItemMsgInBinding;
import com.jejakkelana.app.databinding.ItemMsgOutBinding;
import com.jejakkelana.app.databinding.ItemMsgSystemBinding;
import com.jejakkelana.app.databinding.ViewMsgBodyBinding;
import com.jejakkelana.app.ui.common.Avatars;
import com.jejakkelana.app.ui.common.Category;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.util.Fmt;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Daftar pesan chat: teks, voice, pengumuman, foto, tempat, sistem (F4, F5). */
public class MessageAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onPlay(Message m);

        void onLongPress(Message m);

        void onSystemAction(Message m);

        void onPlace(Message m);

        void onPhoto(Message m);
    }

    private static final int T_IN = 1, T_OUT = 2, T_SYSTEM = 3, T_ANNOUNCEMENT = 4;

    private final List<Message> items = new ArrayList<>();
    private final Listener listener;
    private ZoneId eventZone = ZoneId.systemDefault();
    private List<Member> members = new ArrayList<>();
    private String playingId;
    private float playingProgress;
    private boolean playing;

    public MessageAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<Message> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    public void setContext(ZoneId zone, List<Member> members) {
        this.eventZone = zone;
        this.members = members == null ? new ArrayList<>() : members;
        notifyDataSetChanged();
    }

    /** Update progress pemutar tanpa membuat ulang semua item. */
    public void setPlayback(@Nullable String id, boolean isPlaying, float progress) {
        String old = playingId;
        playingId = id;
        playing = isPlaying;
        playingProgress = progress;
        for (int i = 0; i < items.size(); i++) {
            String mid = items.get(i).id;
            if (mid.equals(old) || mid.equals(id)) notifyItemChanged(i, "playback");
        }
    }

    @Override
    public int getItemViewType(int position) {
        Message m = items.get(position);
        if (Message.SYSTEM.equals(m.type)) return T_SYSTEM;
        if (Message.ANNOUNCEMENT.equals(m.type) && !m.deleted) return T_ANNOUNCEMENT;
        return Fs.uid() != null && Fs.uid().equals(m.senderId) ? T_OUT : T_IN;
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        switch (viewType) {
            case T_SYSTEM:
                return new SystemVH(ItemMsgSystemBinding.inflate(inf, parent, false));
            case T_ANNOUNCEMENT:
                return new AnnouncementVH(ItemMsgAnnouncementBinding.inflate(inf, parent, false));
            case T_OUT:
                return new OutVH(ItemMsgOutBinding.inflate(inf, parent, false));
            default:
                return new InVH(ItemMsgInBinding.inflate(inf, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
        Message m = items.get(position);
        Context c = h.itemView.getContext();
        if (h instanceof SystemVH) {
            bindSystem(((SystemVH) h).b, m, c);
        } else if (h instanceof AnnouncementVH) {
            bindAnnouncement(((AnnouncementVH) h).b, m, c);
        } else if (h instanceof OutVH) {
            bindBody(((OutVH) h).b.body, m, c, true);
        } else if (h instanceof InVH) {
            ItemMsgInBinding b = ((InVH) h).b;
            String name = UserDirectory.name(m.senderId, c.getString(R.string.someone));
            Avatars.bind(b.avatar, m.senderId, name);
            bindBody(b.body, m, c, false);
        }
        h.itemView.setOnLongClickListener(v -> {
            if (!m.deleted && !Message.SYSTEM.equals(m.type)) listener.onLongPress(m);
            return true;
        });
    }

    private boolean isOrganizer(String uid) {
        for (Member mem : members) if (mem.uid.equals(uid)) return mem.isOrganizer();
        return false;
    }

    private String metaLine(Context c, Message m) {
        String time = Fmt.time(c, m.createdAt, ZoneId.systemDefault()); // jam chat pakai zona HP
        int heard = m.listenedBy == null ? 0 : m.listenedBy.size();
        if (m.isVoice() && heard > 0) {
            return c.getString(R.string.fmt_dot_join, time, c.getResources().getQuantityString(R.plurals.listened_count, heard, heard));
        }
        return time;
    }

    private void bindBody(ViewMsgBodyBinding b, Message m, Context c, boolean mine) {
        int textColor = ContextCompat.getColor(c, mine ? R.color.white : R.color.jk_text);
        int metaColor = mine ? 0xCCFFFFFF : ContextCompat.getColor(c, R.color.jk_text_tertiary);
        b.text.setTextColor(textColor);
        b.transcript.setTextColor(mine ? 0xE6FFFFFF : ContextCompat.getColor(c, R.color.jk_text_secondary));
        b.meta.setTextColor(metaColor);
        b.duration.setTextColor(textColor);
        b.meta.setText(metaLine(c, m));

        Ui.show(b.nameRow, !mine);
        if (!mine) {
            String name = UserDirectory.name(m.senderId, c.getString(R.string.someone));
            b.sender.setText(isOrganizer(m.senderId) ? c.getString(R.string.chat_sender_organizer, name) : name);
            b.sender.setTextColor(Avatars.colorFor(m.senderId));
            Ui.show(b.liveBadge, m.wasLive);
        }

        Ui.show(b.photo, false);
        Ui.show(b.place.getRoot(), false);
        Ui.show(b.voiceRow, false);
        Ui.show(b.transcript, false);
        Ui.show(b.replyBox, false);
        Ui.show(b.text, false);

        if (m.deleted) {
            b.text.setText(R.string.chat_deleted);
            b.text.setAlpha(0.7f);
            Ui.show(b.text, true);
            return;
        }
        b.text.setAlpha(1f);

        if (m.replyTo != null && m.replyTo.get("imageUrl") != null) {
            Ui.show(b.replyBox, true);
            b.replyText.setTextColor(textColor);
            Glide.with(b.replyImage).load(String.valueOf(m.replyTo.get("imageUrl"))).centerCrop().into(b.replyImage);
        }
        if (m.isVoice()) {
            Ui.show(b.voiceRow, true);
            b.wave.setSeed(m.id, 18);
            if (mine) {
                b.wave.setColors(0xFFFFFFFF, 0x66FFFFFF);
                b.play.setBackgroundTintList(ColorStateList.valueOf(0xFFFFFFFF));
                Ui.tint(b.play, R.color.jk_primary);
            } else {
                b.wave.setColors(ContextCompat.getColor(c, R.color.jk_primary), 0x55006FFF);
                b.play.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(c, R.color.jk_primary)));
                Ui.tint(b.play, R.color.white);
            }
            bindPlayback(b.play, b.wave, m);
            b.duration.setText(Fmt.duration(m.durationSec == null ? 0 : m.durationSec));
            b.play.setOnClickListener(v -> listener.onPlay(m));
            if (m.transcript != null && !m.transcript.isEmpty()) {
                b.transcript.setText(c.getString(R.string.chat_transcript, m.transcript));
                Ui.show(b.transcript, true);
            }
        }
        if (Message.PHOTO.equals(m.type) && m.imageUrl != null) {
            Ui.show(b.photo, true);
            Glide.with(b.photo).load(m.imageUrl).centerCrop().into(b.photo);
            b.photo.setOnClickListener(v -> listener.onPhoto(m));
        }
        if (Message.PLACE.equals(m.type)) {
            Ui.show(b.place.getRoot(), true);
            b.place.placeName.setText(m.placeName);
            b.place.placeMeta.setText(c.getString(R.string.chat_place_meta, c.getString(Category.label(m.placeCategory))));
            b.place.thumbBg.setBackgroundTintList(ContextCompat.getColorStateList(c, Category.thumb(m.placeCategory)));
            b.place.thumbIcon.setImageResource(Category.icon(m.placeCategory));
            if (m.imageUrl != null) Glide.with(b.place.thumb).load(m.imageUrl).centerCrop().into(b.place.thumb);
            else Glide.with(b.place.thumb).clear(b.place.thumb);
            b.place.getRoot().setOnClickListener(v -> listener.onPlace(m));
        }
        if (m.meetingPoint) {
            // foto/catatan titik kumpul dari organizer: beri judul tebal di atas catatan
            String title = c.getString(R.string.meeting_pinned_title, m.meetingName == null ? "" : m.meetingName);
            String body = m.text == null || m.text.isEmpty() ? title : title + "\n" + m.text;
            android.text.SpannableString span = new android.text.SpannableString(body);
            span.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, title.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.text.setText(span);
            Ui.show(b.text, true);
        } else if (m.text != null && !m.text.isEmpty() && !m.isVoice()) {
            b.text.setText(m.text);
            Ui.show(b.text, true);
        }
    }

    private void bindPlayback(android.widget.ImageView play, com.jejakkelana.app.ui.common.WaveformView wave, Message m) {
        boolean isCurrent = m.id.equals(playingId);
        play.setImageResource(isCurrent && playing ? R.drawable.ic_pause : R.drawable.ic_play_fill);
        wave.setProgress(isCurrent ? playingProgress : 0f);
    }

    private void bindAnnouncement(ItemMsgAnnouncementBinding b, Message m, Context c) {
        String name = UserDirectory.name(m.senderId, c.getString(R.string.someone));
        b.meta.setText(c.getString(R.string.chat_announcement_meta, name, Fmt.time(c, m.createdAt, ZoneId.systemDefault())));
        boolean voice = m.audioUrl != null;
        Ui.show(b.voiceRow, voice);
        if (voice) {
            b.wave.setSeed(m.id, 26);
            b.wave.setColors(ContextCompat.getColor(c, R.color.jk_amber_text), 0x66A66F00);
            bindPlayback(b.play, b.wave, m);
            b.duration.setText(Fmt.duration(m.durationSec == null ? 0 : m.durationSec));
            b.play.setOnClickListener(v -> listener.onPlay(m));
        }
        String text = voice ? (m.transcript == null ? null : c.getString(R.string.chat_transcript, m.transcript)) : m.text;
        b.text.setText(text);
        Ui.show(b.text, text != null && !text.isEmpty());
    }

    private void bindSystem(ItemMsgSystemBinding b, Message m, Context c) {
        b.text.setText(SystemText.of(c, m, eventZone));
        boolean sos = "sos".equals(m.systemCode);
        int bg = sos ? R.color.jk_red : "milestone".equals(m.systemCode) ? R.color.jk_amber_soft
                : "checkin".equals(m.systemCode) || "sos_resolved".equals(m.systemCode) ? R.color.jk_lime_soft : R.color.jk_primary_soft;
        int fg = sos ? R.color.white : "milestone".equals(m.systemCode) ? R.color.jk_amber_dark
                : "checkin".equals(m.systemCode) || "sos_resolved".equals(m.systemCode) ? R.color.jk_green_text : R.color.jk_text_chip;
        b.text.setBackgroundTintList(ContextCompat.getColorStateList(c, bg));
        b.text.setTextColor(ContextCompat.getColor(c, fg));
        String photoUrl = null;
        Ui.show(b.photo, false);
        int action = 0;
        if (sos) action = R.string.chat_sos_action;
        else if ("event_ended".equals(m.systemCode)) action = R.string.chat_recap_action;
        else if (m.systemCode != null && m.systemCode.startsWith("itinerary_") && !"itinerary_deleted".equals(m.systemCode)) {
            action = R.string.chat_itinerary_action;
        } else if ("freetime_started".equals(m.systemCode)) action = R.string.chat_freetime_action;
        Ui.show(b.action, action != 0);
        if (action != 0) {
            b.action.setText(action);
            b.action.setOnClickListener(v -> listener.onSystemAction(m));
        }
        if (photoUrl != null) Glide.with(b.photo).load(photoUrl).into(b.photo);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position, @NonNull List<Object> payloads) {
        if (payloads.contains("playback")) {
            Message m = items.get(position);
            if (h instanceof OutVH) bindPlayback(((OutVH) h).b.body.play, ((OutVH) h).b.body.wave, m);
            else if (h instanceof InVH) bindPlayback(((InVH) h).b.body.play, ((InVH) h).b.body.wave, m);
            else if (h instanceof AnnouncementVH) bindPlayback(((AnnouncementVH) h).b.play, ((AnnouncementVH) h).b.wave, m);
            return;
        }
        super.onBindViewHolder(h, position, payloads);
    }

    static class InVH extends RecyclerView.ViewHolder {
        final ItemMsgInBinding b;

        InVH(ItemMsgInBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    static class OutVH extends RecyclerView.ViewHolder {
        final ItemMsgOutBinding b;

        OutVH(ItemMsgOutBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    static class SystemVH extends RecyclerView.ViewHolder {
        final ItemMsgSystemBinding b;

        SystemVH(ItemMsgSystemBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    static class AnnouncementVH extends RecyclerView.ViewHolder {
        final ItemMsgAnnouncementBinding b;

        AnnouncementVH(ItemMsgAnnouncementBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    @SuppressWarnings("unused")
    private static void hide(View v) {
        v.setVisibility(View.GONE);
    }
}
