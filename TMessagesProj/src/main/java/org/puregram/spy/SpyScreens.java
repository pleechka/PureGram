package org.puregram.spy;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;

import org.puregram.core.Peers;
import org.puregram.core.Setting;
import org.puregram.ghost.GhostScreens;
import org.puregram.ui.PeerPicker;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class SpyScreens {

    private SpyScreens() {
    }

    private static CharSequence percent(int value) {
        return get("antiDelete.menu.percent", "value", value);
    }

    private static String[] texts(String prefix, String[] values) {
        final String[] result = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = get(prefix + values[i]);
        }
        return result;
    }

    public static class Main extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.messages.antiDelete");
        }

        @Override
        public void build(Rows rows) {
            final int account = currentAccount;
            rows.toggle(SpySettings.enabled, get("antiDelete.menu.enabled"), get("antiDelete.menu.enabledInfo"));
            rows.toggle(SpySettings.keepOwn, get("antiDelete.menu.keepOwn"), get("antiDelete.menu.keepOwnInfo"));
            rows.toggle(SpySettings.keepSelfDestructing, get("antiDelete.menu.keepSelfDestructing"), get("antiDelete.menu.keepSelfDestructingInfo"));
            rows.toggle(SpySettings.secretChats, get("antiDelete.menu.secretChats"), get("antiDelete.menu.secretChatsInfo"));
            rows.toggle(SpySettings.keepMedia, get("antiDelete.menu.keepMedia"), get("antiDelete.menu.keepMediaInfo"));
            rows.gap();
            rows.slider(SpySettings.transparency, get("antiDelete.menu.transparency"), 0, 90, 5, SpyScreens::percent);
            rows.gap();

            rows.header(get("antiDelete.menu.editsHeader"));
            rows.toggle(SpySettings.editHistory, get("antiDelete.menu.editHistory"), get("antiDelete.menu.editHistoryInfo"));
            rows.toggle(SpySettings.editHistoryInline, get("antiDelete.menu.editHistoryInline"), get("antiDelete.menu.editHistoryInlineInfo"));
            rows.toggle(SpySettings.localEdit, get("antiDelete.menu.localEdit"), get("antiDelete.menu.localEditInfo"));
            rows.footer(get("antiDelete.menu.editsFooter"));
            if (SpySettings.editHistoryInline.get(account)) {
                rows.slider(SpySettings.versionsTransparency, get("antiDelete.menu.versionsTransparency"), 0, 90, 5, SpyScreens::percent);
                rows.gap();
            }

            rows.header(get("antiDelete.menu.storageHeader"));
            rows.link(get("antiDelete.feed.title"), get("antiDelete.menu.feedInfo"), FeedScreen::new);
            rows.link(get("antiDelete.feedMenu.title"), get("antiDelete.feedMenu.info"), Filters::new);
            rows.toggle(SpySettings.feedInSettings, get("antiDelete.menu.feedInSettings"), get("antiDelete.menu.feedInSettingsInfo"));
            rows.link(get("antiDelete.history.title"), get("antiDelete.menu.historyInfo"), History::new).value(String.valueOf(Kept.total(account) + Edits.total(account)));
            rows.link(get("antiDelete.exclusions.title"), get("antiDelete.menu.exclusionsInfo"), Exclusions::new).value(exclusions(account));
            rows.gap();
        }
    }

    private static String exclusions(int account) {
        final int count = SpySettings.excludedPeers.get(account).size() + SpySettings.excludedFolders.get(account).size()
            + (SpySettings.excludeGroups.get(account) ? 1 : 0) + (SpySettings.excludeBots.get(account) ? 1 : 0) + (SpySettings.excludeChannels.get(account) ? 1 : 0);
        return count == 0 ? null : String.valueOf(count);
    }

    public static class Exclusions extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("antiDelete.exclusions.title");
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("antiDelete.exclusions.kindsHeader"));
            rows.toggle(SpySettings.excludeGroups, get("antiDelete.exclusions.groups"), null);
            rows.toggle(SpySettings.excludeBots, get("antiDelete.exclusions.bots"), null);
            rows.toggle(SpySettings.excludeChannels, get("antiDelete.exclusions.channels"), null);
            rows.toggle(SpySettings.editsInExclusions, get("antiDelete.exclusions.editsInExclusions"), null);
            rows.footer(get("android.antiDelete.kindsFooter"));
            rows.header(get("antiDelete.exclusions.chatsHeader"));
            PeerPicker.addRows(this, rows, SpySettings.excludedPeers, get("antiDelete.exclusions.title"), get("antiDelete.exclusions.addChat"));
            rows.footer(get("antiDelete.exclusions.chatsFooter"));
            rows.header(get("antiDelete.exclusions.foldersHeader"));
            GhostScreens.addFolders(rows, SpySettings.excludedFolders);
            rows.footer(get(Peers.folders(currentAccount).isEmpty() ? "antiDelete.exclusions.foldersEmpty" : "antiDelete.exclusions.foldersFooter"));
        }
    }

    public static class Filters extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("antiDelete.feedMenu.title");
        }

        @Override
        public void build(Rows rows) {
            final int account = currentAccount;
            rows.header(get("antiDelete.feedMenu.chatsHeader"));
            final boolean only = !SpySettings.feedOnly.get(account).isEmpty();
            rows.toggle(SpySettings.feedPrivate, get("antiDelete.history.personal"), null).enabled(!only);
            rows.toggle(SpySettings.feedGroups, get("antiDelete.history.groups"), null).enabled(!only);
            rows.toggle(SpySettings.feedChannels, get("antiDelete.history.channels"), null).enabled(!only);
            rows.toggle(SpySettings.feedBots, get("antiDelete.history.bots"), null).enabled(!only);
            rows.toggle(SpySettings.feedSecret, get("antiDelete.history.secret"), null).enabled(!only);
            rows.toggle(SpySettings.feedMuted, get("antiDelete.feedMenu.muted"), null).enabled(!only);
            rows.toggle(SpySettings.feedArchived, get("antiDelete.feedMenu.archived"), null).enabled(!only);
            rows.toggle(SpySettings.feedNonContacts, get("antiDelete.feedMenu.nonContacts"), null).enabled(!only);
            rows.footer(get("antiDelete.feedMenu.chatsFooter"));

            rows.header(get("antiDelete.feedMenu.onlyHeader"));
            PeerPicker.addRows(this, rows, SpySettings.feedOnly, get("antiDelete.feedMenu.onlyHeader"), get("antiDelete.feedMenu.choose"));
            rows.footer(get("antiDelete.feedMenu.onlyFooter"));
            rows.header(get("antiDelete.feedMenu.hiddenHeader"));
            PeerPicker.addRows(this, rows, SpySettings.feedHidden, get("antiDelete.feedMenu.hiddenHeader"), get("antiDelete.feedMenu.choose"));
            rows.footer(get("antiDelete.feedMenu.hiddenFooter"));

            rows.header(get("antiDelete.feedMenu.messagesHeader"));
            rows.choice(SpySettings.feedSender, get("antiDelete.feedMenu.sender"), null, SpySettings.SENDERS, texts("antiDelete.feedMenu.", SpySettings.SENDERS));
            rows.choice(SpySettings.feedPeriod, get("antiDelete.feedMenu.period"), null, SpySettings.PERIODS, texts("antiDelete.feedMenu.period.", SpySettings.PERIODS));
            for (int i = 0; i < SpySettings.KIND_NAMES.length; i++) {
                rows.toggle(SpySettings.feedKinds[i], get("antiDelete.feedMenu.kind." + SpySettings.KIND_NAMES[i]), null);
            }
            rows.gap();

            rows.header(get("antiDelete.feedMenu.orderHeader"));
            rows.choice(SpySettings.feedSort, get("antiDelete.feedMenu.sort"), null, SpySettings.SORTS, texts("antiDelete.feedMenu.sort.", SpySettings.SORTS));
            rows.toggle(SpySettings.feedNewestFirst, get("antiDelete.feedMenu.newestFirst"), null);
            rows.footer(get("antiDelete.feedMenu.orderFooter"));

            rows.header(get("antiDelete.menu.autoClear"));
            rows.choice(SpySettings.autoClear, get("antiDelete.feedMenu.autoClear"), null, SpySettings.AUTO_CLEAR, texts("antiDelete.autoClear.", SpySettings.AUTO_CLEAR));
            if (SpySettings.autoClearDays(account) != 0) {
                rows.action(get("antiDelete.feedMenu.clearNow"), null, () -> SpyClean.run(account));
            }
            rows.footer(get("antiDelete.menu.autoClearFooter"));
            rows.action(get("antiDelete.feedMenu.reset"), null, () -> SpySettings.resetFilters(account)).red();
            rows.gap();
        }
    }

    public static class History extends PureScreen {

        private static final int EXPORT = 7120;
        private static final int IMPORT = 7121;

        private ArrayList<long[]> deleted;
        private ArrayList<long[]> edited;

        @Override
        public CharSequence getTitle() {
            return get("antiDelete.history.title");
        }

        @Override
        public void onResume() {
            super.onResume();
            load();
        }

        private void load() {
            final int account = currentAccount;
            Utilities.globalQueue.postRunnable(() -> {
                final ArrayList<long[]> first = Kept.dialogs(account);
                final ArrayList<long[]> second = Edits.dialogs(account);
                AndroidUtilities.runOnUIThread(() -> {
                    deleted = first;
                    edited = second;
                    update();
                });
            });
        }

        @Override
        public void build(Rows rows) {
            final int account = currentAccount;
            rows.header(get("antiDelete.history.deleted"));
            if (deleted != null && !deleted.isEmpty()) {
                for (long[] item : deleted) {
                    rows.peer(item[0], plural("antiDelete.history.deletedCount", (int) item[1]), () -> presentFragment(new ChatHistory(item[0], false)));
                }
                rows.action(get("antiDelete.history.clearDeleted"), null, () -> confirm(get("antiDelete.history.clearTitle"), get("antiDelete.history.clearDeletedText"), get("antiDelete.history.clear"), true, () -> {
                    Kept.clear(account, null);
                    AndroidUtilities.runOnUIThread(this::load, 700);
                })).red();
                rows.footer(plural("antiDelete.history.totalDeleted", Kept.total(account)));
            } else {
                rows.footer(get("antiDelete.history.emptyDeleted"));
            }
            rows.header(get("antiDelete.history.edited"));
            if (edited != null && !edited.isEmpty()) {
                for (long[] item : edited) {
                    rows.peer(item[0], plural("antiDelete.history.editedCount", (int) item[1]), () -> presentFragment(new ChatHistory(item[0], true)));
                }
                rows.action(get("antiDelete.history.clearEdited"), null, () -> confirm(get("antiDelete.history.clearTitle"), get("antiDelete.history.clearEditedText"), get("antiDelete.history.clear"), true, () -> {
                    Edits.clear(account, null);
                    AndroidUtilities.runOnUIThread(this::load, 700);
                })).red();
                rows.footer(plural("antiDelete.history.totalEdited", Edits.total(account)));
            } else {
                rows.footer(get("antiDelete.history.emptyEdited"));
            }
            rows.action(get("antiDelete.history.exportAction"), null, () -> openFile(true)).icon(R.drawable.msg_shareout);
            rows.action(get("antiDelete.history.importAction"), null, () -> openFile(false)).icon(R.drawable.msg_download);
            rows.footer(get("antiDelete.history.exportFooter"));
        }

        private void openFile(boolean export) {
            final Intent intent = new Intent(export ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType(export ? "application/json" : "*/*");
            if (export) {
                intent.putExtra(Intent.EXTRA_TITLE, "puregram-history-" + new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()) + ".json");
            }
            try {
                startActivityForResult(intent, export ? EXPORT : IMPORT);
            } catch (Exception e) {
                toast(get("antiDelete.history.exportFailed"));
            }
        }

        @Override
        public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
            final Uri uri = data == null ? null : data.getData();
            if (resultCode != Activity.RESULT_OK || uri == null) {
                return;
            }
            final int account = currentAccount;
            Utilities.globalQueue.postRunnable(() -> {
                final String text = requestCode == EXPORT ? SpyExport.write(account, uri) : requestCode == IMPORT ? SpyExport.read(account, uri) : null;
                AndroidUtilities.runOnUIThread(() -> {
                    if (text != null) {
                        toast(text);
                    }
                    load();
                });
            });
        }
    }

    public static class ChatHistory extends PureScreen {

        private final long dialogId;
        private final boolean edited;
        private int limit = 60;
        private List<Kept.Entry> deletedList;
        private List<Edits.Item> editedList;

        public ChatHistory(long dialogId, boolean edited) {
            this.dialogId = dialogId;
            this.edited = edited;
        }

        @Override
        public CharSequence getTitle() {
            return Peers.name(currentAccount, dialogId);
        }

        @Override
        public void onResume() {
            super.onResume();
            org.puregram.security.ChatLock.onResume(this, dialogId);
            load();
        }

        @Override
        public void onPause() {
            super.onPause();
            org.puregram.security.ChatLock.onPause(this);
        }

        private void load() {
            final int account = currentAccount;
            Utilities.globalQueue.postRunnable(() -> {
                final List<Kept.Entry> first = edited ? null : Kept.query(account, "dialog_id = " + dialogId, "deleted_date DESC, mid DESC", limit, 0, false);
                final List<Edits.Item> second = edited ? Edits.list(account, dialogId, limit) : null;
                AndroidUtilities.runOnUIThread(() -> {
                    deletedList = first;
                    editedList = second;
                    update();
                });
            });
        }

        @Override
        public void build(Rows rows) {
            final int account = currentAccount;
            final int size;
            if (edited) {
                size = editedList == null ? 0 : editedList.size();
                for (int i = 0; i < size; i++) {
                    final Edits.Item item = editedList.get(i);
                    final CharSequence text = TextUtils.isEmpty(item.text) ? get("antiDelete.history.versions") : shorten(item.text);
                    rows.action(text, LocaleController.formatDateTime(item.date, true), () -> presentFragment(new Versions(dialogId, item.mid, null))).value(String.valueOf(item.count));
                }
            } else {
                size = deletedList == null ? 0 : deletedList.size();
                for (int i = 0; i < size; i++) {
                    final Kept.Entry entry = deletedList.get(i);
                    final String kind = SpyMedia.kindTitle(entry.kind);
                    final CharSequence text = TextUtils.isEmpty(entry.text) ? kind : kind == null ? shorten(entry.text) : kind + ", " + shorten(entry.text);
                    final String sender = entry.senderId == dialogId ? "" : Peers.name(account, entry.senderId) + ", ";
                    rows.action(text, sender + LocaleController.formatDateTime(entry.date, true), () -> SpyUi.openChat(this, dialogId, entry.mid));
                }
            }
            if (size == 0) {
                rows.footer(get("antiDelete.history.emptyChat"));
                return;
            }
            if (size >= limit) {
                rows.action(get("antiDelete.history.showMore"), null, () -> {
                    limit += 120;
                    load();
                });
            }
            rows.gap();
            rows.action(get(edited ? "antiDelete.history.clearEdited" : "antiDelete.history.clearDeleted"), null, () -> confirm(get("antiDelete.history.clearTitle"),
                get(edited ? "antiDelete.history.clearEditedText" : "antiDelete.history.clearDeletedText"), get("antiDelete.history.clear"), true, () -> {
                    if (edited) {
                        Edits.clear(account, "dialog_id = " + dialogId);
                    } else {
                        Kept.clear(account, "dialog_id = " + dialogId);
                    }
                    AndroidUtilities.runOnUIThread(this::load, 700);
                })).red();
            rows.gap();
        }
    }

    private static CharSequence shorten(String text) {
        final String line = text.trim().replace('\n', ' ');
        return line.length() > 160 ? line.substring(0, 160) + "…" : line;
    }

    public static class Versions extends PureScreen {

        private final long dialogId;
        private final int mid;
        private final MessageObject message;

        public Versions(long dialogId, int mid, MessageObject message) {
            this.dialogId = dialogId;
            this.mid = mid;
            this.message = message;
        }

        @Override
        public CharSequence getTitle() {
            return get("antiDelete.versions.title");
        }

        @Override
        public void build(Rows rows) {
            final List<Edits.Version> versions = Edits.versions(currentAccount, dialogId, mid);
            if (message != null && !TextUtils.isEmpty(message.messageOwner.message)) {
                rows.header(get("antiDelete.versions.current"));
                version(rows, message.messageOwner.message, message.messageOwner.edit_date != 0 ? message.messageOwner.edit_date : message.messageOwner.date);
                rows.gap();
            }
            if (versions.isEmpty()) {
                rows.footer(get("antiDelete.versions.none"));
                return;
            }
            rows.header(get("antiDelete.versions.title"));
            for (Edits.Version item : versions) {
                final String media = SpyMedia.title(item.media);
                version(rows, media == null ? item.text : TextUtils.isEmpty(item.text) ? media : media + "\n" + item.text, item.date);
            }
            rows.footer(get("android.antiDelete.versionsFooter"));
            rows.action(get("antiDelete.history.openInChat"), null, () -> SpyUi.openChat(this, dialogId, mid)).icon(R.drawable.msg_openin);
            rows.action(get("antiDelete.history.clearVersions"), null, () -> confirm(get("antiDelete.history.clearVersions"), get("antiDelete.history.clearEditedText"), get("antiDelete.history.clear"), true, () -> {
                Edits.remove(currentAccount, dialogId, mid);
                finishFragment();
            })).red().icon(R.drawable.msg_delete);
            rows.gap();
        }

        private void version(Rows rows, String text, int date) {
            rows.action(text == null ? "" : text, LocaleController.formatDateTime(date, true), () -> {
                AndroidUtilities.addToClipboard(text);
                toast(LocaleController.getString(R.string.TextCopied));
            });
        }
    }

    public static class AllBookmarks extends PureScreen {

        private final long dialogId;

        public AllBookmarks(long dialogId) {
            this.dialogId = dialogId;
        }

        @Override
        public CharSequence getTitle() {
            return dialogId == 0 ? get("bookmarks.all.title") : get("bookmarks.peerMenu.title");
        }

        @Override
        public void onResume() {
            super.onResume();
            org.puregram.security.ChatLock.onResume(this, dialogId);
        }

        @Override
        public void onPause() {
            super.onPause();
            org.puregram.security.ChatLock.onPause(this);
        }

        @Override
        public void build(Rows rows) {
            final int account = currentAccount;
            final ArrayList<Bookmarks.Item> list = Bookmarks.list(account, dialogId);
            if (list.isEmpty()) {
                rows.footer(get("bookmarks.all.empty"));
                return;
            }
            for (Bookmarks.Item item : list) {
                if (dialogId == 0 && org.puregram.security.ChatLock.hides(account, item.dialogId)) {
                    continue;
                }
                final String date = LocaleController.formatDateTime(item.messageDate, true);
                rows.action(item.title, dialogId == 0 ? Peers.name(account, item.dialogId) + ", " + date : date, () -> SpyUi.openChat(this, item.dialogId, item.mid)).longAction(() ->
                    confirm(item.title, get("bookmarks.messageMenu.remove") + "?", get("bookmarks.all.remove"), true, () -> {
                        Bookmarks.remove(account, item.dialogId, item.mid);
                        update();
                    }));
            }
            rows.footer(get("android.bookmarks.footer"));
        }
    }

    public static void buildBookmarks(PureScreen screen, Rows rows) {
        rows.toggle(SpySettings.bookmarks, get("bookmarks.menu.enabled"), get("android.bookmarks.info")).icon(R.drawable.msg_saved);
        rows.link(get("bookmarks.all.title"), get("bookmarks.menu.allInfo"), () -> new AllBookmarks(0));
        rows.gap();
    }

    public static void buildChat(PureScreen screen, Rows rows, long dialogId) {
        final int account = rows.account;
        final int deleted = Kept.count(account, dialogId);
        final int edited = Edits.messages(account, dialogId);
        rows.header(get("menu.tab.messages.antiDelete"));
        if (deleted > 0) {
            rows.link(plural("antiDelete.peerMenu.deleted", deleted), null, () -> new ChatHistory(dialogId, false)).icon(R.drawable.msg_delete);
        }
        if (edited > 0) {
            rows.link(plural("antiDelete.peerMenu.edited", edited), null, () -> new ChatHistory(dialogId, true)).icon(R.drawable.msg_edit);
        }
        if (SpySettings.bookmarks.get(account)) {
            rows.link(get("bookmarks.peerMenu.title"), null, () -> new AllBookmarks(dialogId)).value(String.valueOf(Bookmarks.list(account, dialogId).size())).icon(R.drawable.msg_saved);
        }
        final long peer = Peers.base(account, dialogId);
        final Setting.LongSet excluded = SpySettings.excludedPeers;
        rows.toggle(!excluded.contains(account, peer), get("antiDelete.peerMenu.include"), null, value -> excluded.put(account, peer, !value));
        rows.gap();
    }
}
