package org.puregram.spy;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;
import android.util.SparseIntArray;

import androidx.collection.LongSparseArray;

import org.puregram.core.PureDb;
import org.telegram.SQLite.SQLiteCursor;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

public final class Edits {

    private static final int MAX_VERSIONS = 30;

    public static final class Version {
        public long id;
        public int date;
        public String text;
        public String media;
        public ArrayList<TLRPC.MessageEntity> entities = new ArrayList<>();
    }

    private static final ConcurrentHashMap<Long, LongSparseArray<SparseIntArray>> indexes = new ConcurrentHashMap<>();

    private Edits() {
    }

    private static LongSparseArray<SparseIntArray> index(int account) {
        final long userId = UserConfig.getInstance(account).getClientUserId();
        LongSparseArray<SparseIntArray> index = indexes.get(userId);
        if (index == null) {
            synchronized (indexes) {
                index = indexes.get(userId);
                if (index == null) {
                    index = new LongSparseArray<>();
                    final PureDb db = PureDb.ofUser(userId);
                    if (db != null) {
                        try (Cursor cursor = db.getReadableDatabase().rawQuery("SELECT dialog_id, mid, COUNT(*) FROM edits GROUP BY dialog_id, mid", null)) {
                            while (cursor.moveToNext()) {
                                put(index, cursor.getLong(0), cursor.getInt(1), cursor.getInt(2));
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

    private static void put(LongSparseArray<SparseIntArray> index, long dialogId, int mid, int count) {
        synchronized (index) {
            SparseIntArray list = index.get(dialogId);
            if (list == null) {
                if (count == 0) {
                    return;
                }
                index.put(dialogId, list = new SparseIntArray());
            }
            if (count == 0) {
                list.delete(mid);
                if (list.size() == 0) {
                    index.remove(dialogId);
                }
            } else {
                list.put(mid, count);
            }
        }
    }

    public static void warmUp(int account) {
        index(account);
    }

    public static int count(int account, long dialogId, int mid) {
        final LongSparseArray<SparseIntArray> index = index(account);
        synchronized (index) {
            final SparseIntArray list = index.get(dialogId);
            return list == null ? 0 : list.get(mid);
        }
    }

    public static int messages(int account, long dialogId) {
        final LongSparseArray<SparseIntArray> index = index(account);
        synchronized (index) {
            final SparseIntArray list = index.get(dialogId);
            return list == null ? 0 : list.size();
        }
    }

    public static int total(int account) {
        final LongSparseArray<SparseIntArray> index = index(account);
        int total = 0;
        synchronized (index) {
            for (int i = 0; i < index.size(); i++) {
                total += index.valueAt(i).size();
            }
        }
        return total;
    }

    public static void onEdited(int account, long dialogId, List<TLRPC.Message> fresh, boolean redraw) {
        if (!SpySettings.editHistory.get(account) || fresh == null || fresh.isEmpty()) {
            return;
        }
        if (DialogObject.isEncryptedDialog(dialogId) && !SpySettings.secretChats.get(account)) {
            return;
        }
        final ArrayList<TLRPC.Message> edited = new ArrayList<>();
        for (TLRPC.Message message : fresh) {
            if (message.id > 0 && (message.edit_date != 0 || (message.flags & TLRPC.MESSAGE_FLAG_EDITED) != 0) && message.action == null) {
                edited.add(message);
            }
        }
        if (edited.isEmpty()) {
            return;
        }
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> compare(account, dialogId, edited, redraw));
    }

    private static final HashMap<String, TLRPC.Message> pending = new HashMap<>();

    public static void onEditing(MessageObject message) {
        final int account = message.currentAccount;
        final long dialogId = message.getDialogId();
        final int mid = message.getId();
        if (mid <= 0 || !SpySettings.editHistory.get(account)) {
            return;
        }
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(() -> {
            try {
                final SQLiteCursor cursor = storage.getDatabase().queryFinalized("SELECT data FROM messages_v2 WHERE uid = " + dialogId + " AND mid = " + mid + " AND send_state = 0");
                if (cursor.next()) {
                    final NativeByteBuffer buffer = cursor.byteBufferValue(0);
                    if (buffer != null) {
                        final TLRPC.Message old = TLRPC.Message.TLdeserialize(buffer, buffer.readInt32(false), false);
                        buffer.reuse();
                        if (old != null) {
                            pending.put(account + "_" + dialogId + "_" + mid, old);
                        }
                    }
                }
                cursor.dispose();
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    private static void compare(int account, long dialogId, List<TLRPC.Message> fresh, boolean redraw) {
        try {
            if (Kept.excluded(account, dialogId) && !SpySettings.editsInExclusions.get(account)) {
                return;
            }
            final HashMap<Integer, TLRPC.Message> byId = new HashMap<>();
            for (TLRPC.Message message : fresh) {
                byId.put(message.id, message);
            }
            final ArrayList<TLRPC.Message> changed = new ArrayList<>();
            final SQLiteCursor cursor = MessagesStorage.getInstance(account).getDatabase().queryFinalized(String.format(Locale.US,
                "SELECT mid, date, data, out FROM messages_v2 WHERE uid = %d AND mid IN(%s)", dialogId, TextUtils.join(",", byId.keySet())));
            try {
                while (cursor.next()) {
                    final NativeByteBuffer buffer = cursor.byteBufferValue(2);
                    if (buffer == null) {
                        continue;
                    }
                    final TLRPC.Message stored = TLRPC.Message.TLdeserialize(buffer, buffer.readInt32(false), false);
                    buffer.reuse();
                    final TLRPC.Message before = pending.remove(account + "_" + dialogId + "_" + cursor.intValue(0));
                    final TLRPC.Message old = before != null ? before : stored;
                    final TLRPC.Message now = byId.get(cursor.intValue(0));
                    if (old == null || now == null || old.edit_date >= now.edit_date && old.edit_date != 0 || same(old, now)) {
                        continue;
                    }
                    save(account, dialogId, cursor.intValue(0), old.edit_date != 0 ? old.edit_date : cursor.intValue(1), cursor.intValue(3) != 0, old);
                    changed.add(now);
                }
            } finally {
                cursor.dispose();
            }
            if (redraw && !changed.isEmpty()) {
                SpyUi.redraw(account, dialogId, changed);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static boolean same(TLRPC.Message a, TLRPC.Message b) {
        if (!TextUtils.equals(a.message == null ? "" : a.message, b.message == null ? "" : b.message)) {
            return false;
        }
        final String first = SpyMedia.identity(a);
        final String second = SpyMedia.identity(b);
        if (!first.isEmpty() && !second.isEmpty() && !first.equals(second)) {
            return false;
        }
        return entities(a.entities).equals(entities(b.entities));
    }

    private static String entities(ArrayList<TLRPC.MessageEntity> entities) {
        final StringBuilder text = new StringBuilder();
        for (TLRPC.MessageEntity entity : entities) {
            if (entity instanceof TLRPC.TL_messageEntityBold || entity instanceof TLRPC.TL_messageEntityItalic || entity instanceof TLRPC.TL_messageEntityUnderline
                || entity instanceof TLRPC.TL_messageEntityStrike || entity instanceof TLRPC.TL_messageEntitySpoiler || entity instanceof TLRPC.TL_messageEntityCode
                || entity instanceof TLRPC.TL_messageEntityPre || entity instanceof TLRPC.TL_messageEntityTextUrl || entity instanceof TLRPC.TL_messageEntityBlockquote
                || entity instanceof TLRPC.TL_messageEntityCustomEmoji) {
                text.append(entity.getClass().getSimpleName()).append(entity.offset).append(':').append(entity.length).append(':').append(entity.url).append(';');
            }
        }
        return text.toString();
    }

    private static byte[] pack(ArrayList<TLRPC.MessageEntity> entities) throws Exception {
        if (entities == null || entities.isEmpty()) {
            return null;
        }
        int size = 4;
        for (TLRPC.MessageEntity entity : entities) {
            size += entity.getObjectSize();
        }
        final NativeByteBuffer buffer = new NativeByteBuffer(size);
        try {
            buffer.writeInt32(entities.size());
            for (TLRPC.MessageEntity entity : entities) {
                entity.serializeToStream(buffer);
            }
            return Kept.bytes(buffer);
        } finally {
            buffer.reuse();
        }
    }

    private static void unpack(byte[] data, ArrayList<TLRPC.MessageEntity> entities) {
        if (data == null) {
            return;
        }
        NativeByteBuffer buffer = null;
        try {
            buffer = new NativeByteBuffer(data.length);
            buffer.writeBytes(data);
            buffer.rewind();
            final int count = buffer.readInt32(false);
            for (int i = 0; i < count; i++) {
                final TLRPC.MessageEntity entity = TLRPC.MessageEntity.TLdeserialize(buffer, buffer.readInt32(false), false);
                if (entity == null) {
                    break;
                }
                entities.add(entity);
            }
        } catch (Exception e) {
            FileLog.e(e);
        } finally {
            if (buffer != null) {
                buffer.reuse();
            }
        }
    }

    static void save(int account, long dialogId, int mid, int date, boolean own, TLRPC.Message old) throws Exception {
        final PureDb pure = PureDb.of(account);
        if (pure == null) {
            return;
        }
        final SQLiteDatabase db = pure.getWritableDatabase();
        final ContentValues values = new ContentValues();
        values.put("dialog_id", dialogId);
        values.put("mid", mid);
        values.put("date", date);
        values.put("saved_date", (int) (System.currentTimeMillis() / 1000));
        values.put("own", own ? 1 : 0);
        values.put("text", old.message);
        values.put("entities", pack(old.entities));
        values.put("media", SpyMedia.token(old));
        db.insert("edits", null, values);
        db.execSQL("DELETE FROM edits WHERE dialog_id = " + dialogId + " AND mid = " + mid + " AND id NOT IN (SELECT id FROM edits WHERE dialog_id = " + dialogId + " AND mid = " + mid + " ORDER BY id DESC LIMIT " + MAX_VERSIONS + ")");
        put(index(account), dialogId, mid, Math.min(MAX_VERSIONS, count(account, dialogId, mid) + 1));
    }

    public static ArrayList<Version> versions(int account, long dialogId, int mid) {
        final ArrayList<Version> result = new ArrayList<>();
        final PureDb pure = PureDb.of(account);
        if (pure == null || count(account, dialogId, mid) == 0) {
            return result;
        }
        try (Cursor cursor = pure.getReadableDatabase().rawQuery("SELECT id, date, text, entities, media FROM edits WHERE dialog_id = " + dialogId + " AND mid = " + mid + " ORDER BY id DESC", null)) {
            while (cursor.moveToNext()) {
                final Version version = new Version();
                version.id = cursor.getLong(0);
                version.date = cursor.getInt(1);
                version.text = cursor.getString(2);
                unpack(cursor.getBlob(3), version.entities);
                version.media = cursor.getString(4);
                result.add(version);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return result;
    }

    public static final class Item {
        public long dialogId;
        public int mid;
        public int count;
        public int date;
        public String text;
    }

    public static ArrayList<Item> list(int account, long dialogId, int limit) {
        final ArrayList<Item> result = new ArrayList<>();
        final PureDb pure = PureDb.of(account);
        if (pure == null) {
            return result;
        }
        try (Cursor cursor = pure.getReadableDatabase().rawQuery("SELECT mid, COUNT(*), MAX(saved_date), text, MAX(id) FROM edits WHERE dialog_id = " + dialogId + " GROUP BY mid ORDER BY MAX(id) DESC LIMIT " + limit, null)) {
            while (cursor.moveToNext()) {
                final Item item = new Item();
                item.dialogId = dialogId;
                item.mid = cursor.getInt(0);
                item.count = cursor.getInt(1);
                item.date = cursor.getInt(2);
                item.text = cursor.getString(3);
                result.add(item);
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
        try (Cursor cursor = pure.getReadableDatabase().rawQuery("SELECT dialog_id, COUNT(DISTINCT mid), MAX(saved_date) FROM edits GROUP BY dialog_id ORDER BY MAX(saved_date) DESC", null)) {
            while (cursor.moveToNext()) {
                result.add(new long[]{cursor.getLong(0), cursor.getLong(1), cursor.getLong(2)});
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return result;
    }

    public static void remove(int account, long dialogId, int mid) {
        put(index(account), dialogId, mid, 0);
        clear(account, "dialog_id = " + dialogId + " AND mid = " + mid);
    }

    public static void clear(int account, String where) {
        final PureDb pure = PureDb.of(account);
        if (pure == null) {
            return;
        }
        final long userId = UserConfig.getInstance(account).getClientUserId();
        Utilities.globalQueue.postRunnable(() -> {
            try {
                pure.getWritableDatabase().execSQL("DELETE FROM edits" + (TextUtils.isEmpty(where) ? "" : " WHERE " + where));
                indexes.remove(userId);
                index(account);
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }
}
