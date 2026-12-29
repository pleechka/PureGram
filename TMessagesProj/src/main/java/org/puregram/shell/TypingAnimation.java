package org.puregram.shell;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;

public final class TypingAnimation {

    private final View host;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private ValueAnimator animator;
    private long last;

    private String preset;
    private float amount;
    private float progress;

    public TypingAnimation(View host) {
        this.host = host;
        paint.setStyle(Paint.Style.STROKE);
    }

    public static boolean enabled() {
        return ShellSettings.typing.get() && !LiteMode.isPowerSaverApplied() && SharedConfig.animationsEnabled();
    }

    public void typed() {
        if (!enabled()) {
            return;
        }
        final long now = SystemClock.elapsedRealtime();
        final float duration = .45f - .3f * ShellSettings.typingSpeed.get() / 100f;
        if (now - last < Math.max(120, duration * 600)) {
            return;
        }
        last = now;
        preset = ShellSettings.typingPreset.get();
        amount = ShellSettings.typingIntensity.get() / 100f;
        if (animator != null) {
            animator.cancel();
        }
        animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration((long) (duration * 1000));
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            host.invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (animator == animation) {
                    animator = null;
                    host.invalidate();
                }
            }
        });
        animator.start();
    }

    private float bump() {
        return (float) Math.sin(Math.PI * progress);
    }

    public boolean running() {
        return animator != null;
    }

    public void transform(Canvas canvas, float cx, float cy, boolean background) {
        if (animator == null) {
            return;
        }
        final float bump = bump();
        float scale = 1;
        float dx = 0;
        float dy = 0;
        switch (preset) {
            case "pulse":
                scale = 1 + (.02f + .06f * amount) * bump;
                break;
            case "wave":
                dy = background ? 0 : -dpf2(1 + 4 * amount) * bump;
                break;
            case "panelWave":
                dy = -dpf2(1 + 4 * amount) * bump;
                break;
            case "shake":
                dx = (float) Math.sin(progress * Math.PI * 4) * dpf2(1 + 3 * amount) * (1 - progress);
                break;
            case "custom":
                scale = 1 + .04f * ShellSettings.typingScale.get() / 100f * bump;
                dy = -dpf2(4 * ShellSettings.typingOffset.get() / 100f) * bump;
                break;
        }
        canvas.translate(dx, dy);
        canvas.scale(scale, scale, cx, cy);
    }

    public void glow(Canvas canvas, android.graphics.Rect bounds, float radius, Theme.ResourcesProvider resources) {
        if (animator == null || !"neon".equals(preset) && !"custom".equals(preset)) {
            return;
        }
        final float strength = (.25f + .6f * ShellSettings.typingGlow.get() / 100f) * bump();
        final int color = Theme.getColor(Theme.key_chat_messagePanelSend, resources);
        rect.set(bounds);
        for (int i = 3; i >= 1; i--) {
            paint.setStrokeWidth(dpf2(1.5f * i));
            paint.setColor(Theme.multAlpha(color, strength / i));
            final float r = Math.min(radius, rect.height() / 2f);
            canvas.drawRoundRect(rect, r, r, paint);
        }
    }
}
