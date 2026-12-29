package org.puregram.shell;

import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;

public final class Avatars {

    private static float keep = read();
    private static boolean roundForums = ShellSettings.roundInForums.get();
    private static int ring = readRing();

    private Avatars() {
    }

    private static float read() {
        try {
            return 1f - Math.max(0, Math.min(100, Integer.parseInt(ShellSettings.avatarCorners.get()))) / 100f;
        } catch (NumberFormatException e) {
            return 1f;
        }
    }

    private static int readRing() {
        return org.puregram.look.LookSettings.color(ShellSettings.storyRingColor);
    }

    static boolean onSetting(Setting<?> setting) {
        if (setting != null && setting != ShellSettings.avatarCorners && setting != ShellSettings.roundInForums && setting != ShellSettings.storyRingColor) {
            return false;
        }
        keep = read();
        roundForums = ShellSettings.roundInForums.get();
        ring = readRing();
        AndroidUtilities.runOnUIThread(() -> {
            org.telegram.ui.Stories.StoriesUtilities.pureResetRings();
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
        });
        return true;
    }

    public static boolean changed() {
        return keep < 1f;
    }

    private static final ThreadLocal<int[]> buffer = ThreadLocal.withInitial(() -> new int[4]);

    public static int[] radius(int[] radius, float width, float height, boolean avatar) {
        if (!avatar || keep >= 1f || width <= 0 || Math.abs(width - height) > 2) {
            return radius;
        }
        final int limit = Math.round(Math.min(width, height) / 2f * keep);
        if (radius[0] <= limit && radius[1] <= limit && radius[2] <= limit && radius[3] <= limit) {
            return radius;
        }
        final int[] result = buffer.get();
        for (int i = 0; i < 4; i++) {
            result[i] = Math.min(radius[i], limit);
        }
        return result;
    }

    public static float corner(float size) {
        return size / 2f * keep;
    }

    public static boolean forum(boolean forum) {
        return forum && !roundForums;
    }

    public static int forumRadius(boolean forum, int forumRadius, int round) {
        return forum(forum) ? forumRadius : round;
    }

    public static float ringRadius(android.graphics.RectF rect, boolean forum) {
        final float side = Math.min(rect.width(), rect.height());
        final float half = side / 2f;
        final float current = forum ? side * .32f : half;
        if (keep >= 1f) {
            return current;
        }
        return Math.min(current, half * keep + AndroidUtilities.dp(3));
    }

    public static int ring(int color) {
        return ring == 0 ? color : ring;
    }

    public static boolean noRings() {
        return ShellSettings.hideStoryRings.get();
    }
}
