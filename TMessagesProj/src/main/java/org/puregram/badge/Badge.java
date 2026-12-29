package org.puregram.badge;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.text.style.ReplacementSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

public final class Badge extends ReplacementSpan {

    static final int USER = 1;
    static final int TEAM = 2;

    private static final float LEFT = 308;
    private static final float TOP = 271;
    private static final float WIDTH = 695;
    private static final float HEIGHT = 769;
    private static final float SCALE = 0.94f;
    private static final Path mark = mark();

    final int kind;
    final int account;
    final long dialogId;
    final boolean tappable;
    private final int colorKey;
    private final Theme.ResourcesProvider resources;
    private final Path path = new Path();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float size;
    private float drawnX = Float.NaN;

    Badge(int kind, int account, long dialogId, boolean tappable, int colorKey, Theme.ResourcesProvider resources) {
        this.kind = kind;
        this.account = account;
        this.dialogId = dialogId;
        this.tappable = tappable;
        this.colorKey = colorKey;
        this.resources = resources;
    }

    static float width(int kind, float textSize) {
        final float size = textSize * SCALE;
        return AndroidUtilities.dp(4) + (kind == TEAM ? size : size * WIDTH / HEIGHT);
    }

    boolean contains(float x) {
        final float slop = AndroidUtilities.dp(6);
        return !Float.isNaN(drawnX) && x >= drawnX - slop && x <= drawnX + width(kind, size / SCALE) + slop;
    }

    @Override
    public int getSize(@NonNull Paint paint, CharSequence text, int start, int end, @Nullable Paint.FontMetricsInt metrics) {
        return (int) Math.ceil(width(kind, paint.getTextSize()));
    }

    @Override
    public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, @NonNull Paint paint) {
        final float needed = paint.getTextSize() * SCALE;
        if (size != needed) {
            size = needed;
            fill(path, kind, size);
        }
        drawnX = x;
        fill.setColor(colorKey < 0 ? paint.getColor() : Theme.getColor(colorKey, resources));
        if (colorKey >= 0) {
            fill.setAlpha(fill.getAlpha() * paint.getAlpha() / 255);
        }
        canvas.save();
        canvas.translate(x + AndroidUtilities.dp(4), y - paint.getTextSize() * 0.36f - size / 2);
        canvas.drawPath(path, fill);
        canvas.restore();
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Badge)) {
            return false;
        }
        final Badge badge = (Badge) other;
        return badge.kind == kind && badge.account == account && badge.dialogId == dialogId && badge.colorKey == colorKey && badge.tappable == tappable;
    }

    @Override
    public int hashCode() {
        return (int) (dialogId ^ dialogId >>> 32) * 31 + kind;
    }

    static final class Picture extends Drawable {
        private final Path path = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;

        Picture(int kind, int size, int color) {
            this.size = size;
            paint.setColor(color);
            fill(path, kind, size);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            canvas.save();
            canvas.translate(getBounds().centerX() - size / 2f, getBounds().centerY() - size / 2f);
            canvas.drawPath(path, paint);
            canvas.restore();
        }

        @Override
        public int getIntrinsicWidth() {
            return size;
        }

        @Override
        public int getIntrinsicHeight() {
            return size;
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static void fill(Path path, int kind, float size) {
        path.reset();
        path.setFillType(Path.FillType.EVEN_ODD);
        final Matrix matrix = new Matrix();
        matrix.setTranslate(-LEFT, -TOP);
        if (kind == TEAM) {
            final float center = size / 2;
            for (int i = 0; i < 180; i++) {
                final double angle = i / 180.0 * Math.PI * 2;
                final double radius = center * (0.94 + 0.06 * Math.cos(angle * 10));
                final float x = (float) (center + radius * Math.sin(angle));
                final float y = (float) (center - radius * Math.cos(angle));
                if (i == 0) {
                    path.moveTo(x, y);
                } else {
                    path.lineTo(x, y);
                }
            }
            path.close();
            final float scale = size * 0.56f / HEIGHT;
            matrix.postScale(scale, scale);
            matrix.postTranslate(center - WIDTH * scale / 2, center - HEIGHT * scale / 2);
        } else {
            final float scale = size / HEIGHT;
            matrix.postScale(scale, scale);
        }
        path.addPath(mark, matrix);
    }

    private static Path mark() {
        final Path path = new Path();
        path.moveTo(1003, 271);
        path.lineTo(548, 311);
        path.cubicTo(410, 323, 310, 401, 309, 536);
        path.cubicTo(308, 608, 339, 666, 389, 697);
        path.cubicTo(350, 729, 328, 768, 328, 817);
        path.lineTo(328, 1040);
        path.lineTo(455, 998);
        path.cubicTo(502, 983, 524, 957, 524, 913);
        path.lineTo(524, 797);
        path.cubicTo(594, 792, 645, 795, 694, 791);
        path.cubicTo(834, 778, 941, 690, 941, 553);
        path.cubicTo(941, 508, 929, 471, 905, 435);
        path.close();
        path.moveTo(475, 655);
        path.lineTo(475, 526);
        path.cubicTo(475, 488, 501, 460, 541, 460);
        path.lineTo(695, 460);
        path.cubicTo(754, 460, 797, 496, 797, 548);
        path.cubicTo(797, 604, 752, 648, 679, 648);
        path.lineTo(596, 648);
        path.lineTo(511, 711);
        path.lineTo(530, 648);
        path.close();
        return path;
    }
}
