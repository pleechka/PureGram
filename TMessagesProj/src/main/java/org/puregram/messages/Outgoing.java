package org.puregram.messages;

import org.json.JSONArray;
import org.json.JSONObject;
import org.puregram.core.Peers;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.List;

public final class Outgoing {

    public static boolean verbatim;

    private static String rulesSource;
    private static List<TextStages.Rule> rules = new ArrayList<>();

    private Outgoing() {
    }

    static synchronized List<TextStages.Rule> rules() {
        final String source = MessagesSettings.replacementRules.get();
        if (!source.equals(rulesSource)) {
            rulesSource = source;
            rules = new ArrayList<>();
            final JSONArray array = MessagesSettings.replacementRules.array(0);
            for (int i = 0; i < array.length(); i++) {
                final JSONObject item = array.optJSONObject(i);
                if (item != null && !item.optString("source").trim().isEmpty()) {
                    rules.add(new TextStages.Rule(item.optString("source"), item.optString("replacement"), item.optBoolean("wholeWord", true), item.optBoolean("caseSensitive", false)));
                }
            }
        }
        return rules;
    }

    public static void apply(int account, SendMessagesHelper.SendMessageParams params) {
        if (params.pureDone || params.retryMessageObject != null) {
            return;
        }
        params.pureDone = true;
        if (params.document != null) {
            AnonymousStickers.apply(account, params);
        }
        transform(account, params);
        DeletedReply.apply(account, params);
    }

    private static void transform(int account, SendMessagesHelper.SendMessageParams params) {
        if (verbatim || params.richMessage != null || params.peer == 0) {
            return;
        }
        final boolean isMessage = params.message != null;
        final String text = isMessage ? params.message : params.caption;
        if (text == null || text.isEmpty()) {
            return;
        }
        final TextStages result = transform(account, params.peer, text, params.entities);
        if (result != null) {
            if (isMessage) {
                params.message = result.text;
            } else {
                params.caption = result.text;
            }
            params.entities = result.entities;
        }
        params.entities = org.puregram.shell.Input.format(isMessage ? params.message : params.caption, params.entities);
    }

    static TextStages transform(int account, long peer, String text, ArrayList<TLRPC.MessageEntity> entities) {
        final boolean replace = MessagesSettings.wordReplacement.get() && !rules().isEmpty();
        final boolean caps = MessagesSettings.antiCaps.get();
        final boolean link = MessagesSettings.hyperlink.get();
        if (!replace && !caps && !link || !DialogObject.isEncryptedDialog(peer) && Peers.kind(account, peer) == Peers.BOT) {
            return null;
        }
        final boolean command = text.startsWith("/");
        final TextStages stages = new TextStages(text, entities);
        if (replace) {
            stages.replaceWords(rules());
        }
        if (caps && !command) {
            stages.lowerCaps();
        }
        if (link && !command && peer != UserConfig.getInstance(account).getClientUserId() && !DialogObject.isEncryptedDialog(peer)) {
            final TLRPC.InputUser user = linkTarget(account);
            if (user != null) {
                stages.linkTo(user);
            }
        }
        return stages.text.trim().isEmpty() ? null : stages;
    }

    private static TLRPC.InputUser linkTarget(int account) {
        final long id = Peers.fromKey(MessagesSettings.hyperlinkTarget.get(account));
        if (id <= 0) {
            return null;
        }
        final TLRPC.User user = Peers.user(account, id);
        if (user == null) {
            return null;
        }
        final TLRPC.InputUser input = MessagesController.getInstance(account).getInputUser(user);
        return input instanceof TLRPC.TL_inputUserEmpty ? null : input;
    }

    public static void onRequest(int account, TLObject request) {
        if (!(request instanceof TLRPC.TL_messages_sendMessage || request instanceof TLRPC.TL_messages_sendMedia || request instanceof TLRPC.TL_messages_sendMultiMedia
            || request instanceof TLRPC.TL_messages_forwardMessages || request instanceof TLRPC.TL_messages_sendInlineBotResult || request instanceof TLRPC.TL_messages_sendEncrypted
            || request instanceof TLRPC.TL_messages_sendEncryptedFile) || !MessagesSettings.isSilent(account)) {
            return;
        }
        if (request instanceof TLRPC.TL_messages_sendMessage) {
            ((TLRPC.TL_messages_sendMessage) request).silent = true;
        } else if (request instanceof TLRPC.TL_messages_sendMedia) {
            ((TLRPC.TL_messages_sendMedia) request).silent = true;
        } else if (request instanceof TLRPC.TL_messages_sendMultiMedia) {
            ((TLRPC.TL_messages_sendMultiMedia) request).silent = true;
        } else if (request instanceof TLRPC.TL_messages_forwardMessages) {
            ((TLRPC.TL_messages_forwardMessages) request).silent = true;
        } else if (request instanceof TLRPC.TL_messages_sendInlineBotResult) {
            ((TLRPC.TL_messages_sendInlineBotResult) request).silent = true;
        } else if (request instanceof TLRPC.TL_messages_sendEncrypted) {
            ((TLRPC.TL_messages_sendEncrypted) request).silent = true;
        } else {
            ((TLRPC.TL_messages_sendEncryptedFile) request).silent = true;
        }
    }
}
