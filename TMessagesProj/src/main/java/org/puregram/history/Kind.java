package org.puregram.history;

import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

public enum Kind {
    TEXT, PHOTO, VIDEO, ROUND, VOICE, MUSIC, GIF, STICKER, FILE, POLL, LOCATION, OTHER;

    public static Kind of(TLRPC.Message message) {
        final TLRPC.MessageMedia media = MessageObject.getMedia(message);
        if (media == null || media instanceof TLRPC.TL_messageMediaEmpty || media instanceof TLRPC.TL_messageMediaWebPage) {
            return TEXT;
        }
        if (media instanceof TLRPC.TL_messageMediaPhoto) {
            return PHOTO;
        }
        if (media instanceof TLRPC.TL_messageMediaPoll) {
            return POLL;
        }
        if (media instanceof TLRPC.TL_messageMediaGeo || media instanceof TLRPC.TL_messageMediaGeoLive || media instanceof TLRPC.TL_messageMediaVenue) {
            return LOCATION;
        }
        return media instanceof TLRPC.TL_messageMediaDocument && media.document != null ? of(media.document) : OTHER;
    }

    public static Kind of(TLRPC.Document document) {
        if (MessageObject.isStickerDocument(document) || MessageObject.isAnimatedStickerDocument(document, true) || MessageObject.isVideoStickerDocument(document)) {
            return STICKER;
        }
        if (MessageObject.isRoundVideoDocument(document)) {
            return ROUND;
        }
        if (MessageObject.isVoiceDocument(document)) {
            return VOICE;
        }
        if (MessageObject.isGifDocument(document) || MessageObject.isNewGifDocument(document)) {
            return GIF;
        }
        if (MessageObject.isVideoDocument(document)) {
            return VIDEO;
        }
        return MessageObject.isMusicDocument(document) ? MUSIC : FILE;
    }
}
