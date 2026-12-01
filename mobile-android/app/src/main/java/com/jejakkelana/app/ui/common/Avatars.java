package com.jejakkelana.app.ui.common;

import android.content.res.ColorStateList;
import android.widget.ImageView;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.jejakkelana.app.data.model.PublicUser;

/** Avatar huruf berwarna (R, D, S, ...) seperti desain; foto profil kalau ada. */
public final class Avatars {

    private static final int[] COLORS = {
            0xFF006FFF, 0xFFFFB318, 0xFF009EC2, 0xFF91A126, 0xFFE5484D, 0xFF7B8E99, 0xFF8E5CF7, 0xFF00A38C
    };

    private Avatars() {
    }

    public static int colorFor(String key) {
        if (key == null) return COLORS[0];
        return COLORS[Math.abs(key.hashCode()) % COLORS.length];
    }

    public static String initial(String name) {
        if (name == null || name.trim().isEmpty()) return "?";
        return name.trim().substring(0, 1).toUpperCase();
    }

    /** TextView berlatar lingkaran (@drawable/bg_circle). */
    public static void bind(TextView letter, String uid, String name) {
        letter.setText(initial(name));
        letter.setBackgroundTintList(ColorStateList.valueOf(colorFor(uid)));
    }

    /** Foto profil + huruf sebagai cadangan. */
    public static void bind(TextView letter, ImageView photo, String uid, PublicUser u) {
        String name = u == null ? null : u.name;
        bind(letter, uid, name);
        if (photo == null) return;
        if (u != null && u.photoUrl != null && !u.photoUrl.isEmpty()) {
            photo.setVisibility(android.view.View.VISIBLE);
            Glide.with(photo).load(u.photoUrl).circleCrop().into(photo);
        } else {
            photo.setVisibility(android.view.View.GONE);
        }
    }
}
