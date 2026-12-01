package com.jejakkelana.app.ui.event.explore;

import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;

import com.jejakkelana.app.R;

/** Label & ikon kondisi cuaca dari Open-Meteo (WeatherOut.condition). */
public final class Weather {

    private Weather() {
    }

    @StringRes
    public static int label(String condition) {
        if (condition == null) return R.string.weather_unknown;
        switch (condition) {
            case "clear":
                return R.string.weather_clear;
            case "partly_cloudy":
                return R.string.weather_partly_cloudy;
            case "cloudy":
                return R.string.weather_cloudy;
            case "fog":
                return R.string.weather_fog;
            case "drizzle":
                return R.string.weather_drizzle;
            case "rain":
                return R.string.weather_rain;
            case "snow":
                return R.string.weather_snow;
            case "thunderstorm":
                return R.string.weather_thunderstorm;
            default:
                return R.string.weather_unknown;
        }
    }

    @DrawableRes
    public static int icon(String condition) {
        if (condition == null) return R.drawable.ic_sun;
        switch (condition) {
            case "clear":
                return R.drawable.ic_sun;
            case "drizzle":
            case "rain":
            case "thunderstorm":
                return R.drawable.ic_rain;
            default:
                return R.drawable.ic_cloud;
        }
    }
}
