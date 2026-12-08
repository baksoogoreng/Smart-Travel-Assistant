package com.jejakkelana.app.ui.event.map;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.ItemMemberStatusBinding;
import com.jejakkelana.app.ui.common.Avatars;

import java.util.ArrayList;
import java.util.List;

/** Daftar status anggota di Peta Live / Anggota: Di luar area, Lokasi mati, Dalam area, Sudah kembali. */
public class MemberStatusAdapter extends RecyclerView.Adapter<MemberStatusAdapter.VH> {

    public static final int OUTSIDE = 0, OFFLINE = 1, INSIDE = 2, RETURNED = 3, LIVE = 4;

    public static class Row {
        public String uid;
        public int status;
        public String detail;
        public String phone;
        public boolean organizer;
    }

    public interface Listener {
        void onRow(Row row);

        void onAction(Row row);

        /** Tekan lama baris. Kembalikan true kalau ditangani. */
        default boolean onLongRow(Row row) {
            return false;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private final Listener listener;

    public MemberStatusAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<Row> list) {
        rows.clear();
        rows.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemMemberStatusBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Row r = rows.get(position);
        Context c = h.b.getRoot().getContext();
        Avatars.bind(h.b.avatar, h.b.photo, r.uid, UserDirectory.get(r.uid));
        String name = UserDirectory.name(r.uid, c.getString(R.string.someone));
        h.b.name.setText(r.organizer ? c.getString(R.string.chat_sender_organizer, name) : name);
        h.b.detail.setText(r.detail);
        int text, bg, fg;
        switch (r.status) {
            case OUTSIDE:
                text = R.string.status_outside;
                bg = R.color.jk_red_soft;
                fg = R.color.jk_red;
                break;
            case OFFLINE:
                text = R.string.status_offline;
                bg = R.color.jk_chip_muted;
                fg = R.color.jk_text_secondary;
                break;
            case RETURNED:
                text = R.string.status_returned;
                bg = R.color.jk_lime_soft;
                fg = R.color.jk_green_text;
                break;
            case INSIDE:
                text = R.string.status_inside;
                bg = R.color.jk_primary_soft;
                fg = R.color.jk_primary;
                break;
            default:
                text = R.string.status_live;
                bg = R.color.jk_primary_soft;
                fg = R.color.jk_primary;
        }
        h.b.status.setText(text);
        h.b.status.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(c, bg)));
        h.b.status.setTextColor(ContextCompat.getColor(c, fg));
        boolean urgent = r.status == OUTSIDE || r.status == OFFLINE;
        h.b.action.setIconResource(urgent && r.phone != null ? R.drawable.ic_phone : R.drawable.ic_chat);
        h.b.action.setContentDescription(c.getString(urgent && r.phone != null ? R.string.members_call : R.string.tab_chat));
        h.b.action.setOnClickListener(v -> listener.onAction(r));
        h.b.getRoot().setOnClickListener(v -> listener.onRow(r));
        h.b.getRoot().setOnLongClickListener(v -> listener.onLongRow(r));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemMemberStatusBinding b;

        VH(ItemMemberStatusBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
