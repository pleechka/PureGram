package org.puregram.messages;

import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class AnonymousStickers {

    private static final String KEY = "pureSticker";
    private static final ConcurrentHashMap<String, TLRPC.TL_document> uploaded = new ConcurrentHashMap<>();

    private AnonymousStickers() {
    }

    static void apply(int account, SendMessagesHelper.SendMessageParams params) {
        final TLRPC.TL_document document = params.document;
        if (!MessagesSettings.anonymousStickers.get() || document.id == 0 || params.params != null && params.params.containsKey("query_id") && !MessageObject.isStickerDocument(document)) {
            return;
        }
        final ArrayList<TLRPC.DocumentAttribute> attributes = withoutPack(document.attributes);
        if (attributes == null) {
            return;
        }
        if (DialogObject.isEncryptedDialog(params.peer)) {
            params.document.attributes = attributes;
            return;
        }
        final TLRPC.TL_document known = uploaded.get(account + "_" + document.id);
        if (known != null) {
            params.document = known;
            params.params = null;
            params.parentObject = null;
            return;
        }
        final FileLoader loader = FileLoader.getInstance(account);
        File file = loader.getPathToAttach(document, true);
        if (file == null || !file.exists()) {
            file = loader.getPathToAttach(document);
        }
        if (file == null || !file.exists() || file.length() == 0) {
            return;
        }
        final TLRPC.TL_document copy = new TLRPC.TL_document();
        copy.id = 0;
        copy.file_reference = new byte[0];
        copy.mime_type = document.mime_type;
        copy.size = file.length();
        copy.date = ConnectionsManager.getInstance(account).getCurrentTime();
        copy.attributes = attributes;
        params.document = copy;
        params.path = file.getAbsolutePath();
        params.params = new HashMap<>();
        params.params.put(KEY, String.valueOf(document.id));
        params.parentObject = null;
    }

    private static ArrayList<TLRPC.DocumentAttribute> withoutPack(ArrayList<TLRPC.DocumentAttribute> attributes) {
        ArrayList<TLRPC.DocumentAttribute> result = null;
        for (int i = 0; i < attributes.size(); i++) {
            final TLRPC.DocumentAttribute attribute = attributes.get(i);
            if (attribute instanceof TLRPC.TL_documentAttributeSticker && attribute.stickerset != null && !(attribute.stickerset instanceof TLRPC.TL_inputStickerSetEmpty)) {
                final TLRPC.TL_documentAttributeSticker anonymous = new TLRPC.TL_documentAttributeSticker();
                anonymous.alt = attribute.alt == null ? "" : attribute.alt;
                anonymous.stickerset = new TLRPC.TL_inputStickerSetEmpty();
                if (result == null) {
                    result = new ArrayList<>(attributes);
                }
                result.set(i, anonymous);
            }
        }
        return result;
    }

    public static void onSent(int account, HashMap<String, String> params, TLRPC.Message sent) {
        final String original = params == null ? null : params.get(KEY);
        if (original == null || sent == null || sent.media == null || !(sent.media.document instanceof TLRPC.TL_document) || !MessageObject.isStickerDocument(sent.media.document) && !MessageObject.isAnimatedStickerDocument(sent.media.document, true) && !MessageObject.isVideoSticker(sent.media.document)) {
            return;
        }
        uploaded.put(account + "_" + original, (TLRPC.TL_document) sent.media.document);
    }
}
