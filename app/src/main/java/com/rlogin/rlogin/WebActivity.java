package com.rlogin.rlogin;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.google.android.material.appbar.MaterialToolbar;

public class WebActivity extends AppCompatActivity {
    private boolean autoLoggedIn = false;
    private WebView wv;
    private String currentUrl;

    public static void configureHardenedWebSettings(WebSettings ws) {
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
    }

    public static void destroyWebView(WebView webView, String bridgeName) {
        if (webView == null) return;
        try {
            webView.stopLoading();
            if (bridgeName != null && !bridgeName.isEmpty()) {
                webView.removeJavascriptInterface(bridgeName);
            }
            webView.setWebViewClient(null);
            webView.destroy();
        } catch (Exception ignored) {}
    }

    public static void openExternalBrowser(Context ctx, String rawUrl) {
        if (!PortalHttpClient.isHttpOrHttpsUrl(rawUrl)) {
            Toast.makeText(ctx, "Unsupported or unsafe link.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            ctx.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl.trim())));
        } catch (Exception e) {
            Toast.makeText(ctx, "No browser app found to open this link.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);

        boolean isDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(!isDark);
        }

        setContentView(R.layout.activity_web);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        String site = getIntent().getStringExtra("site");
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(site != null ? site : "Browser");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (wv != null && wv.canGoBack()) {
                    wv.goBack();
                } else {
                    finish();
                }
            }
        });

        wv = findViewById(R.id.web_view);
        configureHardenedWebSettings(wv.getSettings());

        currentUrl = getIntent().getStringExtra("url");
        String credSite = getIntent().getStringExtra("cred_site");
        if (credSite == null || credSite.isEmpty()) {
            if (site != null && site.toUpperCase().startsWith("LMS")) {
                credSite = "LMS";
            } else if (site != null && site.toUpperCase().startsWith("FEDENA")) {
                credSite = "FEDENA";
            } else {
                credSite = site;
            }
        }
        final String finalCredSite = credSite;
        String[] creds = credSite != null ? Db.getInstance(this).getDecrypted(credSite) : null;
        String user = creds != null ? creds[0] : "";
        String pass = creds != null ? creds[1] : "";

        String js = PortalHttpClient.buildPortalLoginJs(user, pass, null);

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String loadedUrl) {
                super.onPageFinished(view, loadedUrl);
                if (getSupportActionBar() != null && view.getTitle() != null && !view.getTitle().isEmpty()) {
                    getSupportActionBar().setSubtitle(view.getTitle());
                }
                if (!autoLoggedIn
                        && !user.isEmpty() && !pass.isEmpty()
                        && PortalHttpClient.isTrustedPortalUrl(loadedUrl, finalCredSite)) {
                    autoLoggedIn = true;
                    view.evaluateJavascript(js, null);
                }
            }
        });

        if (PortalHttpClient.isHttpOrHttpsUrl(currentUrl)) {
            wv.loadUrl(currentUrl);
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_web, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            if (wv != null && wv.canGoBack()) {
                wv.goBack();
            } else {
                finish();
            }
            return true;
        }
        if (item.getItemId() == R.id.action_open_browser) {
            String urlToOpen = wv != null && wv.getUrl() != null ? wv.getUrl() : currentUrl;
            openExternalBrowser(this, urlToOpen);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        destroyWebView(wv, null);
        wv = null;
        super.onDestroy();
    }
}
