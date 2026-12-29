package org.puregram.look;

import android.graphics.Color;

import androidx.core.graphics.ColorUtils;

public final class Glass {

    private Glass() {
    }

    public static int color(int original) {
        final int alpha = Color.alpha(original);
        if (alpha == 0 || LookSettings.glassFollow.get()) {
            return original;
        }
        int result = original;
        final int tint = LookSettings.color(LookSettings.glassColor);
        if (tint != 0) {
            result = ColorUtils.blendARGB(original | 0xff000000, tint | 0xff000000, LookSettings.glassColorIntensity.get() / 100f);
        }
        float target = alpha;
        final int transparency = LookSettings.glassTransparency.get();
        if (alpha < 255 && transparency < 50) {
            target = alpha + (250 - alpha) * (50 - transparency) / 50f;
        } else if (alpha < 255 && transparency > 50) {
            target = alpha + (alpha * .12f - alpha) * (transparency - 50) / 50f;
        }
        return ColorUtils.setAlphaComponent(result, Math.max(0, Math.min(255, Math.round(target))));
    }

    public static float radius(float original) {
        return LookSettings.glassFollow.get() ? original : original * LookSettings.glassRadius.get() / 100f;
    }
}
