package org.puregram.look;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;

public final class Bubbles {

    private static final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static int version = 1;

    static {
        outline.setStyle(Paint.Style.STROKE);
    }

    private Bubbles() {
    }

    static void changed() {
        version++;
    }

    public static int cacheKey(int radius) {
        return LookSettings.bubbles.get() ? radius + version * 10000 : radius;
    }

    public static int radius(boolean out) {
        return LookSettings.bubbles.get() ? (out ? LookSettings.outgoingRadius : LookSettings.incomingRadius).get() : SharedConfig.bubbleRadius;
    }

    public static boolean noTails() {
        return LookSettings.bubbles.get() && LookSettings.hideTails.get();
    }

    private static int opacity() {
        return LookSettings.bubbles.get() ? LookSettings.bubbleOpacity.get() : 100;
    }

    public static boolean hasOutline() {
        return LookSettings.bubbles.get() && LookSettings.outlineOpacity.get() > 0;
    }

    public static void draw(Canvas canvas, Drawable background, boolean selected) {
        final int opacity = opacity();
        if (opacity >= 100 || selected) {
            background.draw(canvas);
            return;
        }
        final int alpha = background.getAlpha();
        background.setAlpha(alpha * opacity / 100);
        background.draw(canvas);
        background.setAlpha(alpha);
    }

    public static void draw(Canvas canvas, Path path, Paint paint, boolean own, boolean selected) {
        final int opacity = opacity();
        if (!own || opacity >= 100 || selected) {
            canvas.drawPath(path, paint);
            return;
        }
        final int alpha = paint.getAlpha();
        paint.setAlpha(alpha * opacity / 100);
        canvas.drawPath(path, paint);
        paint.setAlpha(alpha);
    }

    public static void drawOutline(Canvas canvas, Path path, boolean out, int alpha, Theme.ResourcesProvider resources) {
        final int color = LookSettings.color(LookSettings.outlineColor);
        outline.setColor(color != 0 ? color : Theme.getColor(out ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn, resources));
        outline.setAlpha(alpha * LookSettings.outlineOpacity.get() / 100);
        outline.setStrokeWidth(AndroidUtilities.dpf2(Math.max(0.5f, LookSettings.outlineWidth.get())));
        canvas.drawPath(path, outline);
    }

    public static int margin(boolean wide, int standard, int available) {
        int margin = wide ? 40 : standard;
        if (LookSettings.bubbles.get() && LookSettings.bubbleWidth.get() < 100) {
            final int width = (int) (available / AndroidUtilities.density) - margin;
            margin += width * (100 - Math.max(40, LookSettings.bubbleWidth.get())) / 100;
        }
        return margin;
    }

    public static int photoWidth(int width) {
        return LookSettings.bubbles.get() && LookSettings.bubbleWidth.get() < 100 ? width * Math.max(40, LookSettings.bubbleWidth.get()) / 100 : width;
    }
}
