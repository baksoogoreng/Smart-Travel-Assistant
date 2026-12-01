package com.jejakkelana.app.ui.event.explore;

import android.content.Intent;

import com.jejakkelana.app.data.remote.dto.Dto;

import java.io.Serializable;

/** Data tempat yang dikirim antar layar (dari Explore, rekomendasi AI, itinerary, chat). */
public class PlaceRef implements Serializable {
    public static final String EXTRA = "place";

    public String id;
    public String name;
    public String category;
    public double lat;
    public double lng;
    public String photoUrl;
    public String openingHours;
    public String website;
    public String reason;
    public int estMinutes;

    public static PlaceRef of(Dto.Place p) {
        PlaceRef r = new PlaceRef();
        r.id = p.id;
        r.name = p.name;
        r.category = p.category;
        r.lat = p.lat;
        r.lng = p.lng;
        r.photoUrl = p.photoUrl;
        r.openingHours = p.openingHours;
        r.website = p.website;
        return r;
    }

    public static PlaceRef of(Dto.Recommendation p) {
        PlaceRef r = new PlaceRef();
        r.id = p.placeId;
        r.name = p.name;
        r.category = p.category;
        r.lat = p.lat;
        r.lng = p.lng;
        r.photoUrl = p.photoUrl;
        r.reason = p.reason;
        r.estMinutes = p.estMinutes;
        return r;
    }

    public static PlaceRef of(String id, String name, String category, double lat, double lng, String photoUrl) {
        PlaceRef r = new PlaceRef();
        r.id = id;
        r.name = name;
        r.category = category;
        r.lat = lat;
        r.lng = lng;
        r.photoUrl = photoUrl;
        return r;
    }

    public static PlaceRef from(Intent i) {
        return (PlaceRef) i.getSerializableExtra(EXTRA);
    }
}
