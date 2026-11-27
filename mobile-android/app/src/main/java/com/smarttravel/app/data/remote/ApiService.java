package com.smarttravel.app.data.remote;

import java.util.Map;

import retrofit2.Call;
import retrofit2.http.GET;

/**
 * Endpoint FastAPI (lihat api/app/routers dan docs/PRD.md §11).
 * Tambahkan endpoint di sini sesuai fitur yang dikerjakan. Request/response model taruh di data/remote/dto.
 */
public interface ApiService {

    @GET("health")
    Call<Map<String, String>> health();
}
