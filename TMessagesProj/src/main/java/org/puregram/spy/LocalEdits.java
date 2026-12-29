package org.puregram.spy;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;

import org.puregram.core.PureDb;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;

import java.util.HashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class LocalEdits {

    private static final ConcurrentHashMap<Long, HashMap<String, String>> all = new ConcurrentHashMap<>();

    private LocalEdits() {
    }

    private static HashMap<String, String> map(int account) {
        final long userId = UserConfig.getInstance(account).getClientUserId();
        HashMap<String, String> map = all.get(userId);
        if (map == null) {
            synchronized (all) {
                map = all.get(userId);
                if (map == null) {
                    map = new HashMap<>();
                    final PureDb db = PureDb.ofUser(userId);
                    if (db != null) {
                        try (Cursor cursor = db.getReadableDatabase().rawQuery("SELECT dialog_id, mid, text FROM local_edits", null)) {
                            while (cursor.moveToNext()) {
                                map.put(cursor.getLong(0) + ":" + cursor.getInt(1), cursor.getString(2));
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

    public static String text(int account, long dialogId, int mid) {
        final HashMap<String, String> map = map(account);
        synchronized (map) {
            return map.isEmpty() ? null : map.get(dialogId + ":" + mid);
        }
    }

    public static String text(MessageObject message) {
        if (message.messageOwner == null || message.scheduled || message.messageOwner.action != null || !SpySettings.localEdit.get()) {
            return null;
        }
        return text(message.currentAccount, message.getDialogId(), message.getId());
    }

    public static void set(MessageObject message, String text) {
        final int account = message.currentAccount;
        final long dialogId = message.getDialogId();
        final int mid = message.getId();
        final HashMap<String, String> map = map(account);
        final boolean remove = TextUtils.isEmpty(text);
        synchronized (map) {
            if (remove) {
                map.remove(dialogId + ":" + mid);
            } else {
                map.put(dialogId + ":" + mid, text);
            }
        }
        final PureDb pure = PureDb.of(account);
        if (pure != null) {
            Utilities.globalQueue.postRunnable(() -> {
                try {
                    final SQLiteDatabase db = pure.getWritableDatabase();
                    if (remove) {
                        db.execSQL("DELETE FROM local_edits WHERE dialog_id = " + dialogId + " AND mid = " + mid);
                    } else {
                        final ContentValues values = new ContentValues();
                        values.put("dialog_id", dialogId);
                        values.put("mid", mid);
                        values.put("date", (int) (System.currentTimeMillis() / 1000));
                        values.put("text", text);
                        db.insertWithOnConflict("local_edits", null, values, SQLiteDatabase.CONFLICT_REPLACE);
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
            });
        }
        SpyUi.redraw(message);
    }
}
