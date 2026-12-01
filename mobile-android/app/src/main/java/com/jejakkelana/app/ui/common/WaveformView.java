package com.jejakkelana.app.ui.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Random;

/** Gelombang suara dekoratif untuk bubble voice (tinggi batang stabil per pesan) + progress. */
public class WaveformView extends View {

    private final Paint played = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint idle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float[] heights = new float[0];
    private float progress;

    public WaveformView(Context c) {
        this(c, null);
    }

    public WaveformView(Context c, @Nullable AttributeSet a) {
        super(c, a);
        setColors(0xFF006FFF, 0x66006FFF);
        setSeed("x", 18);
    }

    public void setColors(int playedColor, int idleColor) {
        played.setColor(playedColor);
        idle.setColor(idleColor);
        invalidate();
    }

    public void setSeed(String seed, int bars) {
        Random rnd = new Random(seed == null ? 0 : seed.hashCode());
        heights = new float[bars];
        for (int i = 0; i < bars; i++) heights[i] = 0.25f + rnd.nextFloat() * 0.75f;
        invalidate();
    }

    public void setProgress(float p) {
        progress = Math.max(0f, Math.min(1f, p));
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int n = heights.length;
        if (n == 0) return;
        float w = getWidth(), h = getHeight();
        float gap = w / n;
        float barW = Math.max(2f, gap * 0.45f);
        for (int i = 0; i < n; i++) {
            float bh = h * heights[i];
            float x = i * gap + (gap - barW) / 2f;
            r.set(x, (h - bh) / 2f, x + barW, (h + bh) / 2f);
            canvas.drawRoundRect(r, barW, barW, (i + 0.5f) / n <= progress ? played : idle);
        }
    }
}
