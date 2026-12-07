package com.rlogin.rlogin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Flushes cached session state (best-effort server-side logout, in-memory HTTP cookies,
 * Android WebView CookieManager/WebStorage, and local SQLite caches) when switching or
 * deleting account credentials.
 */
public class SessionFlush {

    private static final String WIFI_LOGOUT_URL = "http://172.16.0.20:8090/logout.xml";
    private static final String FEDENA_LOGOUT_URL = "https://fedena.rajagiri.edu/user/logout";
    private static final String LMS_LOGOUT_URL = "https://lms.rajagiri.edu/login/logout.php";

    public static void flushProviderSession(
            Context context, String site, String previousUsername, Runnable onComplete) {
        flushProviderSession(context, site, previousUsername, true, onComplete);
    }

    public static void flushProviderSession(
            Context context,
            String site,
            String previousUsername,
            boolean clearLocalCaches,
            Runnable onComplete
    ) {
        final Context appCtx = context.getApplicationContext();

        // 1. Clear local offline caches only when switching accounts or deleting credentials
        if (clearLocalCaches) {
            Db.getInstance(appCtx).clearProviderCaches(site);
        }

        if ("FEDENA".equalsIgnoreCase(site)) {
            PortalHttpClient.clearCookiesForHost("fedena.rajagiri.edu");
        } else if ("LMS".equalsIgnoreCase(site) || "MOODLE".equalsIgnoreCase(site)) {
            PortalHttpClient.clearCookiesForHost("lms.rajagiri.edu");
            MoodleApiClient.clearSession();
        }

        // 2. Best-effort server logout in background, then flush WebView cookies for that provider
        AppExecutors.networkIO().execute(() -> {
            try {
                if ("WIFI".equalsIgnoreCase(site)) {
                    logoutWifi(previousUsername);
                } else if ("FEDENA".equalsIgnoreCase(site)) {
                    triggerGetLogout(FEDENA_LOGOUT_URL);
                } else if ("LMS".equalsIgnoreCase(site) || "MOODLE".equalsIgnoreCase(site)) {
                    triggerGetLogout(LMS_LOGOUT_URL);
                }
            } catch (Exception ignored) {
                // Best-effort only when offline or gateway unreachable
            }

            clearWebViewSessionForSite(site, onComplete);
        });
    }

    public static void flushAllSessions(
            Context context, String wifiUsername, Runnable onComplete) {
        final Context appCtx = context.getApplicationContext();

        Db.getInstance(appCtx).clearAllProviderCaches();
        PortalHttpClient.clearAllCookies();
        MoodleApiClient.clearSession();

        AppExecutors.networkIO().execute(() -> {
            try {
                logoutWifi(wifiUsername);
            } catch (Exception ignored) {}
            try {
                triggerGetLogout(FEDENA_LOGOUT_URL);
            } catch (Exception ignored) {}
            try {
                triggerGetLogout(LMS_LOGOUT_URL);
            } catch (Exception ignored) {}

            clearWebViewSessionForSite(null, onComplete);
        });
    }

    private static void logoutWifi(String username) {
        if (username == null || username.trim().isEmpty()) return;
        HttpURLConnection conn = null;
        try {
            String payload = "mode=193&username=" + URLEncoder.encode(username.trim(), "UTF-8")
                    + "&a=" + System.currentTimeMillis()
                    + "&producttype=0";
            URL url = new URL(WIFI_LOGOUT_URL);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
            conn.getResponseCode();
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void triggerGetLogout(String logoutUrl) {
        HttpURLConnection conn = null;
        try {
            String webCookie = null;
            try {
                webCookie = CookieManager.getInstance().getCookie(logoutUrl);
            } catch (Exception ignored) {}

            String httpCookie = PortalHttpClient.getCookieHeader(logoutUrl);
            String combinedCookie = mergeCookieStrings(webCookie, httpCookie);

            URL url = new URL(logoutUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            conn.setRequestProperty("User-Agent", PortalHttpClient.DEFAULT_USER_AGENT);
            if (!combinedCookie.isEmpty()) {
                conn.setRequestProperty("Cookie", combinedCookie);
            }
            conn.getResponseCode();
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String mergeCookieStrings(String a, String b) {
        String sa = a != null ? a.trim() : "";
        String sb = b != null ? b.trim() : "";
        if (sa.isEmpty()) return sb;
        if (sb.isEmpty()) return sa;
        return sa + "; " + sb;
    }

    private static void clearWebViewSessionForSite(String site, Runnable onComplete) {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (site == null) {
                try {
                    WebStorage.getInstance().deleteAllData();
                } catch (Exception ignored) {}

                try {
                    CookieManager cm = CookieManager.getInstance();
                    cm.removeAllCookies(ignored -> {
                        try {
                            cm.flush();
                        } catch (Exception ignored2) {}
                        if (onComplete != null) onComplete.run();
                    });
                } catch (Exception e) {
                    if (onComplete != null) onComplete.run();
                }
                return;
            }

            String targetOrigin = null;
            if ("FEDENA".equalsIgnoreCase(site)) {
                targetOrigin = "https://fedena.rajagiri.edu";
            } else if ("LMS".equalsIgnoreCase(site) || "MOODLE".equalsIgnoreCase(site)) {
                targetOrigin = "https://lms.rajagiri.edu";
            }

            if (targetOrigin != null) {
                try {
                    CookieManager cm = CookieManager.getInstance();
                    String existing = cm.getCookie(targetOrigin);
                    if (existing != null && !existing.isEmpty()) {
                        for (String pair : existing.split(";")) {
                            int eq = pair.indexOf('=');
                            if (eq > 0) {
                                String name = pair.substring(0, eq).trim();
                                if (!name.isEmpty()) {
                                    cm.setCookie(targetOrigin, name + "=; Max-Age=0; path=/; Secure");
                                }
                            }
                        }
                    }
                    cm.flush();
                } catch (Exception ignored) {}
            }

            if (onComplete != null) {
                onComplete.run();
            }
        });
    }
}
