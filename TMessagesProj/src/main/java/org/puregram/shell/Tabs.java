package org.puregram.shell;

import static org.puregram.core.PureStrings.get;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import org.puregram.core.Setting;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;

import java.util.ArrayList;
import java.util.Arrays;

public final class Tabs {

    public static final String[] SLOTS = {"chats", "contacts", "settings", "profile"};
    public static final int CHATS = 0;
    public static final int CONTACTS = 1;
    public static final int SETTINGS = 2;
    public static final int PROFILE = 3;

    private static final boolean barHidden = ShellSettings.hideTabBar.get();
    private static final boolean titlesHidden = ShellSettings.hideTabTitles.get();
    private static final int[] order = order(true);
    private static final boolean custom = !ShellSettings.tabOrder.get().isEmpty() || !ShellSettings.hiddenTabs.get().isEmpty();

    private static final int MARGIN = 8;
    public static final int HEIGHT = barHidden ? 0 : (titlesHidden ? 46 : 56) + clamp(ShellSettings.tabBarHeight.get(), 24);
    public static final int BAR = barHidden ? 0 : HEIGHT + MARGIN * 2;
    public static final int LIFT = barHidden ? 0 : clamp(ShellSettings.tabBarLift.get(), 60);
    public static final int BOTTOM = barHidden ? 0 : MARGIN + LIFT;
    public static final int FULL = BAR + LIFT;
    public static final boolean SEARCH = !barHidden && ShellSettings.tabBarSearch.get();
    public static final int WIDTH = ShellSettings.wideTabBar.get() ? 2000 : 328 + MARGIN * 2;

    private Tabs() {
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }

    public static boolean hidden() {
        return barHidden;
    }

    public static boolean titlesHidden() {
        return titlesHidden;
    }

    private static int slot(String id) {
        return Arrays.asList(SLOTS).indexOf(id);
    }

    public static boolean canHide(int slot) {
        return slot == CONTACTS || slot == PROFILE;
    }

    public static boolean isHidden(int slot) {
        return canHide(slot) && Arrays.asList(ShellSettings.hiddenTabs.get().split(",")).contains(SLOTS[slot]);
    }

    public static int[] order(boolean onlyVisible) {
        final ArrayList<Integer> list = new ArrayList<>();
        for (String id : ShellSettings.tabOrder.get().split(",")) {
            final int slot = slot(id);
            if (slot >= 0 && !list.contains(slot)) {
                list.add(slot);
            }
        }
        for (int slot = 0; slot < SLOTS.length; slot++) {
            if (!list.contains(slot)) {
                list.add(slot);
            }
        }
        if (onlyVisible) {
            list.removeIf(Tabs::isHidden);
        }
        final int[] result = new int[list.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = list.get(i);
        }
        return result;
    }

    static void saveOrder(java.util.List<String> ids) {
        ShellSettings.tabOrder.set(ids.equals(Arrays.asList(SLOTS)) ? "" : android.text.TextUtils.join(",", ids));
    }

    public static void setHidden(int slot, boolean hidden) {
        final ArrayList<String> list = new ArrayList<>();
        for (int item = 0; item < SLOTS.length; item++) {
            if (item == slot ? hidden : isHidden(item)) {
                list.add(SLOTS[item]);
            }
        }
        ShellSettings.hiddenTabs.set(android.text.TextUtils.join(",", list));
    }

    public static String title(int slot) {
        return ShellSettings.tabTitles.object(0).optString(SLOTS[slot], "");
    }

    public static void rename(int slot, String title) {
        try {
            final org.json.JSONObject titles = ShellSettings.tabTitles.object(0);
            titles.put(SLOTS[slot], title.trim().isEmpty() ? null : title.trim());
            ShellSettings.tabTitles.put(0, titles);
        } catch (org.json.JSONException ignore) {
        }
    }

    public static String originalTitle(int slot) {
        switch (slot) {
            case CHATS:
                return LocaleController.getString(R.string.MainTabsChats);
            case CONTACTS:
                return LocaleController.getString(R.string.MainTabsContacts);
            case SETTINGS:
                return LocaleController.getString(R.string.Settings);
            default:
                return LocaleController.getString(R.string.MainTabsProfile);
        }
    }

    public static int count() {
        return order.length;
    }

    public static boolean custom() {
        return custom;
    }

    public static int position(int slot) {
        for (int i = 0; i < order.length; i++) {
            if (order[i] == slot) {
                return i;
            }
        }
        return -1 - slot;
    }

    public static boolean shown(int slot) {
        return position(slot) >= 0;
    }

    public static int[] indexes(int[] original, int[][] bySlot) {
        if (!custom) {
            return original;
        }
        final int[] result = new int[original.length];
        int count = 0;
        for (int slot : order(false)) {
            for (int index : bySlot[slot]) {
                result[count++] = index;
            }
        }
        return result;
    }

    public static View searchButton(Context context, Theme.ResourcesProvider resources, Runnable open) {
        final FrameLayout layout = new FrameLayout(context);
        final ImageView image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER);
        image.setImageResource(R.drawable.outline_header_search);
        image.setContentDescription(LocaleController.getString(R.string.Search));
        image.setOnClickListener(v -> open.run());
        ScaleStateListAnimator.apply(image);
        layout.addView(image, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER, MARGIN, MARGIN, MARGIN, MARGIN));
        colorSearch(layout, resources);
        return layout;
    }

    public static void colorSearch(View button, Theme.ResourcesProvider resources) {
        final ImageView image = (ImageView) ((FrameLayout) button).getChildAt(0);
        image.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_glass_tabUnselected, resources), PorterDuff.Mode.SRC_IN));
        image.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resources), 1, dp(HEIGHT / 2f)));
    }

    public static View withSearch(Context context, View tabs, View search) {
        final LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.addView(tabs, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(BAR), LinearLayout.LayoutParams.MATCH_PARENT);
        params.leftMargin = -dp(MARGIN);
        row.addView(search, params);
        return row;
    }

    public static CharSequence summary() {
        final Setting<?>[] settings = {ShellSettings.tabOrder, ShellSettings.tabTitles, ShellSettings.hiddenTabs};
        for (Setting<?> setting : settings) {
            if (setting.isChanged(0)) {
                return get("interface.menu.changedLabel");
            }
        }
        return null;
    }
}
