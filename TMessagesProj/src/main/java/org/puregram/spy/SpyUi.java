package org.puregram.spy;

import android.os.Bundle;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class SpyUi {

    private SpyUi() {
    }

    static long channelId(int account, long dialogId) {
        if (!DialogObject.isChatDialog(dialogId)) {
            return 0;
        }
        final TLRPC.Chat chat = MessagesController.getInstance(account).getChat(-dialogId);
        return ChatObject.isChannel(chat) ? chat.id : 0;
    }

    static void redraw(int account, long dialogId, List<TLRPC.Message> messages) {
        AndroidUtilities.runOnUIThread(() -> {
            if (!org.puregram.ghost.Ghost.isOpen(account, dialogId)) {
                return;
            }
            final ArrayList<MessageObject> objects = new ArrayList<>();
            for (TLRPC.Message message : messages) {
                if (message.dialog_id == 0) {
                    message.dialog_id = dialogId;
                }
                objects.add(new MessageObject(account, message, true, true));
            }
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.replaceMessagesObjects, dialogId, objects);
        });
    }

    public static void redraw(MessageObject message) {
        redraw(message.currentAccount, message.getDialogId(), Collections.singletonList(message.messageOwner));
    }

    public static void openChat(BaseFragment fragment, long dialogId, int mid) {
        final Bundle args = new Bundle();
        if (DialogObject.isEncryptedDialog(dialogId)) {
            args.putInt("enc_id", DialogObject.getEncryptedChatId(dialogId));
        } else if (dialogId > 0) {
            args.putLong("user_id", dialogId);
        } else {
            args.putLong("chat_id", -dialogId);
        }
        if (mid != 0) {
            args.putInt("message_id", mid);
        }
        if (MessagesController.getInstance(fragment.getCurrentAccount()).checkCanOpenChat(args, fragment)) {
            fragment.presentFragment(new ChatActivity(args));
        }
    }
}
