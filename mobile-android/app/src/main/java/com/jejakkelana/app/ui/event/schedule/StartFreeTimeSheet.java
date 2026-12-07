package com.jejakkelana.app.ui.event.schedule;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.Chip;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.ItineraryItem;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.databinding.SheetStartFreetimeBinding;
import com.jejakkelana.app.notification.AlarmScheduler;
import com.bumptech.glide.Glide;
import com.jejakkelana.app.data.remote.ApiError;
import com.jejakkelana.app.data.remote.CloudinaryUploader;
import com.jejakkelana.app.ui.common.LocationPickerActivity;
import com.jejakkelana.app.ui.common.PhotoSource;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.LocationHelper;

import java.io.File;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Organizer memulai free time: durasi, meeting point, radius (F7). Meeting point bisa item itinerary,
 * titik yang dipilih di peta (organizer tidak harus berada di sana), atau lokasi organizer sekarang.
 */
public class StartFreeTimeSheet extends BottomSheetDialogFragment {

    private static final int[] DURATIONS = {30, 60, 90, 120, 180};
    private static final int[] RADII = {0, 1000, 2000, 5000};
    private static final int MY_LOCATION = -1;
    private static final int PICK_ON_MAP = -2;

    private SheetStartFreetimeBinding b;
    private EventViewModel vm;
    private final List<ItineraryItem> candidates = new ArrayList<>();
    private RadioButton pickRadio;
    @Nullable
    private double[] picked;
    @Nullable
    private String pickedName;
    private boolean submitAfterPick;
    /** Foto titik kumpul (opsional): diunggah saat mulai, lalu dikirim ke chat & di-pin oleh server. */
    @Nullable
    private File meetingPhoto;
    private final PhotoSource photos = new PhotoSource(this, f -> {
        meetingPhoto = f;
        bindPhoto();
    });

    private final ActivityResultLauncher<Intent> picker =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
                double[] ll = r.getResultCode() == Activity.RESULT_OK ? LocationPickerActivity.latLng(r.getData()) : null;
                if (b == null) return;
                if (ll != null) {
                    picked = ll;
                    pickedName = r.getData().getStringExtra(LocationPickerActivity.EXTRA_NAME);
                    pickRadio.setText(getString(R.string.freetime_meeting_picked, pickedName));
                    if (submitAfterPick) submit();
                } else if (picked == null) {
                    // batal memilih: kembali ke pilihan pertama
                    b.meetingGroup.check(((RadioButton) b.meetingGroup.getChildAt(0)).getId());
                }
                submitAfterPick = false;
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = SheetStartFreetimeBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(EventViewModel.class);
        for (int d : DURATIONS) addChip(b.durations, getString(R.string.ai_time_minutes, d), d, d == 120);
        for (int r : RADII) {
            addChip(b.radius, r == 0 ? getString(R.string.freetime_radius_none) : Fmt.distance(requireContext(), r), r, r == 5000);
        }

        // kandidat meeting point: item itinerary hari ini yang punya lokasi (meeting point dulu)
        Event e = vm.currentEvent();
        Instant now = Instant.now();
        for (ItineraryItem it : vm.itineraryList()) {
            if (!it.hasLocation() || e == null || it.start() == null) continue;
            if (!it.start().atZone(e.zone()).toLocalDate().equals(e.today())) continue;
            if (it.isMeetingPoint) candidates.add(0, it);
            else candidates.add(it);
        }
        int i = 0;
        for (ItineraryItem it : candidates) {
            RadioButton rb = new MaterialRadioButton(requireContext());
            rb.setId(View.generateViewId());
            rb.setTag(i++);
            String label = it.placeName != null ? it.placeName : it.title;
            rb.setText(getString(R.string.freetime_meeting_item, label, Fmt.time(requireContext(), it.start(), e.zone())));
            b.meetingGroup.addView(rb);
        }
        pickRadio = new MaterialRadioButton(requireContext());
        pickRadio.setId(View.generateViewId());
        pickRadio.setTag(PICK_ON_MAP);
        pickRadio.setText(R.string.freetime_meeting_pick);
        b.meetingGroup.addView(pickRadio);
        // tap lagi saat sudah terpilih = ubah titik
        pickRadio.setOnClickListener(v -> {
            if (picked != null) openPicker(false);
        });
        RadioButton mine = new MaterialRadioButton(requireContext());
        mine.setId(View.generateViewId());
        mine.setTag(MY_LOCATION);
        mine.setText(R.string.freetime_meeting_here);
        b.meetingGroup.addView(mine);
        b.meetingGroup.check(((RadioButton) b.meetingGroup.getChildAt(0)).getId());
        b.meetingGroup.setOnCheckedChangeListener((g, id) -> {
            View v = g.findViewById(id);
            int tag = v == null ? 0 : (int) v.getTag();
            Ui.show(b.meetingNameLayout, tag == MY_LOCATION);
            if (tag == PICK_ON_MAP && picked == null) openPicker(false);
        });
        Ui.show(b.meetingNameLayout, false); // tanpa kandidat, pilihan pertama = pilih di peta
        b.submit.setOnClickListener(v -> submit());
        b.addPhoto.setOnClickListener(v -> photos.choose());
        b.removePhoto.setOnClickListener(v -> {
            meetingPhoto = null;
            bindPhoto();
        });
        bindPhoto();
    }

    private void bindPhoto() {
        if (b == null) return;
        Ui.show(b.photoBox, meetingPhoto != null);
        b.addPhoto.setText(meetingPhoto != null ? R.string.meeting_change_photo : R.string.meeting_add_photo);
        if (meetingPhoto != null) Glide.with(b.meetingPhoto).load(meetingPhoto).centerCrop().into(b.meetingPhoto);
    }

    private void openPicker(boolean thenSubmit) {
        submitAfterPick = thenSubmit;
        Double lat = picked != null ? picked[0] : candidates.isEmpty() ? null : candidates.get(0).lat;
        Double lng = picked != null ? picked[1] : candidates.isEmpty() ? null : candidates.get(0).lng;
        picker.launch(LocationPickerActivity.intent(requireContext(), getString(R.string.freetime_meeting_point),
                lat, lng, pickedName));
    }

    private void addChip(com.google.android.material.chip.ChipGroup group, String text, int value, boolean checked) {
        Chip c = new Chip(requireContext());
        c.setText(text);
        c.setCheckable(true);
        c.setTag(value);
        group.addView(c);
        if (checked) c.setChecked(true);
    }

    private int checkedValue(com.google.android.material.chip.ChipGroup g, int fallback) {
        View v = g.findViewById(g.getCheckedChipId());
        return v == null ? fallback : (int) v.getTag();
    }

    private void submit() {
        Dto.StartFreeTimeIn body = new Dto.StartFreeTimeIn();
        body.durationMinutes = checkedValue(b.durations, 120);
        int r = checkedValue(b.radius, 0);
        body.radiusM = r == 0 ? null : r;
        View sel = b.meetingGroup.findViewById(b.meetingGroup.getCheckedRadioButtonId());
        int idx = sel == null ? MY_LOCATION : (int) sel.getTag();
        if (idx == PICK_ON_MAP) {
            if (picked == null) {
                openPicker(true);
                return;
            }
            b.submit.setEnabled(false);
            body.meetingPoint = new Dto.MeetingPointIn(pickedName, picked[0], picked[1]);
            send(body);
            return;
        }
        b.submit.setEnabled(false);
        if (idx != MY_LOCATION) {
            body.itineraryItemId = candidates.get(idx).id;
            send(body);
            return;
        }
        String name = b.meetingName.getText() == null ? "" : b.meetingName.getText().toString().trim();
        if (name.isEmpty()) name = getString(R.string.freetime_meeting_default);
        final String meetingName = name;
        ((EventHubActivity) requireActivity()).withLocation(() -> LocationHelper.current(requireContext(), loc -> {
            if (b == null) return;
            if (loc == null) {
                b.submit.setEnabled(true);
                Ui.toast(requireContext(), R.string.err_location_unavailable);
                return;
            }
            body.meetingPoint = new Dto.MeetingPointIn(meetingName, loc.getLatitude(), loc.getLongitude());
            send(body);
        }));
    }

    /** Lampirkan catatan & foto titik kumpul (unggah dulu kalau ada), lalu mulai free time. */
    private void send(Dto.StartFreeTimeIn body) {
        if (b == null) return;
        String note = b.meetingNote.getText() == null ? "" : b.meetingNote.getText().toString().trim();
        body.meetingNote = note.isEmpty() ? null : note;
        if (meetingPhoto == null) {
            start(body);
            return;
        }
        Ui.toast(requireContext(), R.string.meeting_uploading);
        CloudinaryUploader.upload(CloudinaryUploader.KIND_PHOTO, vm.eventId(), meetingPhoto, "image/jpeg", new CloudinaryUploader.Listener() {
            @Override
            public void onUploaded(String url, double d) {
                body.meetingPhotoUrl = url;
                start(body);
            }

            @Override
            public void onFailed(ApiError error) {
                if (b != null) b.submit.setEnabled(true);
                Ui.error(getContext(), error);
            }
        });
    }

    private void start(Dto.StartFreeTimeIn body) {
        Api.call(ApiClient.get().startFreeTime(vm.eventId(), body), s -> {
            Instant end = Fmt.parseInstant(s.endAt);
            if (end != null && getContext() != null) {
                AlarmScheduler.scheduleFreeTime(requireContext(), vm.eventId(), s.id, end.toEpochMilli());
            }
            dismissAllowingStateLoss();
        }, err -> {
            if (b != null) b.submit.setEnabled(true);
            Ui.error(getContext(), err);
        });
    }

    @Override
    public void onDestroyView() {
        b = null;
        super.onDestroyView();
    }
}
