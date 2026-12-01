package com.jejakkelana.app.ui.settings;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.jejakkelana.app.BuildConfig;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.Prefs;
import com.jejakkelana.app.data.model.PublicUser;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.ApiError;
import com.jejakkelana.app.data.remote.CloudinaryUploader;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.data.repository.Fs;
import com.jejakkelana.app.data.repository.UserDirectory;
import com.jejakkelana.app.databinding.ActivitySettingsBinding;
import com.jejakkelana.app.service.LocationShareService;
import com.jejakkelana.app.service.TrackingService;
import com.jejakkelana.app.ui.auth.AuthActivity;
import com.jejakkelana.app.ui.common.Avatars;
import com.jejakkelana.app.ui.common.PageHeader;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.util.Files;
import com.jejakkelana.app.util.LocaleUtil;

import java.io.File;

/** F1: Profil & Pengaturan (nama, username, foto, nomor HP, bahasa, shake-SOS, logout). */
public class SettingsActivity extends AppCompatActivity {

    private ActivitySettingsBinding b;
    private Dto.UserProfile profile;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickPhoto =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri == null) return;
                File f = Files.compressImage(this, uri, 512);
                if (f == null) {
                    Ui.toast(this, R.string.err_upload);
                    return;
                }
                Ui.toast(this, R.string.settings_uploading_photo);
                CloudinaryUploader.upload(CloudinaryUploader.KIND_AVATAR, null, f, "image/jpeg", new CloudinaryUploader.Listener() {
                    @Override
                    public void onUploaded(String url, double d) {
                        saveProfile(url);
                    }

                    @Override
                    public void onFailed(ApiError error) {
                        Ui.error(SettingsActivity.this, error);
                    }
                });
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        PageHeader.bind(this, b.header, getString(R.string.settings_title), null);
        Ui.padBottomForNavBar(b.content);

        b.version.setText(getString(R.string.settings_version, getString(R.string.app_name), BuildConfig.VERSION_NAME));
        b.avatarButton.setOnClickListener(v -> pickPhoto.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build()));
        b.saveProfile.setOnClickListener(v -> saveProfile(null));

        String lang = LocaleUtil.choice();
        b.languageGroup.check(LocaleUtil.EN.equals(lang) ? R.id.langEn : LocaleUtil.ID.equals(lang) ? R.id.langId : R.id.langSystem);
        b.languageGroup.setOnCheckedChangeListener((g, id) -> {
            String choice = id == R.id.langEn ? LocaleUtil.EN : id == R.id.langId ? LocaleUtil.ID : LocaleUtil.SYSTEM;
            if (choice.equals(LocaleUtil.choice())) return;
            if (profile != null) {
                Api.call(ApiClient.get().updateMe(new Dto.UserProfileIn(profile.name, null, null, null, choice)), null, null);
            }
            LocaleUtil.apply(choice); // activity dibuat ulang dengan bahasa baru
        });

        b.shakeSwitch.setChecked(Prefs.shakeSos(this));
        b.shakeSwitch.setOnCheckedChangeListener((v, on) -> {
            Prefs.setShakeSos(this, on);
            LocationShareService.sync(this);
        });
        b.logout.setOnClickListener(v -> confirmLogout());
        load();
    }

    private void load() {
        Api.call(ApiClient.get().me(), p -> {
            profile = p;
            bind();
        }, err -> Ui.error(this, err));
    }

    private void bind() {
        if (profile == null) return;
        PublicUser u = new PublicUser();
        u.uid = profile.uid;
        u.name = profile.name;
        u.username = profile.username;
        u.photoUrl = profile.photoUrl;
        UserDirectory.put(u);
        Avatars.bind(b.avatarLetter, b.avatarPhoto, profile.uid, u);
        b.profileName.setText(profile.name);
        String handle = profile.username == null ? "" : "@" + profile.username;
        b.profileUsername.setText(TextUtils.isEmpty(profile.email) ? handle : getString(R.string.fmt_dot_join, handle, profile.email));
        b.name.setText(profile.name);
        b.username.setText(profile.username);
        b.phone.setText(profile.phone);
    }

    private String text(android.widget.EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }

    private void saveProfile(String newPhotoUrl) {
        String name = text(b.name), username = text(b.username).toLowerCase(), phone = text(b.phone);
        b.nameLayout.setError(null);
        b.usernameLayout.setError(null);
        if (name.isEmpty()) {
            b.nameLayout.setError(getString(R.string.auth_error_name));
            return;
        }
        if (!username.matches("^[a-z0-9_.]{3,20}$")) {
            b.usernameLayout.setError(getString(R.string.err_username_invalid));
            return;
        }
        b.saveProfile.setEnabled(false);
        Dto.UserProfileIn body = new Dto.UserProfileIn(name, username, newPhotoUrl, phone, null);
        Api.call(ApiClient.get().updateMe(body), p -> {
            b.saveProfile.setEnabled(true);
            profile = p;
            bind();
            Ui.toast(this, R.string.settings_saved);
        }, err -> {
            b.saveProfile.setEnabled(true);
            if (err.is("USERNAME_TAKEN")) b.usernameLayout.setError(getString(R.string.err_username_taken));
            else Ui.error(this, err);
        });
    }

    private void confirmLogout() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_logout)
                .setMessage(R.string.settings_logout_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.settings_logout, (d, w) -> logout())
                .show();
    }

    private void logout() {
        for (String e : Prefs.sharingEvents(this)) LocationShareService.setSharing(this, e, false);
        TrackingService.stop(this);
        Prefs.clearAll(this);
        UserDirectory.clear();
        FirebaseAuth.getInstance().signOut();
        startActivity(new Intent(this, AuthActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }

    @SuppressWarnings("unused")
    private String uid() {
        return Fs.uid();
    }
}
