package org.puregram.ghost;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashMap;

/** Tells the server which reactions were seen: only the account itself can see that, so ghost mode sends it too. */
public final class GhostReactions {

    private static final HashMap<String, ArrayList<Integer>> waiting = new HashMap<>();
    private static int stale;

    private GhostReactions() {
    }

    public static void onSeen(int account, long dialogId, long topicId, int messageId) {
        if (messageId <= 0 || dialogId == 0 || DialogObject.isEncryptedDialog(dialogId)) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            final MessagesController controller = MessagesController.getInstance(account);
            final TLRPC.Dialog dialog = topicId == 0 ? controller.dialogs_dict.get(dialogId) : null;
            if (dialog != null && dialog.unread_reactions_count > 0) {
                dialog.unread_reactions_count--;
                MessagesStorage.getInstance(account).updateUnreadReactionsCount(dialogId, 0, dialog.unread_reactions_count);
                NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_REACTIONS_READ);
            }
            final String key = account + "#" + dialogId;
            ArrayList<Integer> ids = waiting.get(key);
            if (ids == null) {
                waiting.put(key, ids = new ArrayList<>());
                AndroidUtilities.runOnUIThread(() -> send(account, dialogId, waiting.remove(key)), 700);
            }
            if (!ids.contains(messageId)) {
                ids.add(messageId);
            }
        });
    }

    private static void send(int account, long dialogId, ArrayList<Integer> ids) {
        final MessagesController controller = MessagesController.getInstance(account);
        final TLRPC.Chat chat = dialogId < 0 ? controller.getChat(-dialogId) : null;
        final TLObject request;
        if (chat instanceof TLRPC.TL_channel) {
            final TLRPC.TL_channels_readMessageContents read = new TLRPC.TL_channels_readMessageContents();
            read.channel = controller.getInputChannel(chat.id);
            read.id.addAll(ids);
            request = read;
        } else {
            final TLRPC.TL_messages_readMessageContents read = new TLRPC.TL_messages_readMessageContents();
            read.id.addAll(ids);
            request = read;
        }
        GhostReads.sendExplicit(account, request, (response, error) -> {
            if (response instanceof TLRPC.TL_messages_affectedMessages) {
                final TLRPC.TL_messages_affectedMessages affected = (TLRPC.TL_messages_affectedMessages) response;
                controller.processNewDifferenceParams(-1, affected.pts, -1, affected.pts_count);
            }
        });
    }

    /** Reactions seen before the server was told about them: taken off once, a few chats a second. */
    static void clear(int account, long dialogId, boolean reactions, boolean votes) {
        AndroidUtilities.runOnUIThread(() -> AndroidUtilities.runOnUIThread(() -> {
            stale--;
            final MessagesController controller = MessagesController.getInstance(account);
            if (reactions) {
                controller.markReactionsAsRead(dialogId, 0);
            }
            if (votes) {
                controller.markPollVotesAsRead(dialogId, 0);
            }
        }, 3000 + 400L * stale++));
    }
}
