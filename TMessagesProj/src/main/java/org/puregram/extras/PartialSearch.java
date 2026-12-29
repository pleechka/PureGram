package org.puregram.extras;

import android.text.TextUtils;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Locale;

public final class PartialSearch {

    private static final int LIMIT = 100;
    private static final int SCAN = 20000;

    private PartialSearch() {
    }

    public static boolean wants(String query) {
        return Extras.searchPartialWords.get() && query != null && query.trim().length() > 1 && !query.trim().startsWith("#") && !query.trim().startsWith("$");
    }

    public static void search(int account, long dialogId, String query, Utilities.Callback<ArrayList<MessageObject>> done) {
        final String needle = query.trim().toLowerCase(Locale.ROOT);
        final long self = UserConfig.getInstance(account).getClientUserId();
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(() -> {
            final ArrayList<TLRPC.Message> found = new ArrayList<>();
            SQLiteCursor cursor = null;
            try {
                cursor = storage.getDatabase().queryFinalized("SELECT data, mid FROM messages_v2 WHERE uid = ? AND mid > 0 ORDER BY mid DESC LIMIT " + SCAN, dialogId);
                while (found.size() < LIMIT && cursor.next()) {
                    final NativeByteBuffer data = cursor.byteBufferValue(0);
                    if (data == null) {
                        continue;
                    }
                    final TLRPC.Message message = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
                    if (message != null) {
                        message.readAttachPath(data, self);
                    }
                    data.reuse();
                    if (message == null || TextUtils.isEmpty(message.message) || !message.message.toLowerCase(Locale.ROOT).contains(needle)) {
                        continue;
                    }
                    message.id = cursor.intValue(1);
                    message.dialog_id = dialogId;
                    found.add(message);
                }
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                if (cursor != null) {
                    cursor.dispose();
                }
            }
            AndroidUtilities.runOnUIThread(() -> {
                final ArrayList<MessageObject> result = new ArrayList<>();
                for (TLRPC.Message message : found) {
                    final MessageObject object = new MessageObject(account, message, null, null, null, null, null, true, true, 0, false, false, dialogId == self);
                    object.setQuery(query.trim(), false);
                    result.add(object);
                }
                done.run(result);
            });
        });
    }
}
