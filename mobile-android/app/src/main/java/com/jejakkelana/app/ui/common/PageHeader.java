package com.jejakkelana.app.ui.common;


import androidx.activity.ComponentActivity;
import androidx.annotation.Nullable;

import com.jejakkelana.app.databinding.ViewPageHeaderBinding;

/** Mengisi header standar (view_page_header.xml). */
public final class PageHeader {

    private PageHeader() {
    }

    public static void bind(ComponentActivity a, ViewPageHeaderBinding h, CharSequence title, @Nullable CharSequence subtitle) {
        Ui.padTopForStatusBar(h.pageHeaderContent);
        h.backButton.setOnClickListener(v -> a.getOnBackPressedDispatcher().onBackPressed());
        h.pageTitle.setText(title);
        setSubtitle(h, subtitle);
    }

    public static void setSubtitle(ViewPageHeaderBinding h, @Nullable CharSequence subtitle) {
        h.pageSubtitle.setText(subtitle);
        Ui.show(h.pageSubtitle, subtitle != null && subtitle.length() > 0);
    }
}
