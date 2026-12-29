package org.puregram.export;

import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.history.Kind;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessagesController;

final class Json {

    static final String NOT_INCLUDED = "(File not included. Change data exporting settings to download.)";
    private static final String TOO_LARGE = "(File exceeds maximum size. Change data exporting settings to download.)";
    private static final String UNAVAILABLE = "(File unavailable, please try again later)";

    private Json() {
    }

    static JSONObject dated(String name, int date, Format format) throws JSONException {
        return new JSONObject().put(name, format.iso(date)).put(name + "_unixtime", String.valueOf(date));
    }

    static String header(Journal.Chat chat) {
        return "{\"name\":" + JSONObject.quote(chat.name) + ",\"type\":" + JSONObject.quote(chat.type) + ",\"id\":" + bare(chat.id) + ",\"messages\":[";
    }

    static long bare(long dialogId) {
        return Math.abs(dialogId);
    }

    private static String author(int account, long id) {
        return id > 0 ? "user" + id : ChatObject.isChannel(-id, account) ? "channel" + -id : "chat" + -id;
    }

    static JSONObject message(int account, Item item, String directory, Format format) throws JSONException {
        final JSONObject result = new JSONObject();
        result.put("id", item.id);
        result.put("type", item.service ? "service" : "message");
        result.put("date", format.iso(item.date)).put("date_unixtime", String.valueOf(item.date));
        if (item.edited != 0) {
            result.put("edited", format.iso(item.edited)).put("edited_unixtime", String.valueOf(item.edited));
        }
        if (item.service) {
            result.put("actor", item.authorName).put("actor_id", author(account, item.author)).put("action", "other");
            Markup.json(result, item.text, item.entities);
            return result;
        }
        result.put("from", item.authorName).put("from_id", author(account, item.author));
        result.putOpt("forwarded_from", item.forwardedFrom);
        if (item.replyTo != 0) {
            result.put("reply_to_message_id", item.replyTo);
        }
        if (item.media != null) {
            media(result, item.media, directory);
        }
        if (item.contact != null) {
            result.put("contact_information", new JSONObject().put("first_name", text(item.contact.first_name)).put("last_name", text(item.contact.last_name)).put("phone_number", text(item.contact.phone_number)));
        }
        if (item.location != null) {
            result.put("location_information", new JSONObject().put("latitude", item.location.geo.lat).put("longitude", item.location.geo._long));
            if (!TextUtils.isEmpty(item.location.title)) {
                result.put("place_name", item.location.title);
            }
        }
        if (item.poll != null) {
            final JSONArray answers = new JSONArray();
            for (Item.Answer answer : item.answers) {
                answers.put(new JSONObject().put("text", answer.text).put("voters", answer.voters).put("chosen", answer.chosen));
            }
            result.put("poll", new JSONObject().put("question", item.poll.question == null ? "" : item.poll.question.text).put("closed", item.poll.closed).put("total_voters", item.pollVoters).put("answers", answers));
        }
        Markup.json(result, item.text, item.entities);
        return result;
    }

    private static void media(JSONObject result, Item.Media media, String directory) throws JSONException {
        final String path;
        switch (media.state) {
            case Item.SAVED:
                path = directory.isEmpty() ? media.path : directory + "/" + media.path;
                break;
            case Item.NOT_INCLUDED:
                path = NOT_INCLUDED;
                break;
            case Item.TOO_LARGE:
                path = TOO_LARGE;
                break;
            default:
                path = UNAVAILABLE;
        }
        if (media.kind == Kind.PHOTO) {
            result.put("photo", path).put("photo_file_size", media.size);
        } else {
            result.put("file", path);
            if (!TextUtils.isEmpty(media.fileName)) {
                result.put("file_name", media.fileName);
            }
            result.put("file_size", media.size);
            result.putOpt("media_type", type(media.kind));
            result.putOpt("sticker_emoji", media.emoji);
            result.putOpt("mime_type", media.mime);
            if (media.duration > 0) {
                result.put("duration_seconds", media.duration);
            }
        }
        if (media.width > 0 && media.height > 0) {
            result.put("width", media.width).put("height", media.height);
        }
    }

    private static String type(Kind kind) {
        switch (kind) {
            case VIDEO:
                return "video_file";
            case GIF:
                return "animation";
            case ROUND:
                return "video_message";
            case VOICE:
                return "voice_message";
            case MUSIC:
                return "audio_file";
            case STICKER:
                return "sticker";
            default:
                return null;
        }
    }

    static String text(String value) {
        return value == null ? "" : value;
    }
}
