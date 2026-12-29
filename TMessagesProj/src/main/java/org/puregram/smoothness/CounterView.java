package org.puregram.smoothness;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

@SuppressLint("ViewConstructor")
final class CounterView extends TextView {

    private static final int HEIGHT = 14;

    private double time;
    private int shown;
    private int lost;
    private int total;

    CounterView(Context context) {
        super(context);
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10);
        setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        setGravity(Gravity.CENTER);
        setIncludeFontPadding(false);
        setTextColor(0xFFFFFFFF);
        setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(HEIGHT / 2f), 0xA6000000));
        setPadding(AndroidUtilities.dp(6), 0, AndroidUtilities.dp(6), 0);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setText("–");
    }

    FrameLayout.LayoutParams place() {
        final FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, AndroidUtilities.dp(HEIGHT), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        params.topMargin = Math.max(0, AndroidUtilities.statusBarHeight - AndroidUtilities.dp(HEIGHT / 2f));
        return params;
    }

    void add(double duration, int frames) {
        time += duration;
        shown++;
        lost += frames - 1;
        if (time >= 500) {
            total += lost;
            setText(Math.round(shown * 1000 / time) + " · −" + total);
            setTextColor(lost == 0 ? 0xFFFFFFFF : 0xFFFF9E40);
            time = 0;
            shown = 0;
            lost = 0;
        }
    }

    void rest() {
        total += lost;
        time = 0;
        shown = 0;
        lost = 0;
        setTextColor(0x99FFFFFF);
    }
}
