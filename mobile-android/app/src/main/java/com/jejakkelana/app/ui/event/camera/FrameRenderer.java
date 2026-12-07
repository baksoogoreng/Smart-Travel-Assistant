package com.jejakkelana.app.ui.event.camera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.jejakkelana.app.R;

/**
 * Menggabungkan foto + frame milestone (Figma "Milestone Frame / 10K") ke satu bitmap 1080×1350:
 * kartu kuning, badge "10K STEPS", stempel "10.000 LANGKAH", stiker lokasi, caption & pill JejakKelana.
 */
public final class FrameRenderer {

    public static final int W = 1080, H = 1350;

    public static class Spec {
        public String badge;        // "10K STEPS" (null = tanpa badge)
        public String stamp;        // "10.000" (null = tanpa stempel)
        public String stampSub;     // "LANGKAH"
        public String place;        // "Asakusa, Tokyo"
        public String caption;      // "10K Steps in Japan 🇯🇵"
        public String sub;          // "10.248 langkah · 7,6 km · 4 Des 2026"
        public boolean blueTheme;   // frame kota (biru) vs milestone (kuning)
    }

    private FrameRenderer() {
    }

    /** Tanpa frame: hanya crop ke 4:5. */
    public static Bitmap plain(Bitmap photo) {
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        drawCover(c, photo, new RectF(0, 0, W, H), 0);
        return out;
    }

    /**
     * Frame kustom organizer: hasil mengikuti rasio gambar frame (mis. 346×616 → 1080×1923), foto di-crop
     * ke rasio itu lalu frame (transparan) ditimpa penuh. Tinggi dibatasi 9:21 supaya tidak ekstrem.
     */
    public static Bitmap overlay(Bitmap photo, Bitmap frame) {
        float ratio = frame.getWidth() > 0 ? (float) frame.getHeight() / frame.getWidth() : (float) H / W;
        int h = Math.round(W * Math.max(0.5f, Math.min(ratio, 21f / 9f)));
        Bitmap out = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        drawCover(c, photo, new RectF(0, 0, W, h), 0);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(frame, null, new RectF(0, 0, W, h), p);
        return out;
    }

    public static Bitmap render(Context ctx, Bitmap photo, Spec s) {
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Typeface extra = font(ctx, R.font.inter_extrabold);
        Typeface bold = font(ctx, R.font.inter_bold);
        Typeface regular = font(ctx, R.font.inter_regular);

        // latar kartu
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        int top = s.blueTheme ? 0xFF46A8FF : 0xFFFFD56B;
        int bottom = s.blueTheme ? 0xFF006FFF : 0xFFFFB318;
        bg.setShader(new LinearGradient(0, 0, 0, H, top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, bg);

        // foto dengan bingkai putih
        RectF photoRect = new RectF(48, 48, W - 48, H - 330);
        Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
        white.setColor(Color.WHITE);
        RectF border = new RectF(photoRect.left - 10, photoRect.top - 10, photoRect.right + 10, photoRect.bottom + 10);
        c.drawRoundRect(border, 44, 44, white);
        drawCover(c, photo, photoRect, 36);

        // badge "10K STEPS" kiri atas
        if (s.badge != null) {
            Paint t = text(bold, 44, 0xFF006FFF);
            float w = t.measureText(s.badge) + 56;
            RectF pill = new RectF(photoRect.left + 28, photoRect.top + 28, photoRect.left + 28 + w, photoRect.top + 112);
            c.drawRoundRect(pill, 42, 42, white);
            c.drawText(s.badge, pill.left + 28, pill.centerY() + 16, t);
        }

        // stempel bulat kanan atas
        if (s.stamp != null) {
            float cx = W - 120, cy = 120, r = 108;
            Paint blue = new Paint(Paint.ANTI_ALIAS_FLAG);
            blue.setColor(0xFF006FFF);
            c.drawCircle(cx, cy, r, blue);
            Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
            dash.setStyle(Paint.Style.STROKE);
            dash.setStrokeWidth(6);
            dash.setColor(Color.WHITE);
            dash.setPathEffect(new DashPathEffect(new float[]{14, 10}, 0));
            c.drawCircle(cx, cy, r - 12, dash);
            c.save();
            c.rotate(12, cx, cy);
            Paint big = text(extra, 50, Color.WHITE);
            big.setTextAlign(Paint.Align.CENTER);
            c.drawText(s.stamp, cx, cy + 6, big);
            Paint small = text(bold, 24, 0xFFBFE045);
            small.setTextAlign(Paint.Align.CENTER);
            if (s.stampSub != null) c.drawText(s.stampSub, cx, cy + 44, small);
            c.restore();
        }

        // stiker lokasi kiri bawah foto
        if (s.place != null) {
            Paint t = text(bold, 38, Color.WHITE);
            t.setShadowLayer(8, 0, 2, 0x99000000);
            c.drawText(s.place, photoRect.left + 40, photoRect.bottom - 40, t);
        }

        // caption
        int dark = s.blueTheme ? Color.WHITE : 0xFF1D2433;
        int subColor = s.blueTheme ? 0xE6FFFFFF : 0xFF4A3A10;
        if (s.caption != null) c.drawText(s.caption, 64, H - 210, text(extra, 62, dark));
        if (s.sub != null) c.drawText(s.sub, 64, H - 150, text(regular, 36, subColor));

        // pill JejakKelana
        Paint brand = text(extra, 36, 0xFF006FFF);
        brand.setTextSkewX(-0.2f);
        String name = ctx.getString(R.string.app_name);
        float bw = brand.measureText(name) + 56;
        RectF pill = new RectF(W - 64 - bw, H - 250, W - 64, H - 180);
        c.drawRoundRect(pill, 35, 35, white);
        c.drawText(name, pill.left + 28, pill.centerY() + 13, brand);
        return out;
    }

    private static Paint text(@Nullable Typeface tf, float size, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (tf != null) p.setTypeface(tf);
        p.setTextSize(size);
        p.setColor(color);
        return p;
    }

    @Nullable
    private static Typeface font(Context c, int res) {
        try {
            return ResourcesCompat.getFont(c, res);
        } catch (Exception e) {
            return null;
        }
    }

    /** Gambar foto "center crop" ke dalam rect dengan sudut membulat. */
    private static void drawCover(Canvas c, Bitmap photo, RectF dst, float radius) {
        float scale = Math.max(dst.width() / photo.getWidth(), dst.height() / photo.getHeight());
        float dx = dst.left + (dst.width() - photo.getWidth() * scale) / 2f;
        float dy = dst.top + (dst.height() - photo.getHeight() * scale) / 2f;
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate(dx, dy);
        BitmapShader shader = new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(m);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(shader);
        c.drawRoundRect(dst, radius, radius, p);
    }
}
