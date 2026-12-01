package com.jejakkelana.app.data.remote;

import androidx.annotation.NonNull;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Helper pemanggilan Retrofit. Callback berjalan di main thread.
 * Contoh: Api.call(ApiClient.get().weather(lat, lng), w -> show(w), err -> Ui.error(this, err));
 */
public final class Api {

    public interface Ok<T> {
        void onOk(T body);
    }

    public interface Fail {
        void onFail(ApiError error);
    }

    private Api() {
    }

    public static <T> Call<T> call(Call<T> call, Ok<T> ok, Fail fail) {
        call.enqueue(new Callback<T>() {
            @Override
            public void onResponse(@NonNull Call<T> c, @NonNull Response<T> response) {
                if (response.isSuccessful()) {
                    if (ok != null) ok.onOk(response.body());
                } else if (fail != null) {
                    fail.onFail(ApiError.from(response));
                }
            }

            @Override
            public void onFailure(@NonNull Call<T> c, @NonNull Throwable t) {
                if (c.isCanceled()) return;
                if (fail != null) fail.onFail(ApiError.network(t));
            }
        });
        return call;
    }
}
