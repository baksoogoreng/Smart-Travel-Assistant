package com.jejakkelana.app.ui.event.more.album;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;

import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.Member;
import com.jejakkelana.app.data.model.Photo;
import com.jejakkelana.app.data.remote.ApiError;
import com.jejakkelana.app.data.remote.CloudinaryUploader;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.databinding.ActivityAlbumBinding;
import com.jejakkelana.app.ui.common.PageHeader;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.camera.MilestoneCameraActivity;
import com.jejakkelana.app.ui.event.recap.StoryViewerActivity;
import com.jejakkelana.app.util.Files;
import com.jejakkelana.app.util.LocationHelper;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Album Event (F11): foto bersama & milestone. Hapus hanya pengunggah/organizer (rules). */
public class AlbumActivity extends AppCompatActivity implements PhotoGridAdapter.Listener {

    private static final String EXTRA_EVENT = "eventId";
    private static final String F_ALL = "all", F_MILESTONE = "milestone", F_MINE = "mine";

    private ActivityAlbumBinding b;
    private String eventId;
    private Event event;
    private boolean organizer;
    private final List<Photo> all = new ArrayList<>();
    private String filter = F_ALL;
    private PhotoGridAdapter adapter;
    private ListenerRegistration reg;

    private final ActivityResultLauncher<PickVisualMediaRequest> pick =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri == null) return;
                File f = Files.compressImage(this, uri, 1600);
                if (f == null) Ui.toast(this, R.string.err_upload);
                else upload(f);
            });

    public static Intent intent(Context c, String eventId) {
        return new Intent(c, AlbumActivity.class).putExtra(EXTRA_EVENT, eventId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivityAlbumBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        eventId = getIntent().getStringExtra(EXTRA_EVENT);
        PageHeader.bind(this, b.header, getString(R.string.more_album), null);
        Ui.padBottomForNavBar(b.grid);
        adapter = new PhotoGridAdapter(this);
        b.grid.setLayoutManager(new GridLayoutManager(this, 2));
        b.grid.setAdapter(adapter);
        b.add.setOnClickListener(v -> addMenu());

        Fs.members(eventId).document(Fs.uid()).get().addOnSuccessListener(s -> {
            Member m = s.toObject(Member.class);
            organizer = m != null && m.isOrganizer();
        });
        Fs.event(eventId).get().addOnSuccessListener(s -> {
            event = s.toObject(Event.class);
            if (event == null) return;
            PageHeader.setSubtitle(b.header, event.name);
            Ui.show(b.add, !event.isArchived());
            buildFilters();
            render();
        });
        reg = Fs.photos(eventId).orderBy("createdAt", Query.Direction.DESCENDING).addSnapshotListener((q, e) -> {
            if (q == null) return;
            all.clear();
            for (DocumentSnapshot d : q.getDocuments()) {
                Photo p = d.toObject(Photo.class);
                if (p != null && p.imageUrl != null) all.add(p);
            }
            int n = all.size();
            if (event != null) PageHeader.setSubtitle(b.header, getString(R.string.fmt_dot_join, event.name,
                    getResources().getQuantityString(R.plurals.photos_count, n, n)));
            render();
        });
    }

    private void buildFilters() {
        b.filters.removeAllViews();
        chip(F_ALL, getString(R.string.cat_all));
        chip(F_MILESTONE, getString(R.string.album_filter_milestone));
        chip(F_MINE, getString(R.string.album_filter_mine));
        for (LocalDate d = event.startDate(); !d.isAfter(event.endDate()); d = d.plusDays(1)) {
            chip(d.toString(), getString(R.string.schedule_day, event.dayIndex(d)));
        }
    }

    private void chip(String key, String label) {
        Chip c = new Chip(this);
        c.setText(label);
        c.setCheckable(true);
        c.setChecked(key.equals(filter));
        c.setOnClickListener(v -> {
            filter = key;
            render();
        });
        b.filters.addView(c);
    }

    private void render() {
        if (event == null) return;
        List<Photo> out = new ArrayList<>();
        for (Photo p : all) {
            if (F_MILESTONE.equals(filter) && !p.hasMilestone()) continue;
            if (F_MINE.equals(filter) && !Fs.uid().equals(p.uploaderId)) continue;
            if (filter.length() == 10 && p.createdAt != null) {
                LocalDate d = p.createdAt.toDate().toInstant().atZone(event.zone()).toLocalDate();
                if (!d.toString().equals(filter)) continue;
            }
            out.add(p);
        }
        adapter.submit(out, event.zone(), event.startDate());
        Ui.show(b.empty, out.isEmpty());
    }

    private void addMenu() {
        String[] items = {getString(R.string.album_add_camera), getString(R.string.album_add_gallery)};
        new MaterialAlertDialogBuilder(this).setItems(items, (d, i) -> {
            if (i == 0) startActivity(MilestoneCameraActivity.intent(this, eventId, 0));
            else pick.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
        }).show();
    }

    private void upload(File f) {
        Ui.toast(this, R.string.chat_uploading);
        Context app = getApplicationContext();
        CloudinaryUploader.upload(CloudinaryUploader.KIND_PHOTO, eventId, f, "image/jpeg", new CloudinaryUploader.Listener() {
            @Override
            public void onUploaded(String url, double d) {
                Map<String, Object> p = new HashMap<>();
                p.put("imageUrl", url);
                p.put("uploaderId", Fs.uid());
                p.put("createdAt", FieldValue.serverTimestamp());
                p.put("likedBy", new ArrayList<String>());
                // lokasi diambil dulu: rules hanya mengizinkan update likedBy, jadi dokumen ditulis sekali
                LocationHelper.current(app, loc -> {
                    if (loc != null) {
                        p.put("lat", loc.getLatitude());
                        p.put("lng", loc.getLongitude());
                    }
                    Fs.photos(eventId).document().set(p);
                });
                Ui.toast(app, R.string.album_uploaded);
            }

            @Override
            public void onFailed(ApiError error) {
                Ui.error(app, error);
            }
        });
    }

    @Override
    public void onPhoto(Photo p, int position) {
        ArrayList<String> ids = new ArrayList<>();
        for (Photo x : adapter.items()) ids.add(x.id);
        startActivity(StoryViewerActivity.intentForPhotos(this, eventId, ids, position));
    }

    @Override
    public void onLongPress(Photo p) {
        boolean canDelete = Fs.uid().equals(p.uploaderId) || organizer;
        if (!canDelete) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.album_delete_title)
                .setMessage(R.string.album_delete_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> Fs.photos(eventId).document(p.id).delete())
                .show();
    }

    @Override
    protected void onDestroy() {
        if (reg != null) reg.remove();
        super.onDestroy();
    }
}
