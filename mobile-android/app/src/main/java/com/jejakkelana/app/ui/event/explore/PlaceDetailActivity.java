package com.jejakkelana.app.ui.event.explore;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.imageview.ShapeableImageView;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.data.repository.EventWrites;
import com.jejakkelana.app.databinding.ActivityPlaceDetailBinding;
import com.jejakkelana.app.databinding.ItemGalleryPhotoBinding;
import com.jejakkelana.app.databinding.ViewListCardBinding;
import com.jejakkelana.app.databinding.ViewStatBinding;
import com.jejakkelana.app.ui.common.Category;
import com.jejakkelana.app.ui.common.ErrorText;
import com.jejakkelana.app.ui.common.MapKit;
import com.jejakkelana.app.ui.common.MapLifecycle;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.Geo;
import com.jejakkelana.app.util.LocaleUtil;
import com.jejakkelana.app.util.LocationHelper;

import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Detail tempat (Figma "Place Detail"): AI Place Insight + foto Wikimedia + rute jalan kaki. */
public class PlaceDetailActivity extends AppCompatActivity {

    private static final String EXTRA_EVENT = "eventId";
    private static final String EXTRA_ORIGIN = "origin";

    private ActivityPlaceDetailBinding b;
    private PlaceRef place;
    private String eventId;
    private double[] origin;
    private MapLibreMap map;
    private Style style;
    private List<double[]> routePts;
    private final List<Dto.GalleryPhoto> galleryPhotos = new ArrayList<>();

    public static Intent intent(Context c, String eventId, PlaceRef place, @Nullable double[] origin) {
        return new Intent(c, PlaceDetailActivity.class)
                .putExtra(EXTRA_EVENT, eventId)
                .putExtra(PlaceRef.EXTRA, place)
                .putExtra(EXTRA_ORIGIN, origin);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivityPlaceDetailBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        place = PlaceRef.from(getIntent());
        eventId = getIntent().getStringExtra(EXTRA_EVENT);
        origin = getIntent().getDoubleArrayExtra(EXTRA_ORIGIN);
        if (place == null) {
            finish();
            return;
        }
        Ui.padTopForStatusBar(b.topBar);
        Ui.padBottomForNavBar(b.content);
        b.backButton.setOnClickListener(v -> finish());
        b.shareButton.setOnClickListener(v -> invite());
        b.invite.setOnClickListener(v -> invite());
        b.navigate.setOnClickListener(v -> navigate());
        b.aiRetry.setOnClickListener(v -> loadInsight());

        bindHeader();
        setupTabs();
        setupStats();
        b.gallery.setLayoutManager(new GridLayoutManager(this, 2));
        b.gallery.setAdapter(new GalleryAdapter());

        MapLifecycle.attach(this, b.map, savedInstanceState);
        MapKit.load(b.map, false, (m, s) -> {
            map = m;
            style = s;
            drawRoute();
        });

        loadInsight();
        loadGallery();
        loadWeather();
        Api.call(ApiClient.get().geocodeReverse(place.lat, place.lng, LocaleUtil.apiLang(this)), r -> {
            if (r == null) return;
            String area = r.suburb != null ? r.suburb : r.road;
            String city = r.city != null ? r.city : r.region;
            if (area != null || city != null) {
                b.area.setText(area != null && city != null ? getString(R.string.fmt_comma_join, area, city) : (area != null ? area : city));
            }
        }, null);
        if (origin == null) {
            LocationHelper.current(this, loc -> {
                if (loc != null) {
                    origin = new double[]{loc.getLatitude(), loc.getLongitude()};
                    setupStats();
                    loadRoute();
                }
            });
        } else {
            loadRoute();
        }
    }

    private void bindHeader() {
        b.name.setText(place.name);
        String badge = getString(Category.label(place.category));
        if (place.openingHours != null) badge = getString(R.string.fmt_dot_join, badge, getString(R.string.place_open_hours, place.openingHours));
        b.badge.setText(badge);
        b.heroBg.setBackgroundColor(ContextCompat.getColor(this, Category.thumb(place.category)));
        b.heroIcon.setImageResource(Category.icon(place.category));
        if (place.photoUrl != null) {
            Glide.with(this).load(place.photoUrl).centerCrop().into(b.hero);
            b.heroCredit.setVisibility(View.VISIBLE);
        }
        if (place.website != null) {
            b.website.setText(place.website);
            b.website.setVisibility(View.VISIBLE);
        }
    }

    private void setupTabs() {
        b.tabs.setOnCheckedStateChangeListener((group, ids) -> {
            if (ids.isEmpty()) return;
            int id = ids.get(0);
            View target = id == R.id.tabHighlights ? b.sectionHighlights
                    : id == R.id.tabRoute ? b.sectionRoute
                    : id == R.id.tabGallery ? b.sectionGallery : b.sectionInfo;
            b.scroll.smoothScrollTo(0, Math.max(0, target.getTop() - Ui.dp(this, 70)));
        });
    }

    private void stat(ViewStatBinding s, String value, @StringRes int label) {
        s.value.setText(value);
        s.label.setText(label);
    }

    private void setupStats() {
        if (origin != null) {
            double d = Geo.distanceM(origin[0], origin[1], place.lat, place.lng);
            stat(b.statDistance, Fmt.distance(this, d), R.string.place_stat_distance);
            stat(b.statWalk, getString(R.string.fmt_minutes_short, Fmt.walkMinutes(d)), R.string.place_stat_walk);
        } else {
            stat(b.statDistance, "–", R.string.place_stat_distance);
            stat(b.statWalk, "–", R.string.place_stat_walk);
        }
        stat(b.statIdeal, place.estMinutes > 0 ? getString(R.string.ai_est_minutes, place.estMinutes) : "–", R.string.place_stat_ideal);
        stat(b.statWeather, "–", R.string.weather_unknown);
    }

    private void loadWeather() {
        Api.call(ApiClient.get().weather(place.lat, place.lng), w -> {
            if (w == null || w.current == null || w.current.temperatureC == null) return;
            stat(b.statWeather, Math.round(w.current.temperatureC) + "°", Weather.label(w.current.condition));
        }, null);
    }

    // ---------- AI Place Insight ----------

    private void loadInsight() {
        Ui.show(b.aiProgress, true);
        Ui.show(b.aiRetry, false);
        b.aiSummary.setText(R.string.place_ai_loading);
        Dto.PlaceInsightIn body = new Dto.PlaceInsightIn(place.name, place.lat, place.lng, place.category, LocaleUtil.apiLang(this));
        Api.call(ApiClient.get().placeInsight(body), this::showInsight, err -> {
            Ui.show(b.aiProgress, false);
            b.aiSummary.setText(ErrorText.of(this, err));
            Ui.show(b.aiRetry, true);
        });
    }

    private void showInsight(Dto.PlaceInsight in) {
        Ui.show(b.aiProgress, false);
        if (in == null) return;
        b.aiSummary.setText(getString(R.string.place_ai_says, in.summary));
        Ui.show(b.aiDisclaimer, "low".equals(in.confidence));
        if (in.idealMinutes != null) stat(b.statIdeal, getString(R.string.ai_est_minutes, in.idealMinutes), R.string.place_stat_ideal);

        listCard(b.mustBuy, R.string.place_must_buy, R.drawable.ic_bag, R.color.jk_amber, R.color.jk_amber_soft, in.mustBuy);
        listCard(b.mustTry, R.string.place_must_try, R.drawable.ic_bowl, R.color.jk_lime_dark, R.color.jk_lime_soft, in.mustTry);
        List<String> tips = new ArrayList<>(in.tips);
        if (in.bestTime != null && !in.bestTime.isEmpty()) tips.add(0, getString(R.string.place_best_time, in.bestTime));
        listCard(b.tips, R.string.place_tips, R.drawable.ic_check, R.color.jk_teal, R.color.jk_sky_pale, tips);
        List<String> history = new ArrayList<>();
        if (in.history != null && !in.history.isEmpty()) history.add(in.history);
        history.addAll(in.funFacts);
        listCard(b.history, R.string.place_history, R.drawable.ic_museum, R.color.jk_primary, R.color.jk_surface, history);
        b.history.body.setText(join(history, in.history != null && !in.history.isEmpty()));

        if (!in.photoSpots.isEmpty()) {
            b.spotsCard.setVisibility(View.VISIBLE);
            b.spotList.removeAllViews();
            for (Dto.PhotoSpot s : in.photoSpots) {
                TextView tv = new TextView(this);
                tv.setTextAppearance(R.style.TextAppearance_Jk_Body);
                tv.setText(getString(R.string.place_spot_line, s.name, s.tip));
                tv.setPadding(0, Ui.dp(this, 4), 0, 0);
                b.spotList.addView(tv);
            }
            bindSpotPhotos();
        }
    }

    private void listCard(ViewListCardBinding card, @StringRes int title, @DrawableRes int icon, @ColorRes int accent,
                          @ColorRes int bg, List<String> items) {
        if (items == null || items.isEmpty()) {
            card.getRoot().setVisibility(View.GONE);
            return;
        }
        card.getRoot().setVisibility(View.VISIBLE);
        card.getRoot().setBackgroundTintList(ContextCompat.getColorStateList(this, bg));
        card.title.setText(title);
        card.icon.setImageResource(icon);
        card.icon.setBackgroundTintList(ContextCompat.getColorStateList(this, accent));
        card.body.setText(join(items, false));
    }

    private String join(List<String> items, boolean firstIsParagraph) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (sb.length() > 0) sb.append('\n');
            if (i == 0 && firstIsParagraph) {
                sb.append(items.get(0)).append('\n');
            } else {
                sb.append("•  ").append(items.get(i));
            }
        }
        return sb.toString();
    }

    // ---------- Galeri Wikimedia ----------

    private void loadGallery() {
        Api.call(ApiClient.get().gallery(place.lat, place.lng, 300, 8), list -> {
            galleryPhotos.clear();
            if (list != null) galleryPhotos.addAll(list);
            RecyclerView.Adapter<?> a = b.gallery.getAdapter();
            if (a != null) a.notifyDataSetChanged();
            Ui.show(b.galleryEmpty, galleryPhotos.isEmpty());
            bindSpotPhotos();
            if (place.photoUrl == null && !galleryPhotos.isEmpty()) {
                Glide.with(this).load(galleryPhotos.get(0).imageUrl).centerCrop().into(b.hero);
                b.heroCredit.setVisibility(View.VISIBLE);
            }
        }, err -> Ui.show(b.galleryEmpty, true));
    }

    private void bindSpotPhotos() {
        if (b.spotsCard.getVisibility() != View.VISIBLE || galleryPhotos.isEmpty()) return;
        b.spotPhotos.removeAllViews();
        for (int i = 0; i < Math.min(2, galleryPhotos.size()); i++) {
            Dto.GalleryPhoto p = galleryPhotos.get(i);
            ShapeableImageView iv = new ShapeableImageView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 90), 1f);
            if (i == 0) lp.setMarginEnd(Ui.dp(this, 8));
            iv.setLayoutParams(lp);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            iv.setShapeAppearanceModel(iv.getShapeAppearanceModel().withCornerSize(Ui.dp(this, 12)));
            iv.setOnClickListener(v -> openSource(p));
            Glide.with(this).load(p.imageUrl).centerCrop().into(iv);
            b.spotPhotos.addView(iv);
        }
    }

    private void openSource(Dto.GalleryPhoto p) {
        if (p.sourceUrl != null) startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(p.sourceUrl)));
    }

    private class GalleryAdapter extends RecyclerView.Adapter<GalleryAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemGalleryPhotoBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Dto.GalleryPhoto p = galleryPhotos.get(position);
            Glide.with(h.b.photo).load(p.imageUrl).centerCrop().into(h.b.photo);
            h.b.title.setText(p.title);
            String credit = p.author != null ? p.author : getString(R.string.credit_wikimedia);
            if (p.license != null) credit = getString(R.string.fmt_dot_join, credit, p.license);
            h.b.credit.setText(getString(R.string.credit_prefix, credit));
            h.b.getRoot().setOnClickListener(v -> openSource(p));
        }

        @Override
        public int getItemCount() {
            return galleryPhotos.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final ItemGalleryPhotoBinding b;

            VH(ItemGalleryPhotoBinding b) {
                super(b.getRoot());
                this.b = b;
            }
        }
    }

    // ---------- Rute ----------

    private void loadRoute() {
        if (origin == null) {
            b.routeSummary.setText(R.string.place_route_no_location);
            drawRoute();
            return;
        }
        Api.call(ApiClient.get().route(origin[0], origin[1], place.lat, place.lng), r -> {
            if (r == null) return;
            routePts = Geo.decodePolyline(r.polyline);
            b.routeSummary.setText(getString(R.string.place_route_summary, Fmt.distance(this, r.distanceM),
                    Math.max(1, Math.round(r.durationS / 60f))));
            ZoneId zone = ZoneId.systemDefault();
            String arrive = Fmt.time(this, Instant.now().plusSeconds(r.durationS), zone);
            b.routeMeta.setText(r.approximate ? getString(R.string.place_route_approx, arrive) : getString(R.string.place_route_arrive, arrive));
            drawRoute();
        }, err -> b.routeMeta.setText(ErrorText.of(this, err)));
    }

    private void drawRoute() {
        if (style == null) return;
        int primary = ContextCompat.getColor(this, R.color.jk_red);
        MapKit.setFeatures(style, MapKit.SRC_POINTS, java.util.Collections.singletonList(
                MapKit.point(place.lat, place.lng, place.id, null, MapKit.hex(primary), place.name, 9f)));
        List<double[]> fit = new ArrayList<>(Arrays.asList(new double[]{place.lat, place.lng}));
        if (origin != null) {
            MapKit.setMe(style, origin);
            fit.add(origin);
        }
        if (routePts != null) {
            MapKit.setLine(style, MapKit.SRC_ROUTE, routePts);
            fit.addAll(routePts);
        }
        MapKit.fit(map, fit, Ui.dp(this, 36), false);
    }

    private void navigate() {
        startActivity(EventHubActivity.intent(this, eventId, EventHubActivity.TAB_MAP)
                .putExtra(com.jejakkelana.app.ui.event.map.MapFragment.EXTRA_NAV_TARGET, place)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private void invite() {
        if (eventId == null) return;
        EventWrites.sendPlace(eventId, place.id, place.name, place.lat, place.lng, place.category, place.photoUrl,
                getString(R.string.place_invite_text));
        Ui.toast(this, R.string.place_invite_sent);
    }
}
