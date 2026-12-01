package com.jejakkelana.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.ui.auth.AuthActivity;
import com.jejakkelana.app.ui.home.HomeActivity;

/**
 * Router + splash: belum login → AuthActivity, sudah login → Home.
 * Deep link undangan jejakkelana://join/{code} disimpan dulu, lalu dibuka di Home setelah login (PRD §5.1).
 */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Uri data = getIntent().getData();
        if (data != null && "join".equals(data.getHost()) && data.getLastPathSegment() != null) {
            Prefs.setPendingJoinCode(this, data.getLastPathSegment());
        }
        Intent next = FirebaseAuth.getInstance().getCurrentUser() == null
                ? new Intent(this, AuthActivity.class)
                : new Intent(this, HomeActivity.class);
        startActivity(next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }
}
