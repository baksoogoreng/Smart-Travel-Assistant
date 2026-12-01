package com.jejakkelana.app.util;

import android.content.Context;
import android.content.res.Configuration;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import java.util.Locale;

/** Bahasa app: Indonesia / English / ikuti sistem (PRD §9.3). */
public final class LocaleUtil {

    public static final String ID = "id";
    public static final String EN = "en";
    public static final String SYSTEM = "system";

    private LocaleUtil() {
    }

    public static void apply(String choice) {
        LocaleListCompat list = SYSTEM.equals(choice) || choice == null
                ? LocaleListCompat.getEmptyLocaleList()
                : LocaleListCompat.forLanguageTags(choice);
        AppCompatDelegate.setApplicationLocales(list);
    }

    /** Pilihan tersimpan: id, en, atau system. */
    public static String choice() {
        LocaleListCompat list = AppCompatDelegate.getApplicationLocales();
        if (list.isEmpty() || list.get(0) == null) return SYSTEM;
        return EN.equals(list.get(0).getLanguage()) ? EN : ID;
    }

    /** Bahasa efektif untuk API (lang=id|en). */
    public static String apiLang(Context c) {
        Locale l = c.getResources().getConfiguration().getLocales().get(0);
        return EN.equals(l.getLanguage()) ? EN : ID;
    }

    /**
     * Context dengan bahasa app untuk Service/Receiver (di Android < 13 bahasa per-app
     * hanya otomatis berlaku untuk Activity).
     */
    public static Context wrap(Context base) {
        LocaleListCompat list = AppCompatDelegate.getApplicationLocales();
        if (list.isEmpty() || list.get(0) == null) return base;
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.setLocale(list.get(0));
        return base.createConfigurationContext(cfg);
    }
}
