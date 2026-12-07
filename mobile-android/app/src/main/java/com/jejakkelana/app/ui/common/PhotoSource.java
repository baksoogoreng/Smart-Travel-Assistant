package com.jejakkelana.app.ui.common;

import android.Manifest;
import android.content.Context;
import android.net.Uri;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.jejakkelana.app.R;
import com.jejakkelana.app.util.Device;
import com.jejakkelana.app.util.Files;

import java.io.File;

/**
 * Ambil foto dari kamera atau galeri lalu kompres (maks 1600 px). Buat sebagai field Fragment
 * (launcher harus didaftarkan sebelum onCreate).
 */
public final class PhotoSource {

    public interface Callback {
        void onPhoto(File compressed);
    }

    private final Fragment fragment;
    private final Callback callback;
    @Nullable
    private Uri cameraUri;
    private final ActivityResultLauncher<PickVisualMediaRequest> pick;
    private final ActivityResultLauncher<Uri> take;
    private final ActivityResultLauncher<String> cameraPermission;

    public PhotoSource(Fragment fragment, Callback callback) {
        this.fragment = fragment;
        this.callback = callback;
        pick = fragment.registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), this::handle);
        take = fragment.registerForActivityResult(new ActivityResultContracts.TakePicture(), ok -> {
            if (Boolean.TRUE.equals(ok)) handle(cameraUri);
        });
        // app mendeklarasikan izin CAMERA (CameraX), jadi intent kamera juga butuh izin itu
        cameraPermission = fragment.registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) launchCamera();
            else Ui.toast(fragment.requireContext(), R.string.err_permission);
        });
    }

    /** Dialog: ambil foto / pilih dari galeri. */
    public void choose() {
        Context c = fragment.requireContext();
        String[] items = {c.getString(R.string.photo_source_camera), c.getString(R.string.photo_source_gallery)};
        new MaterialAlertDialogBuilder(c)
                .setItems(items, (d, i) -> {
                    if (i == 0) camera();
                    else pick.launch(new PickVisualMediaRequest.Builder()
                            .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
                })
                .show();
    }

    private void camera() {
        if (Device.has(fragment.requireContext(), Manifest.permission.CAMERA)) launchCamera();
        else cameraPermission.launch(Manifest.permission.CAMERA);
    }

    private void launchCamera() {
        Context c = fragment.requireContext();
        File dir = new File(c.getCacheDir(), "camera");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File f = new File(dir, "photo_" + System.currentTimeMillis() + ".jpg");
        cameraUri = FileProvider.getUriForFile(c, c.getPackageName() + ".files", f);
        take.launch(cameraUri);
    }

    private void handle(@Nullable Uri uri) {
        if (uri == null || fragment.getContext() == null) return;
        File f = Files.compressImage(fragment.requireContext(), uri, 1600);
        if (f == null) {
            Ui.toast(fragment.requireContext(), R.string.err_upload);
            return;
        }
        callback.onPhoto(f);
    }
}
