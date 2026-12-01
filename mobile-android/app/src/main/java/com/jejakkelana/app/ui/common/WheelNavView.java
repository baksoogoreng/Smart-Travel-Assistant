package com.jejakkelana.app.ui.common;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.drawable.DrawableCompat;

import com.jejakkelana.app.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Bottom navigation "Wheel" dari Figma: setengah lingkaran putih, 5 tab tersusun melengkung,
 * tab aktif memakai pill biru di atas "bump" putih. Digambar manual (bukan komponen Material).
 */
public class WheelNavView extends View {

    public interface OnItemSelected {
        void onSelected(int index);
    }

    /** Wheel diusap ke bawah → minta disembunyikan. */
    public interface OnSwipeDown {
        void onSwipeDown();
    }

    public static class Item {
        final Drawable icon;
        final String label;

        public Item(Drawable icon, String label) {
            this.icon = icon;
            this.label = label;
        }
    }

    /** Sudut tiap tab dari garis vertikal (derajat), dari kiri ke kanan. */
    private static final float[] ANGLES = {-55f, -28f, 0f, 28f, 55f};

    private final List<Item> items = new ArrayList<>();
    private final Paint wheelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activeLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final int inactiveColor;
    private final int activeColor;
    private int selected = 2;
    private int bottomInset;
    private OnItemSelected listener;
    private OnSwipeDown swipeListener;
    private float downX, downY;
    private boolean swiped;

    public WheelNavView(Context context) {
        this(context, null);
    }

    public WheelNavView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayerType(LAYER_TYPE_SOFTWARE, null); // untuk bayangan (setShadowLayer)
        inactiveColor = ContextCompat.getColor(context, R.color.jk_text_tertiary);
        activeColor = ContextCompat.getColor(context, R.color.jk_primary);
        wheelPaint.setColor(Color.WHITE);
        wheelPaint.setShadowLayer(dp(14), 0, -dp(2), 0x260D4561);
        pillPaint.setColor(activeColor);
        Typeface medium = ResourcesCompat.getFont(context, R.font.inter_medium);
        Typeface bold = ResourcesCompat.getFont(context, R.font.inter_bold);
        labelPaint.setTypeface(medium);
        labelPaint.setColor(inactiveColor);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        activeLabelPaint.setTypeface(bold);
        activeLabelPaint.setColor(activeColor);
        activeLabelPaint.setTextAlign(Paint.Align.CENTER);
        setContentDescription(null);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this, (v, insets) -> {
            int b = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            if (b != bottomInset) {
                bottomInset = b;
                requestLayout();
            }
            return insets;
        });
    }

    /** Tinggi wheel yang menutupi konten (untuk padding bawah daftar). */
    public static int coverHeight(View parent) {
        float density = parent.getResources().getDisplayMetrics().density;
        return Math.round(parent.getWidth() / (360 * density) * 150 * density);
    }

    public void setItems(List<Item> newItems) {
        items.clear();
        items.addAll(newItems);
        invalidate();
    }

    public static Item item(Context c, @DrawableRes int icon, String label) {
        Drawable d = DrawableCompat.wrap(ContextCompat.getDrawable(c, icon).mutate());
        return new Item(d, label);
    }

    public void setOnItemSelected(OnItemSelected l) {
        listener = l;
    }

    public void setOnSwipeDown(OnSwipeDown l) {
        swipeListener = l;
    }

    @Nullable
    public String labelAt(int index) {
        return index >= 0 && index < items.size() ? items.get(index).label : null;
    }

    public void setSelected(int index, boolean notify) {
        if (index < 0 || index >= items.size()) return;
        selected = index;
        invalidate();
        if (notify && listener != null) listener.onSelected(index);
    }

    public int getSelected() {
        return selected;
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    /** Skala relatif terhadap lebar desain 360dp. */
    private float scale() {
        return getWidth() / dp(360);
    }

    private float centerX() {
        return getWidth() / 2f;
    }

    private float centerY() {
        return dp(240) * scale();
    }

    private float[] position(int i, boolean raised) {
        float s = scale();
        float r = (raised ? 165 : 150) * s * getResources().getDisplayMetrics().density;
        double a = Math.toRadians(ANGLES[i]);
        return new float[]{(float) (centerX() + r * Math.sin(a)), (float) (centerY() - r * Math.cos(a))};
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = Math.round(w / dp(360) * dp(196)) + bottomInset;
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (items.isEmpty()) return;
        float s = scale();
        canvas.drawCircle(centerX(), centerY(), dp(200) * s, wheelPaint);
        labelPaint.setTextSize(dp(10) * s);
        activeLabelPaint.setTextSize(dp(11) * s);
        int icon = Math.round(dp(22) * s);

        for (int i = 0; i < items.size() && i < ANGLES.length; i++) {
            boolean active = i == selected;
            float[] p = position(i, active);
            Item it = items.get(i);
            canvas.save();
            canvas.rotate(ANGLES[i] * 0.6f, p[0], p[1]);
            if (active) {
                canvas.drawCircle(p[0], p[1] + dp(6) * s, dp(46) * s, wheelPaint);
                rect.set(p[0] - dp(29) * s, p[1] - dp(21) * s, p[0] + dp(29) * s, p[1] + dp(21) * s);
                canvas.drawRoundRect(rect, dp(22) * s, dp(22) * s, pillPaint);
                DrawableCompat.setTint(it.icon, Color.WHITE);
                it.icon.setBounds(Math.round(p[0] - icon / 2f), Math.round(p[1] - icon / 2f),
                        Math.round(p[0] + icon / 2f), Math.round(p[1] + icon / 2f));
                it.icon.draw(canvas);
                canvas.drawText(it.label, p[0], p[1] + dp(36) * s, activeLabelPaint);
            } else {
                DrawableCompat.setTint(it.icon, inactiveColor);
                it.icon.setBounds(Math.round(p[0] - icon / 2f), Math.round(p[1] - icon / 2f - dp(6) * s),
                        Math.round(p[0] + icon / 2f), Math.round(p[1] + icon / 2f - dp(6) * s));
                it.icon.draw(canvas);
                canvas.drawText(it.label, p[0], p[1] + dp(18) * s, labelPaint);
            }
            canvas.restore();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            // hanya tangkap sentuhan di dalam lingkaran (area di luar tetap tembus ke konten)
            float dx = e.getX() - centerX(), dy = e.getY() - centerY();
            downX = e.getX();
            downY = e.getY();
            swiped = false;
            return Math.sqrt(dx * dx + dy * dy) <= dp(205) * scale();
        }
        if (e.getAction() == MotionEvent.ACTION_MOVE) {
            float mx = e.getX() - downX, my = e.getY() - downY;
            if (!swiped && my > dp(28) && my > Math.abs(mx)) {
                swiped = true;
                if (swipeListener != null) swipeListener.onSwipeDown();
            }
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_UP) {
            if (swiped) return true;
            int best = -1;
            double bestD = Double.MAX_VALUE;
            for (int i = 0; i < items.size() && i < ANGLES.length; i++) {
                float[] p = position(i, i == selected);
                double d = Math.hypot(e.getX() - p[0], e.getY() - p[1]);
                if (d < bestD) {
                    bestD = d;
                    best = i;
                }
            }
            if (best >= 0 && bestD < dp(44) * scale()) {
                performClick();
                if (best != selected) {
                    setSelected(best, true);
                } else if (listener != null) {
                    listener.onSelected(best);
                }
            }
            return true;
        }
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
