package com.jejakkelana.app.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Salin/kompres gambar dari Uri ke file cache sebelum diunggah. */
public final class Files {

    private Files() {
    }

    /** JPEG maks 1600 px (hemat kuota Cloudinary & data). Return null kalau gagal. */
    public static File compressImage(Context c, Uri uri, int maxSize) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return null;
            return saveJpeg(c, scaleDown(bmp, maxSize), "img_");
        } catch (Exception e) {
            return null;
        }
    }

    public static Bitmap scaleDown(Bitmap bmp, int maxSize) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        float scale = Math.min(1f, maxSize / (float) Math.max(w, h));
        if (scale >= 1f) return bmp;
        return Bitmap.createScaledBitmap(bmp, Math.round(w * scale), Math.round(h * scale), true);
    }

    public static File saveJpeg(Context c, Bitmap bmp, String prefix) throws java.io.IOException {
        File f = new File(c.getCacheDir(), prefix + System.currentTimeMillis() + ".jpg");
        try (OutputStream out = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, out);
        }
        return f;
    }
}
