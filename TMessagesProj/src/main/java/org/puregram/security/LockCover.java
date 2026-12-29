package org.puregram.security;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.puregram.core.PureStrings;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

public final class LockCover extends LinearLayout {

    public LockCover(Context context, Theme.ResourcesProvider resources, String title, Runnable open, String closeTitle, Runnable close) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setClickable(true);
        setFocusable(true);
        setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite, resources) | 0xff000000);
        setElevation(AndroidUtilities.dp(200));
        setOutlineProvider(null);

        final ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.large_locked_post);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resources), PorterDuff.Mode.SRC_IN));
        addView(icon, LayoutHelper.createLinear(48, 48, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 16));

        final TextView text = new TextView(context);
        text.setText(title);
        text.setGravity(Gravity.CENTER);
        text.setTypeface(AndroidUtilities.bold());
        text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        text.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources));
        addView(text, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 24, 0, 24, 20));

        if (open != null) {
            final TextView button = button(context, resources, PureStrings.get("security.chatLock.coverUnlock"), open);
            button.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText, resources));
            button.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(22), Theme.getColor(Theme.key_featuredStickers_addButton, resources), Theme.getColor(Theme.key_featuredStickers_addButtonPressed, resources)));
            addView(button, LayoutHelper.createLinear(220, 44, Gravity.CENTER_HORIZONTAL));
        }
        if (close != null) {
            final TextView button = button(context, resources, closeTitle, close);
            button.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resources));
            addView(button, LayoutHelper.createLinear(220, 44, Gravity.CENTER_HORIZONTAL, 0, 8, 0, 0));
        }
    }

    private static TextView button(Context context, Theme.ResourcesProvider resources, String title, Runnable action) {
        final TextView button = new TextView(context);
        button.setText(title);
        button.setGravity(Gravity.CENTER);
        button.setTypeface(AndroidUtilities.bold());
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final View parent = getParent() instanceof View ? (View) getParent() : null;
        final int width = Math.max(MeasureSpec.getSize(widthMeasureSpec), parent == null ? 0 : parent.getMeasuredWidth());
        final int height = Math.max(MeasureSpec.getSize(heightMeasureSpec), parent == null ? 0 : parent.getMeasuredHeight());
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        setTranslationX(-l);
        setTranslationY(-t);
    }
}
