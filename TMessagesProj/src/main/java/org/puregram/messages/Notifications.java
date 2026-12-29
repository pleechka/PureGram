package org.puregram.messages;

import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.Peers;
import org.puregram.core.Setting;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

public final class Notifications {

    public static final String STANDARD = "standard";
    public static final String SILENT = "silent";
    public static final String DISABLED = "disabled";
    static final String[] MODES = {STANDARD, SILENT, DISABLED};

    private Notifications() {
    }

    private static int rank(String mode) {
        return DISABLED.equals(mode) ? 2 : SILENT.equals(mode) ? 1 : 0;
    }

    static String exception(int account, Setting.Json exceptions, long dialogId) {
        if (exceptions.get(account).isEmpty()) {
            return null;
        }
        final JSONObject map = exceptions.object(account);
        for (java.util.Iterator<String> keys = map.keys(); keys.hasNext(); ) {
            final String key = keys.next();
            if (Peers.fromKey(key) == dialogId) {
                return map.optString(key, null);
            }
        }
        return null;
    }

    static void setException(int account, Setting.Json exceptions, long dialogId, String mode) {
        final JSONObject map = exceptions.object(account);
        for (java.util.Iterator<String> keys = map.keys(); keys.hasNext(); ) {
            if (Peers.fromKey(keys.next()) == dialogId) {
                keys.remove();
            }
        }
        if (mode != null) {
            try {
                map.put(Peers.toKey(account, dialogId), mode);
            } catch (JSONException ignore) {
            }
        }
        exceptions.put(account, map);
    }

    private static int mode(MessageObject message) {
        if (message == null || message.messageOwner == null || message.isStoryPush || message.isReactionPush || message.isStoryReactionPush) {
            return 0;
        }
        final boolean pinned = message.messageOwner.action instanceof TLRPC.TL_messageActionPinMessage;
        if (!pinned && !message.messageOwner.mentioned) {
            return 0;
        }
        final int account = message.currentAccount;
        final Setting.Str general = pinned ? MessagesSettings.pinnedNotifications : MessagesSettings.mentionNotifications;
        final String own = exception(account, pinned ? MessagesSettings.pinnedExceptions : MessagesSettings.mentionExceptions, message.getDialogId());
        return rank(own != null ? own : general.get());
    }

    public static boolean blocks(MessageObject message) {
        return mode(message) == 2 || Filters.hides(message);
    }

    public static boolean silences(MessageObject message) {
        return mode(message) == 1;
    }
}
