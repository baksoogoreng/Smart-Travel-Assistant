package com.jejakkelana.app.util;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** Simpan bitmap ke galeri HP (Pictures/JejakKelana). */
public final class Gallery {

    private Gallery() {
    }

    public static boolean save(Context c, Bitmap bmp, String name) {
        return saveUri(c, bmp, name) != null;
    }

    /** Simpan lalu kembalikan content Uri (bisa langsung dibagikan lewat ACTION_SEND). */
    public static Uri saveUri(Context c, Bitmap bmp, String name) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, name + ".jpg");
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/JejakKelana");
                Uri uri = c.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return null;
                try (OutputStream out = c.getContentResolver().openOutputStream(uri)) {
                    if (out == null) return null;
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, out);
                }
                return uri;
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "JejakKelana");
                if (!dir.exists() && !dir.mkdirs()) return null;
                File f = new File(dir, name + ".jpg");
                try (OutputStream out = new FileOutputStream(f)) {
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, out);
                }
                @SuppressWarnings("deprecation")
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DATA, f.getAbsolutePath());
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                return c.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            }
        } catch (Exception e) {
            return null;
        }
    }
}
