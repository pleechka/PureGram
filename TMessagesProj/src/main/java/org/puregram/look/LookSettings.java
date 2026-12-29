package org.puregram.look;

import android.graphics.Color;

import org.puregram.core.Setting;

public final class LookSettings {

    public static final Setting.Str font = new Setting.Str("appearance.font.family", "system");
    public static final Setting.Json customFonts = new Setting.Json("appearance.font.custom", false);

    public static final Setting.Bool bubbles = new Setting.Bool("appearance.bubbles.editor", false);
    public static final Setting.Int incomingRadius = new Setting.Int("appearance.bubbles.incomingRadius", 16);
    public static final Setting.Int outgoingRadius = new Setting.Int("appearance.bubbles.outgoingRadius", 16);
    public static final Setting.Int bubbleWidth = new Setting.Int("appearance.bubbles.width", 100);
    public static final Setting.Int bubblePadding = new Setting.Int("appearance.bubbles.padding", 11);
    public static final Setting.Bool noSelectionBlur = new Setting.Bool("appearance.messages.noSelectionBlur", false);
    public static final Setting.Str bubbleStyle = new Setting.Str("appearance.bubbles.style", "solid");
    public static final Setting.Int bubbleGlass = new Setting.Int("appearance.bubbles.glassTransparency", 35);
    public static final Setting.Int bubbleOpacity = new Setting.Int("appearance.bubbles.backgroundOpacity", 100);
    public static final Setting.Int outlineOpacity = new Setting.Int("appearance.bubbles.outlineOpacity", 0);
    public static final Setting.Int outlineWidth = new Setting.Int("appearance.bubbles.outlineWidth", 1);
    public static final Setting.Str outlineColor = new Setting.Str("appearance.bubbles.outlineColor", "");
    public static final Setting.Bool hideTails = new Setting.Bool("appearance.bubbles.hideTails", false);

    public static final Setting.Str readColor = new Setting.Str("appearance.checkmarks.readColor", "");
    public static final Setting.Str unreadColor = new Setting.Str("appearance.checkmarks.unreadColor", "");
    public static final Setting.Bool unreadSameAsRead = new Setting.Bool("appearance.checkmarks.unreadSameAsRead", false);
    public static final Setting.Bool checksInChatList = new Setting.Bool("appearance.checkmarks.inChatList", false);

    public static final Setting.Int stickerSize = new Setting.Int("appearance.stickers.size", 100);
    public static final Setting.Bool stickerHideTime = new Setting.Bool("appearance.stickers.hideTime", false);

    public static final Setting.Bool widePosts = new Setting.Bool("appearance.messages.wideChannelPosts", false);
    public static final Setting.Bool seconds = new Setting.Bool("appearance.messages.secondsInTime", false);
    public static final Setting.Str hideReactions = new Setting.Str("appearance.messages.hideReactions", "off");
    public static final Setting.Bool hideEdited = new Setting.Bool("appearance.messages.hideEdited", false);
    public static final Setting.Bool hideTime = new Setting.Bool("appearance.messages.hideTime", false);
    public static final Setting.Str hideFormatting = new Setting.Str("appearance.messages.hideFormatting", "off");
    public static final Setting.Bool hideComments = new Setting.Bool("appearance.messages.hideChannelComments", false);
    public static final Setting.Bool hideViews = new Setting.Bool("appearance.messages.hideViewCounts", false);
    public static final Setting.Bool colorSwatches = new Setting.Bool("appearance.messages.colorSwatches", false);
    public static final Setting.Bool authorOnline = new Setting.Bool("appearance.messages.authorOnline", false);
    public static final Setting.Bool exactLastSeen = new Setting.Bool("appearance.messages.exactLastSeen", false);

    public static final Setting.Str tripleTap = new Setting.Str("appearance.messages.tripleTapDelete", "off");

    public static final Setting.Bool glassFollow = new Setting.Bool("appearance.liquidGlass.followSystem", true);
    public static final Setting.Int glassTransparency = new Setting.Int("appearance.liquidGlass.transparency", 50);
    public static final Setting.Str glassColor = new Setting.Str("appearance.liquidGlass.tintColor", "");
    public static final Setting.Int glassColorIntensity = new Setting.Int("appearance.liquidGlass.tintIntensity", 35);
    public static final Setting.Int glassRadius = new Setting.Int("appearance.liquidGlass.cornerRadius", 100);

    public static final Setting.Bool hideBack = new Setting.Bool("appearance.chatTopBar.hideBackButton", false);
    public static final Setting.Bool hideTitle = new Setting.Bool("appearance.chatTopBar.hideTitle", false);
    public static final Setting.Bool hideAvatar = new Setting.Bool("appearance.chatTopBar.hideAvatar", false);
    public static final Setting.Bool hidePinned = new Setting.Bool("appearance.chatTopBar.hidePinned", false);

    public static final Setting.Bool amoled = new Setting.Bool("appearance.theme.amoled", false);
    public static final Setting.Bool hideSeparators = new Setting.Bool("appearance.theme.hideSeparators", false);
    public static final Setting.Int nameSaturation = new Setting.Int("appearance.theme.nameSaturation", 100);

    public static final Setting.Str edges = new Setting.Str("appearance.edges.style", "off");
    public static final Setting.Str edgesColor = new Setting.Str("appearance.edges.color", "");
    public static final Setting.Int edgesSize = new Setting.Int("appearance.edges.size", 80);
    public static final Setting.Int edgesIntensity = new Setting.Int("appearance.edges.intensity", 100);
    public static final Setting.Bool edgesNotInList = new Setting.Bool("appearance.edges.hideInChatList", false);

    public static final Setting.Bool chatBackground = new Setting.Bool("appearance.chatBackground.enabled", false);
    public static final Setting.Int chatBackgroundOpacity = new Setting.Int("appearance.chatBackground.opacity", 30);
    public static final Setting.Str chatBackgroundFile = new Setting.Str("android.chatBackground.file", "");
    public static final Setting.Bool profileBackground = new Setting.Bool("appearance.profileBackground.enabled", false);
    public static final Setting.Int profileBackgroundOpacity = new Setting.Int("appearance.profileBackground.opacity", 50);
    public static final Setting.Str profileBackgroundFile = new Setting.Str("android.profileBackground.file", "");

    public static final Setting.Bool snow = new Setting.Bool("appearance.snow.enabled", false);
    public static final Setting.Str snowStyle = new Setting.Str("appearance.snow.style", "snow");
    public static final Setting.Int snowIntensity = new Setting.Int("appearance.snow.intensity", 100);
    public static final Setting.Bool snowNotInChats = new Setting.Bool("appearance.snow.hideInChats", false);

    public static final Setting.Bool profileId = new Setting.Bool("appearance.profile.showId", true);
    public static final Setting.Bool profileDataCenter = new Setting.Bool("appearance.profile.showDataCenter", false);
    public static final Setting.Bool profileDates = new Setting.Bool("appearance.profile.showDates", true);
    public static final Setting.Bool profileHideAbout = new Setting.Bool("appearance.profile.hideDescription", false);
    public static final Setting.Bool profileHideShare = new Setting.Bool("appearance.profile.hideShareButton", false);
    public static final Setting.Bool profileHideRating = new Setting.Bool("appearance.profile.hideStarRating", false);

    static {
        customFonts.exported = false;
        chatBackgroundFile.exported = false;
        profileBackgroundFile.exported = false;
    }

    private LookSettings() {
    }

    public static int color(Setting.Str setting) {
        return parse(setting.get());
    }

    public static int parse(String value) {
        if (value == null || value.isEmpty()) {
            return 0;
        }
        try {
            return 0xff000000 | Color.parseColor(value.startsWith("#") ? value : "#" + value);
        } catch (IllegalArgumentException e) {
            return 0;
        }
    }

    public static String format(int color) {
        return String.format(java.util.Locale.ROOT, "%06X", color & 0xffffff);
    }
}
