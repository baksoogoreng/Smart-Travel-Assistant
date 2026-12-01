package com.jejakkelana.app.ui.event.recap;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;

import com.bumptech.glide.Glide;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.Photo;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.databinding.FragmentRecapBinding;
import com.jejakkelana.app.databinding.ItemStoryCircleBinding;
import com.jejakkelana.app.databinding.ViewStatBinding;
import com.jejakkelana.app.ui.common.ErrorText;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.ui.event.more.album.PhotoGridAdapter;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.Gallery;
import com.jejakkelana.app.util.LocaleUtil;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rekap Perjalanan (F13, Figma "Recap – Album"): statistik grup & pribadi dari GET /events/{id}/recap,
 * cerita AI, stories per hari + milestone, album polaroid, dan bagikan rekap sebagai gambar.
 */
public class RecapFragment extends Fragment implements PhotoGridAdapter.Listener {

    private FragmentRecapBinding b;
    private EventViewModel vm;
    private PhotoGridAdapter adapter;
    private ListenerRegistration photosReg;
    private final List<Photo> photos = new ArrayList<>();
    private Dto.Recap recap;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentRecapBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(EventViewModel.class);
        if (requireActivity() instanceof com.jejakkelana.app.ui.event.EventHubActivity) {
            ((com.jejakkelana.app.ui.event.EventHubActivity) requireActivity()).bindWheelScroll((androidx.core.widget.NestedScrollView) b.getRoot());
        }
        Ui.padTopForStatusBar(b.shareCard);
        b.backButton.setOnClickListener(v -> requireActivity().finish());
        adapter = new PhotoGridAdapter(this);
        b.album.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        b.album.setAdapter(adapter);
        b.playAll.setOnClickListener(v -> playAll());
        b.shareRecap.setOnClickListener(v -> shareRecap());

        vm.event().observe(getViewLifecycleOwner(), this::bindEvent);
        vm.members().observe(getViewLifecycleOwner(), m -> bindStats());
        photosReg = Fs.photos(vm.eventId()).orderBy("createdAt", Query.Direction.DESCENDING).addSnapshotListener((q, e) -> {
            if (q == null || b == null) return;
            photos.clear();
            for (DocumentSnapshot d : q.getDocuments()) {
                Photo p = d.toObject(Photo.class);
                if (p != null && p.imageUrl != null) photos.add(p);
            }
            bindPhotos();
        });
        loadRecap();
    }

    private void loadRecap() {
        Ui.show(b.progress, true);
        Api.call(ApiClient.get().recap(vm.eventId(), LocaleUtil.apiLang(requireContext())), r -> {
            if (b == null) return;
            Ui.show(b.progress, false);
            recap = r;
            bindStats();
        }, err -> {
            if (b == null) return;
            Ui.show(b.progress, false);
            b.myStats.setText(ErrorText.of(requireContext(), err));
        });
    }

    private void bindEvent(@Nullable Event e) {
        if (e == null || b == null) return;
        b.eventName.setText(e.name);
        b.eventDates.setText(getString(R.string.recap_dates, Fmt.dateRange(requireContext(), e.startDate(), e.endDate())));
        String place = e.destination;
        String full = getString(R.string.recap_headline, place, getString(R.string.recap_headline_accent));
        SpannableStringBuilder sb = new SpannableStringBuilder(full);
        String accent = getString(R.string.recap_headline_accent);
        int i = full.lastIndexOf(accent);
        if (i >= 0) {
            sb.setSpan(new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.jk_primary)), i, i + accent.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.ITALIC), i, i + accent.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        b.headline.setText(sb);
        bindStats();
        bindPhotos();
    }

    private void stat(ViewStatBinding s, String value, int label) {
        s.value.setText(value);
        s.label.setText(label);
    }

    private void bindStats() {
        Event e = vm.currentEvent();
        if (b == null || e == null) return;
        int members = vm.members().getValue() == null ? 0 : vm.members().getValue().size();
        int days = recap != null && recap.stats != null ? recap.stats.days : e.dayCount();
        if (recap != null && recap.stats != null) members = recap.stats.memberCount;
        long steps = recap != null && recap.stats != null ? recap.stats.totalSteps : 0;
        int photoCount = recap != null && recap.stats != null ? Math.max(recap.stats.photoCount, photos.size()) : photos.size();
        stat(b.statDays, String.valueOf(days), R.string.recap_days);
        stat(b.statMembers, String.valueOf(members), R.string.recap_members);
        stat(b.statSteps, Fmt.compact(requireContext(), steps), R.string.recap_steps);
        stat(b.statPhotos, String.valueOf(photoCount), R.string.recap_photos);
        b.headlineSub.setText(getString(R.string.recap_headline_sub, days, members));

        if (recap == null) return;
        Ui.show(b.storyCard, recap.story != null && !recap.story.isEmpty());
        b.story.setText(recap.story);
        StringBuilder me = new StringBuilder();
        if (recap.me != null) {
            me.append(getString(R.string.recap_me, Fmt.number(requireContext(), recap.me.steps),
                    Fmt.distance(requireContext(), recap.me.distanceM)));
            if (!recap.me.milestones.isEmpty()) {
                List<String> ms = new ArrayList<>();
                for (Integer m : recap.me.milestones) ms.add((m / 1000) + "K");
                me.append(" · ").append(getString(R.string.recap_me_milestones, android.text.TextUtils.join(", ", ms)));
            }
        }
        if (recap.stats != null && recap.stats.checkinOnTimeRate != null) {
            me.append(" · ").append(getString(R.string.recap_checkin_rate, Math.round(recap.stats.checkinOnTimeRate * 100)));
        }
        b.myStats.setText(me.toString());
    }

    /** Stories: satu lingkaran per hari yang punya foto + satu per foto milestone. */
    private void bindPhotos() {
        Event e = vm.currentEvent();
        if (b == null || e == null) return;
        int n = photos.size();
        b.photoCount.setText(getResources().getQuantityString(R.plurals.photos_count, n, n));
        adapter.submit(photos, e.zone(), e.startDate());
        bindStats();

        b.stories.removeAllViews();
        Map<LocalDate, ArrayList<String>> byDay = new LinkedHashMap<>();
        Map<LocalDate, Photo> covers = new LinkedHashMap<>();
        List<Photo> chronological = new ArrayList<>(photos);
        java.util.Collections.reverse(chronological);
        for (Photo p : chronological) {
            if (p.createdAt == null) continue;
            LocalDate d = p.createdAt.toDate().toInstant().atZone(e.zone()).toLocalDate();
            byDay.computeIfAbsent(d, k -> new ArrayList<>()).add(p.id);
            if (!covers.containsKey(d)) covers.put(d, p);
        }
        for (Map.Entry<LocalDate, ArrayList<String>> en : byDay.entrySet()) {
            addStory(getString(R.string.schedule_day, e.dayIndex(en.getKey())), covers.get(en.getKey()).imageUrl, en.getValue(), false);
        }
        for (Photo p : chronological) {
            if (!p.hasMilestone()) continue;
            ArrayList<String> one = new ArrayList<>();
            one.add(p.id);
            addStory(getString(R.string.tracker_k, p.milestone / 1000), p.imageUrl, one, true);
        }
        Ui.show(b.playAll, !photos.isEmpty());
    }

    private void addStory(String label, String cover, ArrayList<String> ids, boolean milestone) {
        ItemStoryCircleBinding s = ItemStoryCircleBinding.inflate(getLayoutInflater(), b.stories, false);
        s.label.setText(label);
        if (milestone) {
            s.ring.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.jk_lime_dark));
            s.label.setTextColor(ContextCompat.getColor(requireContext(), R.color.jk_green_text));
        }
        Glide.with(s.cover).load(cover).centerCrop().into(s.cover);
        s.getRoot().setOnClickListener(v -> startActivity(StoryViewerActivity.intentForPhotos(requireContext(), vm.eventId(), ids, 0)));
        b.stories.addView(s.getRoot());
    }

    private void playAll() {
        ArrayList<String> ids = new ArrayList<>();
        for (int i = photos.size() - 1; i >= 0; i--) ids.add(photos.get(i).id);
        if (!ids.isEmpty()) startActivity(StoryViewerActivity.intentForPhotos(requireContext(), vm.eventId(), ids, 0));
    }

    /** Bagikan kartu rekap sebagai gambar (PRD F13). */
    private void shareRecap() {
        View card = b.shareCard;
        Bitmap bmp = Bitmap.createBitmap(card.getWidth(), card.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(ContextCompat.getColor(requireContext(), R.color.jk_bg));
        card.draw(canvas);
        Uri uri = Gallery.saveUri(requireContext(), bmp, "rekap_" + vm.eventId());
        Event e = vm.currentEvent();
        String text = e == null ? "" : getString(R.string.recap_share_text, e.name);
        Intent send = new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text);
        if (uri != null) {
            send.setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            send.setType("text/plain");
        }
        startActivity(Intent.createChooser(send, getString(R.string.recap_share)));
    }

    @Override
    public void onPhoto(Photo p, int position) {
        ArrayList<String> ids = new ArrayList<>();
        for (Photo x : adapter.items()) ids.add(x.id);
        startActivity(StoryViewerActivity.intentForPhotos(requireContext(), vm.eventId(), ids, position));
    }

    @Override
    public void onLongPress(Photo p) {
        // hapus foto di arsip tetap lewat Album (sesuai hak akses)
    }

    @Override
    public void onDestroyView() {
        if (photosReg != null) photosReg.remove();
        b = null;
        super.onDestroyView();
    }
}
