package com.jejakkelana.app.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Patterns;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.jejakkelana.app.R;
import com.jejakkelana.app.data.remote.Api;
import com.jejakkelana.app.data.remote.ApiClient;
import com.jejakkelana.app.data.remote.ApiError;
import com.jejakkelana.app.data.remote.dto.Dto;
import com.jejakkelana.app.databinding.ActivityAuthBinding;
import com.jejakkelana.app.ui.common.Ui;
import com.jejakkelana.app.ui.home.HomeActivity;
import com.jejakkelana.app.util.LocaleUtil;

/**
 * F1: Sign In / Register (Figma "Login Register") + langkah "Lengkapi profil" untuk akun yang
 * belum punya username (mis. register terputus). Username unik dicek ke API sebelum akun dibuat.
 */
public class AuthActivity extends AppCompatActivity {

    public static final String EXTRA_COMPLETE_PROFILE = "complete_profile";

    private enum Mode { SIGN_IN, REGISTER, COMPLETE }

    private ActivityAuthBinding b;
    private Mode mode = Mode.SIGN_IN;
    private final FirebaseAuth auth = FirebaseAuth.getInstance();

    public static Intent intent(Context c, boolean completeProfile) {
        return new Intent(c, AuthActivity.class).putExtra(EXTRA_COMPLETE_PROFILE, completeProfile);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        b = ActivityAuthBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Ui.padBottomForNavBar(b.card);

        b.tabSignIn.setOnClickListener(v -> setMode(Mode.SIGN_IN));
        b.tabRegister.setOnClickListener(v -> setMode(Mode.REGISTER));
        b.submit.setOnClickListener(v -> submit());
        b.forgot.setOnClickListener(v -> forgotPassword());
        b.signOut.setOnClickListener(v -> {
            auth.signOut();
            setMode(Mode.SIGN_IN);
        });
        boolean complete = getIntent().getBooleanExtra(EXTRA_COMPLETE_PROFILE, false) && auth.getCurrentUser() != null;
        setMode(complete ? Mode.COMPLETE : Mode.SIGN_IN);
        if (complete && auth.getCurrentUser().getDisplayName() != null) {
            b.name.setText(auth.getCurrentUser().getDisplayName());
        }
    }

    private void setMode(Mode m) {
        mode = m;
        boolean signIn = m == Mode.SIGN_IN, register = m == Mode.REGISTER, complete = m == Mode.COMPLETE;
        Ui.show(b.segment, !complete);
        Ui.show(b.completeTitle, complete);
        Ui.show(b.completeSubtitle, complete);
        Ui.show(b.usernameLayout, register || complete);
        Ui.show(b.nameLayout, register || complete);
        Ui.show(b.emailLayout, !complete);
        Ui.show(b.passwordLayout, !complete);
        Ui.show(b.confirmLayout, register);
        Ui.show(b.forgot, signIn);
        Ui.show(b.terms, register);
        Ui.show(b.signOut, complete);
        ((android.widget.LinearLayout.LayoutParams) b.emailLayout.getLayoutParams()).topMargin = Ui.dp(this, signIn ? 32 : 10);
        b.submit.setText(signIn ? R.string.auth_sign_in : complete ? R.string.auth_save_continue : R.string.auth_register);

        b.tabSignIn.setBackgroundResource(signIn ? R.drawable.bg_segment_selected : 0);
        b.tabRegister.setBackgroundResource(register ? R.drawable.bg_segment_selected : 0);
        b.tabSignIn.setTextColor(ContextCompat.getColor(this, signIn ? R.color.white : R.color.jk_lime_text));
        b.tabRegister.setTextColor(ContextCompat.getColor(this, register ? R.color.white : R.color.jk_lime_text));
        clearErrors();
    }

    private void clearErrors() {
        for (TextInputLayout l : new TextInputLayout[]{b.usernameLayout, b.nameLayout, b.emailLayout, b.passwordLayout, b.confirmLayout}) {
            l.setError(null);
        }
    }

    private String text(EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }

    private void loading(boolean on) {
        b.progress.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        b.submit.setEnabled(!on);
    }

    private void submit() {
        Ui.hideKeyboard(this);
        clearErrors();
        switch (mode) {
            case SIGN_IN:
                signIn();
                break;
            case REGISTER:
                register();
                break;
            default:
                saveProfile(text(b.name), normalizeUsername(text(b.username)));
        }
    }

    private void signIn() {
        String email = text(b.email), password = text(b.password);
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            b.emailLayout.setError(getString(R.string.auth_error_email));
            return;
        }
        if (password.isEmpty()) {
            b.passwordLayout.setError(getString(R.string.auth_error_password_empty));
            return;
        }
        loading(true);
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(r -> afterSignIn())
                .addOnFailureListener(e -> {
                    loading(false);
                    if (e instanceof FirebaseAuthInvalidUserException || e instanceof FirebaseAuthInvalidCredentialsException) {
                        b.passwordLayout.setError(getString(R.string.auth_error_wrong_credentials));
                    } else {
                        Ui.toast(this, R.string.err_network);
                    }
                });
    }

    /** Setelah login: akun lama yang belum punya username diarahkan ke "Lengkapi profil". */
    private void afterSignIn() {
        Api.call(ApiClient.get().me(), profile -> {
            loading(false);
            if (profile != null && profile.language != null) LocaleUtil.apply(profile.language);
            if (profile == null || TextUtils.isEmpty(profile.username)) {
                setMode(Mode.COMPLETE);
                if (profile != null && profile.name != null) b.name.setText(profile.name);
            } else {
                openHome();
            }
        }, err -> {
            loading(false);
            Ui.error(this, err);
        });
    }

    private static String normalizeUsername(String raw) {
        String u = raw.trim().toLowerCase();
        return u.startsWith("@") ? u.substring(1) : u;
    }

    private boolean validateProfile(String name, String username) {
        boolean ok = true;
        if (!username.matches("^[a-z0-9_.]{3,20}$")) {
            b.usernameLayout.setError(getString(R.string.err_username_invalid));
            ok = false;
        }
        if (name.isEmpty()) {
            b.nameLayout.setError(getString(R.string.auth_error_name));
            ok = false;
        }
        return ok;
    }

    private void register() {
        String username = normalizeUsername(text(b.username)), name = text(b.name);
        String email = text(b.email), password = text(b.password), confirm = text(b.confirm);
        boolean ok = validateProfile(name, username);
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            b.emailLayout.setError(getString(R.string.auth_error_email));
            ok = false;
        }
        if (password.length() < 6) {
            b.passwordLayout.setError(getString(R.string.auth_error_password_short));
            ok = false;
        } else if (!password.equals(confirm)) {
            b.confirmLayout.setError(getString(R.string.auth_error_password_mismatch));
            ok = false;
        }
        if (!ok) return;

        loading(true);
        Api.call(ApiClient.get().usernameAvailable(username), check -> {
            if (check == null || !check.available) {
                loading(false);
                b.usernameLayout.setError(getString(check != null && !check.valid
                        ? R.string.err_username_invalid : R.string.err_username_taken));
                return;
            }
            auth.createUserWithEmailAndPassword(email, password)
                    .addOnSuccessListener(r -> {
                        FirebaseUser u = r.getUser();
                        if (u != null) {
                            u.updateProfile(new UserProfileChangeRequest.Builder().setDisplayName(name).build());
                        }
                        saveProfile(name, username);
                    })
                    .addOnFailureListener(e -> {
                        loading(false);
                        if (e instanceof FirebaseAuthUserCollisionException) {
                            b.emailLayout.setError(getString(R.string.auth_error_email_used));
                        } else if (e instanceof FirebaseAuthWeakPasswordException) {
                            b.passwordLayout.setError(getString(R.string.auth_error_password_short));
                        } else if (e instanceof FirebaseAuthInvalidCredentialsException) {
                            b.emailLayout.setError(getString(R.string.auth_error_email));
                        } else {
                            Ui.toast(this, R.string.err_network);
                        }
                    });
        }, err -> {
            loading(false);
            Ui.error(this, err);
        });
    }

    private void saveProfile(String name, String username) {
        if (!validateProfile(name, username)) return;
        loading(true);
        Dto.UserProfileIn body = new Dto.UserProfileIn(name, username, null, null, LocaleUtil.choice());
        Api.call(ApiClient.get().updateMe(body), p -> {
            loading(false);
            openHome();
        }, err -> {
            loading(false);
            if (err.is("USERNAME_TAKEN") || err.is("USERNAME_INVALID")) {
                // akun sudah terbuat: lanjut di mode "Lengkapi profil" untuk memilih username lain
                setMode(Mode.COMPLETE);
                b.name.setText(name);
                b.username.setText(username);
                b.usernameLayout.setError(getString(err.is("USERNAME_TAKEN") ? R.string.err_username_taken : R.string.err_username_invalid));
            } else {
                Ui.error(this, err);
                if (mode == Mode.REGISTER) setMode(Mode.COMPLETE);
            }
        });
    }

    private void forgotPassword() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_input, null);
        TextInputLayout layout = view.findViewById(R.id.inputLayout);
        EditText input = view.findViewById(R.id.input);
        layout.setHint(getString(R.string.auth_email));
        input.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS | android.text.InputType.TYPE_CLASS_TEXT);
        input.setText(text(b.email));
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.auth_forgot_title)
                .setMessage(R.string.auth_forgot_message)
                .setView(view)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.auth_forgot_send, (d, w) -> {
                    String email = text(input);
                    if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                        Ui.toast(this, R.string.auth_error_email);
                        return;
                    }
                    auth.sendPasswordResetEmail(email)
                            .addOnSuccessListener(v -> Ui.toast(this, R.string.auth_forgot_sent))
                            .addOnFailureListener(e -> Ui.toast(this, R.string.auth_forgot_sent));
                })
                .show();
    }

    private void openHome() {
        startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }

    @SuppressWarnings("unused")
    private void showApiError(ApiError e) {
        Ui.error(this, e);
    }
}
