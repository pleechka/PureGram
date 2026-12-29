package org.puregram.messages;

import org.puregram.core.Peers;
import org.puregram.core.Setting;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.VideoEditedInfo;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;

public final class LocalCreator {

    public static final Setting.LongSet channels = new Setting.LongSet("chats.localCreatorChannels", true);

    private LocalCreator() {
    }

    public static boolean isOffered(TLRPC.Chat chat) {
        return ChatObject.isChannelAndNotMegaGroup(chat) && !chat.creator && (chat.admin_rights == null || !chat.admin_rights.post_messages);
    }

    public static boolean isOn(TLRPC.Chat chat) {
        if (!isOffered(chat)) {
            return false;
        }
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated() && channels.contains(a, -chat.id)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isOn(int account, long dialogId) {
        return DialogObject.isChatDialog(dialogId) && channels.contains(account, dialogId) && isOffered(Peers.chat(account, dialogId));
    }

    public static boolean allows(TLRPC.Chat chat, int action) {
        switch (action) {
            case ChatObject.ACTION_POST:
            case ChatObject.ACTION_SEND:
            case ChatObject.ACTION_SEND_MEDIA:
            case ChatObject.ACTION_SEND_STICKERS:
            case ChatObject.ACTION_SEND_GIFS:
            case ChatObject.ACTION_EMBED_LINKS:
            case ChatObject.ACTION_SEND_PHOTO:
            case ChatObject.ACTION_SEND_VIDEO:
            case ChatObject.ACTION_SEND_MUSIC:
            case ChatObject.ACTION_SEND_DOCUMENTS:
            case ChatObject.ACTION_SEND_VOICE:
            case ChatObject.ACTION_SEND_ROUND:
            case ChatObject.ACTION_SEND_PLAIN:
                return isOn(chat);
            default:
                return false;
        }
    }

    public static boolean isLocal(MessageObject message) {
        return message != null && message.messageOwner != null && message.getId() < 0 && message.messageOwner.post && message.messageOwner.out && !message.scheduled
            && message.messageOwner.send_state == MessageObject.MESSAGE_SEND_STATE_SENT && !(message.messageOwner instanceof TLRPC.TL_messageService) && !message.isSponsored();
    }

    public static void toggle(int account, long dialogId) {
        channels.put(account, dialogId, !channels.contains(account, dialogId));
        refresh(account);
    }

    public static void refresh(int account) {
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_CHAT);
    }

    public static void prepare(int account, SendMessagesHelper.SendMessageParams params) {
        if (isOn(account, params.peer)) {
            params.scheduleDate = 0;
            params.scheduleRepeatPeriod = 0;
            params.payStars = 0;
        }
    }

    public static boolean store(int account, long peer, MessageObject object, VideoEditedInfo video) {
        if (!isOn(account, peer)) {
            return false;
        }
        final TLRPC.Message message = object.messageOwner;
        if (video != null && video.originalPath != null && (message.attachPath == null || !new File(message.attachPath).exists())) {
            message.attachPath = video.originalPath;
        }
        message.send_state = MessageObject.MESSAGE_SEND_STATE_SENT;
        message.unread = false;
        final ArrayList<TLRPC.Message> messages = new ArrayList<>();
        messages.add(message);
        MessagesStorage.getInstance(account).putMessages(messages, false, true, false, 0, 0, 0);
        final ArrayList<MessageObject> objects = new ArrayList<>();
        objects.add(object);
        MessagesController.getInstance(account).updateInterfaceWithMessages(peer, objects, 0);
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload);
        return true;
    }
}
