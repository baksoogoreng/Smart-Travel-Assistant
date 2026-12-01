package com.jejakkelana.app.data.remote;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import retrofit2.Response;

/** Error dari API: {"detail": {"code", "message"}} (docs/API.md §2). */
public class ApiError {

    public static final String NETWORK = "NETWORK";
    public static final String UNKNOWN = "UNKNOWN";

    public final int httpStatus;
    @NonNull
    public final String code;
    @Nullable
    public final String message;

    public ApiError(int httpStatus, @NonNull String code, @Nullable String message) {
        this.httpStatus = httpStatus;
        this.code = code;
        this.message = message;
    }

    public boolean is(String other) {
        return code.equals(other);
    }

    public static ApiError network(Throwable t) {
        return new ApiError(0, NETWORK, t == null ? null : t.getMessage());
    }

    public static ApiError from(Response<?> response) {
        String code = UNKNOWN;
        String message = null;
        try {
            if (response.errorBody() != null) {
                JsonElement root = JsonParser.parseString(response.errorBody().string());
                if (root.isJsonObject()) {
                    JsonElement detail = root.getAsJsonObject().get("detail");
                    if (detail != null && detail.isJsonObject()) {
                        JsonObject d = detail.getAsJsonObject();
                        if (d.has("code")) code = d.get("code").getAsString();
                        if (d.has("message")) message = d.get("message").getAsString();
                    } else if (detail != null && detail.isJsonArray()) {
                        code = "VALIDATION_ERROR";
                        message = detail.toString();
                    }
                }
            }
        } catch (Exception ignored) {
            // body bukan JSON: biarkan UNKNOWN
        }
        return new ApiError(response.code(), code, message);
    }

    @NonNull
    @Override
    public String toString() {
        return httpStatus + " " + code + (message == null ? "" : " " + message);
    }
}
