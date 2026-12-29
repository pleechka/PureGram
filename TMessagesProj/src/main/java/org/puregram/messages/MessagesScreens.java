package org.puregram.messages;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.content.Context;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.extras.Extras;
import org.puregram.core.Peers;
import org.puregram.core.Setting;
import org.puregram.ui.PeerPicker;
import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Row;
import org.puregram.ui.Rows;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.LanguageSelectActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

public final class MessagesScreens {

    private MessagesScreens() {
    }

    private static CharSequence count(String key, int count) {
        return count == 0 ? null : plural(key, count);
    }

    private static void menu(PureScreen screen, CharSequence title, String[] items, Utilities.Callback<Integer> chosen) {
        if (screen.getParentActivity() == null) {
            return;
        }
        screen.showDialog(new AlertDialog.Builder(screen.getParentActivity(), screen.getResourceProvider())
            .setTitle(title)
            .setItems(items, (d, which) -> {
                chosen.run(which);
                screen.update();
            })
            .create());
    }

    public static class Restrictions extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.messages.restrictions");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(MessagesSettings.removeAds, get("restrictions.menu.removeAds"), get("restrictions.menu.removeAdsInfo")).keywords(get("restrictions.menu.removeAdsKeywords"));
            rows.toggle(MessagesSettings.revealSpoilers, get("restrictions.menu.revealSpoilers"), get("restrictions.menu.revealSpoilersInfo"));
        }
    }

    public static class Sending extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.messages.sending");
        }

        @Override
        public void build(Rows rows) {
            final int account = rows.account;
            rows.header(get("sending.menu.textHeader"));
            rows.toggle(MessagesSettings.wordReplacement, get("sending.menu.wordReplacement"), get("sending.menu.wordReplacementInfo"));
            if (MessagesSettings.wordReplacement.get()) {
                rows.link(get("sending.menu.rules"), null, Rules::new).value(count("sending.menu.rulesCount", MessagesSettings.replacementRules.array(0).length()));
            }
            rows.toggle(MessagesSettings.antiCaps, get("sending.menu.antiCaps"), get("sending.menu.antiCapsInfo"));
            rows.toggle(MessagesSettings.hyperlink, get("sending.menu.hyperlink"), get("sending.menu.hyperlinkInfo"));
            if (MessagesSettings.hyperlink.get()) {
                final long target = Peers.fromKey(MessagesSettings.hyperlinkTarget.get(account));
                rows.action(get("sending.menu.hyperlinkTarget"), null, () -> askTarget(account, target)).value(target == 0 ? get("sending.menu.hyperlinkTargetNone") : Peers.name(account, target));
            }
            rows.footer(get("sending.menu.textFooter"));

            rows.header(get("sending.menu.repliesHeader"));
            rows.toggle(MessagesSettings.autoQuote, get("sending.menu.autoQuote"), get("sending.menu.autoQuoteInfo"));
            if (MessagesSettings.autoQuote.get()) {
                rows.toggle(MessagesSettings.autoQuoteSkipComments, get("sending.menu.autoQuoteSkipComments"), null);
            }
            rows.toggle(MessagesSettings.anonymousStickers, get("sending.menu.anonymousStickers"), get("sending.menu.anonymousStickersInfo"));
            rows.toggle(MessagesSettings.withoutVia, get("sending.menu.withoutVia"), get("sending.menu.withoutViaInfo"));
            if (MessagesSettings.withoutVia.get()) {
                rows.toggle(MessagesSettings.keepBotCaption, get("sending.menu.keepCaption"), null);
            }
            rows.gap();

            rows.header(get("sending.menu.inputHeader"));
            rows.toggle(ChatHooks.sendByEnter(), get("sending.menu.sendOnReturn"), get("sending.menu.sendOnReturnInfo"), ChatHooks::setSendByEnter);
            rows.toggle(MessagesSettings.hideSendAs, get("sending.menu.hideSendAs"), null);
            rows.toggle(MessagesSettings.hideAi, get("sending.menu.hideAI"), get("sending.menu.hideAIInfo"));
            rows.toggle(Extras.mentionChain, get("extras.menu.mentionChain"), get("extras.menu.mentionChainInfo"));
            rows.toggle(Extras.noRecordTooltip, get("extras.menu.noRecordTooltip"), get("extras.menu.noRecordTooltipInfo"));
            rows.toggle(MessagesSettings.renameFiles, get("sending.menu.renameFiles"), get("sending.menu.renameFilesInfo"));
            rows.toggle(MessagesSettings.rememberForward, get("sending.menu.rememberForward"), get("sending.menu.rememberForwardInfo"));
            rows.choice(MessagesSettings.silent, get("sending.menu.silent"), null, new String[]{"never", "always", "ghostMode"}, new String[]{get("sending.menu.silentNever"), get("sending.menu.silentAlways"), get("sending.menu.silentGhostMode")});
        }

        private void askTarget(int account, long current) {
            Prompt.show(this, get("sending.hyperlink.promptTitle"), get("sending.hyperlink.promptText"), get("sending.hyperlink.promptTitle"), current == 0 ? "" : String.valueOf(current), 64, false, value -> {
                String name = value.trim();
                if (name.isEmpty()) {
                    MessagesSettings.hyperlinkTarget.set(account, "");
                    return;
                }
                if (name.startsWith("@")) {
                    name = name.substring(1);
                }
                try {
                    accept(account, Long.parseLong(name));
                } catch (NumberFormatException e) {
                    MessagesController.getInstance(account).getUserNameResolver().resolve(name, id -> accept(account, id == null || id == Long.MAX_VALUE ? 0 : id));
                }
            });
        }

        private void accept(int account, long id) {
            if (id < 0) {
                toast(get("sending.hyperlink.notUser"));
            } else if (id == 0 || Peers.user(account, id) == null) {
                toast(get("sending.hyperlink.notFound"));
            } else {
                MessagesSettings.hyperlinkTarget.set(account, Peers.toKey(account, id));
            }
        }
    }

    public static class Rules extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("sending.rules.title");
        }

        @Override
        public void build(Rows rows) {
            final JSONArray rules = MessagesSettings.replacementRules.array(0);
            rows.action(get("sending.rules.add"), null, () -> edit(-1)).icon(R.drawable.msg_add);
            for (int i = 0; i < rules.length(); i++) {
                final JSONObject rule = rules.optJSONObject(i);
                if (rule == null) {
                    continue;
                }
                final int index = i;
                rows.action(rule.optString("source") + " → " + rule.optString("replacement"), null, () -> menu(this, rule.optString("source"), new String[]{get("sending.rules.edit"), get("sending.rules.delete")}, which -> {
                    if (which == 0) {
                        edit(index);
                    } else {
                        final JSONArray updated = MessagesSettings.replacementRules.array(0);
                        updated.remove(index);
                        MessagesSettings.replacementRules.put(0, updated);
                    }
                }));
            }
            rows.footer((rules.length() == 0 ? get("sending.rules.empty") + "\n\n" : "") + get("sending.rules.footer"));
        }

        private void edit(int index) {
            final JSONObject current = index < 0 ? null : MessagesSettings.replacementRules.array(0).optJSONObject(index);
            Prompt.show(this, get("sending.rules.sourcePrompt"), null, get("sending.rules.sourcePrompt"), current == null ? "" : current.optString("source"), 128, false, value -> {
                final String source = value.trim();
                if (source.isEmpty()) {
                    return;
                }
                Prompt.show(this, get("sending.rules.replacementPrompt"), null, get("sending.rules.replacementPrompt"), current == null ? "" : current.optString("replacement"), 512, false, replacement -> save(index, current, source, replacement));
            });
        }

        private void save(int index, JSONObject current, String source, String replacement) {
            final JSONArray old = MessagesSettings.replacementRules.array(0);
            final JSONArray updated = new JSONArray();
            try {
                final JSONObject rule = current == null ? new JSONObject().put("wholeWord", true).put("caseSensitive", false) : current;
                rule.put("source", source).put("replacement", replacement);
                for (int i = 0; i < old.length(); i++) {
                    final JSONObject item = old.optJSONObject(i);
                    if (i == index) {
                        updated.put(rule);
                    } else if (item != null && !item.optString("source").equalsIgnoreCase(source)) {
                        updated.put(item);
                    }
                }
                if (index < 0) {
                    updated.put(rule);
                }
                MessagesSettings.replacementRules.put(0, updated);
            } catch (JSONException ignore) {
            }
        }
    }

    public static class Translations extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.messages.translation");
        }

        @Override
        public void build(Rows rows) {
            rows.choice(get("translation.menu.service"), null, new String[]{get("translation.menu.serviceTelegram"), get("translation.menu.serviceGoogle")}, Translation.usesGoogle() ? 1 : 0, which -> {
                if (which == 0) {
                    MessagesSettings.translationService.set("telegram");
                } else if (MessagesSettings.googleAccepted.get()) {
                    MessagesSettings.translationService.set("google");
                } else {
                    confirm(get("translation.consent.title"), get("translation.consent.text"), get("translation.consent.accept"), false, () -> {
                        MessagesSettings.googleAccepted.set(true);
                        MessagesSettings.translationService.set("google");
                    });
                }
            }).keywords(get("translation.menu.keyword"));
            rows.footer(get("translation.menu.serviceFooter"));

            rows.toggle(MessagesSettings.photoTranslation, get("translation.menu.photo"), get("android.translation.photoInfo"));
            rows.toggle(MessagesSettings.quickTranslate, get("translation.menu.quickButton"), get("translation.menu.quickButtonInfo"));
            rows.toggle(MessagesSettings.translateBeforeSending, get("translation.menu.beforeSending"), get("translation.menu.beforeSendingInfo"));
            if (MessagesSettings.translateBeforeSending.get()) {
                rows.action(get("translation.menu.beforeSendingLanguage"), null, () -> Translation.chooseLanguage(getParentActivity(), get("translation.menu.beforeSendingLanguage"), MessagesSettings.sendingLanguage.get(), MessagesSettings.sendingLanguage::set)).value(Translation.name(MessagesSettings.sendingLanguage.get()));
            }
            rows.gap();
            rows.link(get("translation.menu.telegramSettings"), get("translation.menu.telegramSettingsInfo"), LanguageSelectActivity::new);
        }
    }

    public static class MenuAndGestures extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.messages.menuGestures");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(MessagesSettings.customMenu, get("messageMenu.menu.custom"), get("messageMenu.menu.customInfo"));
            if (MessagesSettings.customMenu.get()) {
                rows.link(get("messageMenu.menu.items"), get("messageMenu.menu.itemsInfo"), MenuItems::new);
            }
            rows.gap();
            rows.header(get("gestures.menu.header"));
            rows.toggle(MessagesSettings.doubleTapToEdit, get("gestures.menu.doubleTapToEdit"), get("gestures.menu.doubleTapToEditInfo"));
            rows.gap();
            rows.header(get("extras.menu.linksHeader"));
            rows.toggle(Extras.linkPreviewOpensMedia, get("extras.menu.linkPreviewOpensMedia"), get("extras.menu.linkPreviewOpensMediaInfo"));
            rows.toggle(Extras.linkMenuShare, get("extras.menu.linkMenuShare"), get("extras.menu.linkMenuShareInfo"));
            rows.toggle(Extras.bioLinks, get("extras.menu.bioLinks"), get("extras.menu.bioLinksInfo"));
            rows.toggle(Extras.systemShareSheet, get("extras.menu.systemShareSheet"), get("extras.menu.systemShareSheetInfo"));
            rows.toggle(Extras.hideRepostToStory, get("extras.menu.hideRepostToStory"), get("extras.menu.hideRepostToStoryInfo"));
            rows.gap();
            rows.header(get("extras.menu.messageToolsHeader"));
            rows.toggle(Extras.selectionPanelButtons, get("extras.menu.selectionPanelButtons"), get("extras.menu.selectionPanelButtonsInfo"));
        }
    }

    public static class MenuItems extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("messageMenu.menu.items");
        }

        @Override
        public View createView(Context context) {
            final View view = super.createView(context);
            listView.listenReorder((section, items) -> {
                final ArrayList<MenuOptions.Item> order = new ArrayList<>();
                for (UItem item : items) {
                    final Row row = rowOf(item);
                    for (MenuOptions.Item option : MenuOptions.ITEMS) {
                        if (row != null && option.key.equals(row.keywords)) {
                            order.add(option);
                        }
                    }
                }
                if (order.size() == MenuOptions.ITEMS.length) {
                    MenuOptions.saveOrder(order);
                }
            });
            listView.allowReorder(true);
            return view;
        }

        @Override
        protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
            final Rows rows = new Rows(currentAccount);
            build(rows);
            adapter.reorderSectionStart();
            addRows(items, rows);
            final ArrayList<UItem> tail = new ArrayList<>(items.subList(MenuOptions.ITEMS.length, items.size()));
            items.subList(MenuOptions.ITEMS.length, items.size()).clear();
            adapter.reorderSectionEnd();
            items.addAll(tail);
        }

        @Override
        public void build(Rows rows) {
            boolean changed = !MessagesSettings.menuOrder.get().isEmpty();
            for (MenuOptions.Item item : MenuOptions.ordered()) {
                rows.check(item.shown == null || item.shown.get(), item.name(), null, item.shown == null ? null : () -> item.shown.set(!item.shown.get())).keywords(item.key);
                changed |= item.shown != null && !item.shown.get();
            }
            rows.footer(get("messageMenu.items.footer"));
            if (changed) {
                rows.action(LocaleController.getString(R.string.Reset), null, () -> confirm(LocaleController.getString(R.string.Reset), get("messageMenu.items.resetText"), LocaleController.getString(R.string.Reset), true, () -> {
                    MessagesSettings.menuOrder.set("");
                    for (MenuOptions.Item item : MenuOptions.ITEMS) {
                        if (item.shown != null) {
                            item.shown.set(true);
                        }
                    }
                })).red();
            }
        }
    }

    public static void buildChats(PureScreen screen, Rows rows) {
        final int account = rows.account;
        rows.header(get("menu.section.messages.chats"));
        rows.toggle(MessagesSettings.hideGreeting, get("chats.menu.hideGreeting"), get("chats.menu.hideGreetingInfo"));
        rows.toggle(MessagesSettings.hideJoined, get("chats.menu.hideJoined"), get("chats.menu.hideJoinedInfo"));
        rows.toggle(org.puregram.ghost.GhostSettings.hideBlocked, get("ghostMode.blocked.toggle"), get("ghostMode.blocked.toggleInfo"));
        rows.toggle(MessagesSettings.keywordFilter, get("chats.menu.keywordFilter"), get("chats.menu.keywordFilterInfo"));
        if (MessagesSettings.keywordFilter.get()) {
            rows.link(get("chats.menu.keywords"), null, Keywords::new).value(count("chats.menu.keywordsCount", Filters.lines().size()));
            rows.link(get("chats.menu.localCreator"), get("chats.menu.localCreatorInfo"), LocalChannels::new).value(count("chats.menu.localCreatorCount", LocalCreator.channels.get(account).size()));
            rows.link(get("chats.hiddenAuthors.title"), null, HiddenAuthors::new).value(MessagesSettings.hiddenAuthors.get(account).isEmpty() ? null : String.valueOf(MessagesSettings.hiddenAuthors.get(account).size()));
            rows.toggle(MessagesSettings.keywordHide, get("chats.menu.keywordHide"), get("chats.menu.keywordHideInfo"));
        }
        rows.toggle(MessagesSettings.hideChannelButton, get("chats.menu.hideChannelButton"), get("chats.menu.hideChannelButtonInfo"));
        rows.toggle(MessagesSettings.noNext, get("chats.menu.noNext"), get("chats.menu.noNextInfo"));
        rows.toggle(MessagesSettings.noDeleteEffect, get("chats.menu.noDeleteEffect"), get("chats.menu.noDeleteEffectInfo"));
        rows.toggle(MessagesSettings.hideRecordButton, get("chats.menu.hideRecordButton"), get("chats.menu.hideRecordButtonInfo"));
        rows.toggle(Extras.searchPartialWords, get("extras.menu.searchPartialWords"), get("extras.menu.searchPartialWordsInfo"));
        rows.footer(get("chats.menu.unlimitedPinsInfo"));

        rows.header(get("extras.menu.groupsHeader"));
        rows.toggle(Extras.adminListsForAllAdmins, get("extras.menu.adminListsForAllAdmins"), get("extras.menu.adminListsForAllAdminsInfo"));
        rows.toggle(Extras.recentActionsShortcut, get("extras.menu.recentActionsShortcut"), get("extras.menu.recentActionsShortcutInfo"));
        rows.toggle(Extras.administratorsMenuItem, get("extras.menu.administratorsMenuItem"), get("extras.menu.administratorsMenuItemInfo"));
        rows.toggle(Extras.hiddenPinnedMenuItem, get("extras.menu.hiddenPinnedMenuItem"), get("extras.menu.hiddenPinnedMenuItemInfo"));
        rows.toggle(Extras.restrictionReasonCode, get("extras.menu.restrictionReasonCode"), get("extras.menu.restrictionReasonCodeInfo"));
        rows.gap();

        rows.header(get("notifications.menu.header"));
        final String[] titles = {get("notifications.menu.modeStandard"), get("notifications.menu.modeSilent"), get("notifications.menu.modeDisabled")};
        rows.choice(MessagesSettings.pinnedNotifications, get("notifications.menu.pinned"), null, Notifications.MODES, titles);
        rows.choice(MessagesSettings.mentionNotifications, get("notifications.menu.mentions"), null, Notifications.MODES, titles);
        rows.link(get("notifications.menu.exceptions"), null, NotificationExceptions::new).value(count("notifications.menu.exceptionsCount", exceptionPeers(account).size()));
        rows.footer(get("notifications.menu.footer"));
        rows.toggle(Extras.extraMuteDurations, get("extras.menu.extraMuteDurations"), get("extras.menu.extraMuteDurationsInfo"));
        rows.toggle(Extras.hideAccountInNotifications, get("extras.menu.hideAccountInNotifications"), get("extras.menu.hideAccountInNotificationsInfo"));
        rows.gap();
    }

    public static class Keywords extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("chats.keywords.title");
        }

        @Override
        public void build(Rows rows) {
            final List<String> lines = Filters.lines();
            rows.action(get("chats.keywords.add"), null, this::ask).icon(R.drawable.msg_add);
            for (String line : lines) {
                rows.action(line, null, () -> confirm(line, get("chats.keywords.delete") + "?", get("chats.keywords.delete"), true, () -> {
                    final List<String> updated = Filters.lines();
                    updated.remove(line);
                    Filters.setLines(updated);
                }));
            }
            rows.footer((lines.isEmpty() ? get("chats.keywords.empty") + "\n\n" : "") + get("chats.keywords.footer"));
        }

        private void ask() {
            Prompt.show(this, get("chats.keywords.add"), null, get("chats.keywords.prompt"), "", 256, false, value -> {
                final String line = value.trim();
                if (line.isEmpty()) {
                    return;
                }
                if (Filters.isPattern(line) && Filters.pattern(line) == null) {
                    toast(get("chats.keywords.invalid"));
                    return;
                }
                final List<String> lines = Filters.lines();
                for (String item : lines) {
                    if (item.equalsIgnoreCase(line)) {
                        return;
                    }
                }
                lines.add(line);
                Filters.setLines(lines);
            });
        }
    }

    public static class HiddenAuthors extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("chats.hiddenAuthors.title");
        }

        @Override
        public void build(Rows rows) {
            PeerPicker.addRows(this, rows, MessagesSettings.hiddenAuthors, get("chats.hiddenAuthors.title"), get("chats.hiddenAuthors.add"));
            rows.footer((MessagesSettings.hiddenAuthors.get(rows.account).isEmpty() ? get("chats.hiddenAuthors.empty") + "\n\n" : "") + get("chats.hiddenAuthors.footer"));
        }
    }

    public static class LocalChannels extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("chats.localCreator.title");
        }

        @Override
        public void build(Rows rows) {
            for (long dialogId : LocalCreator.channels.get(rows.account)) {
                rows.peer(dialogId, null, () -> menu(this, Peers.name(rows.account, dialogId), new String[]{get("chats.localCreator.disable")}, which -> LocalCreator.toggle(rows.account, dialogId)));
            }
            rows.footer((LocalCreator.channels.get(rows.account).isEmpty() ? get("chats.localCreator.empty") + "\n\n" : "") + get("chats.menu.localCreatorInfo") + ". " + get("chats.localCreator.footer"));
        }
    }

    private static Set<Long> exceptionPeers(int account) {
        final Set<Long> result = new HashSet<>();
        for (Setting.Json setting : new Setting.Json[]{MessagesSettings.pinnedExceptions, MessagesSettings.mentionExceptions}) {
            for (Iterator<String> keys = setting.object(account).keys(); keys.hasNext(); ) {
                final long peer = Peers.fromKey(keys.next());
                if (peer != 0) {
                    result.add(peer);
                }
            }
        }
        return result;
    }

    public static class NotificationExceptions extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("notifications.exceptions.title");
        }

        private String title(String mode) {
            return mode == null ? get("notifications.exceptions.general") : get(Notifications.DISABLED.equals(mode) ? "notifications.menu.modeDisabled" : Notifications.SILENT.equals(mode) ? "notifications.menu.modeSilent" : "notifications.menu.modeStandard");
        }

        @Override
        public void build(Rows rows) {
            final int account = rows.account;
            final Set<Long> peers = exceptionPeers(account);
            rows.action(get("notifications.exceptions.add"), null, () -> PeerPicker.open(this, get("notifications.exceptions.add"), Collections.emptySet(), chosen -> {
                if (!chosen.isEmpty()) {
                    org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> edit(account, chosen), 300);
                }
            })).icon(R.drawable.msg_contact_add);
            for (Long peer : peers) {
                final String info = get("notifications.exceptions.pinnedValue", "mode", title(Notifications.exception(account, MessagesSettings.pinnedExceptions, peer)))
                    + " · " + get("notifications.exceptions.mentionsValue", "mode", title(Notifications.exception(account, MessagesSettings.mentionExceptions, peer)));
                rows.peer(peer, info, () -> edit(account, Collections.singleton(peer)));
            }
            rows.footer((peers.isEmpty() ? get("notifications.exceptions.empty") + "\n\n" : "") + get("notifications.menu.footer"));
        }

        private void edit(int account, Set<Long> peers) {
            final CharSequence name = peers.size() == 1 ? Peers.name(account, peers.iterator().next()) : plural("notifications.menu.exceptionsCount", peers.size());
            menu(this, name, new String[]{get("notifications.menu.pinned"), get("notifications.menu.mentions"), get("notifications.exceptions.remove")}, which -> {
                if (which == 2) {
                    for (Long peer : peers) {
                        Notifications.setException(account, MessagesSettings.pinnedExceptions, peer, null);
                        Notifications.setException(account, MessagesSettings.mentionExceptions, peer, null);
                    }
                    return;
                }
                chooseMode(account, peers, which == 0 ? MessagesSettings.pinnedExceptions : MessagesSettings.mentionExceptions, get(which == 0 ? "notifications.menu.pinned" : "notifications.menu.mentions"));
            });
        }

        private void chooseMode(int account, Set<Long> peers, Setting.Json setting, String title) {
            if (getParentActivity() == null) {
                return;
            }
            final String current = Notifications.exception(account, setting, peers.iterator().next());
            final String[] names = {title(null), title(Notifications.STANDARD), title(Notifications.SILENT), title(Notifications.DISABLED)};
            int selected = 0;
            for (int i = 0; i < Notifications.MODES.length; i++) {
                if (Notifications.MODES[i].equals(current)) {
                    selected = i + 1;
                }
            }
            showDialog(AlertsCreator.createSingleChoiceDialog(getParentActivity(), names, title, selected, (d, which) -> {
                for (Long peer : peers) {
                    Notifications.setException(account, setting, peer, which == 0 ? null : Notifications.MODES[which - 1]);
                }
                update();
            }));
        }
    }
}
