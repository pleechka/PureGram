package org.puregram.look;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;

public final class Bubbles {

    private static final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF bounds = new RectF();
    private static final Matrix matrix = new Matrix();
    private static int version = 1;

    static {
        outline.setStyle(Paint.Style.STROKE);
        rim.setStyle(Paint.Style.STROKE);
        sheen.setShader(new LinearGradient(0, 0, 0, 1, new int[]{0x38FFFFFF, 0x0CFFFFFF, 0x00FFFFFF, 0x18FFFFFF}, new float[]{0, .35f, .7f, 1}, Shader.TileMode.CLAMP));
        rim.setShader(new LinearGradient(0, 0, 0, 1, new int[]{0xB0FFFFFF, 0x30FFFFFF, 0x24FFFFFF, 0x80FFFFFF}, new float[]{0, .3f, .7f, 1}, Shader.TileMode.CLAMP));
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

    static boolean isGlass() {
        return LookSettings.bubbles.get() && "glass".equals(LookSettings.bubbleStyle.get());
    }

    public static int padding() {
        return LookSettings.bubbles.get() ? AndroidUtilities.dp(extraPadding()) : 0;
    }

    private static int extraPadding() {
        return Math.max(4, Math.min(24, LookSettings.bubblePadding.get())) - 11;
    }

    private static int opacity() {
        if (isGlass()) {
            return 8 + 60 * (100 - LookSettings.bubbleGlass.get()) / 100;
        }
        return LookSettings.bubbles.get() ? LookSettings.bubbleOpacity.get() : 100;
    }

    public static boolean hasOutline() {
        return LookSettings.bubbles.get() && (LookSettings.outlineOpacity.get() > 0 || isGlass());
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

    private static void drawGlass(Canvas canvas, Path path, int alpha) {
        path.computeBounds(bounds, true);
        matrix.setScale(1, Math.max(1, bounds.height()));
        matrix.postTranslate(0, bounds.top);
        sheen.getShader().setLocalMatrix(matrix);
        rim.getShader().setLocalMatrix(matrix);
        sheen.setAlpha(alpha);
        rim.setAlpha(alpha);
        rim.setStrokeWidth(AndroidUtilities.dpf2(1));
        canvas.drawPath(path, sheen);
        canvas.drawPath(path, rim);
    }

    public static void drawOutline(Canvas canvas, Path path, boolean out, int alpha, Theme.ResourcesProvider resources) {
        if (isGlass()) {
            drawGlass(canvas, path, alpha);
        }
        if (LookSettings.outlineOpacity.get() <= 0) {
            return;
        }
        final int color = LookSettings.color(LookSettings.outlineColor);
        outline.setColor(color != 0 ? color : Theme.getColor(out ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn, resources));
        outline.setAlpha(alpha * LookSettings.outlineOpacity.get() / 100);
        outline.setStrokeWidth(AndroidUtilities.dpf2(Math.max(0.5f, LookSettings.outlineWidth.get())));
        canvas.drawPath(path, outline);
    }

    public static int margin(boolean wide, int standard, int available) {
        int margin = wide ? 40 : standard;
        if (LookSettings.bubbles.get()) {
            margin += Math.max(0, extraPadding()) * 2;
        }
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
