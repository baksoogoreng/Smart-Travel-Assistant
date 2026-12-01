package com.jejakkelana.app.ui.event;

import android.view.LayoutInflater;
import android.view.View;

import androidx.fragment.app.Fragment;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.jejakkelana.app.databinding.ViewEventHeaderBinding;
import com.jejakkelana.app.databinding.ViewFreetimeBannerBinding;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.sos.SosActivity;
import com.jejakkelana.app.util.Fmt;

/** Helper header tab Event: tombol kembali, judul, pill SOS, banner free time. */
public final class EventHeader {

    private EventHeader() {
    }

    public static void setup(Fragment f, ViewEventHeaderBinding h) {
        Ui.padTopForStatusBar(h.headerContent);
        h.backButton.setOnClickListener(v -> f.requireActivity().finish());
    }

    public static View addSos(Fragment f, ViewEventHeaderBinding h, EventViewModel vm) {
        View pill = LayoutInflater.from(f.requireContext()).inflate(R.layout.view_sos_pill, h.actions, false);
        pill.setOnClickListener(v -> f.startActivity(SosActivity.intent(f.requireContext(), vm.eventId())));
        h.actions.addView(pill);
        return pill;
    }

    public static ViewFreetimeBannerBinding addFreeTimeBanner(Fragment f, ViewEventHeaderBinding h) {
        ViewFreetimeBannerBinding banner = ViewFreetimeBannerBinding.inflate(LayoutInflater.from(f.requireContext()), h.extra, false);
        h.extra.addView(banner.getRoot());
        banner.getRoot().setVisibility(View.GONE);
        banner.getRoot().setOnClickListener(v -> {
            if (f.getActivity() instanceof EventHubActivity) ((EventHubActivity) f.getActivity()).selectTab(EventHubActivity.TAB_MAP);
        });
        return banner;
    }

    /** Tampilkan / sembunyikan banner free time + hitung mundur. */
    public static void bindBanner(ViewFreetimeBannerBinding banner, Event e, FreeTimeSession s) {
        boolean show = e != null && !e.isArchived() && s != null && s.isRunning();
        banner.getRoot().setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        android.content.Context c = banner.getRoot().getContext();
        banner.freeTimeBody.setText(c.getString(R.string.freetime_banner_body, s.meetingName, Fmt.time(c, s.end(), e.zone())));
        banner.freeTimeCountdown.setText(Fmt.countdown(s.secondsLeft()));
    }
}
