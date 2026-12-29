package org.puregram.spy;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;
import android.util.SparseIntArray;

import androidx.collection.LongSparseArray;

import org.puregram.core.Peers;
import org.puregram.core.PureDb;
import org.telegram.SQLite.SQLiteCursor;
import org.telegram.SQLite.SQLitePreparedStatement;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class Kept {

    public static final int REMOTE = 0;
    public static final int SECRET = 1;
    public static final int TIMER = 2;
    public static final int CLEARED = 3;
    public static final int OWN = 4;

    private static final int MERGE_LIMIT = 200;

    public static final class Entry {
        public long dialogId;
        public int mid;
        public long topicId;
        public int date;
        public int deletedDate;
        public long senderId;
        public boolean own;
        public int kind;
        public int source;
        public String text;
        public String media;
        public TLRPC.Message message;
    }

    private static final class Index {
        final LongSparseArray<SparseIntArray> dialogs = new LongSparseArray<>();

        synchronized int get(long dialogId, int mid) {
            final SparseIntArray list = dialogs.get(dialogId);
            return list == null ? 0 : list.get(mid);
        }

        synchronized void put(long dialogId, int mid, int date) {
            SparseIntArray list = dialogs.get(dialogId);
            if (list == null) {
                dialogs.put(dialogId, list = new SparseIntArray());
            }
            list.put(mid, Math.max(1, date));
        }

        synchronized void remove(long dialogId, int mid) {
            final SparseIntArray list = dialogs.get(dialogId);
            if (list != null) {
                list.delete(mid);
                if (list.size() == 0) {
                    dialogs.remove(dialogId);
                }
            }
        }

        synchronized ArrayList<Integer> ids(long dialogId) {
            final ArrayList<Integer> result = new ArrayList<>();
            final SparseIntArray list = dialogs.get(dialogId);
            for (int i = 0; list != null && i < list.size(); i++) {
                result.add(list.keyAt(i));
            }
            return result;
        }

        synchronized int count(long dialogId) {
            final SparseIntArray list = dialogs.get(dialogId);
            return list == null ? 0 : list.size();
        }

        synchronized int total() {
            int total = 0;
            for (int i = 0; i < dialogs.size(); i++) {
                total += dialogs.valueAt(i).size();
            }
            return total;
        }
    }

    private static final ConcurrentHashMap<Long, Index> indexes = new ConcurrentHashMap<>();
    private static boolean expiring;

    private Kept() {
    }

    private static Index index(int account) {
        final long userId = UserConfig.getInstance(account).getClientUserId();
        Index index = indexes.get(userId);
        if (index == null) {
            synchronized (indexes) {
                index = indexes.get(userId);
                if (index == null) {
                    index = new Index();
                    final PureDb db = PureDb.ofUser(userId);
                    if (db != null) {
                        try (Cursor cursor = db.getReadableDatabase().rawQuery("SELECT dialog_id, mid, deleted_date FROM deleted", null)) {
                            while (cursor.moveToNext()) {
                                index.put(cursor.getLong(0), cursor.getInt(1), cursor.getInt(2));
                            }
                        } catch (Exception e) {
                            FileLog.e(e);
                        }
                    }
                    indexes.put(userId, index);
                }
            }
        }
        return index;
    }

    public static void warmUp(int account) {
        index(account);
    }

    public static int deletedAt(int account, long dialogId, int mid) {
        return index(account).get(dialogId, mid);
    }

    public static boolean isKept(MessageObject message) {
        return message != null && message.messageOwner != null && !message.scheduled && deletedAt(message.currentAccount, message.getDialogId(), message.getId()) != 0;
    }

    public static int count(int account, long dialogId) {
        return index(account).count(dialogId);
    }

    public static int total(int account) {
        return index(account).total();
    }

    static boolean excluded(int account, long dialogId) {
        final long peer = Peers.base(account, dialogId);
        if (SpySettings.excludedPeers.contains(account, dialogId) || SpySettings.excludedPeers.contains(account, peer)) {
            return true;
        }
        switch (Peers.kind(account, dialogId)) {
            case Peers.GROUP:
                if (SpySettings.excludeGroups.get(account)) {
                    return true;
                }
                break;
            case Peers.BOT:
                if (SpySettings.excludeBots.get(account)) {
                    return true;
                }
                break;
            case Peers.CHANNEL:
                if (SpySettings.excludeChannels.get(account)) {
                    return true;
                }
                break;
        }
        return Peers.inFolders(account, SpySettings.excludedFolders.get(account), dialogId);
    }

    private static boolean wants(int account, boolean own, int source) {
        switch (source) {
            case TIMER:
                return !own && SpySettings.keepSelfDestructing.get(account);
            case OWN:
                return own && SpySettings.keepOwn.get(account);
            case CLEARED:
                return SpySettings.enabled.get(account);
            default:
                return own ? SpySettings.keepOwn.get(account) : SpySettings.enabled.get(account);
        }
    }

    private static boolean wantsAnything(int account, int source) {
        return wants(account, false, source) || wants(account, true, source);
    }

    static byte[] bytes(NativeByteBuffer buffer) {
        buffer.rewind();
        final byte[] result = new byte[buffer.limit()];
        buffer.readBytes(result, false);
        return result;
    }

    static TLRPC.Message parse(int account, byte[] data) {
        if (data == null || data.length < 4) {
            return null;
        }
        NativeByteBuffer buffer = null;
        try {
            buffer = new NativeByteBuffer(data.length);
            buffer.writeBytes(data);
            buffer.rewind();
            final TLRPC.Message message = TLRPC.Message.TLdeserialize(buffer, buffer.readInt32(false), false);
            if (message != null) {
                message.readAttachPath(buffer, UserConfig.getInstance(account).clientUserId);
            }
            return message;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        } finally {
            if (buffer != null) {
                buffer.reuse();
            }
        }
    }

    private static byte[] serialize(TLRPC.Message message) throws Exception {
        MessageObject.normalizeFlags(message);
        final NativeByteBuffer buffer = new NativeByteBuffer(message.getObjectSize());
        try {
            message.serializeToStream(buffer);
            return bytes(buffer);
        } finally {
            buffer.reuse();
        }
    }

    private static long topicOf(TLRPC.Message message) {
        if (message.action instanceof TLRPC.TL_messageActionTopicCreate) {
            return message.id;
        }
        if (message.reply_to == null) {
            return 0;
        }
        return message.reply_to.reply_to_top_id != 0 ? message.reply_to.reply_to_top_id : message.reply_to.reply_to_msg_id;
    }

    public static void filter(int account, LongSparseArray<ArrayList<Integer>> deleted, int source) {
        if (deleted == null) {
            return;
        }
        for (int i = 0; i < deleted.size(); i++) {
            filter(account, deleted.keyAt(i), deleted.valueAt(i), source);
        }
    }

    public static void filter(int account, long dialogId, ArrayList<Integer> ids, int source) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        final Index index = index(account);
        if (!wantsAnything(account, source) && index.total() == 0) {
            return;
        }
        try {
            final HashSet<Integer> keep = new HashSet<>();
            final ArrayList<Entry> added = read(account, dialogId, TextUtils.join(",", ids), source, keep);
            if (dialogId != 0) {
                for (Integer mid : ids) {
                    if (index.get(dialogId, mid) != 0) {
                        keep.add(mid);
                    }
                }
            }
            if (keep.isEmpty()) {
                return;
            }
            save(account, added);
            for (int i = ids.size() - 1; i >= 0; i--) {
                if (keep.contains(ids.get(i))) {
                    ids.remove(i);
                }
            }
            if (source == TIMER) {
                stripTimers(account, added);
            }
            changed(account, added, source == TIMER);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static ArrayList<Entry> read(int account, long dialogId, String ids, int source, Set<Integer> keep) throws Exception {
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        final Index index = index(account);
        final ArrayList<Entry> added = new ArrayList<>();
        final LongSparseArray<Boolean> allowed = new LongSparseArray<>();
        final int now = (int) (System.currentTimeMillis() / 1000);
        final SQLiteCursor cursor = storage.getDatabase().queryFinalized(String.format(Locale.US,
            "SELECT uid, mid, date, data, out, send_state FROM messages_v2 WHERE mid IN(%s) AND %s", ids, dialogId != 0 ? "uid = " + dialogId : "is_channel = 0"));
        try {
            while (cursor.next()) {
                final long uid = cursor.longValue(0);
                final int mid = cursor.intValue(1);
                if (index.get(uid, mid) != 0) {
                    keep.add(mid);
                    continue;
                }
                final boolean secret = DialogObject.isEncryptedDialog(uid);
                final boolean own = cursor.intValue(4) != 0;
                if (cursor.intValue(5) != 0 || mid <= 0 && !secret || !wants(account, own, source)) {
                    continue;
                }
                if (secret && source != TIMER && !SpySettings.secretChats.get(account)) {
                    continue;
                }
                Boolean allow = allowed.get(uid);
                if (allow == null) {
                    allowed.put(uid, allow = !excluded(account, uid));
                }
                if (!allow) {
                    continue;
                }
                final NativeByteBuffer buffer = cursor.byteBufferValue(3);
                if (buffer == null) {
                    continue;
                }
                final byte[] data = bytes(buffer);
                buffer.reuse();
                final TLRPC.Message message = parse(account, data);
                if (message == null || message instanceof TLRPC.TL_messageEmpty) {
                    continue;
                }
                final Entry entry = new Entry();
                entry.dialogId = uid;
                entry.mid = mid;
                entry.date = cursor.intValue(2);
                entry.deletedDate = now;
                entry.source = source;
                entry.own = own;
                entry.message = message;
                message.id = mid;
                message.dialog_id = uid;
                message.date = entry.date;
                fill(entry);
                keep.add(mid);
                added.add(entry);
            }
        } finally {
            cursor.dispose();
        }
        return added;
    }

    private static void fill(Entry entry) {
        final TLRPC.Message message = entry.message;
        entry.topicId = topicOf(message);
        entry.senderId = message.from_id != null ? DialogObject.getPeerDialogId(message.from_id) : entry.dialogId;
        entry.kind = SpyMedia.kind(message);
        entry.text = message.message;
    }

    static void save(int account, List<Entry> entries) throws Exception {
        final PureDb pure = PureDb.of(account);
        if (pure == null || entries.isEmpty()) {
            return;
        }
        final Index index = index(account);
        final SQLiteDatabase db = pure.getWritableDatabase();
        db.beginTransaction();
        try {
            for (Entry entry : entries) {
                if (entry.source == TIMER) {
                    SpyMedia.revealTimed(account, entry.message);
                }
                if (entry.media == null && (SpySettings.keepMedia.get(account) && !DialogObject.isEncryptedDialog(entry.dialogId))) {
                    entry.media = SpyMedia.copy(account, entry.message);
                }
                final ContentValues values = new ContentValues();
                values.put("dialog_id", entry.dialogId);
                values.put("mid", entry.mid);
                values.put("topic_id", entry.topicId);
                values.put("date", entry.date);
                values.put("deleted_date", entry.deletedDate);
                values.put("sender_id", entry.senderId);
                values.put("own", entry.own ? 1 : 0);
                values.put("kind", entry.kind);
                values.put("source", entry.source);
                values.put("text", entry.text);
                values.put("search", SpyMedia.searchText(account, entry));
                values.put("data", serialize(entry.message));
                values.put("media", entry.media);
                db.insertWithOnConflict("deleted", null, values, SQLiteDatabase.CONFLICT_REPLACE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        for (Entry entry : entries) {
            index.put(entry.dialogId, entry.mid, entry.deletedDate);
        }
    }

    private static void stripTimers(int account, List<Entry> entries) throws Exception {
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        for (Entry entry : entries) {
            MessageObject.normalizeFlags(entry.message);
            final NativeByteBuffer data = new NativeByteBuffer(entry.message.getObjectSize());
            entry.message.serializeToStream(data);
            final SQLitePreparedStatement state = storage.getDatabase().executeFast("UPDATE messages_v2 SET data = ?, ttl = 0 WHERE mid = ? AND uid = ?");
            state.requery();
            state.bindByteBuffer(1, data);
            state.bindInteger(2, entry.mid);
            state.bindLong(3, entry.dialogId);
            state.step();
            state.dispose();
            data.reuse();
        }
    }

    private static void changed(int account, List<Entry> entries, boolean always) {
        final LongSparseArray<ArrayList<TLRPC.Message>> dialogs = new LongSparseArray<>();
        for (Entry entry : entries) {
            ArrayList<TLRPC.Message> list = dialogs.get(entry.dialogId);
            if (list == null) {
                dialogs.put(entry.dialogId, list = new ArrayList<>());
            }
            list.add(entry.message);
        }
        for (int i = 0; i < dialogs.size(); i++) {
            SpyUi.redraw(account, dialogs.keyAt(i), dialogs.valueAt(i));
        }
    }

    public static void onTimer(int account, long dialogId, ArrayList<Integer> ids, Utilities.Callback<ArrayList<Integer>> rest) {
        final ArrayList<Integer> copy = new ArrayList<>(ids);
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(() -> {
            if (!copy.isEmpty() && copy.get(0) > 0) {
                filter(account, dialogId, copy, REMOTE);
            }
            filter(account, dialogId, copy, TIMER);
            AndroidUtilities.runOnUIThread(() -> {
                if (!copy.isEmpty()) {
                    expiring = true;
                    try {
                        rest.run(copy);
                    } finally {
                        expiring = false;
                    }
                }
            });
        });
    }

    public static ArrayList<Integer> onOwnDeletion(int account, long dialogId, ArrayList<Integer> ids, boolean forAll, boolean cacheOnly) {
        if (expiring) {
            return ids;
        }
        final Index index = index(account);
        final ArrayList<Integer> known = new ArrayList<>();
        for (Integer mid : ids) {
            if (index.get(dialogId, mid) != 0) {
                known.add(mid);
            }
        }
        final boolean self = dialogId == UserConfig.getInstance(account).getClientUserId();
        final boolean keeps = forAll && !cacheOnly && !self && SpySettings.keepOwn.get(account) && known.size() < ids.size();
        if (!known.isEmpty()) {
            forget(account, dialogId, known);
        }
        if (!keeps) {
            return ids;
        }
        final ArrayList<Integer> rest = new ArrayList<>(ids);
        rest.removeAll(known);
        final CountDownLatch latch = new CountDownLatch(1);
        final ArrayList<Integer> asked = new ArrayList<>(rest);
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            filter(account, dialogId, asked, OWN);
            latch.countDown();
        });
        try {
            if (!latch.await(3, TimeUnit.SECONDS)) {
                return ids;
            }
        } catch (InterruptedException e) {
            return ids;
        }
        asked.addAll(known);
        return asked;
    }

    public static void onHistoryCleared(int account, long dialogId, int maxId) {
        final boolean secret = DialogObject.isEncryptedDialog(dialogId);
        if (!SpySettings.enabled.get(account) || secret && !SpySettings.secretChats.get(account) || excluded(account, dialogId)) {
            return;
        }
        try {
            final ArrayList<Integer> ids = new ArrayList<>();
            final SQLiteCursor cursor = MessagesStorage.getInstance(account).getDatabase().queryFinalized(String.format(Locale.US,
                secret ? "SELECT mid FROM messages_v2 WHERE uid = %d ORDER BY date DESC LIMIT 5000" : "SELECT mid FROM messages_v2 WHERE uid = %d AND mid > 0 AND mid <= %d ORDER BY mid DESC LIMIT 5000", dialogId, maxId));
            while (cursor.next()) {
                ids.add(cursor.intValue(0));
            }
            cursor.dispose();
            for (int from = 0; from < ids.size(); from += 500) {
                save(account, read(account, dialogId, TextUtils.join(",", ids.subList(from, Math.min(ids.size(), from + 500))), CLEARED, new HashSet<>()));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public static void onOwnClear(int account, long dialogId, int onlyHistory) {
        if (onlyHistory == 1 || onlyHistory == 0 && DialogObject.isUserDialog(dialogId)) {
            final ArrayList<Integer> ids = index(account).ids(dialogId);
            for (int from = 0; from < ids.size(); from += 500) {
                forget(account, dialogId, ids.subList(from, Math.min(ids.size(), from + 500)));
            }
        }
    }

    public static void forget(int account, long dialogId, List<Integer> ids) {
        final Index index = index(account);
        for (Integer mid : ids) {
            index.remove(dialogId, mid);
        }
        final PureDb pure = PureDb.of(account);
        if (pure == null || ids.isEmpty()) {
            return;
        }
        final String list = TextUtils.join(",", ids);
        Utilities.globalQueue.postRunnable(() -> {
            try {
                final SQLiteDatabase db = pure.getWritableDatabase();
                try (Cursor cursor = db.rawQuery("SELECT media FROM deleted WHERE dialog_id = " + dialogId + " AND mid IN(" + list + ") AND media IS NOT NULL", null)) {
                    while (cursor.moveToNext()) {
                        SpyMedia.delete(cursor.getString(0));
                    }
                }
                db.execSQL("DELETE FROM deleted WHERE dialog_id = " + dialogId + " AND mid IN(" + list + ")");
            } catch (Exception e) {
                FileLog.e(e);
            }
            AndroidUtilities.runOnUIThread(() -> NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.updateInterfaces, 0));
        });
    }

    public static void removeCompletely(int account, long dialogId, ArrayList<Integer> ids) {
        forget(account, dialogId, ids);
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        final long channelId = SpyUi.channelId(account, dialogId);
        storage.markMessagesAsDeleted(dialogId, ids, true, false, 0, 0);
        storage.updateDialogsWithDeletedMessages(dialogId, channelId, ids, null);
        AndroidUtilities.runOnUIThread(() -> NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.messagesDeleted, ids, channelId, false));
    }

    private static final String COLUMNS = "dialog_id, mid, topic_id, date, deleted_date, sender_id, own, kind, source, text, media, data";

    public static ArrayList<Entry> query(int account, String where, String order, int limit, int offset, boolean withMessages) {
        final ArrayList<Entry> result = new ArrayList<>();
        final PureDb pure = PureDb.of(account);
        if (pure == null) {
            return result;
        }
        try (Cursor cursor = pure.getReadableDatabase().rawQuery("SELECT " + COLUMNS + " FROM deleted" + (TextUtils.isEmpty(where) ? "" : " WHERE " + where)
            + " ORDER BY " + order + " LIMIT " + limit + " OFFSET " + offset, null)) {
            while (cursor.moveToNext()) {
                final Entry entry = new Entry();
                entry.dialogId = cursor.getLong(0);
                entry.mid = cursor.getInt(1);
                entry.topicId = cursor.getLong(2);
                entry.date = cursor.getInt(3);
                entry.deletedDate = cursor.getInt(4);
                entry.senderId = cursor.getLong(5);
                entry.own = cursor.getInt(6) != 0;
                entry.kind = cursor.getInt(7);
                entry.source = cursor.getInt(8);
                entry.text = cursor.getString(9);
                entry.media = cursor.getString(10);
                if (withMessages) {
                    entry.message = parse(account, cursor.getBlob(11));
                    if (entry.message == null) {
                        continue;
                    }
                    entry.message.id = entry.mid;
                    entry.message.date = entry.date;
                    entry.message.dialog_id = entry.dialogId;
                    entry.message.unread = false;
                    entry.message.media_unread = false;
                    entry.message.send_state = 0;
                    entry.message.out = entry.own || entry.message.out;
                }
                result.add(entry);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return result;
    }

    public static ArrayList<long[]> dialogs(int account) {
        final ArrayList<long[]> result = new ArrayList<>();
        final PureDb pure = PureDb.of(account);
        if (pure == null) {
            return result;
        }
        try (Cursor cursor = pure.getReadableDatabase().rawQuery("SELECT dialog_id, COUNT(*), MAX(deleted_date) FROM deleted GROUP BY dialog_id ORDER BY MAX(deleted_date) DESC", null)) {
            while (cursor.moveToNext()) {
                result.add(new long[]{cursor.getLong(0), cursor.getLong(1), cursor.getLong(2)});
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return result;
    }

    public static void merge(int account, TLRPC.messages_Messages page, LongSparseArray<TLRPC.User> users, LongSparseArray<TLRPC.Chat> chats, long dialogId, long threadId, int mode, int count, int maxId, int loadType, boolean cache) {
        if (mode != 0 || page.messages == null || index(account).count(dialogId) == 0) {
            return;
        }
        try {
            if (DialogObject.isEncryptedDialog(dialogId)) {
                mergeSecret(account, page, dialogId, count, maxId);
            } else {
                mergeCloud(account, page, dialogId, threadId, count, maxId, loadType, cache);
            }
            for (TLRPC.User user : page.users) {
                users.put(user.id, user);
            }
            for (TLRPC.Chat chat : page.chats) {
                chats.put(chat.id, chat);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static void mergeSecret(int account, TLRPC.messages_Messages page, long dialogId, int count, int maxId) {
        if (maxId != 0 || page.messages.size() >= count) {
            return;
        }
        final HashSet<Integer> present = new HashSet<>();
        for (TLRPC.Message message : page.messages) {
            present.add(message.id);
        }
        final ArrayList<TLRPC.Message> extra = new ArrayList<>();
        for (Entry entry : query(account, "dialog_id = " + dialogId, "date DESC", MERGE_LIMIT, 0, true)) {
            if (!present.contains(entry.mid)) {
                extra.add(entry.message);
            }
        }
        if (!extra.isEmpty()) {
            page.messages.addAll(extra);
            Collections.sort(page.messages, (a, b) -> a.date != b.date ? Integer.compare(b.date, a.date) : Integer.compare(a.id, b.id));
            addPeers(account, page, extra);
        }
    }

    private static void mergeCloud(int account, TLRPC.messages_Messages page, long dialogId, long threadId, int count, int maxId, int loadType, boolean cache) {
        int min = Integer.MAX_VALUE;
        int max = 0;
        int older = 0;
        int newer = 0;
        final HashSet<Integer> present = new HashSet<>();
        for (TLRPC.Message message : page.messages) {
            if (message.id <= 0) {
                continue;
            }
            present.add(message.id);
            min = Math.min(min, message.id);
            max = Math.max(max, message.id);
            if (message.id < maxId) {
                older++;
            } else {
                newer++;
            }
        }
        final boolean initial = maxId == 0 || loadType == 0;
        int low = min;
        int high = max;
        if (present.isEmpty()) {
            if (cache) {
                return;
            }
            low = loadType == 1 ? maxId + 1 : 0;
            high = loadType == 0 && maxId != 0 ? maxId - 1 : Integer.MAX_VALUE;
        } else if (initial) {
            high = maxId == 0 ? Integer.MAX_VALUE : Math.max(max, maxId - 1);
            if (!cache && page.messages.size() < count) {
                low = 0;
            }
        } else if (loadType == 1) {
            low = Math.min(min, maxId + 1);
            if (!cache && page.messages.size() < count) {
                high = Integer.MAX_VALUE;
            }
        } else if (!cache) {
            final int wantedNewer = loadType == 3 ? count / 2 : loadType == 4 ? count - 5 : count - 6;
            final int wantedOlder = loadType == 3 ? count / 2 : loadType == 4 ? 5 : 6;
            if (newer < wantedNewer - 1) {
                high = Integer.MAX_VALUE;
            }
            if (older < wantedOlder - 1) {
                low = 0;
            }
        }
        final String thread = threadId == 0 ? "" : threadId == 1 ? " AND topic_id IN(0, 1)" : " AND (topic_id = " + threadId + " OR mid = " + threadId + ")";
        final ArrayList<Entry> entries = query(account, "dialog_id = " + dialogId + " AND mid >= " + low + " AND mid <= " + high + thread, loadType == 1 ? "mid ASC" : "mid DESC", MERGE_LIMIT, 0, true);
        final ArrayList<TLRPC.Message> extra = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.media != null) {
                SpyMedia.restore(account, entry);
            }
            if (present.contains(entry.mid)) {
                if (entry.source == TIMER) {
                    for (int i = 0; i < page.messages.size(); i++) {
                        if (page.messages.get(i).id == entry.mid) {
                            page.messages.set(i, entry.message);
                            break;
                        }
                    }
                }
                continue;
            }
            int position = page.messages.size();
            for (int i = 0; i < page.messages.size(); i++) {
                final int id = page.messages.get(i).id;
                if (id > 0 && id < entry.mid) {
                    position = i;
                    break;
                }
            }
            page.messages.add(position, entry.message);
            extra.add(entry.message);
        }
        addPeers(account, page, extra);
    }

    static void addPeers(int account, TLRPC.messages_Messages page, List<TLRPC.Message> messages) {
        final ArrayList<Long> users = new ArrayList<>();
        final ArrayList<Long> chats = new ArrayList<>();
        for (TLRPC.Message message : messages) {
            MessagesStorage.addUsersAndChatsFromMessage(message, users, chats, null);
        }
        for (Long id : users) {
            final TLRPC.User user = Peers.user(account, id);
            if (user != null && page != null) {
                page.users.add(user);
            }
        }
        for (Long id : chats) {
            final TLRPC.Chat chat = Peers.chat(account, -id);
            if (chat != null && page != null) {
                page.chats.add(chat);
            }
        }
    }

    public static void clear(int account, String where) {
        final PureDb pure = PureDb.of(account);
        if (pure == null) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            final LongSparseArray<ArrayList<Integer>> dialogs = new LongSparseArray<>();
            for (Entry entry : query(account, where, "mid", Integer.MAX_VALUE, 0, false)) {
                ArrayList<Integer> list = dialogs.get(entry.dialogId);
                if (list == null) {
                    dialogs.put(entry.dialogId, list = new ArrayList<>());
                }
                list.add(entry.mid);
            }
            AndroidUtilities.runOnUIThread(() -> {
                for (int i = 0; i < dialogs.size(); i++) {
                    final ArrayList<Integer> ids = dialogs.valueAt(i);
                    for (int from = 0; from < ids.size(); from += 500) {
                        removeCompletely(account, dialogs.keyAt(i), new ArrayList<>(ids.subList(from, Math.min(ids.size(), from + 500))));
                    }
                }
            });
        });
    }
}
