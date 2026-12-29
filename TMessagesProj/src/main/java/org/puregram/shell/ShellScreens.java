package org.puregram.shell;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.SpannableString;
import android.text.Spanned;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import org.puregram.extras.Extras;
import org.puregram.core.Peers;
import org.puregram.icons.IconPackScreens;
import org.puregram.look.LookScreens;
import org.puregram.look.LookSettings;
import org.puregram.security.SecretFolder;
import org.puregram.ui.PeerPicker;
import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.AppIconsSelectorCell;
import org.telegram.ui.Components.AnimatedEmojiSpan;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Reactions.ReactionsLayoutInBubble;
import org.telegram.ui.SelectAnimatedEmojiDialog;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

public final class ShellScreens {

    private ShellScreens() {
    }

    private static CharSequence percent(int value) {
        return get("interface.menu.percent", "value", value);
    }

    private static CharSequence points(int value) {
        return get("interface.menu.points", "value", value);
    }

    private static String[] percents(String... values) {
        final String[] result = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = get("interface.menu.percent", "value", values[i]);
        }
        return result;
    }

    private static CharSequence emoji(CharSequence text) {
        return Emoji.replaceEmoji(text, Theme.chat_msgTextPaint.getFontMetricsInt(), false);
    }

    public static class Chats extends PureScreen {

        private static final String[] SCALES = {"80", "90", "100", "110", "120", "130"};
        private static final String[] AVATARS = {"70", "80", "90", "100", "110", "120"};
        private static final String[] COLORS = {"", "3390EC", "34C759", "FF9500", "FF2D55", "AF52DE", "FFFFFF", "8E8E93"};

        @Override
        public CharSequence getTitle() {
            return get("menu.tab.appearance.chatList");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(ShellSettings.compactList, get("interface.menu.compactList"), get("interface.menu.compactListInfo"));
            rows.choice(get("interface.menu.previewLines"), null, new String[]{"1", "2"}, SharedConfig.useThreeLinesLayout ? 1 : 0, value -> {
                SharedConfig.setUseThreeLinesLayout(value == 1);
                getNotificationCenter().postNotificationName(NotificationCenter.dialogsNeedReload, true);
            });
            rows.choice(ShellSettings.rowScale, get("interface.menu.rowScale"), null, SCALES, percents(SCALES));
            rows.choice(ShellSettings.avatarScale, get("interface.menu.avatarScale"), null, AVATARS, percents(AVATARS));
            rows.toggle(ShellSettings.senderAvatars, get("interface.menu.senderAvatars"), get("interface.menu.senderAvatarsInfo"));
            rows.toggle(ShellSettings.hideEmojiStatus, get("interface.menu.hideEmojiStatus"), null);
            rows.toggle(ShellSettings.hideSearchField, get("interface.menu.hideSearchField"), get("android.interface.hideSearchInfo"));
            rows.toggle(ShellSettings.searchById, get("interface.menu.searchById"), get("interface.menu.searchByIdInfo"));
            rows.toggle(ShellSettings.hideConnectionText, get("interface.menu.hideConnectionText"), get("interface.menu.hideConnectionTextInfo"));
            rows.toggle(ShellSettings.hideProxySponsor, get("interface.menu.hideProxySponsor"), get("interface.menu.hideProxySponsorInfo"));
            rows.gap();

            rows.header(get("interface.menu.storiesHeader"));
            rows.toggle(ShellSettings.hideStories, get("interface.menu.hideStories"), null);
            rows.toggle(ShellSettings.hideStoryRings, get("interface.menu.hideStoryRings"), null);
            if (!ShellSettings.hideStoryRings.get()) {
                rows.choice(ShellSettings.storyRingColor, get("interface.menu.storyRingColor"), null, COLORS, new String[]{
                    get("interface.menu.colorTheme"), get("interface.menu.colorBlue"), get("interface.menu.colorGreen"), get("interface.menu.colorOrange"),
                    get("interface.menu.colorPink"), get("interface.menu.colorPurple"), get("interface.menu.colorWhite"), get("interface.menu.colorGray")
                });
            }
            rows.gap();

            rows.header(get("interface.menu.previewsHeader"));
            rows.toggle(ShellSettings.hidePreview, get("interface.menu.hidePreview"), get("interface.menu.hidePreviewInfo"));
            if (ShellSettings.hidePreview.get()) {
                rows.choice(ShellSettings.hidePreviewScope, get("interface.menu.hidePreviewScope"), null, new String[]{"all", "selected"}, new String[]{get("interface.menu.scopeAll"), get("interface.menu.scopeSelected")});
                if ("selected".equals(ShellSettings.hidePreviewScope.get())) {
                    final int count = ShellSettings.hidePreviewPeers.get(rows.account).size();
                    rows.link(get("interface.chatList.hiddenPreviewChats"), null, HiddenPreviews::new).value(count == 0 ? null : String.valueOf(count));
                }
            }
            rows.gap();

            rows.header(get("interface.menu.avatarsHeader"));
            rows.choice(ShellSettings.avatarCorners, get("interface.menu.squareness"), null, new String[]{"0", "25", "50", "75", "100"}, new String[]{
                get("interface.menu.squarenessNone"), get("interface.menu.squarenessSlight"), get("interface.menu.squarenessMedium"), get("interface.menu.squarenessStrong"), get("interface.menu.squarenessFull")
            }).keywords(get("interface.menu.squarenessKeywords"));
            rows.toggle(ShellSettings.roundInForums, get("interface.menu.roundInForums"), null);
            rows.footer(get("interface.menu.avatarsFooter"));

            rows.header(get("interface.menu.foldersHeader"));
            rows.toggle(ShellSettings.hideAllChats, get("interface.menu.hideAllChats"), get("interface.menu.hideAllChatsInfo"));
            if (!ShellSettings.hideAllChats.get()) {
                rows.choice(ShellSettings.allChatsTitle, get("interface.menu.allChatsTitle"), null, new String[]{"default", "long"}, new String[]{get("interface.menu.allChatsTitleDefault"), get("interface.menu.allChatsTitleLong")});
            }
            rows.link(get("interface.folderIcons.title"), get("interface.folderIcons.info"), FolderIcons::new);
            rows.toggle(ShellSettings.rememberLastFolder, get("interface.menu.rememberLastFolder"), get("interface.menu.rememberLastFolderInfo"));
            rows.toggle(ShellSettings.foldersAtBottom, get("interface.menu.foldersAtBottom"), get("interface.menu.foldersAtBottomInfo"));
            rows.toggle(ShellSettings.compactFolders, get("interface.menu.compactFolderTabs"), null);
            rows.slider(ShellSettings.folderBarHeight, get("interface.menu.folderBarHeight"), 0, 24, 2, value -> value == 0 ? get("interface.menu.offLabel") : "+" + points(value));
            rows.footer(get("android.interface.foldersRestart"));
            rows.header(get("extras.menu.chatListMenuHeader"));
            rows.toggle(Extras.hidePremiumOffers, get("extras.menu.hidePremiumOffers"), get("extras.menu.hidePremiumOffersInfo"));
            rows.gap();
        }
    }

    public static class HiddenPreviews extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("interface.chatList.hiddenPreviewChats");
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("interface.chatList.hiddenPreviewHeader"));
            PeerPicker.addRows(this, rows, ShellSettings.hidePreviewPeers, get("interface.chatList.hiddenPreviewChats"), get("interface.chatList.addChat"));
            rows.footer(get("interface.chatList.hiddenPreviewFooter"));
        }
    }

    public static class FolderIcons extends PureScreen {

        private static final int PICK = 7301;
        private int folder;

        @Override
        public CharSequence getTitle() {
            return get("interface.folderIcons.title");
        }

        @Override
        public void build(Rows rows) {
            for (MessagesController.DialogFilter filter : MessagesController.getInstance(rows.account).getDialogFilters()) {
                if (SecretFolder.hides(rows.account, filter)) {
                    continue;
                }
                final String icon = Folders.icon(rows.account, filter);
                final CharSequence label = Folders.label(icon, 22);
                final CharSequence name = filter.isDefault() ? LocaleController.getString(R.string.FilterAllChats) : filter.name;
                rows.action(emoji(name), null, () -> choose(filter.id, name, !icon.isEmpty())).value(label == null ? get("interface.folderIcons.none") : emoji(label)).keywords(filter.id + icon);
            }
            rows.footer(get("interface.folderIcons.footer"));
            rows.toggle(ShellSettings.folderIconsOnly, get("interface.folderIcons.iconsOnly"), null);
        }

        private void choose(int id, CharSequence name, boolean has) {
            Reorder.menu(this, name, new CharSequence[]{get("interface.folderIcons.symbol"), get("interface.folderIcons.emoji"), get("interface.folderIcons.picture"), has ? get("interface.folderIcons.remove") : null},
                () -> presentFragment(new FolderSymbols(id)),
                () -> askEmoji(this, currentAccount, id),
                () -> {
                    folder = id;
                    try {
                        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK);
                    } catch (Exception e) {
                        FileLog.e(e);
                    }
                },
                () -> Folders.setIcon(currentAccount, id, null));
        }

        private static void askEmoji(PureScreen screen, int account, int id) {
            Prompt.show(screen, get("interface.folderIcons.emoji"), get("interface.folderIcons.emojiPrompt"), "🙂", "", 12, false, text -> {
                final int[] only = new int[1];
                final String value = text.trim();
                if (!value.isEmpty()) {
                    Emoji.parseEmojis(value, only);
                    if (only[0] < 1 || only[0] > 2) {
                        screen.toast(get("interface.folderIcons.emojiPrompt"));
                        return;
                    }
                    Folders.setIcon(account, id, "e:" + value);
                }
            });
        }

        @Override
        public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
            final Uri uri = data == null ? null : data.getData();
            if (requestCode != PICK || resultCode != Activity.RESULT_OK || uri == null) {
                return;
            }
            final int account = currentAccount;
            final int id = folder;
            Utilities.globalQueue.postRunnable(() -> Folders.setPicture(account, id, uri));
        }
    }

    public static class FolderSymbols extends PureScreen {

        private final int folder;

        public FolderSymbols(int folder) {
            this.folder = folder;
        }

        @Override
        public CharSequence getTitle() {
            return get("interface.folderIcons.symbol");
        }

        @Override
        public void build(Rows rows) {
            final String current = ShellSettings.folderIcons.object(rows.account).optString(String.valueOf(folder), "");
            for (String name : Folders.SYMBOLS.keySet()) {
                rows.check(("s:" + name).equals(current), get("android.folderIcons." + name), null, () -> {
                    Folders.setIcon(currentAccount, folder, "s:" + name);
                    finishFragment();
                }).icon(Folders.SYMBOLS.get(name));
            }
        }
    }

    public static class Panels extends PureScreen {

        private static final String[] PRESETS = {"pulse", "wave", "panelWave", "shake", "neon", "custom"};

        @Override
        public CharSequence getTitle() {
            return get("menu.tab.appearance.panels");
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("interface.menu.tabBarHeader"));
            rows.link(get("interface.tabBar.organizerTitle"), get("interface.menu.tabOrganizerInfo"), TabsScreen::new).keywords(get("interface.menu.tabKeywords")).value(Tabs.summary());
            rows.toggle(ShellSettings.hideTabTitles, get("interface.menu.hideTabTitles"), get("interface.menu.hideTabTitlesInfo"));
            rows.toggle(ShellSettings.tabBarSearch, get("interface.menu.tabBarSearch"), get("interface.menu.tabBarSearchInfo"));
            rows.toggle(ShellSettings.wideTabBar, get("interface.menu.wideTabBar"), null);
            rows.toggle(ShellSettings.hideTabBar, get("interface.menu.hideTabBar"), get("interface.menu.hideTabBarInfo"));
            if (!ShellSettings.hideTabBar.get()) {
                rows.slider(ShellSettings.tabBarHeight, get("interface.menu.tabBarHeight"), 0, 24, 2, value -> value == 0 ? get("interface.menu.offLabel") : "+" + points(value));
                rows.slider(ShellSettings.tabBarLift, get("interface.menu.tabBarLift"), 0, 60, 4, value -> value == 0 ? get("interface.menu.offLabel") : "+" + points(value));
            }
            rows.footer(get("android.interface.tabsRestart"));
            rows.link(get("appearance.liquidGlass.title"), get("appearance.liquidGlass.subtitle"), LookScreens.GlassScreen::new).keywords(get("appearance.liquidGlass.keywords")).value(LookSettings.glassFollow.get() ? null : get("interface.menu.changedLabel"));
            rows.gap();

            rows.header(get("interface.menu.inputHeader"));
            final boolean moved = ShellSettings.inputLift.get() + ShellSettings.inputLeft.get() + ShellSettings.inputRight.get() > 0;
            rows.link(get("interface.menu.inputEditor"), get("interface.menu.inputEditorInfo"), InputPlace::new).value(moved ? get("interface.menu.changedLabel") : null);
            rows.toggle(ShellSettings.characterCounter, get("interface.menu.characterCounter"), get("interface.menu.characterCounterInfo"));
            rows.toggle(ShellSettings.formattingToolbar, get("interface.menu.formattingToolbar"), get("interface.menu.formattingToolbarInfo"));
            rows.toggle(ShellSettings.autoFormatting, get("interface.menu.autoFormatting"), get("interface.menu.autoFormattingInfo"));
            if (ShellSettings.autoFormatting.get()) {
                final String[] names = new String[Input.STYLES.length];
                for (int i = 0; i < names.length; i++) {
                    names[i] = Input.styleName(Input.STYLES[i]);
                }
                rows.choice(ShellSettings.autoFormattingStyle, get("interface.menu.autoFormattingStyle"), null, Input.STYLES, names);
            }
            rows.toggle(ShellSettings.emojiTabFirst, get("interface.menu.emojiTabFirst"), null);
            rows.gap();

            rows.header(get("interface.menu.typingHeader"));
            rows.toggle(ShellSettings.typing, get("interface.menu.typingAnimation"), null);
            if (ShellSettings.typing.get()) {
                final String[] names = new String[PRESETS.length];
                for (int i = 0; i < names.length; i++) {
                    names[i] = get("interface.menu.preset" + Character.toUpperCase(PRESETS[i].charAt(0)) + PRESETS[i].substring(1));
                }
                rows.choice(ShellSettings.typingPreset, get("interface.menu.typingPreset"), null, PRESETS, names);
                if ("custom".equals(ShellSettings.typingPreset.get())) {
                    rows.slider(ShellSettings.typingSpeed, get("interface.menu.typingSpeed"), 0, 100, 5, ShellScreens::percent);
                    rows.slider(ShellSettings.typingScale, get("interface.menu.typingScale"), 0, 100, 5, ShellScreens::percent);
                    rows.slider(ShellSettings.typingOffset, get("interface.menu.typingOffset"), 0, 100, 5, ShellScreens::percent);
                    rows.slider(ShellSettings.typingGlow, get("interface.menu.typingGlow"), 0, 100, 5, ShellScreens::percent);
                } else {
                    rows.slider(ShellSettings.typingIntensity, get("interface.menu.typingIntensity"), 0, 100, 5, ShellScreens::percent);
                }
            }
            rows.footer(get("interface.menu.typingFooter"));

            rows.header(get("interface.menu.buttonsHeader"));
            rows.toggle(ShellSettings.buttons, get("interface.menu.bindButtons"), null);
            if (ShellSettings.buttons.get()) {
                int shown = 0;
                for (String id : SideButtons.IDS) {
                    shown += SideButtons.isHidden(id) ? 0 : 1;
                }
                rows.link(get("interface.binds.buttonsTitle"), null, Buttons::new).value(shown + "/" + SideButtons.IDS.length);
                final boolean changed = !ShellSettings.buttonPositions.get().isEmpty() || ShellSettings.buttonWidth.isChanged(0) || ShellSettings.buttonHeight.isChanged(0);
                rows.link(get("interface.binds.editorTitle"), null, ButtonsPlace::new).value(changed ? get("interface.binds.customLayout") : null);
            }
            rows.footer(get("interface.menu.buttonsFooter"));

            rows.header(get("interface.menu.reactionsHeader"));
            rows.toggle(ShellSettings.reactions, get("interface.menu.customReactions"), null);
            if (ShellSettings.reactions.get()) {
                rows.link(get("interface.reactions.editorTitle"), null, ReactionSet::new).value(String.valueOf(Reactions.list().size()));
                rows.toggle(ShellSettings.appendReactions, get("interface.menu.appendStandardReactions"), null);
            }
            rows.footer(get("interface.menu.reactionsFooter"));
        }
    }

    public static class TabsScreen extends Reorder {
        @Override
        public CharSequence getTitle() {
            return get("interface.tabBar.organizerTitle");
        }

        @Override
        int movable() {
            return Tabs.SLOTS.length;
        }

        @Override
        void onOrder(ArrayList<String> keys) {
            if (keys.size() == Tabs.SLOTS.length) {
                Tabs.saveOrder(keys);
            }
        }

        @Override
        public void build(Rows rows) {
            for (int slot : Tabs.order(false)) {
                final String own = Tabs.title(slot);
                final String original = Tabs.originalTitle(slot);
                final boolean hidden = Tabs.isHidden(slot);
                rows.action(own.isEmpty() ? original : own, own.isEmpty() ? null : original, () -> Reorder.menu(this, original, new CharSequence[]{
                        get("interface.common.rename"),
                        own.isEmpty() ? null : get("interface.common.restoreName"),
                        !Tabs.canHide(slot) ? null : get(hidden ? "interface.common.show" : "interface.common.hide")
                    },
                    () -> Prompt.show(this, get("interface.tabBar.renameTitle"), null, original, own, 24, false, text -> Tabs.rename(slot, text)),
                    () -> Tabs.rename(slot, ""),
                    () -> Tabs.setHidden(slot, !hidden))
                ).value(hidden ? get("interface.common.hiddenLabel") : null).keywords(Tabs.SLOTS[slot]);
            }
            rows.footer(get("interface.tabBar.tabsFooter"));
            if (Tabs.summary() != null) {
                rows.action(get("interface.common.reset"), null, () -> reset(get("interface.tabBar.resetText"), () -> {
                    ShellSettings.tabOrder.reset(0);
                    ShellSettings.tabTitles.reset(0);
                    ShellSettings.hiddenTabs.reset(0);
                })).red();
            }
            rows.footer(get("android.interface.tabsRestart"));
        }
    }

    public static class InputPlace extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("interface.menu.inputEditor");
        }

        @Override
        public void build(Rows rows) {
            rows.slider(ShellSettings.inputLift, get("android.input.lift"), 0, 200, 10, ShellScreens::points);
            rows.slider(ShellSettings.inputLeft, get("android.input.left"), 0, 120, 4, ShellScreens::points);
            rows.slider(ShellSettings.inputRight, get("android.input.right"), 0, 120, 4, ShellScreens::points);
            rows.footer(get("android.input.footer"));
            rows.action(get("interface.inputEditor.reset"), null, () -> {
                ShellSettings.inputLift.reset(0);
                ShellSettings.inputLeft.reset(0);
                ShellSettings.inputRight.reset(0);
            }).red();
        }
    }

    public static class Buttons extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("interface.binds.buttonsTitle");
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("interface.binds.buttonsHeader"));
            for (String id : SideButtons.IDS) {
                rows.toggle(!SideButtons.isHidden(id), SideButtons.title(id), null, value -> SideButtons.setHidden(id, !value)).icon(SideButtons.icon(id));
            }
        }
    }

    public static class ButtonsPlace extends PureScreen {

        private FrameLayout preview;

        @Override
        public CharSequence getTitle() {
            return get("interface.binds.editorTitle");
        }

        @Override
        public View createView(Context context) {
            preview = new FrameLayout(context) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(Math.min(dp(520), AndroidUtilities.displaySize.y * 3 / 5), MeasureSpec.EXACTLY));
                }
            };
            preview.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray, getResourceProvider()));
            final android.widget.TextView hint = new android.widget.TextView(context);
            hint.setText(get("interface.binds.editorHint"));
            hint.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, getResourceProvider()));
            hint.setGravity(Gravity.CENTER);
            preview.addView(hint, LayoutHelper.createFrame(220, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));
            preview.addView(SideButtons.editor(context, getResourceProvider()), LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            return super.createView(context);
        }

        @Override
        public void build(Rows rows) {
            if (preview != null) {
                rows.view(preview);
            }
            rows.gap();
            rows.header(get("interface.binds.sizeHeader"));
            rows.slider(ShellSettings.buttonWidth, get("interface.binds.width"), 28, 72, 4, ShellScreens::points);
            rows.slider(ShellSettings.buttonHeight, get("interface.binds.height"), 28, 72, 4, ShellScreens::points);
            rows.gap();
            rows.action(get("interface.binds.reset"), null, () -> {
                ShellSettings.buttonPositions.reset(0);
                ShellSettings.buttonWidth.reset(0);
                ShellSettings.buttonHeight.reset(0);
            }).red();
        }
    }

    public static class ReactionSet extends Reorder {

        private SelectAnimatedEmojiDialog.SelectAnimatedEmojiDialogWindow popup;

        @Override
        public CharSequence getTitle() {
            return get("interface.reactions.editorTitle");
        }

        @Override
        int movable() {
            return Reactions.list().size();
        }

        @Override
        void onOrder(ArrayList<String> keys) {
            if (new HashSet<>(keys).equals(new HashSet<>(Reactions.list()))) {
                Reactions.save(keys);
            }
        }

        @Override
        public void build(Rows rows) {
            final ArrayList<String> list = Reactions.list();
            boolean custom = false;
            for (String item : list) {
                final ReactionsLayoutInBubble.VisibleReaction reaction = Reactions.parse(item);
                final CharSequence title;
                String name = null;
                if (reaction != null && reaction.documentId != 0) {
                    custom = true;
                    final SpannableString text = new SpannableString("e");
                    text.setSpan(new AnimatedEmojiSpan(reaction.documentId, 1.3f, Theme.chat_msgTextPaint.getFontMetricsInt()), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    title = text;
                    name = get("interface.reactions.customLabel");
                } else {
                    final String value = item.substring(2);
                    final TLRPC.TL_availableReaction known = MediaDataController.getInstance(rows.account).getReactionsMap().get(value);
                    title = emoji(known == null ? value : value + "  " + known.title);
                }
                rows.action(title, null, () -> Reorder.menu(this, null, new CharSequence[]{LocaleController.getString(R.string.Delete)}, () -> {
                    final ArrayList<String> left = Reactions.list();
                    left.remove(item);
                    Reactions.save(left);
                })).value(name).keywords(item);
            }
            rows.footer(get("interface.reactions.listFooter"));
            rows.action(get("interface.reactions.add"), get("interface.reactions.addInfo"), this::pick).icon(R.drawable.msg_reactions);
            if (custom && !getUserConfig().isPremium()) {
                rows.footer(get("interface.reactions.premiumNote"));
            }
            if (!ShellSettings.reactionList.get().isEmpty()) {
                rows.action(get("interface.common.reset"), null, () -> reset(get("interface.reactions.resetText"), () -> ShellSettings.reactionList.set(""))).red();
            }
        }

        private void chosen(ReactionsLayoutInBubble.VisibleReaction reaction) {
            if (popup != null) {
                popup.dismiss();
                popup = null;
            }
            if (Reactions.add(reaction)) {
                toast(get("interface.reactions.addedToSet"));
            } else if (Reactions.list().size() >= Reactions.MAX) {
                toast(get("interface.reactions.full", "max", Reactions.MAX));
            }
        }

        private void pick() {
            if (getContext() == null || popup != null || getFragmentView() == null) {
                return;
            }
            final SelectAnimatedEmojiDialog layout = new SelectAnimatedEmojiDialog(this, getContext(), false, null, SelectAnimatedEmojiDialog.TYPE_SET_DEFAULT_REACTION, getResourceProvider()) {
                @Override
                protected void onEmojiSelected(View view, Long documentId, TLRPC.Document document, TL_stars.TL_starGiftUnique gift, Integer until) {
                    if (documentId != null) {
                        chosen(ReactionsLayoutInBubble.VisibleReaction.fromCustomEmoji(documentId));
                    }
                }

                @Override
                protected void onReactionClick(ImageViewEmoji emoji, ReactionsLayoutInBubble.VisibleReaction reaction) {
                    chosen(reaction);
                }
            };
            final ArrayList<ReactionsLayoutInBubble.VisibleReaction> reactions = new ArrayList<>();
            for (TLRPC.TL_availableReaction reaction : getMediaDataController().getEnabledReactionsList()) {
                reactions.add(ReactionsLayoutInBubble.VisibleReaction.fromEmojicon(reaction));
            }
            layout.setRecentReactions(reactions);
            layout.setSaveState(3);
            popup = new SelectAnimatedEmojiDialog.SelectAnimatedEmojiDialogWindow(layout, LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT) {
                @Override
                public void dismiss() {
                    super.dismiss();
                    popup = null;
                }
            };
            popup.showAtLocation(getFragmentView(), Gravity.CENTER, 0, 0);
            popup.dimBehind();
        }
    }

    public static void buildSettingsTab(Rows rows) {
        rows.header(get("interface.menu.settingsTabHeader"));
        int hidden = 0;
        for (int id : SettingsItems.KEYS.keySet()) {
            hidden += SettingsItems.isHidden(id) ? 1 : 0;
        }
        final CharSequence label = hidden > 0 ? plural("interface.menu.hiddenCount", hidden) : ShellSettings.settingsOrder.get().isEmpty() ? null : get("interface.menu.changedLabel");
        rows.link(get("interface.settingsTab.itemsTitle"), get("interface.menu.settingsItemsInfo"), Items::new).value(label).keywords(get("interface.menu.settingsItemsKeywords"));
        final int count = SettingsItems.shortcuts(rows.account).size();
        rows.link(get("interface.shortcuts.title"), get("interface.menu.shortcutsInfo"), Shortcuts::new).value(count == 0 ? null : String.valueOf(count)).keywords(get("interface.menu.shortcutsKeywords"));
        rows.footer(get("interface.menu.settingsTabFooter"));
    }

    public static class Items extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("interface.settingsTab.itemsTitle");
        }

        @Override
        public void build(Rows rows) {
            boolean first = true;
            for (int[] block : SettingsItems.BLOCKS) {
                if (first) {
                    rows.header(get("interface.settingsTab.itemsHeader"));
                }
                final ArrayList<Integer> list = SettingsItems.ordered(block);
                for (int i = 0; i < list.size(); i++) {
                    final int id = list.get(i);
                    final int index = i;
                    final boolean hidden = SettingsItems.isHidden(id);
                    rows.action(SettingsItems.title(id), null, () -> Reorder.menu(this, SettingsItems.title(id), new CharSequence[]{
                            get(hidden ? "interface.common.show" : "interface.common.hide"),
                            index == 0 ? null : get("interface.common.moveUp"),
                            index == list.size() - 1 ? null : get("interface.common.moveDown")
                        },
                        () -> SettingsItems.setHidden(id, !hidden),
                        () -> SettingsItems.move(id, -1),
                        () -> SettingsItems.move(id, 1))
                    ).value(hidden ? get("interface.common.hiddenLabel") : null).keywords(SettingsItems.KEYS.get(id));
                }
                rows.gap();
                first = false;
            }
            rows.footer(get("interface.settingsTab.itemsFooter"));
            if (!ShellSettings.hiddenSettings.get().isEmpty() || !ShellSettings.settingsOrder.get().isEmpty()) {
                rows.action(get("interface.common.reset"), null, () -> confirm(get("interface.common.resetTitle"), get("interface.settingsTab.resetText"), get("interface.common.reset"), true, () -> {
                    ShellSettings.hiddenSettings.set("");
                    ShellSettings.settingsOrder.set("");
                })).red();
            }
        }
    }

    public static class Shortcuts extends Reorder {
        @Override
        public CharSequence getTitle() {
            return get("interface.shortcuts.title");
        }

        @Override
        int movable() {
            return SettingsItems.shortcuts(currentAccount).size();
        }

        @Override
        void onOrder(ArrayList<String> keys) {
            final ArrayList<SettingsItems.Shortcut> old = SettingsItems.shortcuts(currentAccount);
            final ArrayList<SettingsItems.Shortcut> list = new ArrayList<>();
            for (String key : keys) {
                for (SettingsItems.Shortcut shortcut : old) {
                    if (key.equals(key(shortcut))) {
                        list.add(shortcut);
                        break;
                    }
                }
            }
            if (list.size() == old.size()) {
                SettingsItems.saveShortcuts(currentAccount, list);
            }
        }

        private static String key(SettingsItems.Shortcut shortcut) {
            return shortcut.kind + shortcut.peer + shortcut.url;
        }

        @Override
        public void build(Rows rows) {
            final ArrayList<SettingsItems.Shortcut> list = SettingsItems.shortcuts(rows.account);
            for (SettingsItems.Shortcut shortcut : list) {
                final boolean site = "site".equals(shortcut.kind);
                final boolean app = "app".equals(shortcut.kind);
                rows.action(SettingsItems.title(rows.account, shortcut), site ? shortcut.url : null, () -> Reorder.menu(this, SettingsItems.title(currentAccount, shortcut), new CharSequence[]{get("interface.common.open"), LocaleController.getString(R.string.Delete)},
                    () -> SettingsItems.open(this, shortcut),
                    () -> {
                        final ArrayList<SettingsItems.Shortcut> left = SettingsItems.shortcuts(currentAccount);
                        left.removeIf(other -> key(other).equals(key(shortcut)));
                        SettingsItems.saveShortcuts(currentAccount, left);
                    })
                ).value(site ? get("interface.settingsTab.siteBadge") : app ? get("interface.settingsTab.miniAppBadge") : null).keywords(key(shortcut));
            }
            if (list.isEmpty()) {
                rows.footer(get("interface.shortcuts.empty"));
            } else {
                rows.gap();
            }
            rows.action(get("interface.shortcuts.addChat"), null, () -> peers(false)).icon(R.drawable.msg_discussion);
            rows.action(get("interface.shortcuts.addMiniApp"), null, () -> peers(true)).icon(R.drawable.msg_bot);
            rows.action(get("interface.shortcuts.addSite"), null, this::site).icon(R.drawable.msg_link);
        }

        private void add(SettingsItems.Shortcut shortcut) {
            final ArrayList<SettingsItems.Shortcut> list = SettingsItems.shortcuts(currentAccount);
            for (SettingsItems.Shortcut other : list) {
                if (key(other).equals(key(shortcut))) {
                    return;
                }
            }
            list.add(shortcut);
            SettingsItems.saveShortcuts(currentAccount, list);
        }

        private void peers(boolean app) {
            final Set<Long> none = new HashSet<>();
            PeerPicker.open(this, get(app ? "interface.shortcuts.miniAppPrompt" : "interface.shortcuts.chatPrompt"), none, chosen -> {
                for (Long peer : chosen) {
                    final TLRPC.User user = app ? Peers.user(currentAccount, peer) : null;
                    if (app && (user == null || !user.bot_has_main_app)) {
                        AndroidUtilities.runOnUIThread(() -> toast(get("interface.shortcuts.notMiniApp")), 400);
                        continue;
                    }
                    final SettingsItems.Shortcut shortcut = new SettingsItems.Shortcut();
                    shortcut.kind = app ? "app" : "peer";
                    shortcut.peer = peer;
                    shortcut.url = "";
                    shortcut.title = "";
                    add(shortcut);
                }
            });
        }

        private void site() {
            Prompt.show(this, get("interface.shortcuts.sitePrompt"), null, "https://", "", 512, false, text -> {
                String url = text.trim();
                if (!url.contains("://")) {
                    url = "https://" + url;
                }
                final Uri uri = Uri.parse(url);
                final String host = uri.getHost();
                if (host == null || !host.contains(".") || !"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme())) {
                    toast(get("interface.shortcuts.invalidUrl"));
                    return;
                }
                final String address = url;
                AndroidUtilities.runOnUIThread(() -> Prompt.show(this, get("interface.shortcuts.siteTitlePrompt"), null, host, host, 64, false, title -> {
                    final SettingsItems.Shortcut shortcut = new SettingsItems.Shortcut();
                    shortcut.kind = "site";
                    shortcut.url = address;
                    shortcut.title = title.trim().isEmpty() ? host : title.trim();
                    add(shortcut);
                }), 300);
            });
        }
    }

    public static class Icons extends PureScreen {

        private AppIconsSelectorCell icons;

        @Override
        public CharSequence getTitle() {
            return get("menu.tab.appearance.icons");
        }

        @Override
        public View createView(Context context) {
            icons = new AppIconsSelectorCell(context, this, currentAccount);
            return super.createView(context);
        }

        @Override
        public void build(Rows rows) {
            rows.header(LocaleController.getString(R.string.AppIcon));
            if (icons != null) {
                rows.view(icons);
            }
            rows.footer(get("android.interface.iconFooter"));
            rows.link(get("interface.iconPacks.title"), get("interface.menu.iconPacksInfo"), IconPackScreens.Packs::new).keywords(get("interface.menu.iconPacksKeywords"));
            rows.gap();
        }
    }
}
