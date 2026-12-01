package com.jejakkelana.app.ui.event.more.album;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Photo;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.ItemPolaroidBinding;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.util.Fmt;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Grid foto gaya polaroid (Album & Rekap). Rotasi kecil bergantian seperti desain Figma. */
public class PhotoGridAdapter extends RecyclerView.Adapter<PhotoGridAdapter.VH> {

    public interface Listener {
        void onPhoto(Photo p, int position);

        void onLongPress(Photo p);
    }

    private final List<Photo> items = new ArrayList<>();
    private final Listener listener;
    private ZoneId zone = ZoneId.systemDefault();
    private java.time.LocalDate startDate;

    public PhotoGridAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<Photo> list, ZoneId zone, java.time.LocalDate startDate) {
        this.zone = zone;
        this.startDate = startDate;
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    public List<Photo> items() {
        return items;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemPolaroidBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Photo p = items.get(position);
        Context c = h.b.getRoot().getContext();
        Glide.with(h.b.photo).load(p.imageUrl).centerCrop().into(h.b.photo);
        h.b.frame.setRotation(position % 2 == 0 ? -1.5f : 1.5f);
        String caption = p.caption != null && !p.caption.isEmpty() ? p.caption : p.placeName;
        if (caption == null && p.createdAt != null && startDate != null) {
            java.time.LocalDate d = p.createdAt.toDate().toInstant().atZone(zone).toLocalDate();
            caption = c.getString(R.string.schedule_day, (int) (d.toEpochDay() - startDate.toEpochDay()) + 1)
                    + " · " + Fmt.time(c, p.createdAt, zone);
        }
        h.b.caption.setText(caption);
        boolean milestone = p.hasMilestone();
        Ui.show(h.b.badge, milestone);
        if (milestone) {
            h.b.badge.setText(c.getString(R.string.album_badge_milestone, UserDirectory.name(p.uploaderId, "")));
        }
        h.b.getRoot().setOnClickListener(v -> listener.onPhoto(p, h.getBindingAdapterPosition()));
        h.b.getRoot().setOnLongClickListener(v -> {
            listener.onLongPress(p);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemPolaroidBinding b;

        VH(ItemPolaroidBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
