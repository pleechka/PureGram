package org.puregram.messages;

import static org.puregram.core.PureStrings.get;

import android.text.TextUtils;

import org.puregram.spy.Kept;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

final class DeletedReply {

    private static final int LIMIT = 100;

    private static long group;
    private static MessageObject last;
    private static long lastTime;

    private DeletedReply() {
    }

    static void apply(int account, SendMessagesHelper.SendMessageParams params) {
        final MessageObject reply = params.replyToMsg;
        if (reply == null || params.replyToStoryItem != null || !Kept.isKept(reply)) {
            return;
        }
        params.replyToMsg = params.replyToTopMsg == reply ? null : params.replyToTopMsg;
        params.replyQuote = null;
        final long id = params.params == null ? 0 : Utilities.parseLong(params.params.get("groupId"));
        final long now = System.currentTimeMillis();
        if (id != 0 && id == group || last == reply && now - lastTime < 500) {
            return;
        }
        group = id;
        last = reply;
        lastTime = now;
        final boolean text = params.message != null;
        final boolean caption = params.photo != null || params.document != null && !MessageObject.isStickerDocument(params.document)
            && !MessageObject.isAnimatedStickerDocument(params.document, true) && !MessageObject.isVideoSticker(params.document) && !MessageObject.isRoundVideoDocument(params.document);
        if (params.richMessage != null || !text && !caption) {
            final SendMessagesHelper.SendMessageParams quote = SendMessagesHelper.SendMessageParams.of(null, params.peer);
            if (build(account, params.peer, reply, "", null, 4096, quote)) {
                quote.message = quote.caption;
                quote.caption = null;
                quote.pureDone = true;
                quote.replyToMsg = params.replyToTopMsg;
                quote.replyToTopMsg = params.replyToTopMsg;
                quote.notify = params.notify;
                quote.scheduleDate = params.scheduleDate;
                quote.payStars = params.payStars;
                quote.monoForumPeer = params.monoForumPeer;
                SendMessagesHelper.getInstance(account).sendMessage(quote);
            }
            return;
        }
        final int limit = text ? 4096 : MessagesController.getInstance(account).getCaptionMaxLengthLimit();
        final String typed = text ? params.message : params.caption == null ? "" : params.caption;
        final SendMessagesHelper.SendMessageParams result = new SendMessagesHelper.SendMessageParams();
        if (!build(account, params.peer, reply, typed, params.entities, limit, result)) {
            return;
        }
        if (text) {
            params.message = result.caption;
        } else {
            params.caption = result.caption;
        }
        params.entities = result.entities;
    }

    private static String describe(MessageObject message) {
        if (!TextUtils.isEmpty(message.messageOwner.message)) {
            return message.messageOwner.message;
        }
        if (message.isPhoto()) {
            return get("antiDelete.media.photo");
        } else if (message.isRoundVideo()) {
            return get("antiDelete.media.round");
        } else if (message.isVideo() || message.isGif()) {
            return get("antiDelete.media.video");
        } else if (message.isVoice()) {
            return get("antiDelete.media.voice");
        } else if (message.isMusic()) {
            return get("antiDelete.media.audio");
        } else if (message.isAnyKindOfSticker()) {
            return get("antiDelete.media.sticker");
        } else if (message.isPoll()) {
            return get("antiDelete.media.poll");
        } else if (message.isLocation()) {
            return get("antiDelete.media.location");
        } else if (message.type == MessageObject.TYPE_CONTACT) {
            return get("antiDelete.media.contact");
        } else if (message.getDocument() != null) {
            final String name = message.getDocumentName();
            return TextUtils.isEmpty(name) ? get("antiDelete.media.file") : name;
        }
        return message.messageText == null ? "" : message.messageText.toString();
    }

    private static boolean build(int account, long peer, MessageObject reply, String typed, ArrayList<TLRPC.MessageEntity> entities, int limit, SendMessagesHelper.SendMessageParams out) {
        String quoted = describe(reply).trim();
        if (quoted.isEmpty()) {
            return false;
        }
        final MessagesController controller = MessagesController.getInstance(account);
        final long author = reply.getFromChatId();
        String name = "";
        TLRPC.InputUser link = null;
        if (author != peer) {
            if (author > 0) {
                final TLRPC.User user = controller.getUser(author);
                if (user != null) {
                    name = UserObject.getUserName(user);
                    link = controller.getInputUser(user);
                }
            } else {
                final TLRPC.Chat chat = controller.getChat(-author);
                if (chat != null && chat.title != null) {
                    name = chat.title;
                }
            }
        }
        final int header = name.isEmpty() ? 0 : name.length() + 1;
        final int budget = Math.min(LIMIT, limit - typed.length() - (typed.isEmpty() ? 0 : 1) - header);
        if (budget < 2) {
            return false;
        }
        if (quoted.length() > budget) {
            int end = budget - 1;
            if (Character.isHighSurrogate(quoted.charAt(end - 1))) {
                end--;
            }
            quoted = quoted.substring(0, end) + "…";
        }
        final String top = (name.isEmpty() ? "" : name + "\n") + quoted;
        final ArrayList<TLRPC.MessageEntity> result = new ArrayList<>();
        result.add(place(new TLRPC.TL_messageEntityBlockquote(), 0, top.length()));
        if (!name.isEmpty()) {
            result.add(place(new TLRPC.TL_messageEntityBold(), 0, name.length()));
            if (link != null && !(link instanceof TLRPC.TL_inputUserEmpty)) {
                final TLRPC.TL_inputMessageEntityMentionName mention = new TLRPC.TL_inputMessageEntityMentionName();
                mention.user_id = link;
                result.add(place(mention, 0, name.length()));
            }
        }
        if (entities != null) {
            for (TLRPC.MessageEntity entity : entities) {
                entity.offset += top.length() + 1;
                result.add(entity);
            }
        }
        out.caption = typed.isEmpty() ? top : top + "\n" + typed;
        out.entities = result;
        return true;
    }

    private static TLRPC.MessageEntity place(TLRPC.MessageEntity entity, int offset, int length) {
        entity.offset = offset;
        entity.length = length;
        return entity;
    }
}
