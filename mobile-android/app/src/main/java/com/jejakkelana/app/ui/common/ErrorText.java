package com.jejakkelana.app.ui.common;

import android.content.Context;

import com.jejakkelana.app.R;
import com.jejakkelana.app.data.remote.ApiError;

/** Pesan error untuk user berdasarkan detail.code (docs/API.md §2). Jangan tampilkan message mentah. */
public final class ErrorText {

    private ErrorText() {
    }

    public static String of(Context c, ApiError e) {
        if (e == null) return c.getString(R.string.err_unknown);
        switch (e.code) {
            case ApiError.NETWORK:
                return c.getString(R.string.err_network);
            case "UNAUTHENTICATED":
            case "INVALID_TOKEN":
            case "TOKEN_EXPIRED":
                return c.getString(R.string.err_auth);
            case "NOT_A_MEMBER":
                return c.getString(R.string.err_not_member);
            case "ORGANIZER_ONLY":
                return c.getString(R.string.err_organizer_only);
            case "EVENT_NOT_FOUND":
                return c.getString(R.string.err_event_not_found);
            case "INVITE_NOT_FOUND":
                return c.getString(R.string.err_invite_not_found);
            case "EVENT_ARCHIVED":
                return c.getString(R.string.err_event_archived);
            case "EVENT_NOT_ONGOING":
                return c.getString(R.string.err_event_not_ongoing);
            case "FREETIME_NOT_ACTIVE":
                return c.getString(R.string.err_freetime_not_active);
            case "ORGANIZER_CANNOT_LEAVE":
                return c.getString(R.string.err_organizer_cannot_leave);
            case "INVALID_DATE_RANGE":
            case "INVALID_DATE":
            case "INVALID_END_DATE":
                return c.getString(R.string.err_invalid_date);
            case "EVENT_ALREADY_ENDED":
                return c.getString(R.string.err_event_already_ended);
            case "EVENT_TOO_LONG":
                return c.getString(R.string.err_event_too_long);
            case "ITEM_HAS_NO_LOCATION":
                return c.getString(R.string.err_item_no_location);
            case "USERNAME_TAKEN":
                return c.getString(R.string.err_username_taken);
            case "USERNAME_INVALID":
                return c.getString(R.string.err_username_invalid);
            case "RATE_LIMITED":
            case "AI_RATE_LIMITED":
                return c.getString(R.string.err_rate_limited);
            case "PLACES_UNAVAILABLE":
            case "WEATHER_UNAVAILABLE":
            case "GEOCODE_UNAVAILABLE":
            case "AI_UNAVAILABLE":
            case "AI_BAD_RESPONSE":
            case "AUDIO_UNAVAILABLE":
                return c.getString(R.string.err_service_busy);
            case "FIREBASE_NOT_CONFIGURED":
            case "AI_NOT_CONFIGURED":
            case "UPLOADS_NOT_CONFIGURED":
            case "LIVE_VOICE_NOT_CONFIGURED":
            case "LIVE_VOICE_DISABLED":
                return c.getString(R.string.err_feature_off);
            case "SOS_NOT_FOUND":
                return c.getString(R.string.err_sos_not_found);
            default:
                return c.getString(R.string.err_unknown);
        }
    }
}
