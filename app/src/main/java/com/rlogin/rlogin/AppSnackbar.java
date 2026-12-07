package com.rlogin.rlogin;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.snackbar.Snackbar;

/**
 * Shared in-app Material Snackbar presenter with the active Portal Gate icon badge, main-thread
 * dispatch, and transition support.
 */
public final class AppSnackbar {

    private static volatile CharSequence pendingMessage;
    private static volatile int pendingDuration = Snackbar.LENGTH_SHORT;

    private AppSnackbar() {}

    public static void showShort(Context context, CharSequence message) {
        show(context, message, Snackbar.LENGTH_SHORT);
    }

    public static void showLong(Context context, CharSequence message) {
        show(context, message, Snackbar.LENGTH_LONG);
    }

    public static void show(Context context, CharSequence message, int duration) {
        if (context == null || message == null) return;
        Runnable task = () -> showOnMainThread(context, message, duration);
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            new Handler(Looper.getMainLooper()).post(task);
        }
    }

    /**
     * Queues a one-shot Snackbar to be displayed by the next resumed Activity (used right before
     * finishing or launching another Activity so the message is not discarded on transition).
     */
    public static void postPending(CharSequence message, int duration) {
        pendingMessage = message;
        pendingDuration = duration;
    }

    public static void showPending(Activity activity) {
        CharSequence msg = pendingMessage;
        if (msg == null || activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        int dur = pendingDuration;
        pendingMessage = null;
        show(activity, msg, dur);
    }

    private static void showOnMainThread(Context context, CharSequence message, int duration) {
        Activity activity = unwrapActivity(context);
        if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
            View root = resolveRootView(activity);
            if (root != null) {
                Snackbar snackbar = Snackbar.make(root, message, duration);
                styleSnackbar(activity, snackbar);
                snackbar.show();
                return;
            }
        }
        int toastDur = (duration == Snackbar.LENGTH_LONG) ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT;
        Toast.makeText(context.getApplicationContext(), message, toastDur).show();
    }

    private static void styleSnackbar(Activity activity, Snackbar snackbar) {
        if (ThemeManager.isBrutalist(activity)) {
            snackbar.setBackgroundTint(ContextCompat.getColor(activity, R.color.neo_ink));
            snackbar.setTextColor(ContextCompat.getColor(activity, R.color.neo_surface));
        }

        TextView tv = snackbar.getView().findViewById(com.google.android.material.R.id.snackbar_text);
        if (tv == null) return;
        tv.setMaxLines(3);

        if (tv.getParent() instanceof ViewGroup) {
            ViewGroup contentRow = (ViewGroup) tv.getParent();
            float density = activity.getResources().getDisplayMetrics().density;
            int badgeSizePx = Math.round(28 * density);

            MaterialCardView badgeCard = new MaterialCardView(activity);
            badgeCard.setRadius(Math.round(8 * density));
            badgeCard.setCardElevation(0f);

            ImageView badgeIcon = new ImageView(activity);
            badgeIcon.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            ));
            badgeIcon.setScaleX(1.26f);
            badgeIcon.setScaleY(1.26f);
            badgeIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            badgeCard.addView(badgeIcon);

            String selectedIcon = AppIconManager.getSavedIcon(activity);
            AppIconManager.bindIconPreview(badgeCard, badgeIcon, selectedIcon, 0x44FFFFFF);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(badgeSizePx, badgeSizePx);
            lp.gravity = Gravity.CENTER_VERTICAL;
            lp.setMarginEnd(Math.round(10 * density));
            contentRow.addView(badgeCard, 0, lp);
        }
    }

    private static View resolveRootView(Activity activity) {
        View content = activity.findViewById(android.R.id.content);
        if (content instanceof ViewGroup && ((ViewGroup) content).getChildCount() > 0) {
            return ((ViewGroup) content).getChildAt(0);
        }
        if (content != null) {
            return content;
        }
        return activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
    }

    private static Activity unwrapActivity(Context context) {
        Context cur = context;
        int guard = 0;
        while (cur instanceof ContextWrapper && guard++ < 10) {
            if (cur instanceof Activity) {
                return (Activity) cur;
            }
            cur = ((ContextWrapper) cur).getBaseContext();
        }
        return null;
    }
}
