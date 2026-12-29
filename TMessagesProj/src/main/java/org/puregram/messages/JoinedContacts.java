package org.puregram.messages;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MediaDataController;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

public final class JoinedContacts {

    private JoinedContacts() {
    }

    public static boolean hides(int account, TLRPC.Dialog dialog) {
        if (dialog.id <= 0 || dialog.pinned || dialog.unread_mark || !MessagesSettings.hideJoined.get()) {
            return false;
        }
        final ArrayList<MessageObject> messages = MessagesController.getInstance(account).dialogMessage.get(dialog.id);
        if (messages == null || messages.size() != 1 || messages.get(0) == null || messages.get(0).messageOwner == null) {
            return false;
        }
        final TLRPC.Message message = messages.get(0).messageOwner;
        if (!(message.action instanceof TLRPC.TL_messageActionContactSignUp || message.action instanceof TLRPC.TL_messageActionUserJoined)) {
            return false;
        }
        if (dialog.read_inbox_max_id > 0 && dialog.read_inbox_max_id < message.id || dialog.read_outbox_max_id > 0 && dialog.read_outbox_max_id < message.id) {
            return false;
        }
        return MediaDataController.getInstance(account).getDraft(dialog.id, 0) == null;
    }
}
