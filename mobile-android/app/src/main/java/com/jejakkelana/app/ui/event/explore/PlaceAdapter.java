package com.jejakkelana.app.ui.event.explore;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.jejakkelana.app.R;
import com.jejakkelana.app.databinding.ItemPlaceCardBinding;
import com.jejakkelana.app.ui.common.Category;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.util.Fmt;

import java.util.ArrayList;
import java.util.List;

/** Kartu tempat bergambar (foto Wikimedia; tanpa foto → ilustrasi kategori). */
public class PlaceAdapter extends RecyclerView.Adapter<PlaceAdapter.VH> {

    public interface OnClick {
        void onPlace(PlaceRef place);
    }

    public static class Row {
        public PlaceRef place;
        public double distanceM;
        public List<String> tags = new ArrayList<>();
    }

    private final List<Row> rows = new ArrayList<>();
    private final OnClick onClick;

    public PlaceAdapter(OnClick onClick) {
        this.onClick = onClick;
    }

    public void submit(List<Row> list) {
        rows.clear();
        rows.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemPlaceCardBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Row r = rows.get(position);
        PlaceRef p = r.place;
        Context c = h.b.getRoot().getContext();
        h.b.name.setText(p.name);
        h.b.categoryBadge.setText(Category.label(p.category));
        h.b.distance.setText(Fmt.distance(c, r.distanceM));
        String sub = p.reason != null ? p.reason
                : c.getString(R.string.fmt_dot_join, c.getString(Category.label(p.category)),
                c.getString(R.string.place_walk_minutes, Fmt.walkMinutes(r.distanceM)));
        h.b.subtitle.setText(sub);
        h.b.photoBg.setBackgroundColor(ContextCompat.getColor(c, Category.thumb(p.category)));
        h.b.placeholderIcon.setImageResource(Category.icon(p.category));
        if (p.photoUrl != null) {
            h.b.photo.setVisibility(View.VISIBLE);
            Glide.with(h.b.photo).load(p.photoUrl).centerCrop().into(h.b.photo);
        } else {
            Glide.with(h.b.photo).clear(h.b.photo);
            h.b.photo.setVisibility(View.GONE);
        }
        h.b.tags.removeAllViews();
        for (String t : r.tags) {
            TextView tv = (TextView) LayoutInflater.from(c).inflate(R.layout.view_tag_dark, h.b.tags, false);
            tv.setText(t);
            h.b.tags.addView(tv);
        }
        Ui.show(h.b.tags, !r.tags.isEmpty());
        h.b.getRoot().setOnClickListener(v -> onClick.onPlace(p));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemPlaceCardBinding b;

        VH(ItemPlaceCardBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
