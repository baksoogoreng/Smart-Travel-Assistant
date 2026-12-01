package com.jejakkelana.app.ui.common;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.util.TypedValue;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.ColorRes;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.snackbar.Snackbar;
import com.jejakkelana.app.data.remote.ApiError;

/** Helper UI kecil. */
public final class Ui {

    private Ui() {
    }

    public static int dp(Context c, float dp) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, c.getResources().getDisplayMetrics()));
    }

    public static int dp(float dp) {
        return Math.round(dp * Resources.getSystem().getDisplayMetrics().density);
    }

    public static int color(Context c, @ColorRes int res) {
        return ContextCompat.getColor(c, res);
    }

    public static void tint(ImageView v, @ColorRes int res) {
        ImageViewCompat.setImageTintList(v, ColorStateList.valueOf(color(v.getContext(), res)));
    }

    public static void toast(Context c, @StringRes int res) {
        Toast.makeText(c, res, Toast.LENGTH_SHORT).show();
    }

    public static void toast(Context c, CharSequence text) {
        Toast.makeText(c, text, Toast.LENGTH_SHORT).show();
    }

    public static void error(Context c, ApiError e) {
        if (c == null) return;
        Toast.makeText(c, ErrorText.of(c, e), Toast.LENGTH_LONG).show();
    }

    public static void snack(View anchor, CharSequence text) {
        Snackbar.make(anchor, text, Snackbar.LENGTH_LONG).show();
    }

    public static void show(View v, boolean visible) {
        if (v != null) v.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    public static void hideKeyboard(Activity a) {
        View v = a.getCurrentFocus();
        if (v == null) return;
        InputMethodManager imm = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    /** Padding sesuai status bar (atas) untuk header edge-to-edge. */
    public static void padTopForStatusBar(View v) {
        final int base = v.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(v, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(view.getPaddingLeft(), base + bars.top, view.getPaddingRight(), view.getPaddingBottom());
            return insets;
        });
    }

    /** Padding bawah sesuai navigation bar + keyboard. */
    public static void padBottomForNavBar(View v) {
        final int base = v.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(v, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(), base + bars.bottom);
            return insets;
        });
    }

    /** Padding atas + bawah sekaligus (layar sederhana). */
    public static void padSystemBars(View v) {
        final int top = v.getPaddingTop(), bottom = v.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(v, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            view.setPadding(view.getPaddingLeft(), top + bars.top, view.getPaddingRight(), bottom + bars.bottom);
            return insets;
        });
    }
}
