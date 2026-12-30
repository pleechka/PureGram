package org.puregram.look;

import static org.puregram.core.PureStrings.get;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.text.SpannableString;
import android.text.Spanned;

import org.puregram.extras.Extras;
import org.puregram.core.Setting;
import org.puregram.shell.ShellScreens;
import org.puregram.ui.ColorPrompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Row;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.ThemePreviewMessagesCell;
import org.telegram.ui.Components.TypefaceSpan;
import org.telegram.ui.LaunchActivity;

import java.io.InputStream;
import java.util.ArrayList;

public final class LookScreens {

    private static final Setting<?>[] BUBBLES = {LookSettings.bubbleStyle, LookSettings.bubbleGlass, LookSettings.incomingRadius, LookSettings.outgoingRadius, LookSettings.bubblePadding, LookSettings.bubbleWidth, LookSettings.bubbleOpacity, LookSettings.outlineOpacity, LookSettings.outlineWidth, LookSettings.outlineColor, LookSettings.hideTails};

    private LookScreens() {
    }

    private static CharSequence percent(int value) {
        return get("appearance.common.percent", "value", value);
    }

    private static CharSequence points(int value) {
        return get("appearance.common.points", "value", value);
    }

    private static void color(PureScreen screen, Rows rows, Setting.Str setting, String title, String none) {
        final int color = LookSettings.color(setting);
        rows.action(title, null, () -> ColorPrompt.show(screen, title, color, value -> setting.set(LookSettings.format(value)))).value(color == 0 ? none : "#" + LookSettings.format(color));
    }

    private static void pick(PureScreen screen, int code, String... types) {
        try {
            final Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(types.length == 1 ? types[0] : "*/*");
            if (types.length > 1) {
                intent.putExtra(Intent.EXTRA_MIME_TYPES, types);
            }
            screen.startActivityForResult(intent, code);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public static class Main extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.category.appearance");
        }

        @Override
        public void build(Rows rows) {
            rows.link(get("menu.tab.appearance.messages"), get("menu.tab.appearance.messagesInfo"), Messages::new).icon(R.drawable.msg_message);
            rows.link(get("menu.tab.appearance.chatList"), get("menu.tab.appearance.chatListInfo"), ShellScreens.Chats::new).icon(R.drawable.msg_discussion);
            rows.link(get("menu.tab.appearance.panels"), get("menu.tab.appearance.panelsInfo"), ShellScreens.Panels::new).icon(R.drawable.msg_folders);
            rows.link(get("menu.tab.appearance.themeBackground"), get("menu.tab.appearance.themeBackgroundInfo"), Background::new).icon(R.drawable.msg_theme);
            rows.link(get("menu.tab.appearance.icons"), get("menu.tab.appearance.iconsInfo"), ShellScreens.Icons::new).icon(R.drawable.msg_home);
            rows.link(get("menu.tab.appearance.profileSettings"), get("menu.tab.appearance.profileSettingsInfo"), Profile::new).icon(R.drawable.msg_openprofile);
        }
    }

    public static class Messages extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.appearance.messages");
        }

        @Override
        public void build(Rows rows) {
            rows.link(get("appearance.font.title"), get("appearance.font.subtitle"), Font::new).value(Font.name(LookSettings.font.get())).keywords(get("appearance.font.keywords"));
            rows.link(get("appearance.bubbles.title"), get("appearance.bubbles.subtitle"), BubblesScreen::new).keywords(get("appearance.bubbles.keywords"));
            rows.gap();

            rows.header(get("appearance.checkmarks.header"));
            final String automatic = get("appearance.common.automatic");
            final String keywords = get("appearance.checkmarks.keywords");
            color(this, rows, LookSettings.readColor, get("appearance.checkmarks.readColor"), automatic);
            rows.toggle(LookSettings.unreadSameAsRead, get("appearance.checkmarks.unreadSameAsRead"), null).keywords(keywords);
            if (!LookSettings.unreadSameAsRead.get()) {
                color(this, rows, LookSettings.unreadColor, get("appearance.checkmarks.unreadColor"), automatic);
            }
            rows.toggle(LookSettings.checksInChatList, get("appearance.checkmarks.inChatList"), null).keywords(keywords);
            if (!LookSettings.readColor.get().isEmpty() || !LookSettings.unreadColor.get().isEmpty()) {
                rows.action(get("appearance.checkmarks.reset"), null, () -> {
                    LookSettings.readColor.set("");
                    LookSettings.unreadColor.set("");
                });
            }
            rows.gap();

            rows.slider(LookSettings.stickerSize, get("appearance.stickers.size"), 50, 200, 5, LookScreens::percent);
            rows.toggle(LookSettings.stickerHideTime, get("appearance.stickers.hideTime"), null);
            rows.gap();
            rows.choice(LookSettings.tripleTap, get("appearance.messages.tripleTapDelete"), null, new String[]{"off", "local", "everyone"}, new String[]{get("appearance.messages.tripleTapOff"), get("appearance.messages.tripleTapLocal"), get("appearance.messages.tripleTapEveryone")});
            rows.gap();

            rows.header(get("appearance.messages.header"));
            rows.toggle(LookSettings.widePosts, get("appearance.messages.wideChannelPosts"), null);
            rows.toggle(LookSettings.seconds, get("appearance.messages.secondsInTime"), get("appearance.messages.secondsInTimeInfo"));
            rows.toggle(LookSettings.authorOnline, get("appearance.messages.authorOnline"), get("appearance.messages.authorOnlineInfo"));
            rows.toggle(LookSettings.exactLastSeen, get("appearance.messages.exactLastSeen"), get("appearance.messages.exactLastSeenInfo"));
            rows.toggle(LookSettings.colorSwatches, get("appearance.messages.colorSwatches"), get("appearance.messages.colorSwatchesInfo"));
            rows.toggle(LookSettings.noSelectionBlur, get("appearance.messages.noSelectionBlur"), null);
            final String nowhere = get("appearance.messages.hiddenNowhere");
            final String everywhere = get("appearance.messages.hiddenEverywhere");
            rows.choice(LookSettings.hideFormatting, get("appearance.messages.hideFormatting"), get("appearance.messages.hideFormattingInfo"), new String[]{"off", "incoming", "outgoing", "all"}, new String[]{nowhere, get("appearance.messages.hideFormattingIncoming"), get("appearance.messages.hideFormattingOutgoing"), everywhere});
            rows.gap();

            rows.header(get("appearance.messages.hidden"));
            rows.toggle(LookSettings.hideTime, get("appearance.messages.hiddenTime"), null);
            rows.toggle(LookSettings.hideEdited, get("appearance.messages.hiddenEdited"), null);
            rows.toggle(LookSettings.hideViews, get("appearance.messages.hiddenViewCounts"), null);
            rows.toggle(LookSettings.hideComments, get("appearance.messages.hiddenChannelComments"), null);
            rows.choice(LookSettings.hideReactions, get("appearance.messages.hideReactions"), null, new String[]{"off", "chats", "channels", "all"}, new String[]{nowhere, get("appearance.messages.hideReactionsChats"), get("appearance.messages.hideReactionsChannels"), everywhere});
            rows.gap();

            rows.header(get("appearance.topBar.hidden"));
            final String bar = get("appearance.topBar.keywords");
            rows.toggle(LookSettings.hideBack, get("appearance.topBar.backButton"), null).keywords(bar);
            rows.toggle(LookSettings.hideTitle, get("appearance.topBar.title"), null).keywords(bar);
            rows.toggle(LookSettings.hideAvatar, get("appearance.topBar.avatar"), null).keywords(bar);
            rows.toggle(LookSettings.hidePinned, get("appearance.topBar.pinned"), null).keywords(bar);
            rows.footer(get("appearance.topBar.footer"));
        }
    }

    public static class GlassScreen extends PureScreen {

        private final int radius = LookSettings.glassRadius.get();
        private final boolean follow = LookSettings.glassFollow.get();

        @Override
        public CharSequence getTitle() {
            return get("appearance.liquidGlass.title");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(LookSettings.glassFollow, get("appearance.liquidGlass.followSystem"), null);
            rows.footer(get("appearance.liquidGlass.footer"));
            if (LookSettings.glassFollow.get()) {
                return;
            }
            rows.header(get("appearance.liquidGlass.colorHeader"));
            color(this, rows, LookSettings.glassColor, get("appearance.liquidGlass.color"), get("appearance.liquidGlass.colorNone"));
            if (!LookSettings.glassColor.get().isEmpty()) {
                rows.slider(LookSettings.glassColorIntensity, get("appearance.liquidGlass.colorIntensity"), 0, 100, 5, LookScreens::percent);
                rows.action(get("appearance.liquidGlass.colorReset"), null, () -> LookSettings.glassColor.set(""));
            }
            rows.footer(get("appearance.liquidGlass.colorFooter"));
            rows.slider(LookSettings.glassTransparency, get("appearance.liquidGlass.transparency"), 0, 100, 5, LookScreens::percent);
            rows.footer(get("appearance.liquidGlass.transparencyFooter"));
            rows.slider(LookSettings.glassRadius, get("appearance.liquidGlass.cornerRadius"), 0, 100, 5, LookScreens::percent);
            rows.footer(get("appearance.liquidGlass.cornerRadiusFooter"));
            rows.action(get("appearance.liquidGlass.reset"), null, () -> {
                LookSettings.glassColor.set("");
                LookSettings.glassColorIntensity.set(35);
                LookSettings.glassTransparency.set(50);
                LookSettings.glassRadius.set(100);
            });
            rows.gap();
        }

        @Override
        public void onFragmentDestroy() {
            super.onFragmentDestroy();
            if (radius == LookSettings.glassRadius.get() && follow == LookSettings.glassFollow.get()) {
                return;
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (LaunchActivity.instance != null) {
                    LaunchActivity.instance.rebuildAllFragments(true);
                }
            }, 100);
        }
    }

    public static class BubblesScreen extends PureScreen {
        private ThemePreviewMessagesCell preview;

        @Override
        public CharSequence getTitle() {
            return get("appearance.bubbles.title");
        }

        @Override
        public void update() {
            super.update();
            if (preview != null) {
                Bubbles.changed();
                for (ChatMessageCell cell : preview.getCells()) {
                    cell.getMessageObject().resetLayout();
                    cell.forceResetMessageObject();
                    cell.requestLayout();
                }
                preview.invalidate();
            }
        }

        @Override
        public void build(Rows rows) {
            final Context context = getParentActivity();
            if (context != null && parentLayout != null) {
                if (preview == null) {
                    preview = new ThemePreviewMessagesCell(context, parentLayout, 0);
                }
                rows.view(preview);
                rows.gap();
            }
            rows.toggle(LookSettings.bubbles, get("appearance.bubbles.editor"), get("appearance.bubbles.editorInfo"));
            rows.footer(get("appearance.bubbles.footer"));
            if (!LookSettings.bubbles.get()) {
                return;
            }
            rows.choice(LookSettings.bubbleStyle, get("appearance.bubbles.style"), null, new String[]{"solid", "glass"}, new String[]{get("appearance.bubbles.styleSolid"), get("appearance.bubbles.styleGlass")});
            if (Bubbles.isGlass()) {
                rows.slider(LookSettings.bubbleGlass, get("appearance.bubbles.glassTransparency"), 0, 100, 5, LookScreens::percent);
                rows.footer(get("android.bubbles.glassInfo"));
            } else {
                rows.gap();
            }
            rows.slider(LookSettings.incomingRadius, get("appearance.bubbles.incomingRadius"), 0, 16, 1, LookScreens::points);
            rows.slider(LookSettings.outgoingRadius, get("appearance.bubbles.outgoingRadius"), 0, 16, 1, LookScreens::points);
            rows.slider(LookSettings.bubblePadding, get("appearance.bubbles.padding"), 4, 24, 1, LookScreens::points);
            rows.slider(LookSettings.bubbleWidth, get("appearance.bubbles.width"), 40, 100, 5, LookScreens::percent);
            rows.toggle(LookSettings.hideTails, get("appearance.bubbles.hideTails"), get("appearance.bubbles.hideTailsInfo"));
            rows.gap();
            if (!Bubbles.isGlass()) {
                rows.slider(LookSettings.bubbleOpacity, get("appearance.bubbles.backgroundOpacity"), 0, 100, 5, LookScreens::percent);
            }
            rows.slider(LookSettings.outlineOpacity, get("appearance.bubbles.outlineOpacity"), 0, 100, 5, LookScreens::percent);
            if (LookSettings.outlineOpacity.get() > 0) {
                rows.slider(LookSettings.outlineWidth, get("appearance.bubbles.outlineWidth"), 1, 3, 1, LookScreens::points);
                color(this, rows, LookSettings.outlineColor, get("appearance.bubbles.outlineColor"), get("appearance.bubbles.outlineColorText"));
                if (!LookSettings.outlineColor.get().isEmpty()) {
                    rows.action(get("appearance.bubbles.resetOutlineColor"), null, () -> LookSettings.outlineColor.set(""));
                }
            }
            rows.footer(get("appearance.bubbles.paintFooter"));
            rows.action(get("appearance.bubbles.reset"), null, () -> {
                for (Setting<?> setting : BUBBLES) {
                    setting.reset(currentAccount);
                }
            }).red();
        }
    }

    public static class Font extends PureScreen {
        private static final int PICK = 721;

        @Override
        public CharSequence getTitle() {
            return get("appearance.font.title");
        }

        static CharSequence name(String family) {
            if (family.startsWith("file:")) {
                return title(family.substring(5));
            }
            switch (family) {
                case "serif":
                    return get("appearance.font.serif");
                case "monospaced":
                    return get("appearance.font.monospaced");
                case "condensed":
                    return get("android.font.condensed");
                case "casual":
                    return get("android.font.casual");
                case "cursive":
                    return get("android.font.cursive");
                default:
                    return get("appearance.font.system");
            }
        }

        private static String title(String file) {
            final int dot = file.lastIndexOf('.');
            return dot > 0 ? file.substring(0, dot) : file;
        }

        private void row(Rows rows, String family) {
            final CharSequence name = name(family);
            final Typeface typeface = Fonts.load(family);
            final SpannableString text = new SpannableString(name);
            if (typeface != null) {
                text.setSpan(new TypefaceSpan(typeface), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            final String current = LookSettings.font.get();
            rows.check(family.equals(current) || "system".equals(family) && Fonts.load(current) == null, text, null, () -> {
                if (!family.equals(current)) {
                    LookSettings.font.set(family);
                    toast(get("core.requiresRestartFooter"));
                }
            });
        }

        @Override
        public void build(Rows rows) {
            row(rows, "system");
            rows.footer(get("appearance.font.info"));
            rows.header(get("appearance.font.familiesHeader"));
            for (String family : Fonts.FAMILIES) {
                row(rows, family);
            }
            rows.footer(get("appearance.font.familiesFooter"));
            rows.header(get("appearance.font.customHeader"));
            final ArrayList<String> custom = Fonts.custom();
            for (String name : custom) {
                row(rows, "file:" + name);
            }
            rows.action(get("appearance.font.add"), null, () -> {
                if (custom.size() >= Fonts.LIMIT) {
                    toast(get("appearance.font.tooMany"));
                } else {
                    pick(this, PICK, "*/*");
                }
            }).icon(R.drawable.msg_add);
            if (!custom.isEmpty()) {
                rows.action(get("appearance.font.remove"), null, () -> askRemove(custom)).icon(R.drawable.msg_delete).red();
            }
            rows.footer(get("appearance.font.customFooter"));
        }

        private void askRemove(ArrayList<String> custom) {
            if (getParentActivity() == null) {
                return;
            }
            final String[] names = new String[custom.size()];
            for (int i = 0; i < names.length; i++) {
                names[i] = title(custom.get(i));
            }
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(get("appearance.font.removeTitle"))
                .setItems(names, (d, which) -> Fonts.remove(custom.get(which)))
                .create());
        }

        @Override
        public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
            final Uri uri = data == null ? null : data.getData();
            if (requestCode != PICK || resultCode != Activity.RESULT_OK || uri == null) {
                return;
            }
            Utilities.globalQueue.postRunnable(() -> {
                String added = null;
                try (InputStream stream = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                    added = Fonts.add(stream, fileName(uri));
                } catch (Exception e) {
                    FileLog.e(e);
                }
                final String name = added;
                AndroidUtilities.runOnUIThread(() -> {
                    if (name == null) {
                        toast(get("appearance.font.notAFont"));
                    } else {
                        LookSettings.font.set("file:" + name);
                        toast(get("appearance.font.added", "name", title(name)));
                    }
                });
            });
        }

        private static String fileName(Uri uri) {
            try (Cursor cursor = ApplicationLoader.applicationContext.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) {
                    return cursor.getString(0);
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
            return "font.ttf";
        }
    }

    private abstract static class MediaScreen extends PureScreen {
        private static final int CHAT = 722;
        private static final int PROFILE = 723;
        private boolean preparing;

        void background(Rows rows, boolean profile) {
            final boolean chosen = Backdrop.file(profile) != null;
            rows.header(get(profile ? "appearance.background.profileHeader" : "appearance.background.chatHeader"));
            rows.action(get("appearance.background.pick"), preparing ? get("appearance.background.preparing") : null, () -> pick(this, profile ? PROFILE : CHAT, "image/gif", "video/mp4", "video/*"))
                .value(get(chosen ? "appearance.background.isSet" : "appearance.background.notSet")).keywords(get("appearance.background.keywords"));
            if (chosen) {
                rows.toggle(profile ? LookSettings.profileBackground : LookSettings.chatBackground, get("appearance.background.enabled"), null);
                rows.slider(profile ? LookSettings.profileBackgroundOpacity : LookSettings.chatBackgroundOpacity, get("appearance.background.opacity"), 5, 100, 5, LookScreens::percent);
                rows.action(get("appearance.background.remove"), null, () -> Backdrop.remove(profile)).red();
            }
            rows.footer(get(profile ? "appearance.background.profileFooter" : "appearance.background.footer"));
        }

        @Override
        public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
            final Uri uri = data == null ? null : data.getData();
            if (requestCode != CHAT && requestCode != PROFILE || resultCode != Activity.RESULT_OK || uri == null) {
                return;
            }
            preparing = true;
            update();
            Utilities.globalQueue.postRunnable(() -> {
                final boolean saved = Backdrop.save(uri, requestCode == PROFILE);
                AndroidUtilities.runOnUIThread(() -> {
                    preparing = false;
                    update();
                    toast(get(saved ? "appearance.background.ready" : "appearance.background.failed"));
                });
            });
        }
    }

    public static class Background extends MediaScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.appearance.themeBackground");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(LookSettings.amoled, get("appearance.theme.amoled"), get("appearance.theme.amoledInfo")).keywords(get("appearance.theme.amoledKeywords"));
            rows.toggle(LookSettings.hideSeparators, get("appearance.theme.hideSeparators"), null);
            rows.slider(LookSettings.nameSaturation, get("appearance.theme.nameSaturation"), 0, 100, 5, LookScreens::percent);
            rows.footer(get("appearance.theme.nameSaturationInfo"));

            rows.header(get("appearance.edges.header"));
            final boolean edges = "gradient".equals(LookSettings.edges.get());
            rows.toggle(edges, get("appearance.edges.styleGradient"), null, value -> LookSettings.edges.set(value ? "gradient" : "off")).keywords(get("appearance.edges.keywords"));
            if (edges) {
                rows.toggle(LookSettings.edgesNotInList, get("appearance.edges.hideInChatList"), null);
                color(this, rows, LookSettings.edgesColor, get("appearance.edges.color"), get("appearance.common.automatic"));
                if (!LookSettings.edgesColor.get().isEmpty()) {
                    rows.action(get("appearance.edges.resetColor"), null, () -> LookSettings.edgesColor.set(""));
                }
                rows.slider(LookSettings.edgesSize, get("appearance.edges.size"), 8, 160, 8, LookScreens::points);
                rows.slider(LookSettings.edgesIntensity, get("appearance.edges.intensity"), 10, 100, 10, LookScreens::percent);
            }
            rows.footer(get("appearance.edges.footer"));

            background(rows, false);

            rows.header(get("appearance.snow.header"));
            rows.toggle(LookSettings.snow, get("appearance.snow.enabled"), null).keywords(get("appearance.snow.keywords"));
            if (LookSettings.snow.get()) {
                rows.choice(LookSettings.snowStyle, get("appearance.snow.style"), null, new String[]{"snow", "lightning"}, new String[]{get("appearance.snow.styleSnow"), get("appearance.snow.styleLightning")});
                rows.slider(LookSettings.snowIntensity, get("appearance.snow.intensity"), 10, 100, 10, LookScreens::percent);
                rows.toggle(LookSettings.snowNotInChats, get("appearance.snow.hideInChats"), null);
            }
            rows.footer(get("appearance.snow.footer"));
        }
    }

    public static class Profile extends MediaScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.appearance.profileSettings");
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("appearance.profile.header"));
            rows.toggle(LookSettings.profileId, get("appearance.profile.showId"), null);
            rows.toggle(LookSettings.profileDataCenter, get("appearance.profile.showDataCenter"), get("appearance.profile.showDataCenterInfo"));
            rows.toggle(LookSettings.profileDates, get("appearance.profile.showDates"), get("appearance.profile.showDatesInfo"));
            rows.toggle(org.puregram.badge.Badges.enabled, get("nickBadge.menu.show"), get("nickBadge.menu.showInfo")).keywords(get("nickBadge.menu.keywords"));
            if (org.puregram.usage.Usage.isAvailable()) {
                rows.toggle(org.puregram.badge.Registry.shared, get("nickBadge.menu.share"), get("nickBadge.menu.shareInfo")).keywords(get("nickBadge.menu.keywords"));
            }
            rows.toggle(org.puregram.profile.RegDate.show, get("regDate.menu.title"), get("regDate.menu.subtitle")).keywords(get("regDate.menu.keywords"));
            rows.footer(get("appearance.profile.footer"));
            rows.toggle(LookSettings.profileHideAbout, get("appearance.profile.hideDescription"), null);
            rows.toggle(LookSettings.profileHideShare, get("appearance.profile.hideShareButton"), null);
            rows.toggle(LookSettings.profileHideRating, get("appearance.profile.hideStarRating"), null);
            rows.gap();
            ShellScreens.buildSettingsTab(rows);
            background(rows, true);
            rows.toggle(Extras.localPremium.get(), get("extras.menu.localPremium"), get("extras.menu.localPremiumInfo"), Extras::setLocalPremium);
            rows.footer(get("extras.menu.localPremiumFooter"));
            rows.header(get("extras.menu.languageHeader"));
            rows.toggle(Extras.extraLanguages, get("extras.menu.extraLanguages"), get("extras.menu.extraLanguagesInfo"));
            rows.footer(get("extras.menu.languageFooter"));
        }
    }
}
