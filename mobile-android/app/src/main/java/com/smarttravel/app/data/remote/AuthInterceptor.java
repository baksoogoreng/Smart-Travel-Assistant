package com.smarttravel.app.data.remote;

import androidx.annotation.NonNull;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GetTokenResult;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Menambahkan header "Authorization: Bearer <Firebase ID token>" ke setiap request API.
 * Berjalan di thread OkHttp (bukan main thread), jadi aman memakai Tasks.await().
 */
public class AuthInterceptor implements Interceptor {

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request request = chain.request();
        String token = currentIdToken();
        if (token != null) {
            request = request.newBuilder()
                    .header("Authorization", "Bearer " + token)
                    .build();
        }
        return chain.proceed(request);
    }

    private static String currentIdToken() {
        try {
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user == null) return null;
            GetTokenResult result = Tasks.await(user.getIdToken(false), 10, TimeUnit.SECONDS);
            return result.getToken();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            // Firebase belum dikonfigurasi / token gagal: request tetap jalan, server membalas 401
            return null;
        }
    }
}
