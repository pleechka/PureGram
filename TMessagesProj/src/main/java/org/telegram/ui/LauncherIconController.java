package org.telegram.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;

public class LauncherIconController {
    public static void tryFixLauncherIconIfNeeded() {
        for (LauncherIcon icon : LauncherIcon.values()) {
            if (isEnabled(icon)) {
                return;
            }
        }

        setIcon(LauncherIcon.DEFAULT);
    }

    public static boolean isEnabled(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        int i = ctx.getPackageManager().getComponentEnabledSetting(icon.getComponentName(ctx));
        return i == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || i == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && icon == LauncherIcon.DEFAULT;
    }

    public static void setIcon(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        PackageManager pm = ctx.getPackageManager();
        for (LauncherIcon i : LauncherIcon.values()) {
            pm.setComponentEnabledSetting(i.getComponentName(ctx), i == icon ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED :
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        }
    }

    public enum LauncherIcon {
        DEFAULT("DefaultIcon", R.drawable.puregram_icon_background, R.drawable.puregram_icon_foreground, R.string.AppIconDefault),
        PURE_GRAM("PureGramIcon", R.drawable.pure_icon_gram_full, "pureGram"),
        PURE_AURORA("PureAuroraIcon", R.drawable.pure_icon_aurora_full, "aurora"),
        PURE_BLACK("PureBlackIcon", R.drawable.pure_icon_black_full, "black"),
        PURE_BLUE("PureBlueIcon", R.drawable.pure_icon_blue_full, "blue"),
        PURE_CHROME("PureChromeIcon", R.drawable.pure_icon_chrome_full, "chrome"),
        PURE_COPPER("PureCopperIcon", R.drawable.pure_icon_copper_full, "copper"),
        PURE_CORAL("PureCoralIcon", R.drawable.pure_icon_coral_full, "coral"),
        PURE_CREAM("PureCreamIcon", R.drawable.pure_icon_cream_full, "cream"),
        PURE_FROST("PureFrostIcon", R.drawable.pure_icon_frost_full, "frost"),
        PURE_GOLD("PureGoldIcon", R.drawable.pure_icon_gold_full, "gold"),
        PURE_GRADIENT("PureGradientIcon", R.drawable.pure_icon_gradient_full, "gradient"),
        PURE_GREEN("PureGreenIcon", R.drawable.pure_icon_green_full, "green"),
        PURE_JADE("PureJadeIcon", R.drawable.pure_icon_jade_full, "jade"),
        PURE_LIME("PureLimeIcon", R.drawable.pure_icon_lime_full, "lime"),
        PURE_NEON("PureNeonIcon", R.drawable.pure_icon_neon_full, "neon"),
        PURE_ONYX("PureOnyxIcon", R.drawable.pure_icon_onyx_full, "onyx"),
        PURE_PORCELAIN("PurePorcelainIcon", R.drawable.pure_icon_porcelain_full, "porcelain"),
        PURE_ROSE("PureRoseIcon", R.drawable.pure_icon_rose_full, "rose"),
        PURE_SKY("PureSkyIcon", R.drawable.pure_icon_sky_full, "sky"),
        PURE_STEEL("PureSteelIcon", R.drawable.pure_icon_steel_full, "steel"),
        PURE_VIOLET("PureVioletIcon", R.drawable.pure_icon_violet_full, "violet"),
        PURE_WHITE("PureWhiteIcon", R.drawable.pure_icon_white_full, "white"),
        VINTAGE("VintageIcon", R.drawable.icon_6_background_sa, R.mipmap.icon_6_foreground_sa, R.string.AppIconVintage),
        AQUA("AquaIcon", R.drawable.icon_4_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconAqua),
        PREMIUM("PremiumIcon", R.drawable.icon_3_background_sa, R.mipmap.icon_3_foreground_sa, R.string.AppIconPremium, true),
        TURBO("TurboIcon", R.drawable.icon_5_background_sa, R.mipmap.icon_5_foreground_sa, R.string.AppIconTurbo, true),
        NOX("NoxIcon", R.mipmap.icon_2_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconNox, true);

        public final String key;
        public final int background;
        public final int foreground;
        public final int title;
        public final boolean premium;

        private ComponentName componentName;

        public ComponentName getComponentName(Context ctx) {
            if (componentName == null) {
                componentName = new ComponentName(ctx.getPackageName(), "org.telegram.messenger." + key);
            }
            return componentName;
        }

        LauncherIcon(String key, int background, int foreground, int title) {
            this(key, background, foreground, title, false);
        }

        LauncherIcon(String key, int background, int foreground, int title, boolean premium) {
            this.key = key;
            this.background = background;
            this.foreground = foreground;
            this.title = title;
            this.premium = premium;
        }

        LauncherIcon(String key, int background, String pureName) { // PURE
            this(key, background, R.drawable.pure_icon_empty, 0, false);
            this.pureName = pureName;
        }

        private String pureName;

        public String getTitle() { // PURE
            return pureName != null ? org.puregram.core.PureStrings.get("interface.appIcons." + pureName) : org.telegram.messenger.LocaleController.getString(title);
        }
    }
}
