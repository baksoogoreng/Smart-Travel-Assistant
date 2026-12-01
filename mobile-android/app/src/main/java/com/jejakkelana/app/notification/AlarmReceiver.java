package com.jejakkelana.app.notification;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.app.NotificationCompat;

import com.jejakkelana.app.R;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.util.LocaleUtil;

/** Menampilkan pengingat lokal yang dijadwalkan AlarmScheduler. */
public class AlarmReceiver extends BroadcastReceiver {

    public static final String EXTRA_KIND = "kind";
    public static final String EXTRA_EVENT = "eventId";
    public static final String EXTRA_REF = "refId";

    @Override
    public void onReceive(Context base, Intent intent) {
        Context c = LocaleUtil.wrap(base);
        String kind = intent.getStringExtra(EXTRA_KIND);
        String eventId = intent.getStringExtra(EXTRA_EVENT);
        if (kind == null || eventId == null) return;

        NotificationCompat.Builder b;
        Intent open;
        switch (kind) {
            case AlarmScheduler.KIND_FREETIME_15:
            case AlarmScheduler.KIND_FREETIME_5:
                int minutes = AlarmScheduler.KIND_FREETIME_15.equals(kind) ? 15 : 5;
                open = EventHubActivity.intent(c, eventId, EventHubActivity.TAB_MAP).putExtra(EventHubActivity.EXTRA_NAVIGATE_MEETING, true);
                b = Notifier.builder(c, Notifier.CH_FREETIME)
                        .setContentTitle(c.getString(R.string.notif_freetime_reminder_title, minutes))
                        .setContentText(c.getString(R.string.notif_freetime_reminder_body))
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .addAction(R.drawable.ic_navigate, c.getString(R.string.action_navigate_meeting),
                                Notifier.activityIntent(c, open, kind.hashCode()));
                break;
            case AlarmScheduler.KIND_EXTEND_18:
            case AlarmScheduler.KIND_EXTEND_21:
                open = EventHubActivity.intent(c, eventId, EventHubActivity.TAB_MORE).putExtra(EventHubActivity.EXTRA_OPEN_EXTEND, true);
                b = Notifier.builder(c, Notifier.CH_EVENT)
                        .setContentTitle(c.getString(R.string.notif_extend_title))
                        .setContentText(c.getString(R.string.notif_extend_body))
                        .addAction(R.drawable.ic_calendar, c.getString(R.string.action_extend),
                                Notifier.activityIntent(c, open, kind.hashCode()));
                break;
            default:
                return;
        }
        b.setContentIntent(Notifier.activityIntent(c, open, (kind + eventId).hashCode()));
        Notifier.show(c, Notifier.idFor(eventId, kind), b);
    }
}
