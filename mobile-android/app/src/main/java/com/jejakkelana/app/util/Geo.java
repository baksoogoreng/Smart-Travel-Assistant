package com.jejakkelana.app.util;

import java.util.ArrayList;
import java.util.List;

/** Jarak, arah, polyline (precision 5, sama dengan backend/OSRM), dan poligon lingkaran. */
public final class Geo {

    private static final double R = 6_371_000;

    private Geo() {
    }

    public static double distanceM(double lat1, double lng1, double lat2, double lng2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = Math.toRadians(lat2 - lat1), dl = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * R * Math.asin(Math.sqrt(a));
    }

    /** Arah (0–360°, 0 = utara) dari titik 1 ke titik 2. */
    public static double bearing(double lat1, double lng1, double lat2, double lng2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dl = Math.toRadians(lng2 - lng1);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    /** Titik [lat, lng] di jarak & arah tertentu. */
    public static double[] offset(double lat, double lng, double distanceM, double bearingDeg) {
        double d = distanceM / R, b = Math.toRadians(bearingDeg);
        double p1 = Math.toRadians(lat), l1 = Math.toRadians(lng);
        double p2 = Math.asin(Math.sin(p1) * Math.cos(d) + Math.cos(p1) * Math.sin(d) * Math.cos(b));
        double l2 = l1 + Math.atan2(Math.sin(b) * Math.sin(d) * Math.cos(p1), Math.cos(d) - Math.sin(p1) * Math.sin(p2));
        return new double[]{Math.toDegrees(p2), Math.toDegrees(l2)};
    }

    /** Poligon lingkaran (untuk area eksplorasi) sebagai list [lat, lng]. */
    public static List<double[]> circle(double lat, double lng, double radiusM, int segments) {
        List<double[]> pts = new ArrayList<>();
        for (int i = 0; i <= segments; i++) {
            pts.add(offset(lat, lng, radiusM, 360.0 * i / segments));
        }
        return pts;
    }

    public static List<double[]> decodePolyline(String encoded) {
        List<double[]> out = new ArrayList<>();
        if (encoded == null) return out;
        int index = 0, lat = 0, lng = 0;
        while (index < encoded.length()) {
            int result = 0, shift = 0, b;
            do {
                b = encoded.charAt(index++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20 && index < encoded.length());
            lat += ((result & 1) != 0 ? ~(result >> 1) : (result >> 1));
            result = 0;
            shift = 0;
            do {
                if (index >= encoded.length()) break;
                b = encoded.charAt(index++) - 63;
                result |= (b & 0x1f) << shift;
                shift += 5;
            } while (b >= 0x20);
            lng += ((result & 1) != 0 ? ~(result >> 1) : (result >> 1));
            out.add(new double[]{lat / 1e5, lng / 1e5});
        }
        return out;
    }

    public static String encodePolyline(List<double[]> points) {
        StringBuilder sb = new StringBuilder();
        long prevLat = 0, prevLng = 0;
        for (double[] p : points) {
            long lat = Math.round(p[0] * 1e5), lng = Math.round(p[1] * 1e5);
            encodeValue(sb, lat - prevLat);
            encodeValue(sb, lng - prevLng);
            prevLat = lat;
            prevLng = lng;
        }
        return sb.toString();
    }

    private static void encodeValue(StringBuilder sb, long v) {
        v = v < 0 ? ~(v << 1) : (v << 1);
        while (v >= 0x20) {
            sb.append((char) ((0x20 | (v & 0x1f)) + 63));
            v >>= 5;
        }
        sb.append((char) (v + 63));
    }

    public static double pathLength(List<double[]> pts) {
        double d = 0;
        for (int i = 1; i < pts.size(); i++) {
            d += distanceM(pts.get(i - 1)[0], pts.get(i - 1)[1], pts.get(i)[0], pts.get(i)[1]);
        }
        return d;
    }
}
