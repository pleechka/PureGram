package org.puregram.camera;

import static org.puregram.core.PureStrings.get;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.Components.LayoutHelper;

import java.lang.ref.WeakReference;
import java.util.Locale;

public final class RoundPanel extends FrameLayout {

    public interface Zoom {
        void set(float ratio, boolean finished);
    }

    private static WeakReference<RoundPanel> current = new WeakReference<>(null);

    private final int account;
    private final View buttons;
    private final View circle;
    private final ImageView maskButton;
    private final Zoom zoom;
    private final Runnable countdownStarted;
    private final Bar bar;
    private final TextView counter;
    private final ViewTreeObserver.OnPreDrawListener follow = () -> {
        setAlpha(getButtonsAlpha());
        return true;
    };
    private MaskChips chips;
    private boolean rear;
    private boolean active;

    public RoundPanel(Context context, int account, View buttons, View circle, ImageView maskButton, Zoom zoom, Runnable countdownStarted) {
        super(context);
        this.account = account;
        this.buttons = buttons;
        this.circle = circle;
        this.maskButton = maskButton;
        this.zoom = zoom;
        this.countdownStarted = countdownStarted;

        maskButton.setScaleType(ImageView.ScaleType.CENTER);
        maskButton.setImageResource(R.drawable.msg_mask);
        maskButton.setContentDescription(get("cameraMasks.masks.title"));
        maskButton.setOnClickListener(v -> toggleChips());

        bar = new Bar(context);
        bar.setVisibility(GONE);
        addView(bar, LayoutHelper.createFrame(240, 40, Gravity.CENTER_HORIZONTAL | Gravity.TOP));

        counter = new TextView(context);
        counter.setTextColor(0xFFFFFFFF);
        counter.setTextSize(96);
        counter.setTypeface(AndroidUtilities.bold());
        counter.setGravity(Gravity.CENTER);
        counter.setShadowLayer(dp(6), 0, 0, 0x80000000);
        counter.setVisibility(GONE);
        addView(counter, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 160, Gravity.CENTER));
        current = new WeakReference<>(this);
        update(false, false);
    }

    public static void countdown() {
        AndroidUtilities.runOnUIThread(() -> {
            final RoundPanel panel = current.get();
            if (panel != null) {
                panel.countdownStarted.run();
                panel.count(3);
            }
        });
    }

    private float getButtonsAlpha() {
        return buttons.getAlpha();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(follow);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        getViewTreeObserver().removeOnPreDrawListener(follow);
    }

    private void count(int value) {
        if (value == 0 || getVisibility() != VISIBLE || !isShown()) {
            counter.setVisibility(GONE);
            return;
        }
        counter.setText(String.valueOf(value));
        counter.setVisibility(VISIBLE);
        counter.setAlpha(1);
        counter.setScaleX(1.2f);
        counter.setScaleY(1.2f);
        counter.animate().alpha(0.2f).scaleX(0.8f).scaleY(0.8f).setDuration(950).start();
        AndroidUtilities.runOnUIThread(() -> count(value - 1), 1000);
    }

    private void toggleChips() {
        if (chips == null) {
            chips = new MaskChips(getContext(), account);
            chips.setVisibility(GONE);
            addView(chips, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 64, Gravity.BOTTOM, 12, 0, 12, 64));
        }
        chips.fill();
        chips.setVisibility(chips.getVisibility() == VISIBLE ? GONE : VISIBLE);
        updateBar();
    }

    public void update(boolean active, boolean rear) {
        this.active = active;
        this.rear = rear;
        maskButton.setVisibility(active && Masks.available(account, false) ? VISIBLE : GONE);
        if (!active && chips != null) {
            chips.setVisibility(GONE);
        }
        updateBar();
    }

    private void updateBar() {
        bar.setVisibility(active && rear && CameraSettings.zoomSlider.get() && bar.highest > bar.lowest && (chips == null || chips.getVisibility() != VISIBLE) ? VISIBLE : GONE);
    }

    public void setZoom(float ratio, float lowest, float highest) {
        bar.lowest = lowest;
        bar.highest = highest;
        if (!bar.dragging) {
            bar.ratio = ratio;
            bar.invalidate();
        }
        updateBar();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        final int y = Math.min(getHeight() / 2 + circle.getMeasuredHeight() / 2 + dp(4), getHeight() - dp(64) - bar.getMeasuredHeight());
        bar.offsetTopAndBottom(y - bar.getTop());
    }

    private final class Bar extends View {
        private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private float ratio = 1;
        private float lowest = 1;
        private float highest = 1;
        private boolean dragging;

        Bar(Context context) {
            super(context);
            background.setColor(0x66000000);
            track.setColor(0x80FFFFFF);
            track.setStrokeWidth(dp(2));
            thumb.setColor(0xFFFFFFFF);
            text.setColor(0xFF000000);
            text.setTextSize(dp(11));
            text.setTypeface(AndroidUtilities.bold());
            text.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float middle = getHeight() / 2f;
            final float inset = dp(26);
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), middle, middle, background);
            canvas.drawLine(inset, middle, getWidth() - inset, middle, track);
            final float position = (float) (Math.log(ratio / lowest) / Math.log(highest / lowest));
            final float x = inset + (getWidth() - inset * 2) * Math.max(0, Math.min(1, position));
            canvas.drawRoundRect(x - dp(20), middle - dp(13), x + dp(20), middle + dp(13), dp(13), dp(13), thumb);
            canvas.drawText(String.format(Locale.getDefault(), "%.1f×", ratio), x, middle - (text.ascent() + text.descent()) / 2, text);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            final int action = event.getActionMasked();
            final boolean finished = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
            dragging = !finished;
            final float inset = dp(26);
            final float position = Math.max(0, Math.min(1, (event.getX() - inset) / (getWidth() - inset * 2)));
            ratio = (float) (lowest * Math.pow(highest / lowest, position));
            if (Math.abs(ratio - 1) < 0.06f) {
                ratio = 1;
            }
            zoom.set(ratio, finished);
            invalidate();
            return true;
        }
    }
}
