package com.jejakkelana.app.ui.event.chat;

import android.content.Context;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.model.Message;
import com.jejakkelana.app.util.Fmt;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Menerjemahkan pesan sistem (systemCode + systemParams) sesuai bahasa user (docs/API.md §6). */
public final class SystemText {

    private SystemText() {
    }

    public static String of(Context c, Message m, ZoneId eventZone) {
        String code = m.systemCode == null ? "" : m.systemCode;
        switch (code) {
            case "member_joined":
                return c.getString(R.string.sys_member_joined, m.param("name"));
            case "member_left":
                return c.getString(R.string.sys_member_left, m.param("name"));
            case "member_removed":
                return c.getString(R.string.sys_member_removed, m.param("name"));
            case "event_extended":
                return c.getString(R.string.sys_event_extended, date(c, m.param("endDate")));
            case "event_dates_changed":
                return c.getString(R.string.sys_event_dates_changed, dateRange(c, m.param("startDate"), m.param("endDate")));
            case "organizer_added":
                return c.getString(R.string.sys_organizer_added, m.param("name"));
            case "organizer_removed":
                return c.getString(R.string.sys_organizer_removed, m.param("name"));
            case "nav_organizer_changed":
                return c.getString(R.string.sys_nav_organizer_changed, m.param("name"));
            case "event_ended":
                return c.getString(R.string.sys_event_ended);
            case "freetime_started": {
                Instant end = Fmt.parseInstant(m.param("endAt"));
                return c.getString(R.string.sys_freetime_started, m.param("minutes"), m.param("meetingName"),
                        Fmt.time(c, end, eventZone));
            }
            case "freetime_ended":
                return c.getString(R.string.sys_freetime_ended, m.param("returned"), m.param("total"));
            case "itinerary_created":
                return c.getString(R.string.sys_itinerary_created, m.param("title"), time(c, m, eventZone));
            case "itinerary_updated":
                return c.getString(R.string.sys_itinerary_updated, m.param("title"), time(c, m, eventZone));
            case "itinerary_deleted":
                return c.getString(R.string.sys_itinerary_deleted, m.param("title"));
            case "sos":
                return c.getString(R.string.sys_sos, m.param("name"));
            case "sos_resolved":
                return c.getString(R.string.sys_sos_resolved, m.param("name"), m.param("resolverName"));
            case "checkin":
                return c.getString(R.string.sys_checkin, m.param("name"));
            case "milestone":
                return c.getString(R.string.sys_milestone, m.param("name"), Fmt.number(c, parseLong(m.param("steps"))));
            default:
                return c.getString(R.string.sys_unknown);
        }
    }

    private static String time(Context c, Message m, ZoneId zone) {
        Instant t = Fmt.parseInstant(m.param("startTime"));
        return t == null ? "" : Fmt.time(c, t, zone);
    }

    private static String dateRange(Context c, String from, String to) {
        try {
            return Fmt.dateRange(c, LocalDate.parse(from), LocalDate.parse(to));
        } catch (Exception e) {
            return from + " – " + to;
        }
    }

    private static String date(Context c, String iso) {
        try {
            return Fmt.dateMedium(c, LocalDate.parse(iso));
        } catch (Exception e) {
            return iso;
        }
    }

    private static long parseLong(String s) {
        try {
            return (long) Double.parseDouble(s);
        } catch (Exception e) {
            return 0;
        }
    }
}
