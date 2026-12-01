package com.jejakkelana.app.ui.event.explore;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.chip.Chip;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.jejakkelana.app.data.model.ItineraryItem;
import com.jejakkelana.app.data.model.PublicUser;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.FragmentExploreBinding;
import com.jejakkelana.app.ui.common.Avatars;
import com.jejakkelana.app.ui.common.Category;
import com.jejakkelana.app.ui.common.ErrorText;
import com.jejakkelana.app.ui.common.MapKit;
import com.jejakkelana.app.ui.common.MapLifecycle;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.ui.event.sos.SosActivity;
import com.jejakkelana.app.ui.settings.SettingsActivity;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.LocaleUtil;
import com.jejakkelana.app.util.LocationHelper;

import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;
import org.maplibre.geojson.Feature;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tab Home (Figma "Home – Explore", F8): agenda hari ini, cuaca, tanya AI, kategori,
 * peta tempat sekitar, dan rekomendasi bergambar.
 */
public class ExploreFragment extends Fragment {

    private static final String[] CATEGORIES = {"all", "attraction", "food", "cafe", "museum", "park", "shopping"};

    private FragmentExploreBinding b;
    private EventViewModel vm;
    private PlaceAdapter adapter;
    private MapLibreMap map;
    private Style style;
    private double[] origin;
    private String category = "all";
    private final Map<String, PlaceRef> placeById = new HashMap<>();
    private retrofit2.Call<List<Dto.Place>> placesCall;
    private long lastAgendaMinute = -1;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentExploreBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(EventViewModel.class);
        Ui.padTopForStatusBar(b.headerContent);
        b.backButton.setOnClickListener(v -> requireActivity().finish());
        b.sosPill.setOnClickListener(v -> startActivity(SosActivity.intent(requireContext(), vm.eventId())));
        b.avatarButton.setOnClickListener(v -> startActivity(new Intent(requireContext(), SettingsActivity.class)));
        b.seeSchedule.setOnClickListener(v -> ((EventHubActivity) requireActivity()).selectTab(EventHubActivity.TAB_SCHEDULE));
        b.agendaCard.setOnClickListener(v -> ((EventHubActivity) requireActivity()).selectTab(EventHubActivity.TAB_SCHEDULE));

        adapter = new PlaceAdapter(this::openPlace);
        b.places.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.places.setAdapter(adapter);
        setupCategories();

        b.askAi.setOnClickListener(v -> askAi());
        b.searchInput.setOnEditorActionListener((v, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                askAi();
                return true;
            }
            return false;
        });
        b.locateMe.setOnClickListener(v -> locate(true));
        b.stepsCard.setOnClickListener(v -> openTracker());
        b.openTracker.setOnClickListener(v -> openTracker());
        ((EventHubActivity) requireActivity()).bindWheelScroll(b.scroll);
        com.jejakkelana.app.service.TrackingState.live().observe(getViewLifecycleOwner(), st -> bindSteps());

        MapLifecycle.attach(getViewLifecycleOwner(), b.map, state);
        MapKit.load(b.map, true, (m, s) -> {
            map = m;
            style = s;
            MapKit.onFeatureClick(m, (layer, id) -> {
                PlaceRef p = placeById.get(id);
                if (p != null) openPlace(p);
            });
            if (origin != null) {
                MapKit.setMe(s, origin);
                MapKit.center(m, origin[0], origin[1], 14.5, false);
            }
        });

        UserDirectory.version().observe(getViewLifecycleOwner(), v -> bindGreeting());
        vm.event().observe(getViewLifecycleOwner(), e -> {
            bindGreeting();
            bindSteps();
            if (origin == null) locate(false);
        });
        vm.itinerary().observe(getViewLifecycleOwner(), l -> bindAgenda());
        vm.freeTime().observe(getViewLifecycleOwner(), s -> {
            bindAgenda();
            bindSubtitle();
        });
        vm.clock().observe(getViewLifecycleOwner(), t -> {
            long minute = t / 60_000;
            if (minute != lastAgendaMinute) {
                lastAgendaMinute = minute;
                bindAgenda();
            }
        });
    }

    private void setupCategories() {
        for (String c : CATEGORIES) {
            Chip chip = new Chip(requireContext());
            chip.setText("all".equals(c) ? R.string.cat_all : Category.label(c));
            chip.setCheckable(true);
            chip.setChecked("all".equals(c));
            if (!"all".equals(c)) chip.setChipIconResource(Category.icon(c));
            chip.setChipIconVisible(!"all".equals(c));
            chip.setTag(c);
            chip.setOnClickListener(v -> {
                category = (String) v.getTag();
                loadPlaces();
            });
            b.categories.addView(chip);
        }
    }

    private void bindGreeting() {
        if (b == null) return;
        String uid = Fs.uid();
        PublicUser u = UserDirectory.get(uid);
        String name = u != null && u.name != null ? u.name : "";
        b.greeting.setText(name.isEmpty() ? getString(R.string.home_greeting_plain) : getString(R.string.home_greeting, name));
        Avatars.bind(b.avatarLetter, b.avatarPhoto, uid, u);
        Event e = vm.currentEvent();
        if (e != null && b.whereNow.getText().length() == 0) b.whereNow.setText(e.name);
    }

    /** Lokasi asal: GPS → item itinerary terdekat waktunya → destinasi Event (geocode). */
    private void locate(boolean userAction) {
        if (!(getActivity() instanceof EventHubActivity)) return;
        Runnable fallback = () -> {
            for (ItineraryItem it : vm.itineraryList()) {
                if (it.hasLocation()) {
                    setOrigin(it.lat, it.lng);
                    return;
                }
            }
            Event e = vm.currentEvent();
            if (e == null || e.destination == null) return;
            Api.call(ApiClient.get().geocodeSearch(e.destination, LocaleUtil.apiLang(requireContext()), 1), list -> {
                if (list != null && !list.isEmpty() && b != null) setOrigin(list.get(0).lat, list.get(0).lng);
            }, null);
        };
        ((EventHubActivity) requireActivity()).withLocation(() -> LocationHelper.current(requireContext(), loc -> {
            if (b == null) return;
            if (loc != null) setOrigin(loc.getLatitude(), loc.getLongitude());
            else if (userAction) Ui.toast(requireContext(), R.string.err_location_unavailable);
            else fallback.run();
        }));
        if (!com.jejakkelana.app.util.Device.hasLocation(requireContext()) && !userAction) fallback.run();
    }

    private void setOrigin(double lat, double lng) {
        origin = new double[]{lat, lng};
        if (style != null) {
            MapKit.setMe(style, origin);
            MapKit.center(map, lat, lng, 14.5, true);
        }
        loadPlaces();
        loadWeather();
        Api.call(ApiClient.get().geocodeReverse(lat, lng, LocaleUtil.apiLang(requireContext())), r -> {
            if (b == null || r == null) return;
            Event e = vm.currentEvent();
            String area = r.suburb != null ? r.suburb : r.city;
            if (area != null && e != null) b.whereNow.setText(getString(R.string.fmt_dot_join, area, e.name));
        }, null);
    }

    private void loadWeather() {
        Api.call(ApiClient.get().weather(origin[0], origin[1]), w -> {
            if (b == null || w == null || w.current == null) return;
            String temp = w.current.temperatureC == null ? "" : Math.round(w.current.temperatureC) + "°";
            int advice = "indoor".equals(w.recommendation) ? R.string.weather_advice_indoor : R.string.weather_advice_outdoor;
            b.weather.setText(getString(R.string.weather_chip, temp, getString(Weather.label(w.current.condition)), getString(advice)));
            b.weather.setVisibility(View.VISIBLE);
        }, null);
    }

    private void loadPlaces() {
        if (origin == null || b == null) return;
        if (placesCall != null) placesCall.cancel();
        b.placesProgress.setVisibility(View.VISIBLE);
        b.placesMessage.setVisibility(View.GONE);
        bindSubtitle();
        placesCall = Api.call(ApiClient.get().nearbyPlaces(origin[0], origin[1], 1500, category,
                LocaleUtil.apiLang(requireContext()), 30, "notable"), list -> {
            if (b == null) return;
            b.placesProgress.setVisibility(View.GONE);
            showPlaces(list == null ? new ArrayList<>() : list);
        }, err -> {
            if (b == null) return;
            b.placesProgress.setVisibility(View.GONE);
            b.placesMessage.setText(ErrorText.of(requireContext(), err));
            b.placesMessage.setVisibility(View.VISIBLE);
            adapter.submit(new ArrayList<>());
        });
    }

    private void showPlaces(List<Dto.Place> list) {
        placeById.clear();
        List<PlaceAdapter.Row> rows = new ArrayList<>();
        List<Feature> features = new ArrayList<>();
        String color = MapKit.hex(requireContext().getColor(R.color.jk_primary));
        for (Dto.Place p : list) {
            PlaceRef ref = PlaceRef.of(p);
            placeById.put(p.id, ref);
            PlaceAdapter.Row r = new PlaceAdapter.Row();
            r.place = ref;
            r.distanceM = p.distanceM;
            if (p.cuisine != null) r.tags.add(p.cuisine.replace('_', ' ').split(";")[0]);
            if ("wikipedia".equals(p.source)) r.tags.add(getString(R.string.place_tag_wikipedia));
            rows.add(r);
            if (features.size() < 25) features.add(MapKit.point(p.lat, p.lng, p.id, null, color, null, 7f));
        }
        adapter.submit(rows);
        if (style != null) MapKit.setFeatures(style, MapKit.SRC_POINTS, features);
        if (list.isEmpty()) {
            b.placesMessage.setText(R.string.explore_no_places);
            b.placesMessage.setVisibility(View.VISIBLE);
        }
    }

    private void bindSubtitle() {
        if (b == null) return;
        FreeTimeSession s = vm.runningFreeTime();
        b.recommendSubtitle.setText(s != null
                ? getString(R.string.explore_recommend_sub_freetime, s.secondsLeft() / 60)
                : getString(R.string.explore_recommend_sub));
    }

    /** Agenda hari ini: item yang sedang berjalan (atau free time) + item berikutnya. */
    private void bindAgenda() {
        if (b == null) return;
        Event e = vm.currentEvent();
        if (e == null) return;
        Instant now = Instant.now();
        LocalDate today = e.today();
        ItineraryItem current = null, next = null;
        for (ItineraryItem it : vm.itineraryList()) {
            if (it.start() == null || !it.start().atZone(e.zone()).toLocalDate().equals(today)) continue;
            if (it.isNow(now) && current == null) current = it;
            else if (it.start().isAfter(now) && next == null) next = it;
        }
        FreeTimeSession s = vm.runningFreeTime();
        if (s != null) {
            b.agendaBadge.setText(getString(R.string.agenda_badge_now, Fmt.timeRange(requireContext(), Fmt.instant(s.startAt), s.end(), e.zone())));
            b.agendaTitle.setText(current != null ? current.title : getString(R.string.agenda_freetime_title));
            b.agendaMeta.setText(getString(R.string.agenda_freetime_meta, s.meetingName,
                    Fmt.time(requireContext(), s.end(), e.zone()), s.secondsLeft() / 60));
            Ui.show(b.agendaNow, true);
        } else if (current != null) {
            b.agendaBadge.setText(getString(R.string.agenda_badge_now, Fmt.timeRange(requireContext(), current.start(), current.end(), e.zone())));
            b.agendaTitle.setText(current.title);
            b.agendaMeta.setText(current.placeName != null ? current.placeName : "");
            Ui.show(b.agendaNow, true);
        } else if (next != null) {
            b.agendaBadge.setText(getString(R.string.agenda_badge_next, Fmt.time(requireContext(), next.start(), e.zone())));
            b.agendaTitle.setText(next.title);
            b.agendaMeta.setText(next.placeName != null ? next.placeName : "");
            Ui.show(b.agendaNow, true);
            next = null;
        } else {
            b.agendaBadge.setText(R.string.agenda_badge_free);
            b.agendaTitle.setText(e.isOngoing() ? R.string.agenda_empty_today : R.string.agenda_not_started);
            b.agendaMeta.setText("");
            Ui.show(b.agendaNow, true);
        }
        Ui.show(b.agendaDivider, next != null);
        Ui.show(b.agendaNext, next != null);
        if (next != null) {
            b.agendaNext.setText(getString(R.string.agenda_next_line, Fmt.time(requireContext(), next.start(), e.zone()), next.title));
        }
    }

    private void openTracker() {
        startActivity(com.jejakkelana.app.ui.event.more.activity.TrackerActivity.intent(requireContext(), vm.eventId()));
    }

    /** Kartu langkah hari ini (dulu di tab Lainnya). */
    private void bindSteps() {
        if (b == null) return;
        com.jejakkelana.app.service.TrackingState st = com.jejakkelana.app.service.TrackingState.current();
        boolean mine = st.tracking && vm.eventId().equals(st.eventId);
        long steps = mine ? st.dailySteps : 0;
        b.stepsRing.setProgressCompat((int) Math.min(10_000, steps), true);
        b.steps.setText(mine ? getString(R.string.home_steps_value, Fmt.number(requireContext(), steps))
                : getString(R.string.home_steps_title));
        b.stepsSub.setText(mine ? R.string.more_steps_tracking : R.string.more_steps_idle);
        b.openTracker.setText(mine ? R.string.home_steps_open : R.string.tracker_start);
        Event e = vm.currentEvent();
        Ui.show(b.stepsCard, e == null || !e.isArchived());
    }

    private void askAi() {
        String q = b.searchInput.getText() == null ? "" : b.searchInput.getText().toString().trim();
        if (origin == null) {
            Ui.toast(requireContext(), R.string.err_location_unavailable);
            locate(true);
            return;
        }
        AskAiSheet.newInstance(vm.eventId(), q, origin[0], origin[1]).show(getChildFragmentManager(), "ai");
    }

    private void openPlace(PlaceRef p) {
        startActivity(PlaceDetailActivity.intent(requireContext(), vm.eventId(), p, origin));
    }

    @Override
    public void onDestroyView() {
        if (placesCall != null) placesCall.cancel();
        b = null;
        map = null;
        style = null;
        super.onDestroyView();
    }
}
