package org.puregram.export;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

final class Markup {

    private static final class Piece {
        String text;
        final ArrayList<TLRPC.MessageEntity> entities = new ArrayList<>();
    }

    private Markup() {
    }

    private static ArrayList<Piece> pieces(String text, List<TLRPC.MessageEntity> entities) {
        final ArrayList<Piece> result = new ArrayList<>();
        if (text.isEmpty()) {
            return result;
        }
        final TreeSet<Integer> bounds = new TreeSet<>();
        bounds.add(0);
        bounds.add(text.length());
        for (TLRPC.MessageEntity entity : entities) {
            bounds.add(Math.max(0, Math.min(text.length(), entity.offset)));
            bounds.add(Math.max(0, Math.min(text.length(), entity.offset + entity.length)));
        }
        int from = -1;
        for (int to : bounds) {
            if (from >= 0) {
                final Piece piece = new Piece();
                piece.text = text.substring(from, to);
                for (TLRPC.MessageEntity entity : entities) {
                    if (entity.offset <= from && entity.offset + entity.length >= to) {
                        piece.entities.add(entity);
                    }
                }
                result.add(piece);
            }
            from = to;
        }
        return result;
    }

    static String escape(String text) {
        final StringBuilder result = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            final char symbol = text.charAt(i);
            switch (symbol) {
                case '&':
                    result.append("&amp;");
                    break;
                case '<':
                    result.append("&lt;");
                    break;
                case '>':
                    result.append("&gt;");
                    break;
                case '"':
                    result.append("&quot;");
                    break;
                case '\'':
                    result.append("&#39;");
                    break;
                default:
                    result.append(symbol);
            }
        }
        return result.toString();
    }

    static String lines(String text) {
        return escape(text).replace("\n", "<br>");
    }

    static String html(String text, List<TLRPC.MessageEntity> entities) {
        final StringBuilder result = new StringBuilder();
        for (Piece piece : pieces(text, entities)) {
            String close = "";
            for (TLRPC.MessageEntity entity : piece.entities) {
                final String[] tags = tags(entity, piece.text);
                result.append(tags[0]);
                close = tags[1] + close;
            }
            result.append(lines(piece.text)).append(close);
        }
        return result.toString();
    }

    private static String[] tag(String name) {
        return new String[]{"<" + name + ">", "</" + name + ">"};
    }

    private static String[] link(String url) {
        return url == null ? new String[]{"", ""} : new String[]{"<a href=\"" + escape(url) + "\">", "</a>"};
    }

    private static String[] tags(TLRPC.MessageEntity entity, String text) {
        switch (type(entity)) {
            case "bold":
                return tag("strong");
            case "italic":
                return tag("em");
            case "underline":
                return tag("u");
            case "strikethrough":
                return tag("s");
            case "code":
                return tag("code");
            case "pre":
                return tag("pre");
            case "blockquote":
                return tag("blockquote");
            case "spoiler":
                return new String[]{"<span class=\"spoiler\">", "</span>"};
            case "link":
                return link(safe(text));
            case "text_link":
                return link(safe(entity.url == null ? "" : entity.url));
            case "email":
                return link("mailto:" + text);
            case "phone":
                return link("tel:" + text);
            case "mention":
                return link("https://t.me/" + Uri.encode(text.startsWith("@") ? text.substring(1) : text));
            default:
                return new String[]{"<span class=\"entity\">", "</span>"};
        }
    }

    private static String safe(String url) {
        final String text = url.trim();
        final int colon = text.indexOf(':');
        final int slash = text.indexOf('/');
        if (colon < 0 || slash >= 0 && slash < colon || colon + 1 < text.length() && Character.isDigit(text.charAt(colon + 1))) {
            return text.isEmpty() ? null : "https://" + text;
        }
        switch (text.substring(0, colon).toLowerCase(Locale.US)) {
            case "http":
            case "https":
            case "tg":
            case "mailto":
            case "tel":
                return text;
            default:
                return null;
        }
    }

    private static String type(TLRPC.MessageEntity entity) {
        if (entity instanceof TLRPC.TL_messageEntityBold) {
            return "bold";
        } else if (entity instanceof TLRPC.TL_messageEntityItalic) {
            return "italic";
        } else if (entity instanceof TLRPC.TL_messageEntityUnderline) {
            return "underline";
        } else if (entity instanceof TLRPC.TL_messageEntityStrike) {
            return "strikethrough";
        } else if (entity instanceof TLRPC.TL_messageEntityCode) {
            return "code";
        } else if (entity instanceof TLRPC.TL_messageEntityPre) {
            return "pre";
        } else if (entity instanceof TLRPC.TL_messageEntityBlockquote) {
            return "blockquote";
        } else if (entity instanceof TLRPC.TL_messageEntitySpoiler) {
            return "spoiler";
        } else if (entity instanceof TLRPC.TL_messageEntityTextUrl) {
            return "text_link";
        } else if (entity instanceof TLRPC.TL_messageEntityUrl) {
            return "link";
        } else if (entity instanceof TLRPC.TL_messageEntityEmail) {
            return "email";
        } else if (entity instanceof TLRPC.TL_messageEntityPhone) {
            return "phone";
        } else if (entity instanceof TLRPC.TL_messageEntityMention) {
            return "mention";
        } else if (entity instanceof TLRPC.TL_messageEntityMentionName) {
            return "mention_name";
        } else if (entity instanceof TLRPC.TL_messageEntityHashtag) {
            return "hashtag";
        } else if (entity instanceof TLRPC.TL_messageEntityCashtag) {
            return "cashtag";
        } else if (entity instanceof TLRPC.TL_messageEntityBotCommand) {
            return "bot_command";
        } else if (entity instanceof TLRPC.TL_messageEntityBankCard) {
            return "bank_card";
        } else if (entity instanceof TLRPC.TL_messageEntityCustomEmoji) {
            return "custom_emoji";
        }
        return "unknown";
    }

    static void json(JSONObject target, String text, List<TLRPC.MessageEntity> entities) throws JSONException {
        final JSONArray parts = new JSONArray();
        final JSONArray all = new JSONArray();
        boolean plain = true;
        for (Piece piece : pieces(text, entities)) {
            final JSONObject object = new JSONObject();
            if (piece.entities.isEmpty()) {
                object.put("type", "plain").put("text", piece.text);
                parts.put(piece.text);
            } else {
                plain = false;
                final TLRPC.MessageEntity entity = piece.entities.get(0);
                final String type = type(entity);
                object.put("type", type).put("text", piece.text);
                switch (type) {
                    case "text_link":
                        object.put("href", entity.url);
                        break;
                    case "mention_name":
                        object.put("user_id", ((TLRPC.TL_messageEntityMentionName) entity).user_id);
                        break;
                    case "custom_emoji":
                        object.put("document_id", String.valueOf(((TLRPC.TL_messageEntityCustomEmoji) entity).document_id));
                        break;
                    case "pre":
                        object.put("language", entity.language == null ? "" : entity.language);
                        break;
                    case "blockquote":
                        object.put("collapsed", entity.collapsed);
                        break;
                }
                parts.put(object);
            }
            all.put(object);
        }
        target.put("text", plain ? text : parts);
        target.put("text_entities", all);
    }
}
