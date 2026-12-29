package org.puregram.export;

import android.text.TextUtils;

import org.puregram.history.History;
import org.puregram.history.Kind;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Arrays;

final class Item {

    static final int WAITING = 0;
    static final int SAVED = 1;
    static final int NOT_INCLUDED = 2;
    static final int TOO_LARGE = 3;
    static final int UNAVAILABLE = 4;

    static final class Media {
        Kind kind;
        TLObject source;
        TLRPC.Photo photo;
        Object parent;
        long size;
        String fileName;
        String mime;
        int width;
        int height;
        int duration;
        String emoji;
        String target;
        String path;
        int state = NOT_INCLUDED;
        boolean loaded;
    }

    static final class Answer {
        String text;
        int voters;
        boolean chosen;
    }

    int id;
    int date;
    int edited;
    boolean service;
    long author;
    String authorName;
    String forwardedFrom;
    int replyTo;
    String text = "";
    ArrayList<TLRPC.MessageEntity> entities = new ArrayList<>();
    Media media;
    TLRPC.MessageMedia contact;
    TLRPC.MessageMedia location;
    TLRPC.Poll poll;
    int pollVoters;
    final ArrayList<Answer> answers = new ArrayList<>();

    static Item of(History history, TLRPC.Message message, Journal journal, Format format, int offset) {
        final Item item = new Item();
        item.id = message.id + offset;
        item.date = message.date;
        item.edited = message.edit_hide ? 0 : message.edit_date;
        item.author = history.sender(message);
        item.authorName = name(history, item.author);
        final MessageObject object = new MessageObject(history.account, message, history.users, history.chats, false, false);
        if (message instanceof TLRPC.TL_messageService || message.action != null && !(message.action instanceof TLRPC.TL_messageActionEmpty)) {
            item.service = true;
            item.text = object.messageText == null ? "" : object.messageText.toString();
            return item;
        }
        if (message.message != null) {
            item.text = message.message;
            item.entities = message.entities;
        }
        if (message.fwd_from != null) {
            item.forwardedFrom = message.fwd_from.from_id != null ? name(history, MessageObject.getPeerId(message.fwd_from.from_id)) : message.fwd_from.from_name;
        }
        if (message.reply_to != null && message.reply_to.reply_to_msg_id != 0 && message.reply_to.reply_to_peer_id == null) {
            item.replyTo = message.reply_to.reply_to_msg_id + offset;
        }
        final TLRPC.MessageMedia media = MessageObject.getMedia(message);
        if (media instanceof TLRPC.TL_messageMediaContact) {
            item.contact = media;
        } else if (media instanceof TLRPC.TL_messageMediaGeo || media instanceof TLRPC.TL_messageMediaGeoLive || media instanceof TLRPC.TL_messageMediaVenue) {
            item.location = media.geo == null ? null : media;
        } else if (media instanceof TLRPC.TL_messageMediaPoll) {
            item.readPoll((TLRPC.TL_messageMediaPoll) media);
        } else if (media instanceof TLRPC.TL_messageMediaDice && item.text.isEmpty()) {
            final String emoticon = ((TLRPC.TL_messageMediaDice) media).emoticon;
            item.text = emoticon == null ? "" : emoticon;
        } else if (media instanceof TLRPC.TL_messageMediaPhoto && media.photo != null) {
            item.media = photo(media.photo, "photo_" + item.id + "@" + format.file(item.date) + ".jpg");
        } else if (media instanceof TLRPC.TL_messageMediaDocument && media.document != null) {
            item.media = document(media.document, item.id, format.file(item.date));
        }
        if (item.media != null) {
            item.media.parent = object;
            journal.mark(item.media);
        }
        return item;
    }

    private void readPoll(TLRPC.TL_messageMediaPoll media) {
        poll = media.poll;
        pollVoters = media.results == null ? 0 : media.results.total_voters;
        for (TLRPC.PollAnswer option : media.poll.answers) {
            final Answer answer = new Answer();
            answer.text = option.text == null ? "" : option.text.text;
            if (media.results != null) {
                for (TLRPC.PollAnswerVoters voters : media.results.results) {
                    if (Arrays.equals(voters.option, option.option)) {
                        answer.voters = voters.voters;
                        answer.chosen = voters.chosen;
                    }
                }
            }
            answers.add(answer);
        }
    }

    static Media photo(TLRPC.Photo photo, String target) {
        final TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(photo.sizes, 2560);
        if (size == null) {
            return null;
        }
        final Media media = new Media();
        media.kind = Kind.PHOTO;
        media.source = size;
        media.photo = photo;
        media.size = size.size;
        media.mime = "image/jpeg";
        media.width = size.w;
        media.height = size.h;
        media.target = target;
        return media;
    }

    static Media document(TLRPC.Document document, int id, String date) {
        final Media media = new Media();
        media.kind = Kind.of(document);
        media.source = document;
        media.size = document.size;
        media.fileName = FileLoader.getDocumentFileName(document);
        media.mime = document.mime_type;
        media.duration = (int) Math.round(MessageObject.getDocumentDuration(document));
        for (TLRPC.DocumentAttribute attribute : document.attributes) {
            if (attribute instanceof TLRPC.TL_documentAttributeVideo || attribute instanceof TLRPC.TL_documentAttributeImageSize) {
                media.width = attribute.w;
                media.height = attribute.h;
            } else if (attribute instanceof TLRPC.TL_documentAttributeSticker) {
                media.emoji = attribute.alt;
            }
        }
        final boolean named = !TextUtils.isEmpty(media.fileName);
        switch (media.kind) {
            case STICKER:
                media.target = "sticker_" + id + "." + extension(media, "webp");
                break;
            case VOICE:
                media.target = "audio_" + id + "@" + date + "." + extension(media, "ogg");
                break;
            case ROUND:
                media.target = "file_" + id + "@" + date + ".mp4";
                break;
            default:
                media.target = named ? id + "_" + Format.fileName(media.fileName) : "file_" + id + "@" + date + "." + extension(media, "bin");
        }
        return media;
    }

    private static String extension(Media media, String fallback) {
        if (media.mime != null) {
            switch (media.mime.toLowerCase()) {
                case "video/mp4":
                    return "mp4";
                case "video/webm":
                    return "webm";
                case "audio/ogg":
                    return "ogg";
                case "audio/mpeg":
                    return "mp3";
                case "audio/mp4":
                case "audio/x-m4a":
                    return "m4a";
                case "image/webp":
                    return "webp";
                case "image/jpeg":
                    return "jpg";
                case "image/png":
                    return "png";
                case "image/gif":
                    return "gif";
                case "application/x-tgsticker":
                    return "tgs";
            }
        }
        return fallback;
    }

    static String name(History history, long id) {
        final String name;
        if (id > 0) {
            final TLRPC.User user = history.user(id);
            name = user == null ? null : UserObject.getUserName(user);
        } else {
            final TLRPC.Chat chat = history.chat(-id);
            name = chat == null ? null : chat.title;
        }
        return name == null ? "" : name;
    }
}
