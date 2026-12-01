package com.jejakkelana.app.ui.home;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.databinding.ItemEventCardBinding;
import com.jejakkelana.app.databinding.ItemSectionHeaderBinding;
import com.jejakkelana.app.util.Fmt;

import java.util.ArrayList;
import java.util.List;

/** Kartu Event dikelompokkan: Sedang berlangsung, Akan datang, Arsip. */
public class EventListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnClick {
        void onEvent(HomeViewModel.Item item);
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_EVENT = 1;

    private final List<Object> rows = new ArrayList<>();
    private final OnClick onClick;

    public EventListAdapter(OnClick onClick) {
        this.onClick = onClick;
    }

    public void submit(Context c, List<HomeViewModel.Item> items) {
        rows.clear();
        addGroup(c, items, Event.ONGOING, R.string.home_section_ongoing);
        addGroup(c, items, Event.UPCOMING, R.string.home_section_upcoming);
        addGroup(c, items, Event.ARCHIVED, R.string.home_section_archived);
        notifyDataSetChanged();
    }

    private void addGroup(Context c, List<HomeViewModel.Item> items, String status, int title) {
        List<HomeViewModel.Item> group = new ArrayList<>();
        for (HomeViewModel.Item it : items) if (status.equals(it.event.status())) group.add(it);
        if (group.isEmpty()) return;
        // berlangsung & akan datang: yang paling dekat dulu; arsip: yang terbaru dulu
        group.sort((a, b) -> Event.ARCHIVED.equals(status)
                ? b.event.endDate().compareTo(a.event.endDate())
                : a.event.startDate().compareTo(b.event.startDate()));
        rows.add(c.getString(title));
        rows.addAll(group);
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position) instanceof String ? TYPE_HEADER : TYPE_EVENT;
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            return new HeaderVH(ItemSectionHeaderBinding.inflate(inf, parent, false));
        }
        return new EventVH(ItemEventCardBinding.inflate(inf, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object row = rows.get(position);
        if (holder instanceof HeaderVH) {
            ((HeaderVH) holder).b.title.setText((String) row);
            return;
        }
        HomeViewModel.Item it = (HomeViewModel.Item) row;
        ItemEventCardBinding b = ((EventVH) holder).b;
        Context c = b.getRoot().getContext();
        Event e = it.event;
        b.name.setText(e.name);
        b.meta.setText(c.getString(R.string.fmt_dot_join, e.destination, Fmt.dateRange(c, e.startDate(), e.endDate())));

        String status = e.status();
        int statusText, statusBg, statusFg, thumbBg;
        if (Event.ONGOING.equals(status)) {
            statusText = R.string.status_ongoing;
            statusBg = R.color.jk_primary;
            statusFg = R.color.white;
            thumbBg = R.color.jk_thumb_sky;
        } else if (Event.UPCOMING.equals(status)) {
            statusText = R.string.status_upcoming;
            statusBg = R.color.jk_amber_soft;
            statusFg = R.color.jk_amber_text;
            thumbBg = R.color.jk_amber_soft;
        } else {
            statusText = R.string.status_archived;
            statusBg = R.color.jk_lime_soft;
            statusFg = R.color.jk_green_text;
            thumbBg = R.color.jk_thumb_sage;
        }
        b.status.setText(statusText);
        b.status.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(c, statusBg)));
        b.status.setTextColor(ContextCompat.getColor(c, statusFg));
        b.thumb.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(c, thumbBg)));
        b.thumbIcon.setImageResource(Event.ARCHIVED.equals(status) ? R.drawable.ic_sparkle : R.drawable.ic_map);

        b.role.setText(Member.ORGANIZER.equals(it.role) ? R.string.role_organizer : R.string.role_member);
        b.role.setVisibility(it.role == null ? android.view.View.GONE : android.view.View.VISIBLE);
        b.unread.setVisibility(it.unread > 0 ? android.view.View.VISIBLE : android.view.View.GONE);
        b.unread.setText(it.unread > 99 ? "99+" : String.valueOf(it.unread));
        b.getRoot().setOnClickListener(v -> onClick.onEvent(it));
    }

    static class HeaderVH extends RecyclerView.ViewHolder {
        final ItemSectionHeaderBinding b;

        HeaderVH(ItemSectionHeaderBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    static class EventVH extends RecyclerView.ViewHolder {
        final ItemEventCardBinding b;

        EventVH(ItemEventCardBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
