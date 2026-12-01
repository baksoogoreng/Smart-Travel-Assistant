package com.jejakkelana.app.ui.event.explore;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.Chip;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.ApiError;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.data.repository.EventWrites;
import com.jejakkelana.app.databinding.ItemAiRecommendationBinding;
import com.jejakkelana.app.databinding.SheetAskAiBinding;
import com.jejakkelana.app.ui.common.Category;
import com.jejakkelana.app.ui.common.ErrorText;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.LocaleUtil;

/**
 * Tanya AI (F8): "Aku punya 90 menit di Asakusa, enaknya ke mana?" → POST /ai/recommend.
 * Kalau AI tidak tersedia (503/502/429), tampilkan tempat sekitar biasa sebagai cadangan.
 */
public class AskAiSheet extends BottomSheetDialogFragment {

    private static final int[] MINUTES = {0, 30, 60, 90, 120};

    private SheetAskAiBinding b;
    private String eventId;
    private double lat, lng;

    public static AskAiSheet newInstance(String eventId, String query, double lat, double lng) {
        AskAiSheet s = new AskAiSheet();
        Bundle a = new Bundle();
        a.putString("eventId", eventId);
        a.putString("query", query);
        a.putDouble("lat", lat);
        a.putDouble("lng", lng);
        s.setArguments(a);
        return s;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = SheetAskAiBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        Bundle a = requireArguments();
        eventId = a.getString("eventId");
        lat = a.getDouble("lat");
        lng = a.getDouble("lng");
        b.query.setText(a.getString("query"));

        int[] prompts = {R.string.ai_prompt_food, R.string.ai_prompt_souvenir, R.string.ai_prompt_photo, R.string.ai_prompt_indoor};
        for (int p : prompts) {
            Chip chip = new Chip(requireContext());
            chip.setText(p);
            chip.setCheckable(false);
            chip.setOnClickListener(v -> b.query.setText(getString(p)));
            b.prompts.addView(chip);
        }

        FreeTimeSession s = new ViewModelProvider(requireActivity()).get(EventViewModel.class).runningFreeTime();
        for (int m : MINUTES) {
            if (m == 0 && s == null) continue;
            Chip chip = new Chip(requireContext());
            chip.setText(m == 0 ? getString(R.string.ai_time_freetime, s.secondsLeft() / 60) : getString(R.string.ai_time_minutes, m));
            chip.setCheckable(true);
            chip.setTag(m);
            b.minutes.addView(chip);
            if ((m == 0) || (s == null && m == 60)) chip.setChecked(true);
        }
        b.submit.setOnClickListener(v -> ask());
    }

    private int selectedMinutes() {
        int id = b.minutes.getCheckedChipId();
        View v = id == View.NO_ID ? null : b.minutes.findViewById(id);
        return v == null ? 60 : (int) v.getTag();
    }

    private void ask() {
        String q = b.query.getText() == null ? "" : b.query.getText().toString().trim();
        if (q.isEmpty()) {
            b.queryLayout.setError(getString(R.string.ai_query_empty));
            return;
        }
        b.queryLayout.setError(null);
        Ui.hideKeyboard(requireActivity());
        Dto.RecommendIn body = new Dto.RecommendIn();
        body.eventId = eventId;
        body.lat = lat;
        body.lng = lng;
        body.query = q;
        int m = selectedMinutes();
        body.minutesAvailable = m == 0 ? null : m;
        body.lang = LocaleUtil.apiLang(requireContext());
        setLoading(true);
        Api.call(ApiClient.get().recommend(body), this::show, this::fallback);
    }

    private void setLoading(boolean on) {
        Ui.show(b.loading, on);
        b.submit.setEnabled(!on);
        if (on) {
            b.results.removeAllViews();
            Ui.show(b.summaryCard, false);
            Ui.show(b.message, false);
        }
    }

    private void show(Dto.RecommendOut out) {
        if (b == null) return;
        setLoading(false);
        if (out == null || out.recommendations.isEmpty()) {
            b.message.setText(R.string.ai_no_result);
            Ui.show(b.message, true);
            return;
        }
        b.summary.setText(out.summary);
        Ui.show(b.summaryCard, out.summary != null && !out.summary.isEmpty());
        int i = 1;
        for (Dto.Recommendation r : out.recommendations) addRow(PlaceRef.of(r), r.distanceM, i++, r.estMinutes, r.indoor);
    }

    /** AI gagal → tetap tampilkan tempat sekitar dari OSM. */
    private void fallback(ApiError err) {
        if (b == null) return;
        b.message.setText(getString(R.string.ai_fallback, ErrorText.of(requireContext(), err)));
        Ui.show(b.message, true);
        Api.call(ApiClient.get().nearbyPlaces(lat, lng, 1000, "all", LocaleUtil.apiLang(requireContext()), 8, "notable"), list -> {
            if (b == null) return;
            setLoadingOnly(false);
            if (list == null) return;
            int i = 1;
            for (Dto.Place p : list) addRow(PlaceRef.of(p), p.distanceM, i++, 0, null);
        }, e -> setLoadingOnly(false));
    }

    private void setLoadingOnly(boolean on) {
        Ui.show(b.loading, on);
        b.submit.setEnabled(!on);
    }

    private void addRow(PlaceRef p, int distanceM, int index, int estMinutes, @Nullable Boolean indoor) {
        ItemAiRecommendationBinding row = ItemAiRecommendationBinding.inflate(getLayoutInflater(), b.results, false);
        row.name.setText(getString(R.string.ai_numbered, index, p.name));
        String meta = Fmt.distance(requireContext(), distanceM);
        if (estMinutes > 0) meta = getString(R.string.fmt_dot_join, meta, getString(R.string.ai_est_minutes, estMinutes));
        if (indoor != null) meta = getString(R.string.fmt_dot_join, meta, getString(indoor ? R.string.ai_indoor : R.string.ai_outdoor));
        row.meta.setText(meta);
        row.reason.setText(p.reason != null ? p.reason : getString(Category.label(p.category)));
        row.thumbBg.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), Category.thumb(p.category)));
        row.thumbIcon.setImageResource(Category.icon(p.category));
        if (p.photoUrl != null) Glide.with(row.thumb).load(p.photoUrl).centerCrop().into(row.thumb);
        row.open.setOnClickListener(v -> startActivity(PlaceDetailActivity.intent(requireContext(), eventId, p, new double[]{lat, lng})));
        row.share.setOnClickListener(v -> {
            EventWrites.sendPlace(eventId, p.id, p.name, p.lat, p.lng, p.category, p.photoUrl,
                    getString(R.string.place_invite_text));
            Ui.toast(requireContext(), R.string.place_invite_sent);
        });
        b.results.addView(row.getRoot());
    }

    @Override
    public void onDestroyView() {
        b = null;
        super.onDestroyView();
    }
}
