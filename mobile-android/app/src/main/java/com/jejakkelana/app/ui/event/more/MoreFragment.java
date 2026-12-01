package com.jejakkelana.app.ui.event.more;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.databinding.FragmentMoreBinding;
import com.jejakkelana.app.databinding.ItemMenuRowBinding;
import com.jejakkelana.app.service.TrackingState;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.event.EventActions;
import com.jejakkelana.app.ui.event.EventHeader;
import com.jejakkelana.app.ui.event.EventViewModel;
import com.jejakkelana.app.ui.event.more.activity.TrackerActivity;
import com.jejakkelana.app.ui.event.more.album.AlbumActivity;
import com.jejakkelana.app.ui.event.more.members.MembersActivity;
import com.jejakkelana.app.ui.settings.SettingsActivity;
import com.jejakkelana.app.util.Fmt;

/** Tab Lainnya: Aktivitas, Album, Anggota, Info Event & undangan, Pengaturan, kelola Event (PRD §5.2). */
public class MoreFragment extends Fragment {

    private FragmentMoreBinding b;
    private EventViewModel vm;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentMoreBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(EventViewModel.class);
        EventHeader.setup(this, b.header);
        b.activityCard.setOnClickListener(v -> startActivity(TrackerActivity.intent(requireContext(), vm.eventId())));
        vm.event().observe(getViewLifecycleOwner(), e -> buildMenu());
        vm.me().observe(getViewLifecycleOwner(), m -> buildMenu());
        vm.members().observe(getViewLifecycleOwner(), m -> buildMenu());
        TrackingState.live().observe(getViewLifecycleOwner(), s -> bindSteps());
    }

    private void bindSteps() {
        if (b == null) return;
        TrackingState s = TrackingState.current();
        boolean mine = s.tracking && vm.eventId().equals(s.eventId);
        long steps = mine ? s.dailySteps : 0;
        b.steps.setText(Fmt.number(requireContext(), steps));
        b.stepsRing.setProgressCompat((int) Math.min(10000, steps), true);
        b.stepsSub.setText(mine ? R.string.more_steps_tracking : R.string.more_steps_idle);
        Ui.show(b.activityCard, !vm.isArchived());
    }

    private void buildMenu() {
        Event e = vm.currentEvent();
        if (b == null || e == null) return;
        b.header.title.setText(e.name);
        b.header.subtitle.setText(getString(R.string.fmt_dot_join, e.destination, Fmt.dateRange(requireContext(), e.startDate(), e.endDate())));
        bindSteps();

        b.menu.removeAllViews();
        int n = vm.members().getValue() == null ? 0 : vm.members().getValue().size();
        row(b.menu, R.drawable.ic_route, R.string.more_activity, getString(R.string.more_activity_sub), R.color.jk_primary,
                v -> startActivity(TrackerActivity.intent(requireContext(), vm.eventId())));
        row(b.menu, R.drawable.ic_image, R.string.more_album, getString(R.string.more_album_sub), R.color.jk_amber_text,
                v -> startActivity(AlbumActivity.intent(requireContext(), vm.eventId())));
        row(b.menu, R.drawable.ic_users, R.string.more_members, getResources().getQuantityString(R.plurals.members_count, n, n),
                R.color.jk_teal, v -> startActivity(MembersActivity.intent(requireContext(), vm.eventId())));
        row(b.menu, R.drawable.ic_info, R.string.more_info, e.isArchived() ? getString(R.string.status_archived)
                        : getString(R.string.more_info_code, e.inviteCode), R.color.jk_lime_dark,
                v -> startActivity(EventInfoActivity.intent(requireContext(), vm.eventId())));
        if (!e.isArchived()) {
            row(b.menu, R.drawable.ic_share, R.string.more_invite, getString(R.string.more_invite_sub), R.color.jk_primary,
                    v -> EventActions.shareInvite(requireContext(), e));
        }
        row(b.menu, R.drawable.ic_settings, R.string.settings_title, null, R.color.jk_text_secondary,
                v -> startActivity(new Intent(requireContext(), SettingsActivity.class)));

        b.dangerMenu.removeAllViews();
        AppCompatActivity a = (AppCompatActivity) requireActivity();
        boolean org = vm.isOrganizer();
        if (org && !e.isArchived()) {
            if (e.isLastDay() && !Prefs.extendReminderDismissed(requireContext(), e.id, e.endDate().toString())) {
                row(b.dangerMenu, R.drawable.ic_calendar, R.string.more_extend, getString(R.string.more_extend_last_day),
                        R.color.jk_amber_text, v -> EventActions.extend(a, vm));
            } else {
                row(b.dangerMenu, R.drawable.ic_calendar, R.string.more_extend,
                        getString(R.string.more_extend_sub, Fmt.dateMedium(requireContext(), e.endDate())), R.color.jk_primary,
                        v -> EventActions.extend(a, vm));
            }
            row(b.dangerMenu, R.drawable.ic_flag, R.string.end_confirm, getString(R.string.more_end_sub), R.color.jk_amber_text,
                    v -> EventActions.end(a, vm));
        }
        if (org) {
            row(b.dangerMenu, R.drawable.ic_trash, R.string.delete_event_title, null, R.color.jk_red, v -> EventActions.delete(a, vm));
        } else if (!e.isArchived()) {
            row(b.dangerMenu, R.drawable.ic_logout, R.string.leave_title, null, R.color.jk_red, v -> EventActions.leave(a, vm));
        }
        boolean hasDanger = b.dangerMenu.getChildCount() > 0;
        Ui.show(b.dangerTitle, hasDanger);
        Ui.show((View) b.dangerMenu.getParent(), hasDanger);
    }

    private void row(LinearLayout parent, @DrawableRes int icon, int title, @Nullable String sub, @ColorRes int color,
                     View.OnClickListener click) {
        ItemMenuRowBinding r = ItemMenuRowBinding.inflate(getLayoutInflater(), parent, false);
        r.icon.setImageResource(icon);
        r.icon.setImageTintList(ContextCompat.getColorStateList(requireContext(), color));
        r.title.setText(title);
        r.subtitle.setText(sub);
        Ui.show(r.subtitle, sub != null);
        if (color == R.color.jk_red) r.title.setTextColor(ContextCompat.getColor(requireContext(), R.color.jk_red));
        r.getRoot().setOnClickListener(click);
        parent.addView(r.getRoot());
    }

    @Override
    public void onDestroyView() {
        b = null;
        super.onDestroyView();
    }
}
