package org.puregram.messages;

import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.HashMap;

public final class InlineBots {

    private InlineBots() {
    }

    public static boolean detach(TLRPC.BotInlineResult result, HashMap<String, String> params, long dialogId) {
        if (!MessagesSettings.withoutVia.get() || DialogObject.isEncryptedDialog(dialogId) || result.send_message == null || !canSendDirectly(result)) {
            return false;
        }
        if (params != null) {
            params.clear();
        }
        result.send_message.reply_markup = null;
        if (result.send_message instanceof TLRPC.TL_botInlineMessageMediaAuto && !MessagesSettings.keepBotCaption.get()) {
            result.send_message.message = "";
            result.send_message.entities.clear();
        }
        return true;
    }

    private static boolean canSendDirectly(TLRPC.BotInlineResult result) {
        final TLRPC.BotInlineMessage message = result.send_message;
        if (message instanceof TLRPC.TL_botInlineMessageMediaAuto) {
            return result instanceof TLRPC.TL_botInlineMediaResult && !"game".equals(result.type)
                && (result.document instanceof TLRPC.TL_document && result.document.access_hash != 0 || result.document == null && result.photo instanceof TLRPC.TL_photo && result.photo.access_hash != 0);
        }
        if (message instanceof TLRPC.TL_botInlineMessageText) {
            return message.message != null && !message.message.isEmpty();
        }
        return message instanceof TLRPC.TL_botInlineMessageMediaVenue || message instanceof TLRPC.TL_botInlineMessageMediaContact
            || message instanceof TLRPC.TL_botInlineMessageMediaGeo && message.period == 0;
    }

    public static String soundPath(int account, boolean detached, TLRPC.BotInlineResult result, TLRPC.Document document) {
        if (!detached || !(MessageObject.isVoiceDocument(document) || MessageObject.isMusicDocument(document) || MessageObject.isRoundVideoDocument(document))) {
            return null;
        }
        final File file = Files.await(account, document, result, 60);
        return file == null ? null : file.getAbsolutePath();
    }

    public static TLRPC.TL_document asNew(TLRPC.Document document, String path) {
        final TLRPC.TL_document copy = new TLRPC.TL_document();
        copy.id = 0;
        copy.file_reference = new byte[0];
        copy.mime_type = document.mime_type;
        copy.size = new File(path).length();
        copy.date = document.date;
        copy.attributes.addAll(document.attributes);
        return copy;
    }
}
