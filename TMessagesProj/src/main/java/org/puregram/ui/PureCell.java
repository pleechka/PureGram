package org.puregram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.SettingsActivity;

import java.util.HashSet;

public class PureCell extends LinearLayout implements Theme.Colorable {

    private final Theme.ResourcesProvider resourcesProvider;
    private final FrameLayout iconLayout;
    private final ImageView iconView;
    private final SettingsActivity.SettingCell.Background iconBackground = new SettingsActivity.SettingCell.Background();
    private final TextView titleView;
    private final TextView infoView;
    private final TextView valueView;
    private final Switch switchView;
    private final ImageView checkView;

    private Row row;
    private boolean divider;

    public PureCell(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setOrientation(HORIZONTAL);
        setMinimumHeight(dp(50));
        setWillNotDraw(false);
        final boolean rtl = LocaleController.isRTL;
        final int start = rtl ? Gravity.RIGHT : Gravity.LEFT;

        iconLayout = new FrameLayout(context);
        iconView = new ImageView(context);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconLayout.addView(iconView, LayoutHelper.createFrame(24, 24, Gravity.CENTER));

        final LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        titleView = new org.telegram.ui.Components.AnimatedEmojiSpan.TextViewEmojis(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        titleView.setGravity(start);
        texts.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        infoView = new TextView(context);
        infoView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        infoView.setGravity(start);
        infoView.setLineSpacing(dp(1), 1f);
        texts.addView(infoView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));

        valueView = new TextView(context);
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        valueView.setMaxLines(2);
        valueView.setEllipsize(TextUtils.TruncateAt.END);
        valueView.setGravity(rtl ? Gravity.LEFT : Gravity.RIGHT);
        valueView.setMaxWidth(dp(150));

        switchView = new Switch(context, resourcesProvider);
        switchView.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);

        checkView = new ImageView(context);
        checkView.setImageResource(R.drawable.msg_text_check);
        checkView.setScaleType(ImageView.ScaleType.CENTER);

        final LayoutParams iconParams = LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL, rtl ? 0 : 18, 0, rtl ? 18 : 0, 0);
        final LayoutParams textParams = LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 20, 11, 20, 11);
        final LayoutParams valueParams = LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, rtl ? 20 : 0, 0, rtl ? 0 : 20, 0);
        final LayoutParams switchParams = LayoutHelper.createLinear(37, 20, Gravity.CENTER_VERTICAL, rtl ? 20 : 0, 0, rtl ? 0 : 20, 0);
        final LayoutParams checkParams = LayoutHelper.createLinear(24, 24, Gravity.CENTER_VERTICAL, rtl ? 18 : 0, 0, rtl ? 0 : 18, 0);
        final View[] views = {iconLayout, texts, valueView, switchView, checkView};
        final LayoutParams[] params = {iconParams, textParams, valueParams, switchParams, checkParams};
        for (int i = 0; i < views.length; i++) {
            final int index = rtl ? views.length - 1 - i : i;
            addView(views[index], params[index]);
        }
        updateColors();
    }

    public void set(Row newRow, boolean divider) {
        final boolean animated = row != null && isAttachedToWindow() && row.sameRow(newRow);
        row = newRow;
        this.divider = divider;
        titleView.setText(row.title);
        infoView.setText(row.info);
        infoView.setVisibility(TextUtils.isEmpty(row.info) ? GONE : VISIBLE);
        valueView.setText(row.value);
        valueView.setVisibility(TextUtils.isEmpty(row.value) ? GONE : VISIBLE);
        iconLayout.setVisibility(row.icon == 0 && row.picture == null ? GONE : VISIBLE);
        final int size = dp(row.hasPicture() ? 40 : 24);
        if (iconView.getLayoutParams().width != size) {
            iconView.getLayoutParams().width = iconView.getLayoutParams().height = size;
            iconLayout.getLayoutParams().width = iconLayout.getLayoutParams().height = row.hasPicture() ? size : dp(28);
            iconLayout.requestLayout();
        }
        if (row.picture != null) {
            iconView.setImageDrawable(row.picture);
            iconView.setColorFilter(null);
        } else if (row.icon != 0) {
            iconView.setImageResource(row.icon);
        }
        if (row.iconTop != 0) {
            iconBackground.setColor(row.iconTop, row.iconBottom);
            iconLayout.setBackground(iconBackground);
        } else {
            iconLayout.setBackground(null);
        }
        switchView.setVisibility(row.kind == Row.TOGGLE ? VISIBLE : GONE);
        if (row.kind == Row.TOGGLE) {
            switchView.setChecked(row.checked, animated);
        }
        checkView.setVisibility(row.kind == Row.CHECK ? VISIBLE : GONE);
        checkView.setAlpha(row.checked ? 1f : 0f);
        setAlpha(row.enabled ? 1f : .5f);
        updateColors();
        invalidate();
    }

    @Override
    public void updateColors() {
        final boolean red = row != null && row.red;
        titleView.setTextColor(Theme.getColor(red ? Theme.key_text_RedRegular : Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        infoView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        valueView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, resourcesProvider));
        checkView.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, resourcesProvider), PorterDuff.Mode.SRC_IN));
        if (row != null && (row.icon != 0 || row.glyph) && !row.hasPicture()) {
            final int color = row.iconTop != 0 ? 0xffffffff : Theme.getColor(red ? Theme.key_text_RedRegular : Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider);
            iconView.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        }
    }

    @Override
    public void addColorKeys(HashSet<Integer> colors) {
        colors.add(Theme.key_windowBackgroundWhiteBlackText);
        colors.add(Theme.key_windowBackgroundWhiteGrayText);
        colors.add(Theme.key_windowBackgroundWhiteBlueText);
        colors.add(Theme.key_windowBackgroundWhiteGrayIcon);
        colors.add(Theme.key_text_RedRegular);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (divider) {
            final float inset = dp(row != null && row.hasPicture() ? 78 : row != null && (row.icon != 0 || row.glyph) ? 66 : 20);
            canvas.drawLine(LocaleController.isRTL ? 0 : inset, getMeasuredHeight() - 1, getMeasuredWidth() - (LocaleController.isRTL ? inset : 0), getMeasuredHeight() - 1, Theme.dividerPaint);
        }
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (row != null && (row.kind == Row.TOGGLE || row.kind == Row.CHECK)) {
            info.setClassName("android.widget.Switch");
            info.setCheckable(true);
            info.setChecked(row.checked);
        }
    }

    public static class Factory extends UItem.UItemFactory<PureCell> {
        static { setup(new Factory()); }

        @Override
        public PureCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
            return new PureCell(context, resourcesProvider);
        }

        @Override
        public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
            ((PureCell) view).set((Row) item.object, divider);
        }

        public static UItem of(int id, Row row) {
            final UItem item = UItem.ofFactory(Factory.class);
            item.id = id;
            item.object = row;
            item.enabled = row.enabled;
            return item;
        }

        @Override
        public boolean equals(UItem a, UItem b) {
            return ((Row) a.object).sameRow((Row) b.object);
        }

        @Override
        public boolean contentsEquals(UItem a, UItem b) {
            return ((Row) a.object).sameContent((Row) b.object);
        }
    }
}
