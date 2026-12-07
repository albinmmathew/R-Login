package com.rlogin.rlogin;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.widget.ImageView;

import androidx.core.content.ContextCompat;

import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages the user's selected home-screen launcher icon independently from the in-app theme.
 *
 * <p>Default state on fresh install is {@link #ICON_CLASSIC_LIGHT}. Switching between the four
 * variants updates the enabled {@code <activity-alias>} via {@link PackageManager} without
 * changing {@link ThemeManager} preferences.
 */
public final class AppIconManager {

    public static final String PREF_KEY_APP_ICON = "pref_app_icon";

    public static final String ICON_CLASSIC_LIGHT = "classic_light";
    public static final String ICON_CLASSIC_DARK = "classic_dark";
    public static final String ICON_NEO_LIGHT = "neo_light";
    public static final String ICON_NEO_DARK = "neo_dark";

    public static final String ALIAS_CLASSIC_LIGHT = "com.rlogin.rlogin.MainActivityClassicLight";
    public static final String ALIAS_CLASSIC_DARK = "com.rlogin.rlogin.MainActivityClassicDark";
    public static final String ALIAS_NEO_LIGHT = "com.rlogin.rlogin.MainActivityNeoLight";
    public static final String ALIAS_NEO_DARK = "com.rlogin.rlogin.MainActivityNeoDark";

    static final class IconSpec {
        final String key;
        final String label;
        final String shortTitle;
        final String subtitle;
        final String aliasClassName;
        final int bgColorRes;
        final int borderColorRes;
        final int borderWidthDp;
        final int fgDrawableRes;
        final int notifAccentColorRes;

        IconSpec(String key, String label, String shortTitle, String subtitle, String aliasClassName,
                 int bgColorRes, int borderColorRes, int borderWidthDp,
                 int fgDrawableRes, int notifAccentColorRes) {
            this.key = key;
            this.label = label;
            this.shortTitle = shortTitle;
            this.subtitle = subtitle;
            this.aliasClassName = aliasClassName;
            this.bgColorRes = bgColorRes;
            this.borderColorRes = borderColorRes;
            this.borderWidthDp = borderWidthDp;
            this.fgDrawableRes = fgDrawableRes;
            this.notifAccentColorRes = notifAccentColorRes;
        }
    }

    private static final Map<String, IconSpec> SPECS;
    private static final List<IconSpec> ORDERED_SPECS;

    static {
        Map<String, IconSpec> map = new LinkedHashMap<>();
        map.put(ICON_CLASSIC_LIGHT, new IconSpec(
                ICON_CLASSIC_LIGHT, "Classic Light", "Classic Light", "Navy \u00b7 White", ALIAS_CLASSIC_LIGHT,
                R.color.icon_classic_light_bg, 0, 1,
                R.drawable.ic_launcher_foreground, R.color.icon_classic_light_bg));
        map.put(ICON_CLASSIC_DARK, new IconSpec(
                ICON_CLASSIC_DARK, "Classic Dark", "Classic Dark", "Midnight \u00b7 Sky Blue", ALIAS_CLASSIC_DARK,
                R.color.icon_classic_dark_bg, R.color.icon_classic_light_bg, 2,
                R.drawable.ic_launcher_fg_classic_dark, R.color.icon_classic_dark_fg));
        map.put(ICON_NEO_LIGHT, new IconSpec(
                ICON_NEO_LIGHT, "Neo-Brutalist Light", "Neo Light", "Terracotta \u00b7 White", ALIAS_NEO_LIGHT,
                R.color.icon_neo_bg, R.color.icon_neo_ink, 2,
                R.drawable.ic_launcher_fg_neo_light, R.color.icon_neo_bg));
        map.put(ICON_NEO_DARK, new IconSpec(
                ICON_NEO_DARK, "Neo-Brutalist Dark", "Neo Dark", "Terracotta \u00b7 Jet Ink", ALIAS_NEO_DARK,
                R.color.icon_neo_bg, R.color.icon_neo_ink, 2,
                R.drawable.ic_launcher_fg_neo_dark, R.color.icon_neo_ink));
        SPECS = Collections.unmodifiableMap(map);
        ORDERED_SPECS = Collections.unmodifiableList(new ArrayList<>(map.values()));
    }

    private AppIconManager() {}

    public static String normalizeIconKey(String rawKey) {
        if (rawKey != null && SPECS.containsKey(rawKey)) {
            return rawKey;
        }
        return ICON_CLASSIC_LIGHT;
    }

    static List<IconSpec> getOrderedSpecs() {
        return ORDERED_SPECS;
    }

    static IconSpec getSpec(String iconKey) {
        return SPECS.get(normalizeIconKey(iconKey));
    }

    static void bindIconPreview(MaterialCardView card, ImageView iconView, String iconKey, int defaultBorderColor) {
        Context ctx = card.getContext();
        float density = ctx.getResources().getDisplayMetrics().density;
        IconSpec spec = getSpec(iconKey);
        card.setCardBackgroundColor(ContextCompat.getColor(ctx, spec.bgColorRes));
        card.setStrokeWidth(Math.max(1, Math.round(spec.borderWidthDp * density)));
        card.setStrokeColor(spec.borderColorRes != 0
                ? ContextCompat.getColor(ctx, spec.borderColorRes)
                : defaultBorderColor);
        iconView.setImageResource(spec.fgDrawableRes);
    }

    public static String getAliasClassName(String iconKey) {
        return getSpec(iconKey).aliasClassName;
    }

    public static List<String> getAllAliasClassNames() {
        List<String> aliases = new ArrayList<>(ORDERED_SPECS.size());
        for (IconSpec spec : ORDERED_SPECS) {
            aliases.add(spec.aliasClassName);
        }
        return Collections.unmodifiableList(aliases);
    }

    public static String getVariantDisplayName(String iconKey) {
        return getSpec(iconKey).label;
    }

    /**
     * Returns the notification badge accent color resource matching the selected launcher icon.
     */
    public static int getNotificationAccentColorRes(String iconKey) {
        return getSpec(iconKey).notifAccentColorRes;
    }

    /**
     * Resolves the ARGB notification accent color matching the user's selected launcher icon.
     */
    public static int getNotificationAccentColor(Context context) {
        return ContextCompat.getColor(context, getNotificationAccentColorRes(getSavedIcon(context)));
    }

    /**
     * Reads the persisted launcher icon key, defaulting to {@link #ICON_CLASSIC_LIGHT} (or
     * whichever launcher alias is currently active if no preference was stored yet).
     */
    public static String getSavedIcon(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(ThemeManager.PREFS_NAME, Context.MODE_PRIVATE);
        if (prefs.contains(PREF_KEY_APP_ICON)) {
            String raw = prefs.getString(PREF_KEY_APP_ICON, ICON_CLASSIC_LIGHT);
            if (SPECS.containsKey(raw)) {
                return raw;
            }
        }
        return resolveActiveAliasKey(context);
    }

    /**
     * Switches the home-screen launcher icon and persists the preference independently of any
     * in-app UI theme or dark-mode setting.
     *
     * @return {@code true} if the active launcher alias changed, {@code false} if already active.
     */
    public static boolean setAppIcon(Context context, String iconKey) {
        String normalized = normalizeIconKey(iconKey);
        String targetAlias = getAliasClassName(normalized);
        String previousSaved = getSavedIcon(context);

        context.getSharedPreferences(ThemeManager.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(PREF_KEY_APP_ICON, normalized)
                .apply();

        boolean aliasChanged = applyLauncherAlias(context, targetAlias);
        return aliasChanged || !normalized.equals(previousSaved);
    }

    private static String resolveActiveAliasKey(Context context) {
        PackageManager pm = context.getPackageManager();
        String pkg = context.getPackageName();
        for (IconSpec spec : ORDERED_SPECS) {
            int state = pm.getComponentEnabledSetting(new ComponentName(pkg, spec.aliasClassName));
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return spec.key;
            }
        }
        return ICON_CLASSIC_LIGHT;
    }

    private static boolean applyLauncherAlias(Context context, String targetAlias) {
        PackageManager pm = context.getPackageManager();
        String pkg = context.getPackageName();
        boolean changed = false;

        // Enable the target alias FIRST so the launcher never sees zero active MAIN/LAUNCHER components.
        ComponentName targetComponent = new ComponentName(pkg, targetAlias);
        int targetState = pm.getComponentEnabledSetting(targetComponent);
        if (!isEffectivelyEnabled(targetAlias, targetState)) {
            pm.setComponentEnabledSetting(
                    targetComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
            );
            changed = true;
        }

        for (String alias : getAllAliasClassNames()) {
            if (alias.equals(targetAlias)) {
                continue;
            }
            ComponentName cn = new ComponentName(pkg, alias);
            int state = pm.getComponentEnabledSetting(cn);
            if (isEffectivelyEnabled(alias, state)) {
                pm.setComponentEnabledSetting(
                        cn,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                );
                changed = true;
            }
        }
        return changed;
    }

    private static boolean isEffectivelyEnabled(String aliasClassName, int componentState) {
        if (componentState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            return true;
        }
        return componentState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                && ALIAS_CLASSIC_LIGHT.equals(aliasClassName);
    }
}
