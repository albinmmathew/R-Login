package com.rlogin.rlogin;

import android.content.res.Configuration;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.snackbar.Snackbar;

public class EditActivity extends AppCompatActivity {
    private Db db;
    private String displayName;
    private String previousUsername = "";
    private boolean hasExistingKey = false;
    private boolean isUnlocking = false;

    private View cardLockGate;
    private View cardForm;
    private TextView txtLockSubtitle;
    private TextView txtExistingHint;
    private Button btnUnlock;
    private EditText uBox;
    private EditText pBox;
    private Button sBtn;
    private Button dBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

        boolean isDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(!isDark);
        }

        setContentView(ThemeManager.isBrutalist(this) ? R.layout.activity_edit_brutalist : R.layout.activity_edit);

        String site = getIntent().getStringExtra("site");
        displayName = site != null ? site : "Service";

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("Setup " + displayName);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        TextView title = findViewById(R.id.title);
        if (title != null) {
            title.setText("Enter " + displayName + " Credentials");
        }

        cardLockGate = findViewById(R.id.card_lock_gate);
        cardForm = findViewById(R.id.card_form);
        txtLockSubtitle = findViewById(R.id.txt_lock_subtitle);
        txtExistingHint = findViewById(R.id.txt_existing_hint);
        btnUnlock = findViewById(R.id.btn_unlock);
        Button btnLockedBack = findViewById(R.id.btn_locked_back);

        uBox = findViewById(R.id.u_box);
        pBox = findViewById(R.id.p_box);
        ImageButton btnTogglePassword = findViewById(R.id.btn_toggle_password);
        sBtn = findViewById(R.id.s_btn);
        dBtn = findViewById(R.id.d_btn);

        if (btnTogglePassword != null) {
            final boolean[] isPasswordVisible = {false};
            btnTogglePassword.setOnClickListener(v -> {
                isPasswordVisible[0] = !isPasswordVisible[0];
                if (isPasswordVisible[0]) {
                    pBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
                    btnTogglePassword.setImageResource(R.drawable.ic_visibility);
                } else {
                    pBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                    btnTogglePassword.setImageResource(R.drawable.ic_visibility_off);
                }
                pBox.setSelection(pBox.getText().length());
            });
        }

        if (btnUnlock != null) {
            btnUnlock.setOnClickListener(v -> requestDeviceUnlock());
        }
        if (btnLockedBack != null) {
            btnLockedBack.setOnClickListener(v -> finish());
        }

        db = Db.getInstance(this);
        String[] saved = db.get(displayName);
        if (saved != null && saved[0] != null && !saved[0].isEmpty()
                && saved[1] != null && !saved[1].isEmpty()) {
            hasExistingKey = true;
            previousUsername = saved[0];
            showLockedState();
            requestDeviceUnlock();
        } else {
            showUnlockedState(null);
        }

        sBtn.setOnClickListener(v -> handleSave());
        if (dBtn != null) {
            dBtn.setOnClickListener(v -> confirmDelete());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppSnackbar.showPending(this);
    }

    private void showLockedState() {
        if (cardLockGate != null) cardLockGate.setVisibility(View.VISIBLE);
        if (cardForm != null) cardForm.setVisibility(View.GONE);
        if (txtLockSubtitle != null) {
            txtLockSubtitle.setText("Unlock with your phone PIN, pattern, password, or biometrics to view or update " + displayName + " credentials.");
        }
    }

    private void showUnlockedState(String[] savedCreds) {
        if (cardLockGate != null) cardLockGate.setVisibility(View.GONE);
        if (cardForm != null) cardForm.setVisibility(View.VISIBLE);
        if (savedCreds != null) {
            uBox.setText(savedCreds[0]);
            String decrypted = Crypt.dec(savedCreds[1]);
            if (decrypted == null) {
                pBox.setText("");
                pBox.setHint("Re-enter password (key unavailable)");
                AppSnackbar.showLong(this, "Saved encryption key unavailable. Please re-enter and save your password.");
            } else {
                pBox.setText(decrypted);
            }
            if (txtExistingHint != null) txtExistingHint.setVisibility(View.VISIBLE);
            if (dBtn != null) dBtn.setVisibility(View.VISIBLE);
            sBtn.setText(ThemeManager.isBrutalist(this) ? "UPDATE CREDENTIALS →" : "Update Credentials");
        } else {
            if (txtExistingHint != null) txtExistingHint.setVisibility(View.GONE);
            if (dBtn != null) dBtn.setVisibility(View.GONE);
        }
    }

    private void requestDeviceUnlock() {
        if (isUnlocking) return;
        isUnlocking = true;
        if (btnUnlock != null) btnUnlock.setEnabled(false);

        DeviceAuth.authenticate(
                this,
                "Verify your identity to manage " + displayName + " credentials",
                (authenticated, status, error) -> {
                    isUnlocking = false;
                    if (btnUnlock != null) btnUnlock.setEnabled(true);
                    if (isFinishing() || isDestroyed()) return;

                    if (authenticated) {
                        String[] saved = db.get(displayName);
                        showUnlockedState(saved);
                    } else {
                        if (txtLockSubtitle != null) {
                            txtLockSubtitle.setText(
                                    (error != null && !error.trim().isEmpty())
                                            ? error
                                            : "Device verification is required to view or change saved credentials."
                            );
                        }
                    }
                }
        );
    }

    private void handleSave() {
        String u = uBox.getText() != null ? uBox.getText().toString().trim() : "";
        String p = pBox.getText() != null ? pBox.getText().toString() : "";
        if (u.isEmpty() || p.isEmpty()) {
            AppSnackbar.showShort(this, "Username and Password cannot be empty");
            return;
        }

        String encryptedPass = Crypt.enc(p);
        if (encryptedPass == null) {
            AppSnackbar.showLong(this, "Secure storage error: unable to encrypt credentials.");
            return;
        }

        sBtn.setEnabled(false);
        if (dBtn != null) dBtn.setEnabled(false);

        db.save(displayName, u, encryptedPass);
        String logoutUser = (previousUsername != null && !previousUsername.isEmpty()) ? previousUsername : u;
        boolean usernameChanged = previousUsername != null
                && !previousUsername.isEmpty()
                && !previousUsername.equals(u);

        // Flush previous session cookies and server session; only clear cached data if username changed
        SessionFlush.flushProviderSession(this, displayName, logoutUser, usernameChanged, () -> {
            if (isFinishing() || isDestroyed()) return;
            AppSnackbar.postPending(displayName + " credentials saved & session refreshed!", Snackbar.LENGTH_SHORT);
            finish();
        });
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle("Delete " + displayName + " Credentials")
                .setMessage("Remove saved username and password for " + displayName + " and log out of any active session?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    sBtn.setEnabled(false);
                    if (dBtn != null) dBtn.setEnabled(false);

                    db.deleteCredentials(displayName);
                    if ("WIFI".equalsIgnoreCase(displayName)) {
                        WifiAutoConnectManager.setAutoLoginEnabled(this, false);
                    }

                    SessionFlush.flushProviderSession(this, displayName, previousUsername, true, () -> {
                        if (isFinishing() || isDestroyed()) return;
                        AppSnackbar.postPending(displayName + " credentials deleted.", Snackbar.LENGTH_SHORT);
                        finish();
                    });
                })
                .show();
    }
}
