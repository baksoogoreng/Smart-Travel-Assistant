package com.jejakkelana.app.ui.event.schedule;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.ItineraryItem;
import com.jejakkelana.app.databinding.ItemItineraryBinding;
import com.jejakkelana.app.ui.common.Category;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.util.Fmt;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Timeline itinerary satu hari: Selesai / Sekarang / Berikutnya / Diperbarui (F3). */
public class ItineraryAdapter extends RecyclerView.Adapter<ItineraryAdapter.VH> {

    public interface OnClick {
        void onItem(ItineraryItem item);
    }

    private final List<ItineraryItem> items = new ArrayList<>();
    private final OnClick onClick;
    @Nullable
    private OnClick onLongClick;
    /** Ketuk label meeting point pada jadwal yang sedang berlangsung -> navigasi. */
    @Nullable
    private OnClick onMeeting;
    private ZoneId zone = ZoneId.systemDefault();
    /** Organizer: tampilkan ikon ubah. */
    private boolean editable;
    /** Daftar item di luar tanggal Event: semua merah + label "Di luar tanggal". */
    private boolean outOfRange;

    public ItineraryAdapter(OnClick onClick) {
        this.onClick = onClick;
    }

    public ItineraryAdapter outOfRange() {
        outOfRange = true;
        return this;
    }

    public void setOnLongClick(@Nullable OnClick l) {
        onLongClick = l;
    }

    public void setOnMeeting(@Nullable OnClick l) {
        onMeeting = l;
    }

    public void setEditable(boolean on) {
        if (editable == on) return;
        editable = on;
        notifyDataSetChanged();
    }

    public void submit(List<ItineraryItem> list, ZoneId zone) {
        this.zone = zone;
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemItineraryBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        ItineraryItem it = items.get(position);
        Context c = h.b.getRoot().getContext();
        Instant now = Instant.now();
        boolean isNow = !outOfRange && it.isNow(now), done = !outOfRange && it.isDone(now) && !isNow;
        boolean updated = !outOfRange && it.recentlyUpdated(now);
        boolean next = !isNow && !done && isFirstUpcoming(position, now);

        h.b.number.setText(String.valueOf(position + 1));
        h.b.number.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(c,
                outOfRange ? R.color.jk_red : isNow ? R.color.jk_primary : done ? R.color.jk_lime_dark : R.color.jk_teal_mid)));
        h.b.rail.setVisibility(position == items.size() - 1 ? View.INVISIBLE : View.VISIBLE);
        String time = Fmt.timeRange(c, it.start(), it.end(), zone);
        // di luar tanggal: tampilkan tanggalnya juga supaya jelas hari mana yang hilang
        h.b.time.setText(outOfRange && it.start() != null
                ? c.getString(R.string.fmt_comma_join, Fmt.dateWithDay(c, it.start().atZone(zone).toLocalDate()), time) : time);
        h.b.title.setText(it.title);
        h.b.notes.setText(it.notes);
        Ui.show(h.b.notes, it.notes != null && !it.notes.isEmpty());

        int statusText = 0, bg = R.color.jk_chip_muted, fg = R.color.jk_text_secondary;
        if (outOfRange) {
            statusText = R.string.itin_status_out_of_range;
            bg = R.color.jk_red;
            fg = R.color.white;
        } else if (isNow) {
            statusText = R.string.itin_status_now;
            bg = R.color.jk_primary;
            fg = R.color.white;
        } else if (updated) {
            statusText = R.string.itin_status_updated;
            bg = R.color.jk_amber_soft;
            fg = R.color.jk_amber_text;
        } else if (done) {
            statusText = R.string.itin_status_done;
        } else if (next) {
            statusText = R.string.itin_status_next;
            bg = R.color.jk_primary_soft;
            fg = R.color.jk_primary;
        }
        Ui.show(h.b.status, statusText != 0);
        if (statusText != 0) {
            h.b.status.setText(statusText);
            h.b.status.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(c, bg)));
            h.b.status.setTextColor(ContextCompat.getColor(c, fg));
        }
        h.b.card.setBackgroundResource(outOfRange ? R.drawable.bg_card_danger : isNow ? R.drawable.bg_card_highlight : R.drawable.bg_card);
        Ui.show(h.b.editIcon, editable);

        Ui.show(h.b.meeting, it.isMeetingPoint);
        boolean navMeeting = it.isMeetingPoint && isNow && it.hasLocation() && onMeeting != null && !outOfRange;
        if (it.isMeetingPoint) {
            String label = c.getString(R.string.itin_meeting_point, it.placeName != null ? it.placeName : it.title);
            h.b.meeting.setText(navMeeting ? c.getString(R.string.fmt_dot_join, label, c.getString(R.string.meeting_navigate)) : label);
        }
        h.b.meeting.setOnClickListener(navMeeting ? v -> onMeeting.onItem(it) : null);
        h.b.meeting.setClickable(navMeeting);
        h.b.tags.removeAllViews();
        List<String> tags = new ArrayList<>();
        if (it.category != null && !"other".equals(it.category)) tags.add(c.getString(Category.label(it.category)));
        if (it.tags != null) tags.addAll(it.tags);
        for (String t : tags) {
            TextView tv = (TextView) LayoutInflater.from(c).inflate(R.layout.view_tag, h.b.tags, false);
            tv.setText(t);
            h.b.tags.addView(tv);
        }
        Ui.show(h.b.tags, !tags.isEmpty());
        h.b.thumb.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(c, Category.thumb(it.category))));
        h.b.thumbIcon.setImageResource(Category.icon(it.category));
        h.b.getRoot().setAlpha(done ? 0.85f : 1f);
        h.b.card.setOnClickListener(v -> onClick.onItem(it));
        h.b.card.setOnLongClickListener(onLongClick == null ? null : v -> {
            onLongClick.onItem(it);
            return true;
        });
    }

    private boolean isFirstUpcoming(int position, Instant now) {
        for (int i = 0; i < position; i++) {
            ItineraryItem prev = items.get(i);
            if (!prev.isDone(now) && !prev.isNow(now)) return false;
        }
        return !outOfRange && items.get(position).start() != null && items.get(position).start().isAfter(now);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemItineraryBinding b;

        VH(ItemItineraryBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
