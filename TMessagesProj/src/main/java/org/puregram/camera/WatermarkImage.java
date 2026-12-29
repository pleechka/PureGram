package org.puregram.camera;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import org.puregram.core.Setting;

public final class WatermarkImage {

    public static final String[] FONTS = {"regular", "bold", "mono", "italic"};
    public static final String[] COLORS = {"white", "black", "red", "yellow"};
    public static final String[] ROUND_PLACES = {"bottom", "top", "center"};
    public static final String[] PHOTO_PLACES = {"bottomRight", "bottomLeft", "topRight", "topLeft", "center"};
    public static final int ROUND_LENGTH = 48;
    public static final int PHOTO_LENGTH = 40;

    private final String text;
    private final String font;
    private final String color;
    private final String place;
    private final float opacity;
    private final float size;
    private final boolean tiled;
    final String key;

    private WatermarkImage(Setting.Str text, int length, Setting.Str font, Setting.Str color, Setting.Str place, Setting.Num opacity, Setting.Num size, boolean tiled) {
        final String value = text.get().trim();
        this.text = value.substring(0, value.offsetByCodePoints(0, Math.min(length, value.codePointCount(0, value.length()))));
        this.font = font.get();
        this.color = color.get();
        this.place = place.get();
        this.opacity = Math.max(10, Math.min(100, opacity.value())) / 100;
        this.size = Math.max(2, Math.min(12, size.value()));
        this.tiled = tiled;
        key = this.text + '|' + this.font + '|' + this.color + '|' + this.place + '|' + this.opacity + '|' + this.size + '|' + tiled;
    }

    public static WatermarkImage round() {
        if (!CameraSettings.watermark.get()) {
            return null;
        }
        final WatermarkImage result = new WatermarkImage(CameraSettings.watermarkText, ROUND_LENGTH, CameraSettings.watermarkFont, CameraSettings.watermarkColor, CameraSettings.watermarkPosition, CameraSettings.watermarkOpacity, CameraSettings.watermarkSize, false);
        return result.text.isEmpty() ? null : result;
    }

    public static WatermarkImage photo() {
        if (!CameraSettings.photoMark.get()) {
            return null;
        }
        final WatermarkImage result = new WatermarkImage(CameraSettings.photoText, PHOTO_LENGTH, CameraSettings.photoFont, CameraSettings.photoColor, CameraSettings.photoPosition, CameraSettings.photoOpacity, CameraSettings.photoSize, CameraSettings.photoTiled.get());
        return result.text.isEmpty() ? null : result;
    }

    public static String photoKey() {
        final WatermarkImage mark = photo();
        return mark == null ? "" : "?mark=" + Integer.toHexString(mark.key.hashCode());
    }

    public static Bitmap onPhoto(Bitmap source) {
        final WatermarkImage mark = source == null ? null : photo();
        if (mark == null) {
            return source;
        }
        Bitmap result = source;
        if (!source.isMutable()) {
            result = source.copy(Bitmap.Config.ARGB_8888, true);
            if (result == null) {
                return source;
            }
        }
        mark.drawPhoto(new Canvas(result), result.getWidth(), result.getHeight());
        return result;
    }

    private Paint paint(float size) {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        paint.setTextSize(size);
        switch (font) {
            case "regular":
                paint.setTypeface(Typeface.DEFAULT);
                break;
            case "mono":
                paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
                break;
            case "italic":
                paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.ITALIC));
                break;
            default:
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                break;
        }
        return paint;
    }

    private static int withAlpha(int color, float alpha) {
        return Color.argb(Math.round(alpha * 255), Color.red(color), Color.green(color), Color.blue(color));
    }

    private void draw(Canvas canvas, float x, float top, Paint paint) {
        final float y = top - paint.ascent();
        final int fill = color.equals("black") ? Color.BLACK : color.equals("red") ? 0xFFFF3B30 : color.equals("yellow") ? 0xFFFFD600 : Color.WHITE;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(paint.getTextSize() * 0.05f);
        paint.setColor(withAlpha(color.equals("white") ? Color.BLACK : Color.WHITE, opacity * 0.8f));
        canvas.drawText(text, x, y, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(fill, opacity));
        canvas.drawText(text, x, y, paint);
    }

    private static float height(Paint paint) {
        return paint.descent() - paint.ascent();
    }

    Bitmap bitmap(int width, int height) {
        final Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        drawRound(new Canvas(result), Math.min(width, height));
        return result;
    }

    void drawRound(Canvas canvas, float side) {
        final float radius = side / 2;
        final float inset = side * 0.14f;
        float textSize = Math.max(8, side * size / 100);
        Paint paint = paint(textSize);
        for (int i = 0; i < 8; i++) {
            final float dy = place.equals("center") ? height(paint) / 2 : radius - inset;
            final float usable = Math.max(1, 2 * (float) Math.sqrt(Math.max(0, radius * radius - dy * dy)) - 0.5f * textSize);
            final float width = paint.measureText(text);
            if (width <= usable || textSize <= 6) {
                break;
            }
            textSize = Math.max(6, textSize * usable / width);
            paint = paint(textSize);
        }
        final float top = place.equals("top") ? inset : place.equals("center") ? (side - height(paint)) / 2 : side - inset - height(paint);
        draw(canvas, (side - paint.measureText(text)) / 2, top, paint);
    }

    void drawPhoto(Canvas canvas, float width, float height) {
        final Paint paint = paint(Math.max(10, Math.min(width, height) * size / 100));
        final float w = paint.measureText(text);
        final float h = height(paint);
        final float margin = paint.getTextSize() * 0.8f;
        if (tiled) {
            canvas.save();
            canvas.translate(width / 2, height / 2);
            canvas.rotate(-30);
            final float extent = width + height;
            for (float y = -extent; y < extent; y += h + paint.getTextSize() * 2.5f) {
                for (float x = -extent; x < extent; x += w + paint.getTextSize() * 2.5f) {
                    draw(canvas, x, y, paint);
                }
            }
            canvas.restore();
            return;
        }
        final float x = place.equals("center") ? (width - w) / 2 : place.endsWith("Left") ? margin : width - w - margin;
        final float y = place.equals("center") ? (height - h) / 2 : place.startsWith("top") ? margin : height - h - margin;
        draw(canvas, x, y, paint);
    }
}
