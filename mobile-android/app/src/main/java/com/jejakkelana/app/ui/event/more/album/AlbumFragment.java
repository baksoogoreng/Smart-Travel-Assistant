package com.jejakkelana.app.ui.event.more.album;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;

import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.Photo;
import com.jejakkelana.app.data.remote.ApiError;
import com.jejakkelana.app.data.remote.CloudinaryUploader;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.databinding.FragmentAlbumBinding;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventHeader;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.EventViewModel;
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

/** Tab Foto (F10, F11): album Event + kamera ber-frame. Hapus hanya pengunggah/organizer (rules). */
public class AlbumFragment extends Fragment implements PhotoGridAdapter.Listener {

    private static final String F_ALL = "all", F_MILESTONE = "milestone", F_MINE = "mine";

    private FragmentAlbumBinding b;
    private EventViewModel vm;
    private PhotoGridAdapter adapter;
    private ListenerRegistration reg;
    private final List<Photo> all = new ArrayList<>();
    private String filter = F_ALL;
    private String builtFiltersFor;

    private final ActivityResultLauncher<PickVisualMediaRequest> pick =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri == null) return;
                File f = Files.compressImage(requireContext(), uri, 1600);
                if (f == null) Ui.toast(requireContext(), R.string.err_upload);
                else upload(f);
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentAlbumBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(EventViewModel.class);
        EventHeader.setup(this, b.header);
        adapter = new PhotoGridAdapter(this);
        b.grid.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        b.grid.setAdapter(adapter);
        if (requireActivity() instanceof EventHubActivity) ((EventHubActivity) requireActivity()).bindWheelScroll(b.grid);
        b.camera.setOnClickListener(v -> startActivity(MilestoneCameraActivity.intent(requireContext(), vm.eventId(), 0)));
        b.gallery.setOnClickListener(v -> pick.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build()));

        vm.event().observe(getViewLifecycleOwner(), e -> {
            if (e == null) return;
            b.header.title.setText(getString(R.string.tab_photo_title));
            Ui.show(b.actions, !e.isArchived());
            if (!e.id.equals(builtFiltersFor)) buildFilters(e);
            render();
        });
        reg = Fs.photos(vm.eventId()).orderBy("createdAt", Query.Direction.DESCENDING).addSnapshotListener((q, e) -> {
            if (q == null || b == null) return;
            all.clear();
            for (DocumentSnapshot d : q.getDocuments()) {
                Photo p = d.toObject(Photo.class);
                if (p != null && p.imageUrl != null) all.add(p);
            }
            render();
        });
    }

    private void buildFilters(Event e) {
        builtFiltersFor = e.id;
        b.filters.removeAllViews();
        chip(F_ALL, getString(R.string.cat_all));
        chip(F_MILESTONE, getString(R.string.album_filter_milestone));
        chip(F_MINE, getString(R.string.album_filter_mine));
        for (LocalDate d = e.startDate(); !d.isAfter(e.endDate()); d = d.plusDays(1)) {
            chip(d.toString(), getString(R.string.schedule_day, e.dayIndex(d)));
        }
    }

    private void chip(String key, String label) {
        Chip c = new Chip(requireContext());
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
        Event e = vm.currentEvent();
        if (b == null || e == null) return;
        int n = all.size();
        b.header.subtitle.setText(getString(R.string.fmt_dot_join, e.name, getResources().getQuantityString(R.plurals.photos_count, n, n)));
        List<Photo> out = new ArrayList<>();
        for (Photo p : all) {
            if (F_MILESTONE.equals(filter) && !p.hasMilestone()) continue;
            if (F_MINE.equals(filter) && !Fs.uid().equals(p.uploaderId)) continue;
            if (filter.length() == 10 && p.createdAt != null) {
                LocalDate d = p.createdAt.toDate().toInstant().atZone(e.zone()).toLocalDate();
                if (!d.toString().equals(filter)) continue;
            }
            out.add(p);
        }
        adapter.submit(out, e.zone(), e.startDate());
        Ui.show(b.empty, out.isEmpty());
    }

    private void upload(File f) {
        Ui.toast(requireContext(), R.string.chat_uploading);
        Context app = requireContext().getApplicationContext();
        String eventId = vm.eventId();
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
        startActivity(StoryViewerActivity.intentForPhotos(requireContext(), vm.eventId(), ids, position));
    }

    @Override
    public void onLongPress(Photo p) {
        if (!(Fs.uid().equals(p.uploaderId) || vm.isOrganizer())) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.album_delete_title)
                .setMessage(R.string.album_delete_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> Fs.photos(vm.eventId()).document(p.id).delete())
                .show();
    }

    @Override
    public void onDestroyView() {
        if (reg != null) reg.remove();
        b = null;
        super.onDestroyView();
    }
}
