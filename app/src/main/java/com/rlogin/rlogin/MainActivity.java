package com.rlogin.rlogin;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;

public class MainActivity extends AppCompatActivity {
    private Db db;
    private String appliedTheme;
    private MaterialSwitch switchAutoWifi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applyNightMode(this);
        ThemeManager.applyTheme(this);
        String activeTheme = ThemeManager.getSelectedTheme(this);
        String savedTheme = savedInstanceState != null ? savedInstanceState.getString("theme_applied") : null;
        if (savedTheme != null && !savedTheme.equals(activeTheme)) {
            savedInstanceState = null;
        }
        super.onCreate(savedInstanceState);
        appliedTheme = activeTheme;

        boolean isDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(!isDark);
        }

        setContentView(ThemeManager.isBrutalist(this) ? R.layout.activity_main_brutalist : R.layout.activity_main);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }

        db = Db.getInstance(this);
        db.syncInstalledRelease(BuildConfig.VERSION_NAME, null);

        setup("WIFI", R.id.status_wifi, R.id.btn_edit_wifi, R.id.c_wifi, null);
        setup("FEDENA", R.id.status_fedena, R.id.btn_edit_fedena, R.id.c_fedena, "https://fedena.rajagiri.edu/");
        setup("LMS", R.id.status_lms, R.id.btn_edit_lms, R.id.c_lms, "https://lms.rajagiri.edu/login/index.php");

        Button rFedena = findViewById(R.id.r_fedena);
        if (rFedena != null) {
            rFedena.setOnClickListener(v -> launchWithCredentials("FEDENA", ReportActivity.class));
        }

        Button mFedena = findViewById(R.id.m_fedena);
        if (mFedena != null) {
            mFedena.setOnClickListener(v -> launchWithCredentials("FEDENA", MarksheetActivity.class));
        }

        Button tFedena = findViewById(R.id.t_fedena);
        if (tFedena != null) {
            tFedena.setOnClickListener(v -> launchWithCredentials("FEDENA", AbsenteeTimetableActivity.class));
        }

        Button rLms = findViewById(R.id.r_lms);
        if (rLms != null) {
            rLms.setOnClickListener(v -> launchWithCredentials("LMS", AssignmentActivity.class));
        }

        Button nLms = findViewById(R.id.n_lms);
        if (nLms != null) {
            nLms.setOnClickListener(v -> launchWithCredentials("LMS", CourseNotesActivity.class));
        }

        View.OnClickListener openOdTracker = v -> {
            Intent browserIntent = new Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://odtracker.rajagiri.edu/site/loginDNS")
            );
            try {
                startActivity(browserIntent);
            } catch (ActivityNotFoundException e) {
                AppSnackbar.showLong(this, "No browser app found to open OD Tracker.");
            }
        };
        View cardOdTracker = findViewById(R.id.card_od_tracker);
        if (cardOdTracker != null) {
            cardOdTracker.setOnClickListener(openOdTracker);
        }
        Button cOdTracker = findViewById(R.id.c_od_tracker);
        if (cOdTracker != null) {
            cOdTracker.setOnClickListener(openOdTracker);
        }

        // Initialize and bind auto-login toggle
        WifiAutoConnectManager.init(this);
        QuickLoginWidgetProvider.refreshExistingWidgets(this);
        switchAutoWifi = findViewById(R.id.switch_auto_wifi);
        if (switchAutoWifi != null) {
            switchAutoWifi.setChecked(WifiAutoConnectManager.isAutoLoginEnabled(this));
            switchAutoWifi.setOnCheckedChangeListener((btn, isChecked) -> {
                String[] saved = db.get("WIFI");
                if (isChecked && !hasCredentials(saved)) {
                    switchAutoWifi.setChecked(false);
                    redirectToSetup("WIFI");
                    return;
                }
                WifiAutoConnectManager.setAutoLoginEnabled(this, isChecked);
                if (isChecked) {
                    AppSnackbar.showShort(this, "Auto-login enabled: connects when on campus Wi-Fi");
                }
            });
        }

        // Silent check for updates in background on launch
        GitHubUpdater.checkForUpdates(this, false);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("theme_applied", appliedTheme);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        if (ThemeManager.isBrutalist(this)) {
            MenuItem settingsItem = menu.findItem(R.id.action_settings);
            if (settingsItem != null && settingsItem.getIcon() != null) {
                settingsItem.getIcon().setTint(ContextCompat.getColor(this, R.color.neo_ink));
            }
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (appliedTheme != null && !appliedTheme.equals(ThemeManager.getSelectedTheme(this))) {
            recreate();
            return;
        }
        updateStatus("WIFI", R.id.status_wifi);
        updateStatus("FEDENA", R.id.status_fedena);
        updateStatus("LMS", R.id.status_lms);

        if (switchAutoWifi != null && WifiAutoConnectManager.isAutoLoginEnabled(this)) {
            String[] saved = db.get("WIFI");
            if (!hasCredentials(saved)) {
                switchAutoWifi.setChecked(false);
                WifiAutoConnectManager.setAutoLoginEnabled(this, false);
            }
        }
        AppSnackbar.showPending(this);
        GitHubUpdater.resumePendingUpdateIfPermitted(this);
    }

    private boolean hasCredentials(String[] saved) {
        return saved != null && saved[0] != null && !saved[0].isEmpty()
                && saved[1] != null && !saved[1].isEmpty();
    }

    private void redirectToSetup(String site) {
        redirectToSetup(site, "Please set up " + site + " credentials first", Snackbar.LENGTH_SHORT);
    }

    private void redirectToSetup(String site, String message, int duration) {
        AppSnackbar.postPending(message, duration);
        Intent i = new Intent(this, EditActivity.class);
        i.putExtra("site", site);
        startActivity(i);
    }

    private void launchWithCredentials(String site, Class<?> targetActivity) {
        String[] saved = db.get(site);
        if (!hasCredentials(saved)) {
            redirectToSetup(site);
            return;
        }
        String[] decrypted = db.getDecrypted(site);
        if (decrypted == null) {
            redirectToSetup(
                    site,
                    "Saved " + site + " key unavailable. Please re-save credentials.",
                    Snackbar.LENGTH_LONG
            );
            return;
        }
        Intent i = new Intent(this, targetActivity);
        i.putExtra("site", site);
        startActivity(i);
    }

    private void updateStatus(String site, int statusId) {
        TextView statusTxt = findViewById(statusId);
        if (statusTxt == null) return;
        String[] saved = db.get(site);
        boolean isBrutalist = ThemeManager.isBrutalist(this);
        if (hasCredentials(saved)) {
            statusTxt.setText(isBrutalist ? "CONFIGURED (" + saved[0] + ")" : "Configured (" + saved[0] + ")");
            statusTxt.setTextColor(isBrutalist ? 0xFF11A677 : 0xFF4CAF50);
        } else {
            statusTxt.setText(isBrutalist ? "NOT CONFIGURED" : "Not Configured");
            statusTxt.setTextColor(isBrutalist ? ContextCompat.getColor(this, R.color.neo_muted) : 0xFF9E9E9E);
        }
    }

    private void setup(String site, int statusId, int editBtnId, int cId, String url) {
        ImageButton editBtn = findViewById(editBtnId);
        Button cBtn = findViewById(cId);

        if (editBtn != null) {
            editBtn.setOnClickListener(v -> {
                Intent i = new Intent(this, EditActivity.class);
                i.putExtra("site", site);
                startActivity(i);
            });
        }

        if (cBtn != null) {
            cBtn.setOnClickListener(v -> {
                String[] saved = db.get(site);
                if (!hasCredentials(saved)) {
                    redirectToSetup(site);
                    return;
                }

                if (site.equals("WIFI")) {
                    String[] creds = db.getDecrypted("WIFI");
                    if (creds == null) {
                        redirectToSetup(
                                "WIFI",
                                "Saved Wi-Fi key unavailable. Please re-save credentials.",
                                Snackbar.LENGTH_LONG
                        );
                        return;
                    }
                    Net.loginWifi(this, creds[0], creds[1]);
                } else {
                    if (db.getDecrypted(site) == null) {
                        redirectToSetup(
                                site,
                                "Saved " + site + " key unavailable. Please re-save credentials.",
                                Snackbar.LENGTH_LONG
                        );
                        return;
                    }
                    Intent i = new Intent(this, WebActivity.class);
                    i.putExtra("site", site);
                    i.putExtra("cred_site", site);
                    i.putExtra("url", url);
                    startActivity(i);
                }
            });
        }
    }
}
