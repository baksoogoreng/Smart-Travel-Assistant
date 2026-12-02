package com.jejakkelana.app.data.remote;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jejakkelana.app.data.remote.dto.Dto;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Upload foto/voice ke Cloudinary: minta signature ke API (POST /uploads/signature),
 * lalu kirim file langsung dari HP. API secret tetap di server.
 */
public final class CloudinaryUploader {

    public static final String KIND_PHOTO = "photo";
    public static final String KIND_VOICE = "voice";
    public static final String KIND_AVATAR = "avatar";
    public static final String KIND_FRAME = "frame";

    public interface Listener {
        void onUploaded(String secureUrl, double durationSec);

        void onFailed(ApiError error);
    }

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build();

    private CloudinaryUploader() {
    }

    public static void upload(String kind, String eventId, File file, String mime, Listener listener) {
        Api.call(ApiClient.get().uploadSignature(new Dto.UploadSignatureIn(kind, eventId)),
                sig -> send(sig, file, mime, listener),
                listener::onFailed);
    }

    private static void send(Dto.UploadSignature sig, File file, String mime, Listener listener) {
        Handler main = new Handler(Looper.getMainLooper());
        RequestBody body = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", file.getName(), RequestBody.create(file, MediaType.parse(mime)))
                .addFormDataPart("api_key", sig.apiKey)
                .addFormDataPart("timestamp", String.valueOf(sig.timestamp))
                .addFormDataPart("folder", sig.folder)
                .addFormDataPart("allowed_formats", sig.allowedFormats)
                .addFormDataPart("signature", sig.signature)
                .build();
        Request request = new Request.Builder().url(sig.uploadUrl).post(body).build();
        HTTP.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                main.post(() -> listener.onFailed(ApiError.network(e)));
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                String text = response.body() != null ? response.body().string() : "";
                if (!response.isSuccessful()) {
                    main.post(() -> listener.onFailed(new ApiError(response.code(), "UPLOAD_FAILED", text)));
                    return;
                }
                try {
                    JsonObject json = JsonParser.parseString(text).getAsJsonObject();
                    String url = json.get("secure_url").getAsString();
// Voice masuk resource type "video" di Cloudinary: volume dikeraskan 2x lewat URL
                    if (url.contains("/video/upload/")) {
                        url = url.replace("/upload/", "/upload/e_volume:400/");
                    }
                    String finalUrl = url;
                    double duration = json.has("duration") && !json.get("duration").isJsonNull()
                            ? json.get("duration").getAsDouble() : 0;
                    main.post(() -> listener.onUploaded(finalUrl, duration));
                } catch (Exception e) {
                    main.post(() -> listener.onFailed(new ApiError(response.code(), "UPLOAD_FAILED", text)));
                }
            }
        });
    }
}
