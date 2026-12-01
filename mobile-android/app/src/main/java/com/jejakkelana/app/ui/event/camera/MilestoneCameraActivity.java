package com.jejakkelana.app.ui.event.camera;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.location.Location;
import android.os.Bundle;
import android.net.Uri;
import android.text.InputFilter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.PhotoFrame;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.ApiError;
import com.jejakkelana.app.data.remote.CloudinaryUploader;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.data.repository.EventWrites;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.databinding.ActivityMilestoneCameraBinding;
import com.jejakkelana.app.databinding.ItemFrameChoiceBinding;
import com.jejakkelana.app.service.TrackingState;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.util.Device;
import com.jejakkelana.app.util.Files;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.Gallery;
import com.jejakkelana.app.util.LocaleUtil;
import com.jejakkelana.app.util.LocationHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Kamera ber-frame (F10, F11; Figma "Kamera – Foto Milestone"). CameraX → bitmap → FrameRenderer →
 * simpan ke galeri + unggah ke album Event (Cloudinary + photos/{id}) + bagikan ke chat.
 * milestone = 0 berarti mode foto biasa (dibuka dari Album).
 * Frame: template bawaan (tanpa, milestone 5K/10K/20K, kota) + frame kustom organizer (events/{id}/frames).
 * Organizer menambah frame lewat kotak "+" dan menghapusnya dengan tekan lama.
 */
public class MilestoneCameraActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";
    private static final String EXTRA_MILESTONE = "milestone";

    /** Pilihan frame: 0 = tanpa, 5000/10000/20000 = milestone, -1 = frame kota, -2 = frame kustom. */
    private static final long FRAME_NONE = 0, FRAME_CITY = -1, FRAME_CUSTOM = -2;
    private static final long MAX_FRAME_BYTES = 5L * 1024 * 1024;

    private ActivityMilestoneCameraBinding b;
    private String eventId;
    private long milestone;
    private long frame;
    private String mode = "photo"; // photo | milestone | group
    private boolean frontCamera;
    private int flashMode = ImageCapture.FLASH_MODE_OFF;
    private ImageCapture imageCapture;
    private Event event;
    private Location location;
    private Dto.ReverseGeocode area;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<PhotoFrame> customFrames = new ArrayList<>();
    private PhotoFrame customFrame;
    private Bitmap customBitmap;
    private boolean organizer;
    private ListenerRegistration framesReg;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickFrame =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), this::onFramePicked);

    private final ActivityResultLauncher<String> cameraPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startCamera();
                else {
                    Ui.toast(this, R.string.err_permission);
                    finish();
                }
            });

    public static Intent intent(Context c, String eventId, long milestone) {
        return new Intent(c, MilestoneCameraActivity.class).putExtra(EXTRA_EVENT, eventId).putExtra(EXTRA_MILESTONE, milestone);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivityMilestoneCameraBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Ui.padSystemBars(b.root);
        eventId = getIntent().getStringExtra(EXTRA_EVENT);
        milestone = getIntent().getLongExtra(EXTRA_MILESTONE, 0);
        if (milestone <= 0) {
            long daily = TrackingState.current().dailySteps;
            milestone = daily >= 20_000 ? 20_000 : daily >= 10_000 ? 10_000 : daily >= 5_000 ? 5_000 : 0;
        }
        mode = getIntent().getLongExtra(EXTRA_MILESTONE, 0) > 0 ? "milestone" : "photo";
        frame = "milestone".equals(mode) ? milestone : FRAME_NONE;

        b.close.setOnClickListener(v -> finish());
        b.flash.setOnClickListener(v -> toggleFlash());
        b.flip.setOnClickListener(v -> {
            frontCamera = !frontCamera;
            startCamera();
        });
        b.shutter.setOnClickListener(v -> capture());
        b.modePhoto.setOnClickListener(v -> setMode("photo"));
        b.modeMilestone.setOnClickListener(v -> setMode("milestone"));
        b.modeGroup.setOnClickListener(v -> setMode("group"));

        Fs.event(eventId).get().addOnSuccessListener(s -> {
            event = s.toObject(Event.class);
            buildFrames();
            bindOverlay();
        });
        Fs.members(eventId).document(Fs.uid()).get().addOnSuccessListener(s -> {
            organizer = "organizer".equals(s.getString("role"));
            buildFrames();
        });
        framesReg = Fs.frames(eventId).orderBy("createdAt", Query.Direction.ASCENDING).addSnapshotListener((q, e) -> {
            if (q == null) return;
            customFrames.clear();
            for (DocumentSnapshot d : q.getDocuments()) {
                PhotoFrame f = d.toObject(PhotoFrame.class);
                if (f != null && f.imageUrl != null) customFrames.add(f);
            }
            // frame terpilih dihapus organizer → kembali tanpa frame
            if (frame == FRAME_CUSTOM && (customFrame == null || !containsFrame(customFrame.id))) selectCustom(null);
            buildFrames();
        });
        LocationHelper.current(this, loc -> {
            location = loc;
            if (loc == null) return;
            Api.call(ApiClient.get().geocodeReverse(loc.getLatitude(), loc.getLongitude(), LocaleUtil.apiLang(this)), r -> {
                area = r;
                bindOverlay();
            }, null);
        });
        setMode(mode);
        if (Device.has(this, Manifest.permission.CAMERA)) startCamera();
        else cameraPermission.launch(Manifest.permission.CAMERA);
    }

    private void setMode(String m) {
        mode = m;
        if ("milestone".equals(m) && frame == FRAME_NONE) frame = milestone > 0 ? milestone : FRAME_CITY;
        if ("group".equals(m) && !frontCamera) {
            frontCamera = true;
            startCamera();
        }
        int active = ContextCompat.getColor(this, R.color.jk_amber);
        int idle = 0xB3FFFFFF;
        b.modePhoto.setTextColor("photo".equals(m) ? active : idle);
        b.modeMilestone.setTextColor("milestone".equals(m) ? active : idle);
        b.modeGroup.setTextColor("group".equals(m) ? active : idle);
        buildFrames();
        bindOverlay();
    }

    private void buildFrames() {
        b.frames.removeAllViews();
        List<Long> options = new ArrayList<>();
        options.add(FRAME_NONE);
        if (milestone >= 10_000) options.add(10_000L);
        if (milestone >= 5_000) options.add(5_000L);
        if (milestone >= 20_000) options.add(0, 20_000L);
        options.add(FRAME_CITY);
        for (long f : options) {
            ItemFrameChoiceBinding c = ItemFrameChoiceBinding.inflate(getLayoutInflater(), b.frames, false);
            boolean sel = f == frame;
            if (f == FRAME_NONE) {
                c.icon.setImageResource(R.drawable.ic_image);
                c.text.setText("");
                c.label.setText(R.string.camera_frame_none);
            } else if (f == FRAME_CITY) {
                c.icon.setImageResource(R.drawable.ic_pin);
                c.text.setText("");
                c.label.setText(cityName());
                c.box.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.jk_primary));
            } else {
                c.icon.setImageDrawable(null);
                c.text.setText(getString(R.string.tracker_k, f / 1000));
                c.label.setText(getString(R.string.tracker_k, f / 1000));
                c.box.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.jk_amber));
            }
            c.box.setForeground(sel ? ContextCompat.getDrawable(this, R.drawable.bg_frame_selected) : null);
            c.label.setTextColor(sel ? ContextCompat.getColor(this, R.color.jk_amber) : 0xFFFFFFFF);
            c.getRoot().setOnClickListener(v -> {
                frame = f;
                customFrame = null;
                customBitmap = null;
                buildFrames();
                bindOverlay();
            });
            b.frames.addView(c.getRoot());
        }
        // frame kustom organizer
        for (PhotoFrame pf : customFrames) {
            ItemFrameChoiceBinding c = ItemFrameChoiceBinding.inflate(getLayoutInflater(), b.frames, false);
            boolean sel = frame == FRAME_CUSTOM && customFrame != null && pf.id.equals(customFrame.id);
            c.text.setText("");
            c.label.setText(pf.name);
            c.icon.setImageTintList(null);
            ViewGroup.LayoutParams lp = c.icon.getLayoutParams();
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            c.icon.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            Glide.with(this).load(pf.imageUrl).into(c.icon);
            c.box.setForeground(sel ? ContextCompat.getDrawable(this, R.drawable.bg_frame_selected) : null);
            c.label.setTextColor(sel ? ContextCompat.getColor(this, R.color.jk_amber) : 0xFFFFFFFF);
            c.getRoot().setOnClickListener(v -> selectCustom(pf));
            c.getRoot().setOnLongClickListener(v -> {
                if (!organizer) return false;
                confirmDeleteFrame(pf);
                return true;
            });
            b.frames.addView(c.getRoot());
        }
        // organizer: tambah frame baru (selama Event belum arsip)
        if (organizer && (event == null || !event.isArchived())) {
            ItemFrameChoiceBinding c = ItemFrameChoiceBinding.inflate(getLayoutInflater(), b.frames, false);
            c.icon.setImageResource(R.drawable.ic_plus);
            c.text.setText("");
            c.label.setText(R.string.camera_frame_add);
            c.getRoot().setOnClickListener(v -> addFrameIntro());
            b.frames.addView(c.getRoot());
        }
    }

    private boolean containsFrame(String id) {
        for (PhotoFrame f : customFrames) if (f.id.equals(id)) return true;
        return false;
    }

    private void selectCustom(@Nullable PhotoFrame pf) {
        customFrame = pf;
        customBitmap = null;
        frame = pf == null ? FRAME_NONE : FRAME_CUSTOM;
        if (pf != null) {
            // bitmap penuh untuk render hasil akhir 1080×1350
            Glide.with(this).asBitmap().load(pf.imageUrl).override(FrameRenderer.W, FrameRenderer.H)
                    .into(new com.bumptech.glide.request.target.CustomTarget<Bitmap>() {
                        @Override
                        public void onResourceReady(@NonNull Bitmap res, @Nullable com.bumptech.glide.request.transition.Transition<? super Bitmap> t) {
                            if (customFrame == pf) customBitmap = res;
                        }

                        @Override
                        public void onLoadCleared(@Nullable android.graphics.drawable.Drawable placeholder) {
                        }
                    });
        }
        buildFrames();
        bindOverlay();
    }

    // ---------- kelola frame kustom (organizer) ----------

    private void addFrameIntro() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.camera_frame_add_title)
                .setMessage(R.string.camera_frame_add_hint)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.camera_frame_pick, (d, w) -> pickFrame.launch(new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build()))
                .show();
    }

    private void onFramePicked(@Nullable Uri uri) {
        if (uri == null) return;
        String mime = getContentResolver().getType(uri);
        if (!"image/png".equals(mime) && !"image/webp".equals(mime)) {
            Ui.toast(this, R.string.camera_frame_format);
            return;
        }
        File f = new File(getCacheDir(), "frame_" + System.currentTimeMillis() + ("image/png".equals(mime) ? ".png" : ".webp"));
        try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(f)) {
            if (in == null) throw new java.io.IOException("no stream");
            byte[] buf = new byte[16 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_FRAME_BYTES) {
                    Ui.toast(this, R.string.camera_frame_too_big);
                    return;
                }
                out.write(buf, 0, n);
            }
        } catch (Exception e) {
            Ui.toast(this, R.string.err_upload);
            return;
        }
        askFrameName(f, mime);
    }

    private void askFrameName(File f, String mime) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_input, null);
        TextInputLayout layout = view.findViewById(R.id.inputLayout);
        EditText input = view.findViewById(R.id.input);
        layout.setHint(getString(R.string.camera_frame_name));
        layout.setCounterEnabled(true);
        layout.setCounterMaxLength(40);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.camera_frame_add_title)
                .setView(view)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String name = input.getText() == null ? "" : input.getText().toString().trim();
                    uploadFrame(f, mime, name.isEmpty() ? getString(R.string.camera_frame_default_name) : name);
                })
                .show();
    }

    private void uploadFrame(File f, String mime, String name) {
        Ui.toast(this, R.string.chat_uploading);
        Context app = getApplicationContext();
        CloudinaryUploader.upload(CloudinaryUploader.KIND_FRAME, eventId, f, mime, new CloudinaryUploader.Listener() {
            @Override
            public void onUploaded(String url, double d) {
                Map<String, Object> doc = new HashMap<>();
                doc.put("name", name);
                doc.put("imageUrl", url);
                doc.put("createdBy", Fs.uid());
                doc.put("createdAt", FieldValue.serverTimestamp());
                Fs.frames(eventId).document().set(doc)
                        .addOnSuccessListener(x -> Ui.toast(app, R.string.camera_frame_added))
                        .addOnFailureListener(e -> Ui.toast(app, R.string.err_upload));
            }

            @Override
            public void onFailed(ApiError error) {
                Ui.error(app, error);
            }
        });
    }

    private void confirmDeleteFrame(PhotoFrame pf) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.camera_frame_delete_title)
                .setMessage(getString(R.string.camera_frame_delete_message, pf.name))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> Fs.frames(eventId).document(pf.id).delete())
                .show();
    }

    private String cityName() {
        if (area != null && area.city != null) return area.city;
        return event != null && event.destination != null ? event.destination : getString(R.string.camera_frame_city);
    }

    /** Pratinjau overlay frame sama dengan hasil render. */
    private void bindOverlay() {
        boolean custom = frame == FRAME_CUSTOM && customFrame != null;
        Ui.show(b.customOverlay, custom);
        if (custom) Glide.with(this).load(customFrame.imageUrl).into(b.customOverlay);
        else b.customOverlay.setImageDrawable(null);
        FrameRenderer.Spec s = spec();
        boolean framed = s != null;
        b.frameCard.setBackgroundResource(framed ? (s.blueTheme ? R.drawable.bg_story_blue : R.drawable.bg_milestone) : 0);
        b.frameCard.setPadding(framed ? Ui.dp(this, 10) : 0, framed ? Ui.dp(this, 10) : 0, framed ? Ui.dp(this, 10) : 0, framed ? Ui.dp(this, 10) : 0);
        ((android.widget.FrameLayout.LayoutParams) b.previewCard.getLayoutParams()).bottomMargin = framed ? Ui.dp(this, 86) : 0;
        b.previewCard.requestLayout();
        Ui.show(b.badge, framed && s.badge != null);
        Ui.show(b.stamp, framed && s.stamp != null);
        Ui.show(b.placeSticker, framed && s.place != null);
        Ui.show(b.caption, framed);
        Ui.show(b.captionSub, framed);
        b.frameTitle.setVisibility(framed || custom ? View.VISIBLE : View.INVISIBLE);
        if (custom) {
            b.frameTitle.setBackgroundResource(R.drawable.bg_pill);
            b.frameTitle.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.jk_amber));
            b.frameTitle.setPadding(Ui.dp(this, 14), Ui.dp(this, 5), Ui.dp(this, 14), Ui.dp(this, 5));
            b.frameTitle.setText(customFrame.name);
        }
        if (!framed) return;
        b.frameTitle.setBackgroundResource(R.drawable.bg_pill);
        b.frameTitle.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.jk_amber));
        b.frameTitle.setPadding(Ui.dp(this, 14), Ui.dp(this, 5), Ui.dp(this, 14), Ui.dp(this, 5));
        b.frameTitle.setText(frame > 0 ? getString(R.string.camera_frame_title, frame / 1000) : getString(R.string.camera_frame_city_title, cityName()));
        b.badge.setText(s.badge);
        b.stamp.setText(s.stamp == null ? "" : s.stamp + "\n" + s.stampSub);
        b.placeSticker.setText(s.place);
        b.caption.setText(s.caption);
        b.captionSub.setText(s.sub);
        int dark = s.blueTheme ? 0xFFFFFFFF : ContextCompat.getColor(this, R.color.jk_dark);
        b.caption.setTextColor(dark);
        b.captionSub.setTextColor(s.blueTheme ? 0xE6FFFFFF : ContextCompat.getColor(this, R.color.jk_amber_dark));
    }

    @Nullable
    private FrameRenderer.Spec spec() {
        if (frame == FRAME_NONE || frame == FRAME_CUSTOM) return null;
        FrameRenderer.Spec s = new FrameRenderer.Spec();
        String country = area != null && area.country != null ? area.country : (event != null ? event.destination : "");
        String flag = area != null && area.flag != null ? " " + area.flag : "";
        TrackingState t = TrackingState.current();
        long steps = Math.max(t.dailySteps, frame > 0 ? frame : 0);
        String date = Fmt.date(this, event != null ? event.today() : java.time.LocalDate.now());
        if (area != null) {
            String a = area.suburb != null ? area.suburb : area.city;
            s.place = a != null && area.city != null && !a.equals(area.city) ? getString(R.string.fmt_comma_join, a, area.city) : a;
        }
        if (frame > 0) {
            s.badge = getString(R.string.camera_badge, frame / 1000);
            s.stamp = Fmt.number(this, frame);
            s.stampSub = getString(R.string.camera_stamp_sub);
            s.caption = getString(R.string.camera_caption, frame / 1000, country) + flag;
            String dist = t.distanceM > 0 ? Fmt.distance(this, t.distanceM) : null;
            s.sub = dist != null ? getString(R.string.camera_sub_full, Fmt.number(this, steps), dist, date)
                    : getString(R.string.camera_sub, Fmt.number(this, steps), date);
        } else {
            s.blueTheme = true;
            s.caption = getString(R.string.camera_caption_city, cityName()) + flag;
            s.sub = event != null ? getString(R.string.fmt_dot_join, event.name, date) : date;
        }
        return s;
    }

    // ---------- CameraX ----------

    private void startCamera() {
        var future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(b.preview.getSurfaceProvider());
                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setFlashMode(flashMode)
                        .build();
                CameraSelector selector = frontCamera ? CameraSelector.DEFAULT_FRONT_CAMERA : CameraSelector.DEFAULT_BACK_CAMERA;
                provider.unbindAll();
                provider.bindToLifecycle(this, selector, preview, imageCapture);
            } catch (Exception e) {
                Ui.toast(this, R.string.camera_error);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void toggleFlash() {
        flashMode = flashMode == ImageCapture.FLASH_MODE_OFF ? ImageCapture.FLASH_MODE_ON : ImageCapture.FLASH_MODE_OFF;
        if (imageCapture != null) imageCapture.setFlashMode(flashMode);
        b.flash.setImageTintList(ContextCompat.getColorStateList(this, flashMode == ImageCapture.FLASH_MODE_ON ? R.color.jk_amber : R.color.white));
    }

    private void capture() {
        if (imageCapture == null) return;
        Bitmap overlay = frame == FRAME_CUSTOM ? customBitmap : null;
        if (frame == FRAME_CUSTOM && overlay == null) {
            Ui.toast(this, R.string.camera_frame_loading);
            return;
        }
        b.shutter.setEnabled(false);
        b.shutter.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80).withEndAction(() ->
                b.shutter.animate().scaleX(1f).scaleY(1f).setDuration(80).start()).start();
        FrameRenderer.Spec spec = spec();
        imageCapture.takePicture(executor, new ImageCapture.OnImageCapturedCallback() {
            @Override
            public void onCaptureSuccess(@NonNull ImageProxy image) {
                Bitmap raw = image.toBitmap();
                int rotation = image.getImageInfo().getRotationDegrees();
                image.close();
                Matrix m = new Matrix();
                m.postRotate(rotation);
                if (frontCamera) m.postScale(-1, 1);
                Bitmap upright = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), m, true);
                Bitmap scaled = Files.scaleDown(upright, 1600);
                Bitmap result = overlay != null ? FrameRenderer.overlay(scaled, overlay)
                        : spec == null ? FrameRenderer.plain(scaled) : FrameRenderer.render(MilestoneCameraActivity.this, scaled, spec);
                runOnUiThread(() -> onCaptured(result, spec));
            }

            @Override
            public void onError(@NonNull ImageCaptureException e) {
                runOnUiThread(() -> {
                    b.shutter.setEnabled(true);
                    Ui.toast(MilestoneCameraActivity.this, R.string.camera_error);
                });
            }
        });
    }

    private void onCaptured(Bitmap bmp, @Nullable FrameRenderer.Spec spec) {
        b.shutter.setEnabled(true);
        Glide.with(this).load(bmp).centerCrop().into(b.lastPhoto);
        Gallery.save(this, bmp, "jejakkelana_" + System.currentTimeMillis());
        File f;
        try {
            f = Files.saveJpeg(this, bmp, "frame_");
        } catch (Exception e) {
            Ui.toast(this, R.string.err_upload);
            return;
        }
        Ui.toast(this, R.string.camera_saved_uploading);
        Context app = getApplicationContext();
        boolean isMilestone = spec != null && frame > 0;
        String caption = spec == null ? null : spec.caption;
        String place = spec == null ? null : spec.place;
        long steps = TrackingState.current().dailySteps;
        double km = TrackingState.current().distanceM / 1000.0;
        CloudinaryUploader.upload(CloudinaryUploader.KIND_PHOTO, eventId, f, "image/jpeg", new CloudinaryUploader.Listener() {
            @Override
            public void onUploaded(String url, double d) {
                Map<String, Object> p = new HashMap<>();
                p.put("imageUrl", url);
                p.put("uploaderId", Fs.uid());
                p.put("createdAt", FieldValue.serverTimestamp());
                p.put("likedBy", new ArrayList<String>());
                if (caption != null) p.put("caption", caption);
                if (place != null) p.put("placeName", place);
                if (isMilestone) p.put("milestone", frame);
                if (steps > 0) p.put("steps", steps);
                if (km > 0) p.put("distanceKm", Math.round(km * 10) / 10.0);
                if (location != null) {
                    p.put("lat", location.getLatitude());
                    p.put("lng", location.getLongitude());
                }
                com.google.firebase.firestore.DocumentReference ref = Fs.photos(eventId).document();
                ref.set(p);
                EventWrites.sendPhoto(eventId, url, ref.getId(), caption);
                Ui.toast(app, R.string.album_uploaded);
            }

            @Override
            public void onFailed(ApiError error) {
                Ui.error(app, error);
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (framesReg != null) framesReg.remove();
        executor.shutdown();
        super.onDestroy();
    }
}
