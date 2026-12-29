package org.puregram.spy;

import static org.puregram.core.PureStrings.get;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.Peers;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class SpyExport {

    private static final String FORMAT = "puregram.antiDelete";
    private static final int VERSION = 1;
    private static final int MAX_SIZE = 64 * 1024 * 1024;

    private SpyExport() {
    }

    static String write(int account, Uri uri) {
        try {
            final JSONArray deleted = new JSONArray();
            for (Kept.Entry entry : Kept.query(account, null, "deleted_date", Integer.MAX_VALUE, 0, false)) {
                if (DialogObject.isEncryptedDialog(entry.dialogId)) {
                    continue;
                }
                final JSONObject item = new JSONObject()
                    .put("message", Peers.toKey(account, entry.dialogId) + "/0:" + entry.mid)
                    .put("date", entry.date)
                    .put("deletedAt", entry.deletedDate)
                    .put("text", entry.text == null ? "" : entry.text)
                    .put("author", Peers.name(account, entry.senderId));
                if (entry.topicId != 0) {
                    item.put("thread", entry.topicId);
                }
                if (entry.senderId > 0) {
                    final String username = UserObject.getPublicUsername(Peers.user(account, entry.senderId));
                    if (username != null) {
                        item.put("username", username);
                    }
                }
                final String media = SpyMedia.kindTitle(entry.kind);
                if (media != null) {
                    item.put("media", media);
                }
                deleted.put(item);
            }
            final JSONArray edited = new JSONArray();
            for (long[] dialog : Edits.dialogs(account)) {
                if (DialogObject.isEncryptedDialog(dialog[0])) {
                    continue;
                }
                for (Edits.Item item : Edits.list(account, dialog[0], Integer.MAX_VALUE)) {
                    final JSONArray versions = new JSONArray();
                    final List<Edits.Version> list = Edits.versions(account, item.dialogId, item.mid);
                    Collections.reverse(list);
                    for (Edits.Version version : list) {
                        versions.put(new JSONObject().put("text", version.text == null ? "" : version.text).put("date", version.date));
                    }
                    edited.put(new JSONObject().put("message", Peers.toKey(account, item.dialogId) + "/0:" + item.mid).put("current", current(account, item)).put("versions", versions));
                }
            }
            final JSONObject root = new JSONObject().put("format", FORMAT).put("version", VERSION).put("exportedAt", System.currentTimeMillis() / 1000).put("deleted", deleted).put("edited", edited);
            try (OutputStream stream = ApplicationLoader.applicationContext.getContentResolver().openOutputStream(uri, "w")) {
                stream.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            return get("antiDelete.history.exportAction");
        } catch (Exception e) {
            FileLog.e(e);
            return get("antiDelete.history.exportFailed");
        }
    }

    private static String current(int account, Edits.Item item) {
        final TLRPC.Message message = MessagesStorage.getInstance(account).getMessage(item.dialogId, item.mid);
        return message == null || message.message == null ? "" : message.message;
    }

    private static long[] key(String key) {
        final int slash = key.indexOf('/');
        final int colon = key.lastIndexOf(':');
        if (slash < 0 || colon < slash || !"0".equals(key.substring(slash + 1, colon))) {
            return null;
        }
        final long dialogId = Peers.fromKey(key.substring(0, slash));
        try {
            final int mid = Integer.parseInt(key.substring(colon + 1));
            return dialogId == 0 || mid <= 0 ? null : new long[]{dialogId, mid};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String read(int account, Uri uri) {
        try {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream stream = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                final byte[] buffer = new byte[65536];
                int count;
                while ((count = stream.read(buffer)) > 0 && bytes.size() < MAX_SIZE) {
                    bytes.write(buffer, 0, count);
                }
            }
            final JSONObject root = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            if (!root.optString("format").endsWith(".antiDelete")) {
                return get("antiDelete.history.importInvalid");
            }
            if (root.optInt("version") > VERSION) {
                return get("antiDelete.history.importNewer", "version", root.optInt("version"));
            }
            int added = 0;
            int skipped = 0;
            final JSONArray deleted = root.optJSONArray("deleted");
            final ArrayList<Kept.Entry> entries = new ArrayList<>();
            for (int i = 0; deleted != null && i < deleted.length(); i++) {
                final JSONObject item = deleted.optJSONObject(i);
                final long[] key = item == null ? null : key(item.optString("message"));
                if (key == null || Kept.deletedAt(account, key[0], (int) key[1]) != 0 || MessagesStorage.getInstance(account).getMessage(key[0], key[1]) != null) {
                    skipped++;
                    continue;
                }
                entries.add(entry(account, key, item));
                added++;
            }
            Kept.save(account, entries);
            final JSONArray edited = root.optJSONArray("edited");
            for (int i = 0; edited != null && i < edited.length(); i++) {
                final JSONObject item = edited.optJSONObject(i);
                final long[] key = item == null ? null : key(item.optString("message"));
                final JSONArray versions = item == null ? null : item.optJSONArray("versions");
                if (key == null || versions == null || Edits.count(account, key[0], (int) key[1]) != 0) {
                    skipped++;
                    continue;
                }
                for (int a = 0; a < versions.length(); a++) {
                    final JSONObject version = versions.optJSONObject(a);
                    if (version != null) {
                        final TLRPC.Message message = new TLRPC.TL_message();
                        message.message = version.optString("text");
                        Edits.save(account, key[0], (int) key[1], version.optInt("date"), false, message);
                    }
                }
                added++;
            }
            return get("antiDelete.history.importDone", "added", added, "skipped", skipped);
        } catch (JSONException e) {
            return get("antiDelete.history.importInvalid");
        } catch (Exception e) {
            FileLog.e(e);
            return get("antiDelete.history.importInvalid");
        }
    }

    private static Kept.Entry entry(int account, long[] key, JSONObject item) {
        final TLRPC.TL_message message = new TLRPC.TL_message();
        message.id = (int) key[1];
        message.dialog_id = key[0];
        message.date = item.optInt("date");
        message.peer_id = MessagesController.getInstance(account).getPeer(key[0]);
        message.media = new TLRPC.TL_messageMediaEmpty();
        long sender = key[0];
        final String username = item.optString("username");
        if (!username.isEmpty()) {
            final Object object = MessagesController.getInstance(account).getUserOrChat(username);
            if (object instanceof TLRPC.User) {
                sender = ((TLRPC.User) object).id;
            }
        }
        message.from_id = MessagesController.getInstance(account).getPeer(sender);
        message.out = sender == UserConfig.getInstance(account).getClientUserId();
        final String media = item.optString("media");
        final String text = item.optString("text");
        message.message = media.isEmpty() ? text : text.isEmpty() ? "[" + media + "]" : "[" + media + "] " + text;
        message.flags |= TLRPC.MESSAGE_FLAG_HAS_FROM_ID;

        final Kept.Entry entry = new Kept.Entry();
        entry.dialogId = key[0];
        entry.mid = (int) key[1];
        entry.topicId = item.optLong("thread");
        entry.date = message.date;
        entry.deletedDate = item.optInt("deletedAt");
        entry.senderId = sender;
        entry.own = message.out;
        entry.source = Kept.REMOTE;
        entry.text = message.message;
        entry.message = message;
        return entry;
    }
}
