package com.jejakkelana.app.data.remote.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Semua request/response FastAPI (docs/API.md). Nama field = nama JSON (camelCase).
 * Waktu dikirim sebagai String ISO 8601; parse dengan util.Fmt.parseInstant().
 */
public final class Dto {

    private Dto() {
    }

    // ---------- umum ----------

    public static class Health {
        public String status;
        public String version;
        public Map<String, Boolean> integrations;
    }

    public static class ErrorBody {
        public Object detail;
    }

    // ---------- users ----------

    public static class UserProfileIn {
        public String name;
        public String username;
        public String photoUrl;
        public String phone;
        public String language;

        public UserProfileIn(String name, String username, String photoUrl, String phone, String language) {
            this.name = name;
            this.username = username;
            this.photoUrl = photoUrl;
            this.phone = phone;
            this.language = language;
        }
    }

    public static class UserProfile {
        public String uid;
        public String name;
        public String username;
        public String photoUrl;
        public String phone;
        public String language;
        public String email;
    }

    public static class UsernameCheck {
        public String username;
        public boolean valid;
        public boolean available;
    }

    // ---------- events ----------

    public static class EventOut {
        public String id;
        public String name;
        public String destination;
        public String timezone;
        public String startAt;
        public String endAt;
        public String inviteCode;
        public String organizerId;
        public String navOrganizerId;
        public boolean endedEarly;
        public String status;
        public String role;
    }

    public static class CreateEventIn {
        public String name;
        public String destination;
        public String timezone;
        public String startDate;
        public String endDate;

        public CreateEventIn(String name, String destination, String timezone, String startDate, String endDate) {
            this.name = name;
            this.destination = destination;
            this.timezone = timezone;
            this.startDate = startDate;
            this.endDate = endDate;
        }
    }

    public static class JoinEventIn {
        public String code;

        public JoinEventIn(String code) {
            this.code = code;
        }
    }

    public static class JoinEventOut {
        public EventOut event;
        public boolean alreadyMember;
    }

    public static class ExtendEventIn {
        public String endDate;

        public ExtendEventIn(String endDate) {
            this.endDate = endDate;
        }
    }

    public static class ChangeDatesIn {
        public String startDate;
        public String endDate;

        public ChangeDatesIn(String startDate, String endDate) {
            this.startDate = startDate;
            this.endDate = endDate;
        }
    }

    public static class ChangeDatesOut extends EventOut {
        public int outOfRangeItems;
    }

    public static class MemberRoleIn {
        public String role;

        public MemberRoleIn(String role) {
            this.role = role;
        }
    }

    /** uid null = navigasi kembali ke organizer utama (Gson tidak mengirim null, server menganggap null). */
    public static class NavOrganizerIn {
        public String uid;

        public NavOrganizerIn(String uid) {
            this.uid = uid;
        }
    }

    // ---------- free time ----------

    public static class MeetingPointIn {
        public String name;
        public double lat;
        public double lng;

        public MeetingPointIn(String name, double lat, double lng) {
            this.name = name;
            this.lat = lat;
            this.lng = lng;
        }
    }

    public static class StartFreeTimeIn {
        public int durationMinutes;
        public String itineraryItemId;
        public MeetingPointIn meetingPoint;
        public Integer radiusM;
        public String meetingPhotoUrl;
        public String meetingNote;
    }

    public static class FrameIn {
        public String name;
        public String imageUrl;

        public FrameIn(String name, String imageUrl) {
            this.name = name;
            this.imageUrl = imageUrl;
        }
    }

    public static class FrameOut {
        public String id;
        public String name;
        public String imageUrl;
    }

    /** Foto & catatan titik kumpul (null = hapus). */
    public static class MeetingInfoIn {
        public String photoUrl;
        public String note;

        public MeetingInfoIn(String photoUrl, String note) {
            this.photoUrl = photoUrl;
            this.note = note;
        }
    }

    public static class FreeTimeOut {
        public String id;
        public String eventId;
        public String startAt;
        public String endAt;
        public String meetingName;
        public double meetingLat;
        public double meetingLng;
        public Integer radiusM;
        public String meetingPhotoUrl;
        public String meetingNote;
        public boolean active;
        public Integer returnedCount;
        public Integer memberCount;
    }

    public static class RemindOut {
        public boolean pushed;
        public int notReturnedCount;
        public int memberCount;
    }

    // ---------- sos & notify ----------

    public static class SosIn {
        public double lat;
        public double lng;
        public Double accuracyM;
        public Integer batteryPct;
        public String eventId;
    }

    public static class SosAlertRef {
        public String eventId;
        public String alertId;
        public String messageId;
    }

    public static class SosOut {
        public List<String> sentTo = new ArrayList<>();
        public List<SosAlertRef> alerts = new ArrayList<>();
    }

    public static class SosAlertOut {
        public String id;
        public String eventId;
        public String uid;
        public String name;
        public String status;
        public String resolvedBy;
    }

    public static class NotifyMessageIn {
        public String eventId;
        public String messageId;

        public NotifyMessageIn(String eventId, String messageId) {
            this.eventId = eventId;
            this.messageId = messageId;
        }
    }

    public static class NotifyItineraryIn {
        public String eventId;
        public String itemId;
        public String change;
        public String title;
        public String startTime;

        public NotifyItineraryIn(String eventId, String itemId, String change, String title, String startTime) {
            this.eventId = eventId;
            this.itemId = itemId;
            this.change = change;
            this.title = title;
            this.startTime = startTime;
        }
    }

    public static class NotifyOut {
        public boolean pushed;
        public String messageId;
    }

    // ---------- places / weather / route / geocode ----------

    public static class Place {
        public String id;
        public String name;
        public String originalName;
        public String category;
        public double lat;
        public double lng;
        public int distanceM;
        public String cuisine;
        public String openingHours;
        public String website;
        public String photoUrl;
        public String source;
    }

    public static class GalleryPhoto {
        public String title;
        public String imageUrl;
        public String sourceUrl;
        public String author;
        public String license;
    }

    public static class WeatherCurrent {
        public Double temperatureC;
        public Double apparentTemperatureC;
        public String condition;
        public boolean isDay;
    }

    public static class WeatherHour {
        public String time;
        public Double temperatureC;
        public Double precipitationProbability;
        public String condition;
    }

    public static class Weather {
        public String timezone;
        public WeatherCurrent current;
        public List<WeatherHour> hourly = new ArrayList<>();
        public String recommendation;
    }

    public static class Route {
        public int distanceM;
        public int durationS;
        public String polyline;
        public boolean approximate;
    }

    public static class GeocodeResult {
        public String name;
        public String displayName;
        public double lat;
        public double lng;
        public String category;
        public String type;
    }

    public static class Emergency {
        public String countryCode;
        public String police;
        public String ambulance;
        public String fire;
        public String general;
        public boolean known;
    }

    public static class ReverseGeocode {
        public String city;
        public String region;
        public String country;
        public String countryCode;
        public String flag;
        public String displayName;
        public String road;
        public String suburb;
        public Emergency emergency;
    }

    // ---------- AI ----------

    public static class RecommendIn {
        public String eventId;
        public double lat;
        public double lng;
        public String query;
        public Integer minutesAvailable;
        public List<String> preferences = new ArrayList<>();
        public String lang;
    }

    public static class Recommendation {
        public String placeId;
        public String name;
        public String category;
        public double lat;
        public double lng;
        public int distanceM;
        public String reason;
        public int estMinutes;
        public boolean indoor;
        public String photoUrl;
    }

    public static class RecommendOut {
        public String summary;
        public int minutesAvailable;
        public String weatherCondition;
        public List<Recommendation> recommendations = new ArrayList<>();
    }

    public static class PlaceInsightIn {
        public String name;
        public double lat;
        public double lng;
        public String category;
        public String lang;

        public PlaceInsightIn(String name, double lat, double lng, String category, String lang) {
            this.name = name;
            this.lat = lat;
            this.lng = lng;
            this.category = category;
            this.lang = lang;
        }
    }

    public static class PhotoSpot {
        public String name;
        public String tip;
    }

    public static class PlaceInsight {
        public String summary;
        public String history;
        public List<String> funFacts = new ArrayList<>();
        public List<String> mustTry = new ArrayList<>();
        public List<String> mustBuy = new ArrayList<>();
        public List<String> tips = new ArrayList<>();
        public List<PhotoSpot> photoSpots = new ArrayList<>();
        public Integer idealMinutes;
        public String bestTime;
        public String confidence;
    }

    public static class TranscribeIn {
        public String eventId;
        public String messageId;

        public TranscribeIn(String eventId, String messageId) {
            this.eventId = eventId;
            this.messageId = messageId;
        }
    }

    public static class TranscribeOut {
        public String messageId;
        public String transcript;
        public String language;
    }

    // ---------- leaderboard & recap ----------

    public static class LeaderboardEntry {
        public String uid;
        public String name;
        public int steps;
        public int distanceM;
        public int rank;
    }

    public static class Leaderboard {
        public String date;
        public List<LeaderboardEntry> entries = new ArrayList<>();
        public LeaderboardEntry me;
    }

    public static class RecapStats {
        public int days;
        public int memberCount;
        public long totalSteps;
        public long totalDistanceM;
        public int photoCount;
        public int messageCount;
        public int voiceMessageCount;
        public int freeTimeSessionCount;
        public Double checkinOnTimeRate;
    }

    public static class RecapMember {
        public long steps;
        public long distanceM;
        public List<Integer> milestones = new ArrayList<>();
    }

    public static class RecapPoint {
        public String title;
        public double lat;
        public double lng;
        public String startTime;
    }

    public static class RecapPhoto {
        public String photoId;
        public String imageUrl;
        public String caption;
        public Integer milestone;
    }

    public static class Recap {
        public String eventId;
        public String generatedAt;
        public RecapStats stats;
        public RecapMember me;
        public List<RecapPoint> itineraryPath = new ArrayList<>();
        public List<RecapPhoto> highlights = new ArrayList<>();
        public String story;
    }

    // ---------- voice & uploads ----------

    public static class VoiceTokenIn {
        public String eventId;

        public VoiceTokenIn(String eventId) {
            this.eventId = eventId;
        }
    }

    public static class VoiceToken {
        public String appId;
        public String channel;
        public int uid;
        public String token;
        public String expiresAt;
    }

    public static class UploadSignatureIn {
        public String kind;
        public String eventId;

        public UploadSignatureIn(String kind, String eventId) {
            this.kind = kind;
            this.eventId = eventId;
        }
    }

    public static class UploadSignature {
        public String uploadUrl;
        public String cloudName;
        public String apiKey;
        public String resourceType;
        public long timestamp;
        public String folder;
        public String allowedFormats;
        public String signature;
    }
}
