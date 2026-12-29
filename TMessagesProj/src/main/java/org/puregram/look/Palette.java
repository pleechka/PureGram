package org.puregram.look;

import android.graphics.Color;
import android.util.SparseIntArray;

import org.telegram.ui.ActionBar.Theme;

public final class Palette {

    private static final int BLACK = 0xff000000;
    private static final int ELEVATED = 0xff0e0e0e;
    private static final int RAISED = 0xff141414;

    private Palette() {
    }

    private static void put(SparseIntArray colors, int color, int... keys) {
        for (int key : keys) {
            colors.put(key, color);
        }
    }

    public static void apply(SparseIntArray colors, boolean dark) {
        if (LookSettings.amoled.get() && dark) {
            put(colors, BLACK, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundGray, Theme.key_actionBarDefault, Theme.key_actionBarDefaultArchived, Theme.key_actionBarActionModeDefault,
                Theme.key_chats_menuBackground, Theme.key_chat_messagePanelBackground, Theme.key_chat_emojiPanelBackground, Theme.key_chat_topPanelBackground, Theme.key_graySection,
                Theme.key_inappPlayerBackground, Theme.key_player_background, Theme.key_iv_background, Theme.key_profile_actionBackground,
                Theme.key_chat_wallpaper, Theme.key_chat_wallpaper_gradient_to1, Theme.key_chat_wallpaper_gradient_to2, Theme.key_chat_wallpaper_gradient_to3);
            put(colors, ELEVATED, Theme.key_dialogBackground, Theme.key_actionBarDefaultSubmenuBackground, Theme.key_chats_pinnedOverlay, Theme.key_dialogBackgroundGray);
            put(colors, RAISED, Theme.key_dialogSearchBackground, Theme.key_chat_emojiSearchBackground);
        }
        if (LookSettings.hideSeparators.get()) {
            put(colors, 0, Theme.key_divider);
        }
        final int saturation = LookSettings.nameSaturation.get();
        if (saturation < 100) {
            for (int key : Theme.keys_avatar_nameInMessage) {
                colors.put(key, name(colors.get(key, Theme.getDefaultColor(key))));
            }
        }
        final int read = LookSettings.color(LookSettings.readColor);
        final int unread = LookSettings.unreadSameAsRead.get() ? read : LookSettings.color(LookSettings.unreadColor);
        if (read != 0) {
            put(colors, read, Theme.key_chat_outSentCheckRead, Theme.key_chat_outSentCheckReadSelected);
            if (LookSettings.checksInChatList.get()) {
                put(colors, read, Theme.key_chats_sentReadCheck);
            }
        }
        if (unread != 0) {
            put(colors, unread, Theme.key_chat_outSentCheck, Theme.key_chat_outSentCheckSelected);
            if (LookSettings.checksInChatList.get()) {
                put(colors, unread, Theme.key_chats_sentCheck);
            }
        } else if (LookSettings.unreadSameAsRead.get()) {
            colors.put(Theme.key_chat_outSentCheck, colors.get(Theme.key_chat_outSentCheckRead, Theme.getDefaultColor(Theme.key_chat_outSentCheckRead)));
        }
    }

    public static int name(int color) {
        final int saturation = LookSettings.nameSaturation.get();
        if (saturation >= 100) {
            return color;
        }
        final float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] *= saturation / 100f;
        return Color.HSVToColor(Color.alpha(color), hsv);
    }
}
