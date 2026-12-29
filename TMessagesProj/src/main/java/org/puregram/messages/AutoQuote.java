package org.puregram.messages;

import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.ui.ChatActivity;

public final class AutoQuote {

    private AutoQuote() {
    }

    public static ChatActivity.ReplyQuote of(ChatActivity chat, MessageObject message) {
        if (!MessagesSettings.autoQuote.get() || message == null || message.messageOwner == null || message.messageOwner.action != null || message.messageOwner.rich_message != null
            || message.getId() <= 0 || message.scheduled || DialogObject.isEncryptedDialog(message.getDialogId()) || chat.isComments && MessagesSettings.autoQuoteSkipComments.get()) {
            return null;
        }
        final String text = message.messageOwner.message;
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        int end = Math.min(text.length(), MessagesController.getInstance(message.currentAccount).config.quoteLengthMax.get());
        if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return end <= 0 ? null : ChatActivity.ReplyQuote.from(message, 0, end);
    }
}
