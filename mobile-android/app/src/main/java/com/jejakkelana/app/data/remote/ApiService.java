package com.jejakkelana.app.data.remote;

import com.jejakkelana.app.data.remote.dto.Dto;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;

/** Endpoint FastAPI. Kontrak lengkap: docs/API.md. */
public interface ApiService {

    @GET("health")
    Call<Dto.Health> health();

    // ---------- users ----------
    @GET("users/me")
    Call<Dto.UserProfile> me();

    @PUT("users/me")
    Call<Dto.UserProfile> updateMe(@Body Dto.UserProfileIn body);

    @GET("users/username-available")
    Call<Dto.UsernameCheck> usernameAvailable(@Query("username") String username);

    // ---------- events ----------
    @POST("events")
    Call<Dto.EventOut> createEvent(@Body Dto.CreateEventIn body);

    @POST("events/join")
    Call<Dto.JoinEventOut> joinEvent(@Body Dto.JoinEventIn body);

    @POST("events/{id}/extend")
    Call<Dto.EventOut> extendEvent(@Path("id") String eventId, @Body Dto.ExtendEventIn body);

    @PUT("events/{id}/dates")
    Call<Dto.ChangeDatesOut> changeDates(@Path("id") String eventId, @Body Dto.ChangeDatesIn body);

    @PUT("events/{id}/members/{uid}/role")
    Call<Dto.EventOut> setMemberRole(@Path("id") String eventId, @Path("uid") String uid, @Body Dto.MemberRoleIn body);

    @PUT("events/{id}/nav-organizer")
    Call<Dto.EventOut> setNavOrganizer(@Path("id") String eventId, @Body Dto.NavOrganizerIn body);

    @POST("events/{id}/end")
    Call<Dto.EventOut> endEvent(@Path("id") String eventId);

    @DELETE("events/{id}")
    Call<Void> deleteEvent(@Path("id") String eventId);

    @DELETE("events/{id}/members/{uid}")
    Call<Void> removeMember(@Path("id") String eventId, @Path("uid") String memberId);

    @POST("events/{id}/freetime")
    Call<Dto.FreeTimeOut> startFreeTime(@Path("id") String eventId, @Body Dto.StartFreeTimeIn body);

    @POST("events/{id}/frames")
    Call<Dto.FrameOut> addFrame(@Path("id") String eventId, @Body Dto.FrameIn body);

    @DELETE("events/{id}/frames/{fid}")
    Call<Void> deleteFrame(@Path("id") String eventId, @Path("fid") String frameId);

    @PUT("events/{id}/freetime/{sid}/meeting")
    Call<Dto.FreeTimeOut> updateMeetingInfo(@Path("id") String eventId, @Path("sid") String sessionId,
                                            @Body Dto.MeetingInfoIn body);

    @POST("events/{id}/freetime/{sid}/end")
    Call<Dto.FreeTimeOut> endFreeTime(@Path("id") String eventId, @Path("sid") String sessionId);

    @POST("events/{id}/freetime/{sid}/remind")
    Call<Dto.RemindOut> remindFreeTime(@Path("id") String eventId, @Path("sid") String sessionId);

    @GET("events/{id}/leaderboard")
    Call<Dto.Leaderboard> leaderboard(@Path("id") String eventId, @Query("date") String date);

    @GET("events/{id}/recap")
    Call<Dto.Recap> recap(@Path("id") String eventId, @Query("lang") String lang);

    // ---------- sos & notify ----------
    @POST("sos")
    Call<Dto.SosOut> sos(@Body Dto.SosIn body);

    @POST("events/{id}/sos/{alertId}/resolve")
    Call<Dto.SosAlertOut> resolveSos(@Path("id") String eventId, @Path("alertId") String alertId);

    @POST("notify/message")
    Call<Dto.NotifyOut> notifyMessage(@Body Dto.NotifyMessageIn body);

    @POST("notify/itinerary")
    Call<Dto.NotifyOut> notifyItinerary(@Body Dto.NotifyItineraryIn body);

    // ---------- places, cuaca, rute, lokasi ----------
    @GET("places/nearby")
    Call<List<Dto.Place>> nearbyPlaces(@Query("lat") double lat, @Query("lng") double lng,
                                       @Query("radius") int radius, @Query("category") String category,
                                       @Query("lang") String lang, @Query("limit") int limit,
                                       @Query("sort") String sort);

    @GET("places/gallery")
    Call<List<Dto.GalleryPhoto>> gallery(@Query("lat") double lat, @Query("lng") double lng,
                                         @Query("radius") int radius, @Query("limit") int limit);

    @GET("weather")
    Call<Dto.Weather> weather(@Query("lat") double lat, @Query("lng") double lng);

    @GET("route")
    Call<Dto.Route> route(@Query("fromLat") double fromLat, @Query("fromLng") double fromLng,
                          @Query("toLat") double toLat, @Query("toLng") double toLng);

    @GET("geocode/search")
    Call<List<Dto.GeocodeResult>> geocodeSearch(@Query("q") String query, @Query("lang") String lang,
                                                @Query("limit") int limit);

    @GET("geocode/reverse")
    Call<Dto.ReverseGeocode> geocodeReverse(@Query("lat") double lat, @Query("lng") double lng,
                                           @Query("lang") String lang);

    // ---------- AI ----------
    @POST("ai/recommend")
    Call<Dto.RecommendOut> recommend(@Body Dto.RecommendIn body);

    @POST("ai/place-insight")
    Call<Dto.PlaceInsight> placeInsight(@Body Dto.PlaceInsightIn body);

    @POST("ai/transcribe")
    Call<Dto.TranscribeOut> transcribe(@Body Dto.TranscribeIn body);

    // ---------- voice & upload ----------
    @POST("voice/token")
    Call<Dto.VoiceToken> voiceToken(@Body Dto.VoiceTokenIn body);

    @POST("uploads/signature")
    Call<Dto.UploadSignature> uploadSignature(@Body Dto.UploadSignatureIn body);
}
