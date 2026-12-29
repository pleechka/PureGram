package org.puregram.spy;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.puregram.core.PureDb;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class Bookmarks {

    public static final int MAX_TITLE = 64;

    public static final class Item {
        public long dialogId;
        public int mid;
        public long topicId;
        public int date;
        public int messageDate;
        public String title;
    }

    private static final ConcurrentHashMap<Long, LinkedHashMap<String, Item>> all = new ConcurrentHashMap<>();

    private Bookmarks() {
    }

    private static LinkedHashMap<String, Item> map(int account) {
        final long userId = UserConfig.getInstance(account).getClientUserId();
        LinkedHashMap<String, Item> map = all.get(userId);
        if (map == null) {
            synchronized (all) {
                map = all.get(userId);
                if (map == null) {
                    map = new LinkedHashMap<>();
                    final PureDb db = PureDb.ofUser(userId);
                    if (db != null) {
                        try (Cursor cursor = db.getReadableDatabase().rawQuery("SELECT dialog_id, mid, topic_id, date, message_date, title FROM bookmarks ORDER BY date", null)) {
                            while (cursor.moveToNext()) {
                                final Item item = new Item();
                                item.dialogId = cursor.getLong(0);
                                item.mid = cursor.getInt(1);
                                item.topicId = cursor.getLong(2);
                                item.date = cursor.getInt(3);
                                item.messageDate = cursor.getInt(4);
                                item.title = cursor.getString(5);
                                map.put(item.dialogId + ":" + item.mid, item);
                            }
                        } catch (Exception e) {
                            FileLog.e(e);
                        }
                    }
                    all.put(userId, map);
                }
            }
        }
        return map;
    }

    public static void warmUp(int account) {
        map(account);
    }

    public static boolean has(int account, long dialogId, int mid) {
        final LinkedHashMap<String, Item> map = map(account);
        synchronized (map) {
            return !map.isEmpty() && map.containsKey(dialogId + ":" + mid);
        }
    }

    public static ArrayList<Item> list(int account, long dialogId) {
        final LinkedHashMap<String, Item> map = map(account);
        final ArrayList<Item> result = new ArrayList<>();
        synchronized (map) {
            for (Item item : map.values()) {
                if (dialogId == 0 || item.dialogId == dialogId) {
                    result.add(item);
                }
            }
        }
        Collections.reverse(result);
        return result;
    }

    public static void add(MessageObject message, String title) {
        final int account = message.currentAccount;
        final Item item = new Item();
        item.dialogId = message.getDialogId();
        item.mid = message.getId();
        item.topicId = message.getTopicId();
        item.date = (int) (System.currentTimeMillis() / 1000);
        item.messageDate = message.messageOwner.date;
        item.title = title.length() > MAX_TITLE ? title.substring(0, MAX_TITLE) : title;
        final LinkedHashMap<String, Item> map = map(account);
        synchronized (map) {
            map.remove(item.dialogId + ":" + item.mid);
            map.put(item.dialogId + ":" + item.mid, item);
        }
        final PureDb pure = PureDb.of(account);
        if (pure != null) {
            Utilities.globalQueue.postRunnable(() -> {
                try {
                    final ContentValues values = new ContentValues();
                    values.put("dialog_id", item.dialogId);
                    values.put("mid", item.mid);
                    values.put("topic_id", item.topicId);
                    values.put("date", item.date);
                    values.put("message_date", item.messageDate);
                    values.put("title", item.title);
                    pure.getWritableDatabase().insertWithOnConflict("bookmarks", null, values, SQLiteDatabase.CONFLICT_REPLACE);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            });
        }
        SpyUi.redraw(message);
    }

    public static void remove(int account, long dialogId, int mid) {
        final LinkedHashMap<String, Item> map = map(account);
        synchronized (map) {
            map.remove(dialogId + ":" + mid);
        }
        final PureDb pure = PureDb.of(account);
        if (pure != null) {
            Utilities.globalQueue.postRunnable(() -> {
                try {
                    pure.getWritableDatabase().execSQL("DELETE FROM bookmarks WHERE dialog_id = " + dialogId + " AND mid = " + mid);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            });
        }
    }
}
