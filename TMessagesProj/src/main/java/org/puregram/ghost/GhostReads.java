package org.puregram.ghost;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.puregram.core.PureDb;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stories;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;

public final class GhostReads {

    private static final long STORIES = Long.MIN_VALUE;
    private static final int KEEP_SECONDS = 30 * 24 * 3600;

    private static final class Entry {
        long dialogId;
        long threadId;
        int maxId;
        boolean local;
        boolean stale;
    }

    private static final HashMap<Long, HashMap<String, Entry>> ledgers = new HashMap<>();
    private static final HashMap<String, Integer> known = new HashMap<>();
    private static final Set<TLObject> explicit = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));

    private GhostReads() {
    }

    static boolean takeExplicit(TLObject request) {
        return explicit.remove(request);
    }

    private static String key(long dialogId, long threadId) {
        return dialogId + "#" + threadId;
    }

    private static void know(int account, long dialogId, long threadId, int maxId) {
        final String key = account + "#" + key(dialogId, threadId);
        final Integer current = known.get(key);
        if (current == null || current < maxId) {
            known.put(key, maxId);
        }
    }

    static synchronized boolean knownRead(int account, long dialogId, long threadId, int id) {
        final Integer current = known.get(account + "#" + key(dialogId, threadId));
        return current != null && !DialogObject.isEncryptedDialog(dialogId) && id <= current;
    }

    private static HashMap<String, Entry> ledger(int account) {
        final long userId = UserConfig.getInstance(account).getClientUserId();
        HashMap<String, Entry> ledger = ledgers.get(userId);
        if (ledger != null) {
            return ledger;
        }
        ledger = new HashMap<>();
        final PureDb db = PureDb.ofUser(userId);
        if (db == null) {
            return ledger;
        }
        int reactionsFrom = GhostSettings.reactionsFrom.getFor(userId);
        if (reactionsFrom == 0) {
            GhostSettings.reactionsFrom.setFor(userId, reactionsFrom = (int) (System.currentTimeMillis() / 1000));
        }
        try {
            final SQLiteDatabase database = db.getWritableDatabase();
            database.delete("reads", "date < ?", new String[]{String.valueOf(System.currentTimeMillis() / 1000 - KEEP_SECONDS)});
            try (Cursor cursor = database.rawQuery("SELECT dialog_id, thread_id, max_id, local, date FROM reads", null)) {
                while (cursor.moveToNext()) {
                    final Entry entry = new Entry();
                    entry.dialogId = cursor.getLong(0);
                    entry.threadId = cursor.getLong(1);
                    entry.maxId = cursor.getInt(2);
                    entry.local = cursor.getInt(3) != 0;
                    entry.stale = cursor.getInt(4) < reactionsFrom;
                    ledger.put(key(entry.dialogId, entry.threadId), entry);
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        ledgers.put(userId, ledger);
        return ledger;
    }

    private static void save(int account, Entry entry) {
        final PureDb db = PureDb.of(account);
        if (db == null) {
            return;
        }
        try {
            final ContentValues values = new ContentValues();
            values.put("dialog_id", entry.dialogId);
            values.put("thread_id", entry.threadId);
            values.put("max_id", entry.maxId);
            values.put("date", System.currentTimeMillis() / 1000);
            values.put("local", entry.local ? 1 : 0);
            db.getWritableDatabase().insertWithOnConflict("reads", null, values, SQLiteDatabase.CONFLICT_REPLACE);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static void put(int account, long dialogId, long threadId, int maxId, boolean local) {
        final HashMap<String, Entry> ledger = ledger(account);
        final String key = key(dialogId, threadId);
        Entry entry = ledger.get(key);
        if (entry == null) {
            ledger.put(key, entry = new Entry());
            entry.dialogId = dialogId;
            entry.threadId = threadId;
        } else if (entry.maxId >= maxId && entry.local == (entry.local || local)) {
            return;
        }
        entry.maxId = Math.max(entry.maxId, maxId);
        entry.local |= local;
        save(account, entry);
    }

    private static void remove(int account, long dialogId, long threadId, int maxId) {
        final HashMap<String, Entry> ledger = ledger(account);
        final Entry entry = ledger.get(key(dialogId, threadId));
        if (entry == null || entry.maxId > maxId) {
            return;
        }
        ledger.remove(key(dialogId, threadId));
        final PureDb db = PureDb.of(account);
        if (db != null) {
            try {
                db.getWritableDatabase().delete("reads", "dialog_id = ? AND thread_id = ?", new String[]{String.valueOf(dialogId), String.valueOf(threadId)});
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
    }

    static synchronized boolean blocks(int account, long dialogId, long threadId, int maxId) {
        final Entry entry = ledger(account).get(key(dialogId, threadId));
        if (Ghost.hides(account, Ghost.READS, dialogId)) {
            put(account, dialogId, threadId, maxId, false);
            return true;
        }
        if (entry != null && entry.local && maxId <= entry.maxId) {
            return true;
        }
        remove(account, dialogId, threadId, maxId);
        return false;
    }

    private static synchronized ArrayList<Entry> entries(int account, long dialogId, Long threadId) {
        final ArrayList<Entry> result = new ArrayList<>();
        for (Entry entry : ledger(account).values()) {
            if (entry.threadId != STORIES && (dialogId == 0 || entry.dialogId == dialogId) && (threadId == null || entry.threadId == threadId)) {
                result.add(entry);
            }
        }
        return result;
    }

    public static boolean hasKept(int account, long dialogId) {
        return !entries(account, dialogId, null).isEmpty();
    }

    static void onChatOpened(int account, long dialogId) {
        Utilities.stageQueue.postRunnable(() -> {
            if (Ghost.hides(account, Ghost.READS, dialogId)) {
                return;
            }
            for (Entry entry : entries(account, dialogId, null)) {
                if (!entry.local) {
                    send(account, entry.dialogId, entry.threadId, entry.maxId, null);
                }
            }
        });
    }

    static void onAction(int account, long dialogId, long threadId) {
        if (!Ghost.hides(account, Ghost.READS, dialogId) || !Ghost.readsOnAction(account, dialogId)) {
            return;
        }
        for (Entry entry : entries(account, dialogId, threadId)) {
            send(account, entry.dialogId, entry.threadId, entry.maxId, null);
        }
    }

    private static TLObject request(int account, long dialogId, long threadId, int maxId) {
        final MessagesController controller = MessagesController.getInstance(account);
        if (DialogObject.isEncryptedDialog(dialogId)) {
            final TLRPC.EncryptedChat chat = controller.getEncryptedChat(DialogObject.getEncryptedChatId(dialogId));
            if (!(chat instanceof TLRPC.TL_encryptedChat) || chat.auth_key == null || chat.auth_key.length <= 1) {
                return null;
            }
            final TLRPC.TL_messages_readEncryptedHistory req = new TLRPC.TL_messages_readEncryptedHistory();
            req.peer = new TLRPC.TL_inputEncryptedChat();
            req.peer.chat_id = chat.id;
            req.peer.access_hash = chat.access_hash;
            req.max_date = maxId;
            return req;
        }
        final TLRPC.InputPeer peer = controller.getInputPeer(dialogId);
        if (peer == null || peer instanceof TLRPC.TL_inputPeerEmpty) {
            return null;
        }
        if (threadId != 0) {
            if (controller.isMonoForum(dialogId)) {
                final TLRPC.TL_messages_readSavedHistory req = new TLRPC.TL_messages_readSavedHistory();
                req.parent_peer = peer;
                req.peer = controller.getInputPeer(threadId);
                req.max_id = maxId;
                return req;
            }
            final TLRPC.TL_messages_readDiscussion req = new TLRPC.TL_messages_readDiscussion();
            req.peer = peer;
            req.msg_id = (int) threadId;
            req.read_max_id = maxId;
            return req;
        }
        if (peer instanceof TLRPC.TL_inputPeerChannel) {
            final TLRPC.TL_channels_readHistory req = new TLRPC.TL_channels_readHistory();
            req.channel = controller.getInputChannel(-dialogId);
            req.max_id = maxId;
            return req;
        }
        final TLRPC.TL_messages_readHistory req = new TLRPC.TL_messages_readHistory();
        req.peer = peer;
        req.max_id = maxId;
        return req;
    }

    private static void send(int account, long dialogId, long threadId, int maxId, Utilities.Callback<Boolean> done) {
        final TLObject request = request(account, dialogId, threadId, maxId);
        if (request == null) {
            if (done != null) {
                done.run(false);
            }
            return;
        }
        sendExplicit(account, request, (response, error) -> {
            if (error == null) {
                if (response instanceof TLRPC.TL_messages_affectedMessages) {
                    final TLRPC.TL_messages_affectedMessages affected = (TLRPC.TL_messages_affectedMessages) response;
                    MessagesController.getInstance(account).processNewDifferenceParams(-1, affected.pts, -1, affected.pts_count);
                }
                synchronized (GhostReads.class) {
                    know(account, dialogId, threadId, maxId);
                    remove(account, dialogId, threadId, maxId);
                }
            }
            if (done != null) {
                done.run(error == null);
            }
        });
    }

    public static void sendExplicit(int account, TLObject request, org.telegram.tgnet.RequestDelegate delegate) {
        explicit.add(request);
        ConnectionsManager.getInstance(account).sendRequest(request, delegate);
    }

    public static void readChat(int account, long dialogId, Utilities.Callback<Boolean> done) {
        final TLRPC.Dialog dialog = MessagesController.getInstance(account).dialogs_dict.get(dialogId);
        Utilities.stageQueue.postRunnable(() -> {
            final ArrayList<Entry> kept = entries(account, dialogId, null);
            final Utilities.Callback<Boolean> onDone = result -> AndroidUtilities.runOnUIThread(() -> {
                if (done != null) {
                    done.run(result);
                }
            });
            if (kept.isEmpty()) {
                if (dialog == null || dialog.top_message <= 0) {
                    onDone.run(false);
                } else {
                    send(account, dialogId, 0, dialog.top_message, onDone);
                }
                return;
            }
            for (int i = 0; i < kept.size(); i++) {
                final Entry entry = kept.get(i);
                send(account, entry.dialogId, entry.threadId, entry.maxId, i == kept.size() - 1 ? onDone : null);
            }
        });
    }

    static void readMessage(MessageObject message, long threadId, Utilities.Callback<Boolean> done) {
        final int account = message.currentAccount;
        final long dialogId = message.getDialogId();
        final boolean secret = DialogObject.isEncryptedDialog(dialogId);
        final Utilities.Callback<Boolean> finish = result -> AndroidUtilities.runOnUIThread(() -> done.run(result));
        send(account, dialogId, secret ? 0 : threadId, secret ? message.messageOwner.date : message.getId(), result -> {
            if (!result || secret || !message.isContentUnread()) {
                finish.run(result);
                return;
            }
            readContents(message, finish);
        });
    }

    static void readContents(MessageObject message, Utilities.Callback<Boolean> done) {
        final int account = message.currentAccount;
        final TLObject request;
        if (message.messageOwner.peer_id.channel_id != 0) {
            final TLRPC.TL_channels_readMessageContents req = new TLRPC.TL_channels_readMessageContents();
            req.channel = MessagesController.getInstance(account).getInputChannel(message.messageOwner.peer_id.channel_id);
            req.id.add(message.getId());
            request = req;
        } else {
            final TLRPC.TL_messages_readMessageContents req = new TLRPC.TL_messages_readMessageContents();
            req.id.add(message.getId());
            request = req;
        }
        sendExplicit(account, request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (response instanceof TLRPC.TL_messages_affectedMessages) {
                final TLRPC.TL_messages_affectedMessages affected = (TLRPC.TL_messages_affectedMessages) response;
                MessagesController.getInstance(account).processNewDifferenceParams(-1, affected.pts, -1, affected.pts_count);
            }
            if (error == null) {
                final ArrayList<Integer> ids = new ArrayList<>();
                ids.add(message.getId());
                message.messageOwner.media_unread = false;
                MessagesStorage.getInstance(account).markMessagesContentAsRead(message.getDialogId(), ids, 0, 0);
                NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.messagesReadContent, message.getDialogId(), ids);
            }
            done.run(error == null);
        }));
    }

    static void readStory(int account, long dialogId, TL_stories.StoryItem story, Utilities.Callback<Boolean> done) {
        final TLRPC.InputPeer peer = MessagesController.getInstance(account).getInputPeer(dialogId);
        final TLObject request;
        if (story.expire_date > 0 && story.expire_date <= ConnectionsManager.getInstance(account).getCurrentTime()) {
            final TL_stories.TL_stories_incrementStoryViews req = new TL_stories.TL_stories_incrementStoryViews();
            req.peer = peer;
            req.id.add(story.id);
            request = req;
        } else {
            final TL_stories.TL_stories_readStories req = new TL_stories.TL_stories_readStories();
            req.peer = peer;
            req.max_id = story.id;
            request = req;
        }
        sendExplicit(account, request, (response, error) -> AndroidUtilities.runOnUIThread(() -> done.run(error == null)));
    }

    private static ArrayList<TLRPC.Dialog> unread(int account) {
        final ArrayList<TLRPC.Dialog> result = new ArrayList<>();
        for (TLRPC.Dialog dialog : new ArrayList<>(MessagesController.getInstance(account).getAllDialogs())) {
            if (dialog instanceof TLRPC.TL_dialog && (dialog.unread_count > 0 || dialog.unread_mark) && dialog.top_message != 0) {
                result.add(dialog);
            }
        }
        return result;
    }

    private static void markHere(int account, TLRPC.Dialog dialog) {
        MessagesController.getInstance(account).markDialogAsRead(dialog.id, dialog.top_message, dialog.top_message, dialog.last_message_date, false, 0, 0, true, 0);
    }

    public static int readAllLocally(int account) {
        int count = 0;
        for (TLRPC.Dialog dialog : unread(account)) {
            if (DialogObject.isEncryptedDialog(dialog.id)) {
                continue;
            }
            synchronized (GhostReads.class) {
                put(account, dialog.id, 0, dialog.top_message, true);
            }
            markHere(account, dialog);
            count++;
        }
        return count;
    }

    public static void readAllOnServer(int account, Utilities.Callback<Integer> done) {
        final HashMap<String, Entry> queue = new HashMap<>();
        for (Entry entry : entries(account, 0, null)) {
            queue.put(key(entry.dialogId, entry.threadId), entry);
        }
        for (TLRPC.Dialog dialog : unread(account)) {
            final boolean secret = DialogObject.isEncryptedDialog(dialog.id);
            final Entry entry = new Entry();
            entry.dialogId = dialog.id;
            entry.maxId = secret ? dialog.last_message_date : dialog.top_message;
            queue.put(key(entry.dialogId, 0), entry);
            markHere(account, dialog);
        }
        final HashSet<Long> chats = new HashSet<>();
        for (Entry entry : queue.values()) {
            chats.add(entry.dialogId);
        }
        sendNext(account, new ArrayList<>(queue.values()), 0, chats.size(), done);
    }

    private static void sendNext(int account, ArrayList<Entry> queue, int index, int total, Utilities.Callback<Integer> done) {
        if (index >= queue.size()) {
            AndroidUtilities.runOnUIThread(() -> done.run(total));
            return;
        }
        final Entry entry = queue.get(index);
        send(account, entry.dialogId, entry.threadId, entry.maxId, result -> Utilities.stageQueue.postRunnable(() -> sendNext(account, queue, index + 1, total, done), 120));
    }

    static synchronized boolean blocksStories(int account, long dialogId, int maxId) {
        if (!Ghost.hides(account, Ghost.STORIES, dialogId)) {
            remove(account, dialogId, STORIES, maxId);
            return false;
        }
        put(account, dialogId, STORIES, maxId, true);
        return true;
    }

    static synchronized void patchStories(int account, ArrayList<TL_stories.PeerStories> stories) {
        final HashMap<String, Entry> ledger = ledger(account);
        if (ledger.isEmpty() || stories == null) {
            return;
        }
        for (TL_stories.PeerStories item : stories) {
            if (item == null || item.peer == null) {
                continue;
            }
            final Entry entry = ledger.get(key(DialogObject.getPeerDialogId(item.peer), STORIES));
            if (entry != null && entry.maxId > item.max_read_id) {
                item.max_read_id = entry.maxId;
                item.flags |= 1;
            }
        }
    }

    static synchronized void pretendStale(int account, long dialogId, int maxId) {
        put(account, dialogId, 0, maxId, false);
        ledger(account).get(key(dialogId, 0)).stale = true;
    }

    static synchronized void patchDialogs(int account, ArrayList<TLRPC.Dialog> dialogs) {
        final HashMap<String, Entry> ledger = ledger(account);
        if (dialogs == null) {
            return;
        }
        for (TLRPC.Dialog dialog : dialogs) {
            if (dialog == null || dialog.peer == null && dialog.id == 0) {
                continue;
            }
            final long dialogId = dialog.peer != null ? DialogObject.getPeerDialogId(dialog.peer) : dialog.id;
            know(account, dialogId, 0, dialog.read_inbox_max_id);
            final Entry entry = ledger.get(key(dialogId, 0));
            if (entry != null && entry.stale) {
                entry.stale = false;
                save(account, entry);
                if (dialog.unread_reactions_count > 0 || dialog.unread_poll_votes_count > 0) {
                    GhostReactions.clear(account, dialogId, dialog.unread_reactions_count > 0, dialog.unread_poll_votes_count > 0);
                    dialog.unread_reactions_count = 0;
                    dialog.unread_poll_votes_count = 0;
                }
            }
            if (entry == null || entry.maxId <= dialog.read_inbox_max_id) {
                if (entry != null) {
                    remove(account, dialogId, 0, dialog.read_inbox_max_id);
                }
                continue;
            }
            dialog.read_inbox_max_id = entry.maxId;
            if (entry.maxId >= dialog.top_message) {
                dialog.unread_count = 0;
                dialog.unread_mentions_count = 0;
            } else {
                dialog.unread_count = Math.min(dialog.unread_count, dialog.top_message - entry.maxId);
            }
        }
    }

    static synchronized void patchTopics(int account, long dialogId, ArrayList<TLRPC.TL_forumTopic> topics) {
        final HashMap<String, Entry> ledger = ledger(account);
        if (topics == null) {
            return;
        }
        for (TLRPC.TL_forumTopic topic : topics) {
            know(account, dialogId, topic.id, topic.read_inbox_max_id);
            final Entry entry = ledger.get(key(dialogId, topic.id));
            if (entry == null || entry.maxId <= topic.read_inbox_max_id) {
                continue;
            }
            topic.read_inbox_max_id = entry.maxId;
            topic.unread_count = entry.maxId >= topic.top_message ? 0 : Math.min(topic.unread_count, topic.top_message - entry.maxId);
        }
    }
}
