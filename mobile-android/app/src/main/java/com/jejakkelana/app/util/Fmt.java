package com.jejakkelana.app.util;

import android.content.Context;

import androidx.annotation.Nullable;

import com.google.firebase.Timestamp;
import com.jejakkelana.app.R;

import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

/** Format waktu, tanggal, jarak, angka sesuai bahasa app. */
public final class Fmt {

    private Fmt() {
    }

    public static Locale locale(Context c) {
        return c.getResources().getConfiguration().getLocales().get(0);
    }

    @Nullable
    public static Instant parseInstant(@Nullable String iso) {
        if (iso == null || iso.isEmpty()) return null;
        try {
            return OffsetDateTime.parse(iso).toInstant();
        } catch (Exception e) {
            try {
                return Instant.parse(iso);
            } catch (Exception e2) {
                return null;
            }
        }
    }

    @Nullable
    public static Instant instant(@Nullable Timestamp ts) {
        return ts == null ? null : ts.toDate().toInstant();
    }

    /** 13.30 (ID) / 1:30 PM (EN). */
    public static String time(Context c, @Nullable Instant t, ZoneId zone) {
        if (t == null) return "";
        boolean id = "id".equals(locale(c).getLanguage());
        DateTimeFormatter f = DateTimeFormatter.ofPattern(id ? "HH.mm" : "h:mm a", locale(c));
        return f.format(t.atZone(zone));
    }

    public static String time(Context c, @Nullable Timestamp t, ZoneId zone) {
        return time(c, instant(t), zone);
    }

    public static String timeRange(Context c, @Nullable Instant a, @Nullable Instant b, ZoneId zone) {
        if (a == null) return "";
        if (b == null) return time(c, a, zone);
        return c.getString(R.string.fmt_range, time(c, a, zone), time(c, b, zone));
    }

    /** "Kam, 3" untuk tab hari. */
    public static String dayShort(Context c, LocalDate d) {
        return DateTimeFormatter.ofPattern("EEE, d", locale(c)).format(d);
    }

    /** "4 Des 2026". */
    public static String date(Context c, LocalDate d) {
        return DateTimeFormatter.ofPattern("d MMM yyyy", locale(c)).format(d);
    }

    /** "Jum, 4 Des". */
    public static String dateWithDay(Context c, LocalDate d) {
        return DateTimeFormatter.ofPattern("EEE, d MMM", locale(c)).format(d);
    }

    /** "3–7 Des 2026". */
    public static String dateRange(Context c, LocalDate a, LocalDate b) {
        Locale l = locale(c);
        if (a.getYear() == b.getYear() && a.getMonth() == b.getMonth()) {
            return a.getDayOfMonth() + "–" + DateTimeFormatter.ofPattern("d MMM yyyy", l).format(b);
        }
        if (a.getYear() == b.getYear()) {
            return DateTimeFormatter.ofPattern("d MMM", l).format(a) + " – " + DateTimeFormatter.ofPattern("d MMM yyyy", l).format(b);
        }
        return date(c, a) + " – " + date(c, b);
    }

    public static String dateMedium(Context c, LocalDate d) {
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale(c)).format(d);
    }

    /** Jarak: 350 m / 1,4 km. */
    public static String distance(Context c, double meters) {
        if (meters < 1000) return c.getString(R.string.fmt_meters, Math.round(meters));
        NumberFormat nf = NumberFormat.getNumberInstance(locale(c));
        nf.setMaximumFractionDigits(1);
        nf.setMinimumFractionDigits(1);
        return c.getString(R.string.fmt_km, nf.format(meters / 1000.0));
    }

    /** Menit jalan kaki (±80 m/menit). */
    public static int walkMinutes(double meters) {
        return (int) Math.max(1, Math.round(meters / 80.0));
    }

    public static String number(Context c, long n) {
        return NumberFormat.getIntegerInstance(locale(c)).format(n);
    }

    /** 312K / 1,2 jt. */
    public static String compact(Context c, long n) {
        if (n < 10_000) return number(c, n);
        if (n < 1_000_000) return c.getString(R.string.fmt_thousand, Math.round(n / 1000.0));
        NumberFormat nf = NumberFormat.getNumberInstance(locale(c));
        nf.setMaximumFractionDigits(1);
        return c.getString(R.string.fmt_million, nf.format(n / 1_000_000.0));
    }

    public static String decimal(Context c, double v, int digits) {
        NumberFormat nf = NumberFormat.getNumberInstance(locale(c));
        nf.setMaximumFractionDigits(digits);
        nf.setMinimumFractionDigits(digits);
        return nf.format(v);
    }

    /** 42:10 (menit:detik) atau 1:05:00. */
    public static String countdown(long seconds) {
        long h = seconds / 3600, m = (seconds % 3600) / 60, s = seconds % 60;
        if (h > 0) return String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.ROOT, "%02d:%02d", m, s);
    }

    /** 0:07 untuk durasi audio. */
    public static String duration(double seconds) {
        long s = Math.round(seconds);
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** 3j 12m / 45m. */
    public static String hoursMinutes(Context c, long seconds) {
        long h = seconds / 3600, m = (seconds % 3600) / 60;
        if (h > 0) return c.getString(R.string.fmt_hours_minutes, h, m);
        return c.getString(R.string.fmt_minutes_short, m);
    }

    /** "30 dtk lalu", "15 mnt lalu", "2 jam lalu". */
    public static String ago(Context c, long seconds) {
        if (seconds < 60) return c.getString(R.string.fmt_ago_seconds, Math.max(1, seconds));
        if (seconds < 3600) return c.getString(R.string.fmt_ago_minutes, seconds / 60);
        if (seconds < 86400) return c.getString(R.string.fmt_ago_hours, seconds / 3600);
        return c.getString(R.string.fmt_ago_days, seconds / 86400);
    }

    public static String isoDate(LocalDate d) {
        return d.toString();
    }
}
