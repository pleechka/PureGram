package org.puregram.messages;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;

import java.util.List;

public final class Restrictions {

    public static final boolean LIFTED = true;
    private static final int ONCE = 0x7FFFFFFF;

    private Restrictions() {
    }

    public static boolean isTimed(TLRPC.Message message) {
        if (message == null) {
            return false;
        }
        final TLRPC.MessageMedia media = MessageObject.getMedia(message);
        final boolean photo = media instanceof TLRPC.TL_messageMediaPhoto;
        if (!photo && !(media instanceof TLRPC.TL_messageMediaDocument)) {
            return false;
        }
        if (!(message instanceof TLRPC.TL_message_secret)) {
            return media.ttl_seconds != 0;
        }
        final int ttl = Math.max(message.ttl, media.ttl_seconds);
        return ttl > 0 && (ttl <= 60 || ttl == ONCE)
            && (photo || MessageObject.isVoiceMessage(message) || MessageObject.isRoundVideoMessage(message) || MessageObject.isVideoMessage(message) || MessageObject.isGifMessage(message));
    }

    public static boolean isTimed(MessageObject message) {
        return message != null && isTimed(message.messageOwner);
    }

    public static boolean isOnce(TLRPC.Message message) {
        return isTimed(message) && message.media != null && message.media.ttl_seconds == ONCE;
    }

    public static boolean keepsUnopened(MessageObject message) {
        return isTimed(message) && !message.isOut();
    }

    private static boolean isProtected(int account, long dialogId) {
        final MessagesController controller = MessagesController.getInstance(account);
        if (dialogId > 0) {
            final TLRPC.UserFull user = controller.getUserFull(dialogId);
            return user != null && (user.noforwards_peer_enabled || user.noforwards_my_enabled);
        }
        final TLRPC.Chat chat = controller.getChat(-dialogId);
        if (chat == null) {
            return false;
        }
        final TLRPC.Chat migrated = chat.migrated_to == null ? null : controller.getChat(chat.migrated_to.channel_id);
        return (migrated == null ? chat : migrated).noforwards;
    }

    static boolean needsCopy(MessageObject message) {
        final TLRPC.Message owner = message.messageOwner;
        return owner != null && owner.action == null
            && (owner.pureProtected || owner.noforwards || owner instanceof TLRPC.TL_message_secret || isTimed(owner) || isProtected(message.currentAccount, message.getDialogId()));
    }

    static boolean needsCopy(List<MessageObject> messages) {
        for (MessageObject message : messages) {
            if (needsCopy(message)) {
                return true;
            }
        }
        return false;
    }
}
