package com.jejakkelana.app.ui.common;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;

import com.jejakkelana.app.R;

/** Ikon, warna thumbnail, dan label untuk kategori tempat / itinerary. */
public final class Category {

    private Category() {
    }

    @DrawableRes
    public static int icon(String category) {
        if (category == null) return R.drawable.ic_pin;
        switch (category) {
            case "attraction":
                return R.drawable.ic_torii;
            case "food":
                return R.drawable.ic_bowl;
            case "cafe":
                return R.drawable.ic_coffee;
            case "museum":
                return R.drawable.ic_museum;
            case "park":
                return R.drawable.ic_tree;
            case "shopping":
                return R.drawable.ic_bag;
            case "landmark":
                return R.drawable.ic_tower;
            case "transport":
                return R.drawable.ic_route;
            default:
                return R.drawable.ic_pin;
        }
    }

    @ColorRes
    public static int thumb(String category) {
        if (category == null) return R.color.jk_thumb_sky;
        switch (category) {
            case "food":
            case "cafe":
            case "museum":
                return R.color.jk_thumb_sage;
            case "park":
                return R.color.jk_lime_soft;
            case "shopping":
                return R.color.jk_amber_soft;
            default:
                return R.color.jk_thumb_sky;
        }
    }

    @StringRes
    public static int label(String category) {
        if (category == null) return R.string.cat_other;
        switch (category) {
            case "attraction":
                return R.string.cat_attraction;
            case "food":
                return R.string.cat_food;
            case "cafe":
                return R.string.cat_cafe;
            case "museum":
                return R.string.cat_museum;
            case "park":
                return R.string.cat_park;
            case "shopping":
                return R.string.cat_shopping;
            case "landmark":
                return R.string.cat_landmark;
            case "transport":
                return R.string.cat_transport;
            default:
                return R.string.cat_other;
        }
    }
}
