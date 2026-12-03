package com.rlogin.rlogin;

import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;

public class SettingsActivity extends AppCompatActivity {

    private MaterialCardView cardDefault;
    private MaterialCardView cardCustom;
    private TextView txtStatusDefault;
    private TextView txtStatusCustom;
    private MaterialButtonToggleGroup toggleNightMode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);

        boolean isDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(!isDark);
        }

        setContentView(R.layout.activity_settings);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        if (toolbar != null) {
            setSupportActionBar(toolbar);
            toolbar.setNavigationOnClickListener(v -> finish());
            if (ThemeManager.isBrutalist(this)) {
                int inkColor = ContextCompat.getColor(this, R.color.neo_ink);
                toolbar.setTitleTextColor(inkColor);
                if (toolbar.getNavigationIcon() != null) {
                    toolbar.getNavigationIcon().setTint(inkColor);
                }
            }
        }

        setupThemeCards();
        setupNightModeToggle();
        setupSecurityRows();
        setupUpdateAndAboutRows();
    }

    private void setupSecurityRows() {
        View rowWipe = findViewById(R.id.row_wipe_credentials);
        if (rowWipe != null) {
            rowWipe.setOnClickListener(v -> confirmWipeAllCredentials());
        }
    }

    private void confirmWipeAllCredentials() {
        new AlertDialog.Builder(this)
                .setTitle("Delete All Saved Credentials")
                .setMessage("Are you sure you want to remove all saved usernames, passwords, active sessions, and offline caches from this device?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) ->
                        DeviceAuth.authenticate(
                                this,
                                "Verify your identity to delete all saved credentials",
                                (authenticated, status, error) -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    if (!authenticated) {
                                        Toast.makeText(
                                                this,
                                                "Verification required. Saved credentials were not deleted.",
                                                Toast.LENGTH_SHORT
                                        ).show();
                                        return;
                                    }
                                    Db db = new Db(this);
                                    String[] wifiSaved = db.get("WIFI");
                                    String wifiUser = wifiSaved != null ? wifiSaved[0] : "";
                                    db.deleteAllCredentials();
                                    WifiAutoConnectManager.setAutoLoginEnabled(this, false);
                                    SessionFlush.flushAllSessions(this, wifiUser, () -> {
                                        if (isFinishing() || isDestroyed()) return;
                                        Toast.makeText(
                                                this,
                                                "All saved credentials and sessions have been cleared.",
                                                Toast.LENGTH_SHORT
                                        ).show();
                                    });
                                }
                        )
                )
                .show();
    }

    private void setupThemeCards() {
        cardDefault = findViewById(R.id.card_theme_default);
        cardCustom = findViewById(R.id.card_theme_custom);
        txtStatusDefault = findViewById(R.id.txt_status_default);
        txtStatusCustom = findViewById(R.id.txt_status_custom);

        updateCardStates(ThemeManager.getSelectedTheme(this));

        cardDefault.setOnClickListener(v -> {
            if (ThemeManager.isBrutalist(this)) {
                ThemeManager.setSelectedTheme(this, ThemeManager.THEME_DEFAULT);
                recreate();
            }
        });

        cardCustom.setOnClickListener(v -> {
            if (!ThemeManager.isBrutalist(this)) {
                ThemeManager.setSelectedTheme(this, ThemeManager.THEME_BRUTALIST);
                recreate();
            }
        });
    }

    private void updateCardStates(String activeTheme) {
        boolean isBrutalist = ThemeManager.isBrutalist(this);

        TypedValue typedValue = new TypedValue();
        getTheme().resolveAttribute(androidx.appcompat.R.attr.colorPrimary, typedValue, true);
        int primaryColor = typedValue.data;
        int defaultStrokeColor = 0x33888888;
        int activeStrokeWidth = (int) (2 * getResources().getDisplayMetrics().density);
        int inactiveStrokeWidth = (int) (1 * getResources().getDisplayMetrics().density);

        if (!isBrutalist) {
            cardDefault.setStrokeColor(primaryColor);
            cardDefault.setStrokeWidth(activeStrokeWidth);
            txtStatusDefault.setText("Active (Default)");
            txtStatusDefault.setTextColor(0xFF4CAF50);

            cardCustom.setStrokeColor(defaultStrokeColor);
            cardCustom.setStrokeWidth(inactiveStrokeWidth);
            txtStatusCustom.setText("Tap to select");
            txtStatusCustom.setTextColor(0xFF888888);
        } else {
            cardCustom.setStrokeColor(primaryColor);
            cardCustom.setStrokeWidth(activeStrokeWidth);
            txtStatusCustom.setText("Active");
            txtStatusCustom.setTextColor(0xFF11A677);

            cardDefault.setStrokeColor(defaultStrokeColor);
            cardDefault.setStrokeWidth(inactiveStrokeWidth);
            txtStatusDefault.setText("Tap to select");
            txtStatusDefault.setTextColor(0xFF888888);
        }
    }

    private void setupNightModeToggle() {
        toggleNightMode = findViewById(R.id.toggle_night_mode);
        int currentMode = ThemeManager.getNightMode(this);

        if (currentMode == ThemeManager.MODE_LIGHT) {
            toggleNightMode.check(R.id.btn_mode_light);
        } else if (currentMode == ThemeManager.MODE_DARK) {
            toggleNightMode.check(R.id.btn_mode_dark);
        } else {
            toggleNightMode.check(R.id.btn_mode_system);
        }

        toggleNightMode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            int newMode;
            if (checkedId == R.id.btn_mode_light) {
                newMode = ThemeManager.MODE_LIGHT;
            } else if (checkedId == R.id.btn_mode_dark) {
                newMode = ThemeManager.MODE_DARK;
            } else {
                newMode = ThemeManager.MODE_SYSTEM;
            }

            if (newMode != ThemeManager.getNightMode(this)) {
                ThemeManager.setNightMode(this, newMode);
            }
        });
    }

    private void setupUpdateAndAboutRows() {
        TextView txtWhatsNewTitle = findViewById(R.id.txt_whats_new_title);
        if (txtWhatsNewTitle != null) {
            txtWhatsNewTitle.setText("What's New in v" + BuildConfig.VERSION_NAME);
        }
        TextView txtInstalledVersion = findViewById(R.id.txt_installed_version);
        if (txtInstalledVersion != null) {
            txtInstalledVersion.setText("Currently on v" + BuildConfig.VERSION_NAME);
        }

        View rowWhatsNew = findViewById(R.id.row_whats_new);
        if (rowWhatsNew != null) {
            rowWhatsNew.setOnClickListener(v -> showWhatsNewDialog());
        }

        View rowCheckUpdates = findViewById(R.id.row_check_updates);
        if (rowCheckUpdates != null) {
            rowCheckUpdates.setOnClickListener(v -> GitHubUpdater.checkForUpdates(this, true));
        }

        View rowAbout = findViewById(R.id.row_about);
        if (rowAbout != null) {
            rowAbout.setOnClickListener(v -> showAboutDialog());
        }

        View rowGithub = findViewById(R.id.row_github);
        if (rowGithub != null) {
            rowGithub.setOnClickListener(v -> {
                Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/albinmmathew/R-Login"));
                startActivity(browserIntent);
            });
        }
    }

    public static String getFallbackMessage() {
        return "Release notes are not available offline.\n\nConnect to the internet and tap 'Check for Updates' to view the latest changelog.";
    }

    private void showWhatsNewDialog() {
        Db db = new Db(this);
        String[] currentRelease = db.getReleaseCache("CURRENT");
        String changelog = (currentRelease != null && currentRelease[1] != null && !currentRelease[1].trim().isEmpty()) ?
                currentRelease[1] : null;
        String versionTitle = (currentRelease != null && currentRelease[0] != null && !currentRelease[0].isEmpty()) ?
                currentRelease[0] : "v" + BuildConfig.VERSION_NAME;

        CharSequence formattedMessage = (changelog != null) ?
                GitHubUpdater.formatMarkdown(changelog) :
                getFallbackMessage();

        AppDialog.show(
                this,
                R.drawable.ic_new_releases,
                "WHAT'S NEW",
                versionTitle,
                formattedMessage,
                "VIEW ON GITHUB →",
                () -> startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/albinmmathew/R-Login/releases/tag/v" + BuildConfig.VERSION_NAME)))
        );
    }

    private void showAboutDialog() {
        CharSequence aboutContent = GitHubUpdater.formatMarkdown(
                "### Academic Utility\n" +
                "A lightweight, all-in-one campus portal utility built for Rajagiri College of Social Sciences.\n\n" +
                "### Key Capabilities\n" +
                "- Wi-Fi captive portal auto-login\n" +
                "- Fedena portal, attendance calculator & marksheets\n" +
                "- Moodle LMS assignment tracker & course notes\n\n" +
                "### Contributors\n" +
                "- Shyam James ([@shyamjames](https://github.com/shyamjames)) - Neo-Brutalist Theme & Visual Design\n" +
                "- Albin M Mathew ([@albinmmathew](https://github.com/albinmmathew)) - Core Architecture & Security\n\n" +
                "### Academic Disclaimer\n" +
                "Independent student utility. Not officially affiliated with or endorsed by Rajagiri College of Social Sciences.\n\n" +
                "Copyright (c) 2026 Albin M Mathew. All rights reserved."
        );

        AppDialog.show(
                this,
                R.drawable.ic_info,
                "ABOUT R-LOGIN",
                "v" + BuildConfig.VERSION_NAME,
                aboutContent,
                null,
                null
        );
    }
}
