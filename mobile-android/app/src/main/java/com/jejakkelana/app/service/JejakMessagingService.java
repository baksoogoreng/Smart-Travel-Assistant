package com.jejakkelana.app.service;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Checkin;
import com.jejakkelana.app.data.model.Event;
import com.jejakkelana.app.data.model.FreeTimeSession;
import com.jejakkelana.app.data.model.Message;
import com.jejakkelana.app.data.model.PublicUser;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.notification.ActiveScreen;
import com.jejakkelana.app.notification.AlarmScheduler;
import com.jejakkelana.app.notification.Notifier;
import com.jejakkelana.app.notification.Topics;
import com.jejakkelana.app.ui.event.EventHubActivity;
import com.jejakkelana.app.ui.event.sos.SosAlertActivity;
import com.jejakkelana.app.util.Fmt;
import com.jejakkelana.app.util.LocaleUtil;

import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Push FCM berisi data message (hanya ID & tipe). Detail diambil dari Firestore lalu teks notifikasi
 * disusun di HP sesuai bahasa user. onMessageReceived berjalan di thread background.
 */
public class JejakMessagingService extends FirebaseMessagingService {

    private static final String TAG = "JejakFCM";

    @Override
    public void onNewToken(@NonNull String token) {
        // Notifikasi memakai topic per Event; token tidak perlu disimpan di server.
    }

    @Override
    public void onMessageReceived(@NonNull RemoteMessage remote) {
        Map<String, String> d = remote.getData();
        String type = d.get("type");
        String eventId = d.get("eventId");
        String me = Fs.uid();
        if (type == null || eventId == null || me == null) return;
        Context c = LocaleUtil.wrap(this);
        try {
            if ("event".equals(type) && "deleted".equals(d.get("change"))) {
                Topics.unsubscribe(eventId);
                show(c, eventId, "event", Notifier.builder(c, Notifier.CH_EVENT)
                        .setContentTitle(c.getString(R.string.notif_event_deleted)), null);
                return;
            }
            Event event = fetch(Fs.event(eventId).get()).toObject(Event.class);
            if (event == null) return;
            switch (type) {
                case "message":
                    onChatMessage(c, d, event, me);
                    break;
                case "itinerary":
                    onItinerary(c, d, event);
                    break;
                case "freetime":
                    onFreeTime(c, d, event, me);
                    break;
                case "sos":
                    onSos(c, d, event, me);
                    break;
                case "event":
                    onEventChange(c, d, event);
                    break;
                default:
                    break;
            }
        } catch (Exception e) {
            // Bukan anggota lagi (rules menolak) atau offline: jangan tampilkan notifikasi.
            Log.w(TAG, "Gagal memproses push " + type + ": " + e.getMessage());
            if (e.getMessage() != null && e.getMessage().contains("PERMISSION_DENIED")) {
                Topics.unsubscribe(eventId);
            }
        }
    }

    private void onChatMessage(Context c, Map<String, String> d, Event event, String me) throws Exception {
        if (me.equals(d.get("senderId")) || ActiveScreen.isChatOpen(event.id)) return;
        Message m = fetch(Fs.messages(event.id).document(d.get("messageId")).get()).toObject(Message.class);
        if (m == null || m.deleted) return;
        String sender = senderName(c, m.senderId);
        String body;
        switch (m.type == null ? "" : m.type) {
            case Message.VOICE:
                body = c.getString(R.string.notif_voice, sender);
                break;
            case Message.ANNOUNCEMENT:
                body = m.audioUrl != null ? c.getString(R.string.notif_announcement_voice, sender)
                        : c.getString(R.string.notif_announcement_text, sender, m.text);
                break;
            case Message.PHOTO:
                body = c.getString(R.string.notif_photo, sender);
                break;
            case Message.PLACE:
                body = c.getString(R.string.notif_place, sender, m.placeName);
                break;
            default:
                body = c.getString(R.string.notif_text, sender, m.text);
        }
        boolean important = Message.ANNOUNCEMENT.equals(m.type);
        if ("true".equals(d.get("wasLive"))) important = false; // sudah didengar live
        NotificationCompat.Builder b = Notifier.builder(c, important ? Notifier.CH_ANNOUNCEMENTS : Notifier.CH_MESSAGES)
                .setContentTitle(event.name)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(important ? NotificationCompat.PRIORITY_HIGH : NotificationCompat.PRIORITY_DEFAULT);
        show(c, event.id, "chat", b, EventHubActivity.intent(c, event.id, EventHubActivity.TAB_CHAT));
    }

    private void onItinerary(Context c, Map<String, String> d, Event event) throws Exception {
        Message m = fetch(Fs.messages(event.id).document(d.get("messageId")).get()).toObject(Message.class);
        String title = m == null ? "" : m.param("title");
        int res = "created".equals(d.get("change")) ? R.string.notif_itinerary_created
                : "deleted".equals(d.get("change")) ? R.string.notif_itinerary_deleted : R.string.notif_itinerary_updated;
        show(c, event.id, "itinerary", Notifier.builder(c, Notifier.CH_EVENT)
                        .setContentTitle(event.name).setContentText(c.getString(res, title)),
                EventHubActivity.intent(c, event.id, EventHubActivity.TAB_SCHEDULE));
    }

    private void onFreeTime(Context c, Map<String, String> d, Event event, String me) throws Exception {
        String sid = d.get("sessionId");
        if (sid == null) return;
        FreeTimeSession s = fetch(Fs.freeTime(event.id).document(sid).get()).toObject(FreeTimeSession.class);
        if (s == null) return;
        String action = d.get("action");
        Intent open = EventHubActivity.intent(c, event.id, EventHubActivity.TAB_MAP);
        if ("start".equals(action)) {
            AlarmScheduler.scheduleFreeTime(c, event.id, sid, s.end().toEpochMilli());
            if (me.equals(s.createdBy)) return;
            String until = Fmt.time(c, s.end(), event.zone());
            show(c, event.id, "freetime", Notifier.builder(c, Notifier.CH_FREETIME)
                    .setContentTitle(c.getString(R.string.notif_freetime_start_title))
                    .setContentText(c.getString(R.string.notif_freetime_start_body, s.meetingName, until))
                    .setPriority(NotificationCompat.PRIORITY_HIGH), open);
        } else if ("end".equals(action)) {
            AlarmScheduler.cancelFreeTime(c, event.id, sid);
            if (me.equals(s.createdBy)) return;
            show(c, event.id, "freetime", Notifier.builder(c, Notifier.CH_FREETIME)
                    .setContentTitle(event.name)
                    .setContentText(c.getString(R.string.notif_freetime_end)), open);
        } else if ("remind".equals(action)) {
            DocumentSnapshot cs = fetch(Fs.checkins(event.id, sid).document(me).get());
            Checkin ck = cs.exists() ? cs.toObject(Checkin.class) : null;
            if ((ck != null && ck.isReturned()) || me.equals(s.createdBy)) return;
            open.putExtra(EventHubActivity.EXTRA_NAVIGATE_MEETING, true);
            show(c, event.id, "freetime", Notifier.builder(c, Notifier.CH_FREETIME)
                    .setContentTitle(c.getString(R.string.notif_freetime_remind_title))
                    .setContentText(c.getString(R.string.notif_freetime_remind_body, s.meetingName))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .addAction(R.drawable.ic_navigate, c.getString(R.string.action_navigate_meeting),
                            Notifier.activityIntent(c, open, sid.hashCode())), open);
        }
    }

    private void onSos(Context c, Map<String, String> d, Event event, String me) {
        if (me.equals(d.get("senderId"))) return;
        String alertId = d.get("alertId");
        String sender = senderName(c, d.get("senderId"));
        if ("resolved".equals(d.get("action"))) {
            show(c, event.id, "sos", Notifier.builder(c, Notifier.CH_EVENT)
                            .setContentTitle(event.name)
                            .setContentText(c.getString(R.string.notif_sos_resolved)),
                    EventHubActivity.intent(c, event.id, EventHubActivity.TAB_CHAT));
            return;
        }
        Intent open = SosAlertActivity.intent(c, event.id, alertId);
        NotificationCompat.Builder b = Notifier.builder(c, Notifier.CH_SOS)
                .setContentTitle(c.getString(R.string.notif_sos_title, sender))
                .setContentText(c.getString(R.string.notif_sos_body, event.name))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setFullScreenIntent(Notifier.activityIntent(c, open, ("sosfs" + alertId).hashCode()), true);
        show(c, event.id, "sos" + alertId, b, open);
    }

    private void onEventChange(Context c, Map<String, String> d, Event event) {
        String change = d.get("change");
        String text;
        if ("extended".equals(change)) {
            text = c.getString(R.string.notif_event_extended, Fmt.dateMedium(c, event.endDate()));
        } else if ("dates".equals(change)) {
            text = c.getString(R.string.notif_event_dates, Fmt.dateRange(c, event.startDate(), event.endDate()));
        } else if ("nav_organizer".equals(change)) {
            text = c.getString(R.string.notif_event_nav_organizer, senderName(c, event.navTargetId()));
        } else if ("ended".equals(change)) {
            text = c.getString(R.string.notif_event_ended);
            LocationShareService.stopForEvent(c, event.id);
        } else {
            return;
        }
        show(c, event.id, "event", Notifier.builder(c, Notifier.CH_EVENT)
                .setContentTitle(event.name).setContentText(text), EventHubActivity.intent(c, event.id, EventHubActivity.TAB_HOME));
    }

    private void show(Context c, String eventId, String kind, NotificationCompat.Builder b, Intent open) {
        if (open != null) b.setContentIntent(Notifier.activityIntent(c, open, (eventId + kind).hashCode()));
        Notifier.show(c, Notifier.idFor(eventId, kind), b);
    }

    private String senderName(Context c, String uid) {
        try {
            PublicUser u = fetch(Fs.user(uid).get()).toObject(PublicUser.class);
            if (u != null && u.name != null) return u.name;
        } catch (Exception ignored) {
        }
        return c.getString(R.string.someone);
    }

    private static DocumentSnapshot fetch(com.google.android.gms.tasks.Task<DocumentSnapshot> task) throws Exception {
        return Tasks.await(task, 10, TimeUnit.SECONDS);
    }
}
