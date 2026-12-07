package com.rlogin.rlogin;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.widget.RemoteViews;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

public class QuickLoginWidgetProvider extends AppWidgetProvider {

    public static final String ACTION_WIDGET_LOGIN = "com.rlogin.rlogin.ACTION_WIDGET_LOGIN";
    private static final String EXTRA_WIDGET_TOKEN = "extra_widget_token";
    private static final String PREFS_WIDGET_AUTH = "rlogin_widget_auth";
    private static final String KEY_WIDGET_NONCE = "widget_nonce";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId, "Connect", 0xFF666666);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);

        if (intent != null && ACTION_WIDGET_LOGIN.equals(intent.getAction())) {
            String suppliedToken = intent.getStringExtra(EXTRA_WIDGET_TOKEN);
            if (!isValidWidgetToken(context, suppliedToken)) {
                return;
            }
            handleWidgetClick(context);
        }
    }

    public static void refreshExistingWidgets(Context context) {
        updateAllWidgets(context.getApplicationContext(), "Connect", 0xFF666666);
    }

    private static synchronized String getOrCreateWidgetToken(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_WIDGET_AUTH, Context.MODE_PRIVATE);
        String existing = prefs.getString(KEY_WIDGET_NONCE, null);
        if (existing != null && !existing.isEmpty()) {
            return existing;
        }
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        String token = Base64.encodeToString(bytes, Base64.NO_WRAP);
        prefs.edit().putString(KEY_WIDGET_NONCE, token).apply();
        return token;
    }

    private static boolean isValidWidgetToken(Context context, String suppliedToken) {
        if (suppliedToken == null || suppliedToken.isEmpty()) return false;
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_WIDGET_AUTH, Context.MODE_PRIVATE);
        String expected = prefs.getString(KEY_WIDGET_NONCE, null);
        if (expected == null || expected.isEmpty()) return false;
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                suppliedToken.getBytes(StandardCharsets.UTF_8)
        );
    }

    private void handleWidgetClick(Context context) {
        // Step 1: Check Wi-Fi
        if (!Net.isWifiConnected(context)) {
            StatusNotifier.notifyError(context, "Wi-Fi is not connected. Please connect to campus Wi-Fi first.");
            updateAllWidgets(context, "Wi-Fi Off", 0xFFD52C36);
            resetWidgetStatusDelayed(context, 3500);
            return;
        }

        // Step 2: Check Credentials
        Db db = Db.getInstance(context);
        String[] saved = db.get("WIFI");
        if (saved == null || saved[0] == null || saved[0].trim().isEmpty() || saved[1] == null || saved[1].trim().isEmpty()) {
            StatusNotifier.notifyError(context, "No credentials saved");
            updateAllWidgets(context, "No Creds", 0xFFD52C36);
            resetWidgetStatusDelayed(context, 3500);
            return;
        }

        String user = saved[0];
        String pass = Crypt.dec(saved[1]);
        if (pass == null || pass.isEmpty()) {
            StatusNotifier.notifyError(context, "Saved Wi-Fi key unavailable. Open R-Login to re-save credentials.");
            updateAllWidgets(context, "Re-save Creds", 0xFFD52C36);
            resetWidgetStatusDelayed(context, 3500);
            return;
        }

        // Step 3: Indicate Connecting
        updateAllWidgets(context, "Connecting...", 0xFF002868);

        // Step 4: Login
        Net.loginWifi(context, user, pass, false, (success, message) -> {
            if (success) {
                StatusNotifier.clearNotification(context);
                StatusNotifier.vibrate(context, true); // 1-tick
                updateAllWidgets(context, "Connected!", 0xFF11A677);
                resetWidgetStatusDelayed(context, 5000);
            } else {
                String errorMsg = (message != null && !message.isEmpty()) ? message : "Could not reach gateway 172.16.0.20";
                StatusNotifier.notifyError(context, errorMsg);
                updateAllWidgets(context, "Failed", 0xFFD52C36);
                resetWidgetStatusDelayed(context, 4000);
            }
        });
    }

    private static void resetWidgetStatusDelayed(Context context, long delayMillis) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            updateAllWidgets(context, "Connect", 0xFF666666);
        }, delayMillis);
    }

    private static void updateAllWidgets(Context context, String statusText, int statusColor) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName thisWidget = new ComponentName(context, QuickLoginWidgetProvider.class);
        int[] appWidgetIds = manager.getAppWidgetIds(thisWidget);
        for (int id : appWidgetIds) {
            updateWidget(context, manager, id, statusText, statusColor);
        }
    }

    private static void updateWidget(Context context, AppWidgetManager manager, int appWidgetId, String statusText, int statusColor) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_quick_login);

        views.setTextViewText(R.id.widget_title, "Wi-Fi");
        views.setTextViewText(R.id.widget_status, statusText);
        views.setTextColor(R.id.widget_status, statusColor);

        Intent intent = new Intent(context, QuickLoginWidgetProvider.class);
        intent.setAction(ACTION_WIDGET_LOGIN);
        intent.putExtra(EXTRA_WIDGET_TOKEN, getOrCreateWidgetToken(context));

        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }

        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, appWidgetId, intent, flags);
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent);

        manager.updateAppWidget(appWidgetId, views);
    }
}
