package com.jejakkelana.app.ui.common;

import android.content.Context;
import android.graphics.PointF;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.gson.JsonObject;
import com.jejakkelana.app.R;
import com.jejakkelana.app.util.Geo;

import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.FillLayer;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.Property;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.FeatureCollection;
import org.maplibre.geojson.LineString;
import org.maplibre.geojson.Point;
import org.maplibre.geojson.Polygon;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Peta MapLibre + tiles OpenFreeMap (gratis, tanpa key). Semua marker digambar dengan
 * GeoJSON source + layer (lingkaran berwarna + huruf), tanpa bitmap marker.
 *
 * Source/layer yang tersedia: area (lingkaran free time), route (rute), track (jejak langkah),
 * points (marker umum: itinerary bernomor, tempat, meeting point), people (anggota), me (saya).
 */
public final class MapKit {

    public static final String STYLE_URL = "https://tiles.openfreemap.org/styles/liberty";
    private static final String[] FONT_BOLD = {"Noto Sans Bold"};

    public static final String SRC_AREA = "jk-area";
    public static final String SRC_ROUTE = "jk-route";
    public static final String SRC_TRACK = "jk-track";
    public static final String SRC_POINTS = "jk-points";
    public static final String SRC_PEOPLE = "jk-people";
    public static final String SRC_ME = "jk-me";
    public static final String LAYER_POINTS = "jk-points-circle";
    public static final String LAYER_PEOPLE = "jk-people-circle";

    /** Properti feature yang dipakai layer. */
    public static final String P_ID = "id";
    public static final String P_LABEL = "label";
    public static final String P_COLOR = "color";
    public static final String P_TITLE = "title";
    public static final String P_SIZE = "size";

    public interface Ready {
        void onReady(MapLibreMap map, Style style);
    }

    public interface FeatureClick {
        void onFeature(String layer, String id);
    }

    private MapKit() {
    }

    /** Siapkan peta: style, semua source/layer, gestur. */
    public static void load(MapView view, boolean interactive, Ready ready) {
        view.getMapAsync(map -> {
            map.getUiSettings().setAttributionEnabled(true);
            map.getUiSettings().setLogoEnabled(false);
            map.getUiSettings().setCompassEnabled(interactive);
            map.getUiSettings().setAllGesturesEnabled(interactive);
            map.setStyle(new Style.Builder().fromUri(STYLE_URL), style -> {
                addLayers(view.getContext(), style);
                ready.onReady(map, style);
            });
        });
    }

    private static void addLayers(Context c, Style style) {
        int primary = ContextCompat.getColor(c, R.color.jk_primary);
        int teal = ContextCompat.getColor(c, R.color.jk_teal);

        style.addSource(new GeoJsonSource(SRC_AREA));
        style.addLayer(new FillLayer("jk-area-fill", SRC_AREA).withProperties(
                PropertyFactory.fillColor(primary), PropertyFactory.fillOpacity(0.07f)));
        style.addLayer(new LineLayer("jk-area-line", SRC_AREA).withProperties(
                PropertyFactory.lineColor(primary), PropertyFactory.lineWidth(1.6f),
                PropertyFactory.lineDasharray(new Float[]{2f, 2f}), PropertyFactory.lineOpacity(0.7f)));

        style.addSource(new GeoJsonSource(SRC_TRACK));
        style.addLayer(new LineLayer("jk-track-line", SRC_TRACK).withProperties(
                PropertyFactory.lineColor(primary), PropertyFactory.lineWidth(4f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)));

        style.addSource(new GeoJsonSource(SRC_ROUTE));
        style.addLayer(new LineLayer("jk-route-line", SRC_ROUTE).withProperties(
                PropertyFactory.lineColor(primary), PropertyFactory.lineWidth(4f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineDasharray(new Float[]{1.5f, 1.2f})));

        style.addSource(new GeoJsonSource(SRC_POINTS));
        style.addLayer(new CircleLayer(LAYER_POINTS, SRC_POINTS).withProperties(
                PropertyFactory.circleRadius(Expression.coalesce(Expression.get(P_SIZE), Expression.literal(11f))),
                PropertyFactory.circleColor(Expression.toColor(Expression.get(P_COLOR))),
                PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(2.5f)));
        style.addLayer(new SymbolLayer("jk-points-label", SRC_POINTS).withProperties(
                PropertyFactory.textField(Expression.get(P_LABEL)), PropertyFactory.textFont(FONT_BOLD),
                PropertyFactory.textSize(11f), PropertyFactory.textColor("#FFFFFF"),
                PropertyFactory.textAllowOverlap(true), PropertyFactory.textIgnorePlacement(true)));
        style.addLayer(new SymbolLayer("jk-points-title", SRC_POINTS).withProperties(
                PropertyFactory.textField(Expression.get(P_TITLE)), PropertyFactory.textFont(FONT_BOLD),
                PropertyFactory.textSize(10.5f), PropertyFactory.textColor("#15334A"),
                PropertyFactory.textHaloColor("#FFFFFF"), PropertyFactory.textHaloWidth(1.6f),
                PropertyFactory.textOffset(new Float[]{0f, 1.7f}), PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                PropertyFactory.textOptional(true)));

        style.addSource(new GeoJsonSource(SRC_PEOPLE));
        style.addLayer(new CircleLayer(LAYER_PEOPLE, SRC_PEOPLE).withProperties(
                PropertyFactory.circleRadius(14f),
                PropertyFactory.circleColor(Expression.toColor(Expression.get(P_COLOR))),
                PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(3f)));
        style.addLayer(new SymbolLayer("jk-people-label", SRC_PEOPLE).withProperties(
                PropertyFactory.textField(Expression.get(P_LABEL)), PropertyFactory.textFont(FONT_BOLD),
                PropertyFactory.textSize(12f), PropertyFactory.textColor("#FFFFFF"),
                PropertyFactory.textAllowOverlap(true), PropertyFactory.textIgnorePlacement(true)));
        style.addLayer(new SymbolLayer("jk-people-title", SRC_PEOPLE).withProperties(
                PropertyFactory.textField(Expression.get(P_TITLE)), PropertyFactory.textFont(FONT_BOLD),
                PropertyFactory.textSize(10f), PropertyFactory.textColor("#15334A"),
                PropertyFactory.textHaloColor("#FFFFFF"), PropertyFactory.textHaloWidth(1.6f),
                PropertyFactory.textOffset(new Float[]{0f, 1.9f}), PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                PropertyFactory.textOptional(true)));

        style.addSource(new GeoJsonSource(SRC_ME));
        style.addLayer(new CircleLayer("jk-me-halo", SRC_ME).withProperties(
                PropertyFactory.circleRadius(16f), PropertyFactory.circleColor(primary), PropertyFactory.circleOpacity(0.18f)));
        style.addLayer(new CircleLayer("jk-me-dot", SRC_ME).withProperties(
                PropertyFactory.circleRadius(7f), PropertyFactory.circleColor(teal),
                PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(3f)));
    }

    // ---------- feature builder ----------

    public static Feature point(double lat, double lng, String id, @Nullable String label, String colorHex,
                                @Nullable String title, @Nullable Float size) {
        JsonObject p = new JsonObject();
        p.addProperty(P_ID, id);
        p.addProperty(P_LABEL, label == null ? "" : label);
        p.addProperty(P_COLOR, colorHex);
        p.addProperty(P_TITLE, title == null ? "" : title);
        if (size != null) p.addProperty(P_SIZE, size);
        return Feature.fromGeometry(Point.fromLngLat(lng, lat), p);
    }

    public static String hex(int color) {
        return String.format("#%06X", 0xFFFFFF & color);
    }

    public static void setFeatures(Style style, String source, List<Feature> features) {
        GeoJsonSource s = style.getSourceAs(source);
        if (s != null) s.setGeoJson(FeatureCollection.fromFeatures(features));
    }

    public static void clear(Style style, String source) {
        setFeatures(style, source, Collections.emptyList());
    }

    /** Garis dari list [lat, lng]. */
    public static void setLine(Style style, String source, List<double[]> pts) {
        if (pts == null || pts.size() < 2) {
            clear(style, source);
            return;
        }
        List<Point> points = new ArrayList<>();
        for (double[] p : pts) points.add(Point.fromLngLat(p[1], p[0]));
        setFeatures(style, source, Collections.singletonList(Feature.fromGeometry(LineString.fromLngLats(points))));
    }

    public static void setCircleArea(Style style, double lat, double lng, double radiusM) {
        List<Point> ring = new ArrayList<>();
        for (double[] p : Geo.circle(lat, lng, radiusM, 64)) ring.add(Point.fromLngLat(p[1], p[0]));
        List<List<Point>> rings = new ArrayList<>();
        rings.add(ring);
        setFeatures(style, SRC_AREA, Collections.singletonList(Feature.fromGeometry(Polygon.fromLngLats(rings))));
    }

    public static void setMe(Style style, @Nullable double[] latLng) {
        if (latLng == null) {
            clear(style, SRC_ME);
            return;
        }
        setFeatures(style, SRC_ME, Collections.singletonList(
                Feature.fromGeometry(Point.fromLngLat(latLng[1], latLng[0]))));
    }

    // ---------- kamera ----------

    public static void center(MapLibreMap map, double lat, double lng, double zoom, boolean animate) {
        if (animate) map.animateCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(lat, lng), zoom));
        else map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(lat, lng), zoom));
    }

    /** Sesuaikan kamera agar semua titik terlihat. */
    public static void fit(MapLibreMap map, List<double[]> pts, int paddingPx, boolean animate) {
        if (pts == null || pts.isEmpty()) return;
        if (pts.size() == 1) {
            center(map, pts.get(0)[0], pts.get(0)[1], 15, animate);
            return;
        }
        LatLngBounds.Builder bb = new LatLngBounds.Builder();
        for (double[] p : pts) bb.include(new LatLng(p[0], p[1]));
        LatLngBounds bounds;
        try {
            bounds = bb.build();
        } catch (Exception e) {
            center(map, pts.get(0)[0], pts.get(0)[1], 15, animate);
            return;
        }
        if (animate) map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, paddingPx));
        else map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, paddingPx));
    }

    /** Klik marker: cari feature di layer points/people di titik sentuh. */
    public static void onFeatureClick(MapLibreMap map, FeatureClick click) {
        map.addOnMapClickListener(latLng -> {
            PointF screen = map.getProjection().toScreenLocation(latLng);
            for (String layer : new String[]{LAYER_PEOPLE, LAYER_POINTS}) {
                List<Feature> hits = map.queryRenderedFeatures(screen, layer);
                if (!hits.isEmpty() && hits.get(0).hasProperty(P_ID)) {
                    click.onFeature(layer, hits.get(0).getStringProperty(P_ID));
                    return true;
                }
            }
            return false;
        });
    }
}
