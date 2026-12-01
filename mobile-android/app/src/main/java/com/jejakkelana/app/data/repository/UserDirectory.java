package com.jejakkelana.app.data.repository;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.jejakkelana.app.data.model.PublicUser;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Cache nama & foto user (users/{uid}) untuk menampilkan pengirim pesan, anggota, dll.
 * `version` berubah setiap ada profil baru masuk, supaya adapter bisa refresh.
 */
public final class UserDirectory {

    private static final Map<String, PublicUser> CACHE = new HashMap<>();
    private static final Set<String> LOADING = new HashSet<>();
    private static final MutableLiveData<Integer> VERSION = new MutableLiveData<>(0);

    private UserDirectory() {
    }

    public static LiveData<Integer> version() {
        return VERSION;
    }

    @Nullable
    public static PublicUser get(String uid) {
        if (uid == null) return null;
        PublicUser u = CACHE.get(uid);
        if (u == null) load(uid);
        return u;
    }

    public static String name(String uid, String fallback) {
        PublicUser u = get(uid);
        return u != null && u.name != null && !u.name.isEmpty() ? u.name : fallback;
    }

    public static void put(PublicUser u) {
        if (u == null || u.uid == null) return;
        CACHE.put(u.uid, u);
        Integer v = VERSION.getValue();
        VERSION.setValue(v == null ? 1 : v + 1);
    }

    private static void load(String uid) {
        if (!LOADING.add(uid)) return;
        Fs.user(uid).get().addOnSuccessListener(snap -> {
            LOADING.remove(uid);
            PublicUser u = snap.exists() ? snap.toObject(PublicUser.class) : null;
            if (u == null) {
                u = new PublicUser();
                u.uid = uid;
            }
            put(u);
        }).addOnFailureListener(e -> LOADING.remove(uid));
    }

    public static void clear() {
        CACHE.clear();
    }
}
