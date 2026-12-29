package org.puregram.usage;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;

@SuppressLint("ViewConstructor")
final class ChartView extends View {

    static final class Bar {
        final String title;
        final int value;

        Bar(String title, int value) {
            this.title = title;
            this.value = value;
        }
    }

    private final Theme.ResourcesProvider resources;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private ArrayList<Bar> bars = new ArrayList<>();
    private int selected = -1;

    ChartView(Context context, Theme.ResourcesProvider resources) {
        super(context);
        this.resources = resources;
    }

    void set(ArrayList<Bar> value) {
        if (value.size() != bars.size() || !value.isEmpty() && !value.get(0).title.equals(bars.get(0).title)) {
            selected = -1;
        }
        bars = value;
        final StringBuilder description = new StringBuilder();
        for (Bar bar : bars) {
            description.append(bar.title).append(": ").append(bar.value).append(", ");
        }
        setContentDescription(description);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), AndroidUtilities.dp(196));
    }

    private float slot() {
        return Math.min(AndroidUtilities.dp(44), Math.max(1f, getWidth() - AndroidUtilities.dp(82)) / Math.max(1, bars.size()));
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent event) {
        if (bars.isEmpty()) {
            return false;
        }
        if (event.getAction() == MotionEvent.ACTION_UP) {
            selected = Math.max(0, Math.min(bars.size() - 1, (int) ((event.getX() - AndroidUtilities.dp(21)) / slot())));
            invalidate();
        }
        return true;
    }

    private static int scale(int value) {
        for (int step = 1; ; step *= 10) {
            for (int factor : new int[]{1, 2, 5}) {
                if (step * factor >= value) {
                    return step * factor;
                }
            }
        }
    }

    private float draw(Canvas canvas, String value, float x, float y, int size, int color, boolean bold) {
        text.setTextSize(AndroidUtilities.dp(size));
        text.setTypeface(bold ? AndroidUtilities.bold() : null);
        text.setColor(Theme.getColor(color, resources));
        canvas.drawText(value, x, y, text);
        return text.measureText(value);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bars.isEmpty()) {
            return;
        }
        final int dp = AndroidUtilities.dp(1);
        final float left = 21 * dp;
        final float right = Math.max(left + dp, getWidth() - 61 * dp);
        final float top = 62 * dp;
        final float bottom = getHeight() - 34 * dp;
        final float slot = slot();
        final int chosen = selected < 0 ? bars.size() - 1 : selected;
        int most = 0;
        for (Bar bar : bars) {
            most = Math.max(most, bar.value);
        }
        final int scale = scale(most);

        final float width = draw(canvas, String.valueOf(bars.get(chosen).value), left, 34 * dp, 22, Theme.key_windowBackgroundWhiteBlackText, true);
        draw(canvas, bars.get(chosen).title, left + width + 8 * dp, 34 * dp, 14, Theme.key_windowBackgroundWhiteGrayText2, false);

        for (int mark = 0; mark < 2; mark++) {
            final float y = mark == 0 ? top : bottom;
            paint.setColor(Theme.getColor(Theme.key_divider, resources));
            canvas.drawRect(left, y, right, y + 1, paint);
            draw(canvas, String.valueOf(mark == 0 ? scale : 0), right + 6 * dp, y + 4 * dp, 12, Theme.key_windowBackgroundWhiteGrayText2, false);
        }

        final float thickness = Math.max(2 * dp, Math.min(24 * dp, slot - 2 * dp));
        final int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, resources);
        for (int i = 0; i < bars.size(); i++) {
            if (bars.get(i).value <= 0) {
                continue;
            }
            final float height = Math.max(2 * dp, (bottom - top) * bars.get(i).value / scale);
            final float x = left + slot * i + (slot - thickness) / 2;
            final float radius = Math.min(4 * dp, Math.min(thickness / 2, height));
            paint.setColor(accent);
            paint.setAlpha(i == chosen ? 255 : 115);
            path.rewind();
            path.addRoundRect(new RectF(x, bottom - height, x + thickness, bottom), new float[]{radius, radius, radius, radius, 0, 0, 0, 0}, Path.Direction.CW);
            canvas.drawPath(path, paint);
        }

        final float first = draw(canvas, bars.get(0).title, left, bottom + 20 * dp, 12, Theme.key_windowBackgroundWhiteGrayText2, false);
        if (bars.size() > 1) {
            final String last = bars.get(bars.size() - 1).title;
            draw(canvas, last, Math.max(left + first + 12 * dp, left + slot * bars.size() - text.measureText(last)), bottom + 20 * dp, 12, Theme.key_windowBackgroundWhiteGrayText2, false);
        }
    }
}
