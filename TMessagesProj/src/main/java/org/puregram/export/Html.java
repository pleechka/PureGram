package org.puregram.export;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.text.TextUtils;

import org.puregram.history.Kind;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class Html {

    static final int PAGE = 1000;

    static final class Entry {
        final String title;
        final ArrayList<String[]> lines = new ArrayList<>();
        String href;
        String subtitle;

        Entry(String title) {
            this.title = title;
        }

        Entry line(String label, String value) {
            lines.add(new String[]{label, value});
            return this;
        }

        Entry link(String href, String subtitle) {
            this.href = href;
            this.subtitle = subtitle;
            return this;
        }
    }

    private Html() {
    }

    static String page(int number) {
        return number <= 1 ? "messages.html" : "messages" + number + ".html";
    }

    private static String document(String title, String body, String root) {
        return "<!DOCTYPE html>\n<html>\n<head>\n<meta charset=\"utf-8\"/>\n<title>" + Markup.escape(title)
            + "</title>\n<meta content=\"width=device-width, initial-scale=1.0\" name=\"viewport\"/>\n<link href=\"" + root
            + "css/style.css\" rel=\"stylesheet\"/>\n</head>\n<body>\n<div class=\"page_wrap\">\n<div class=\"page_header\"><div class=\"content\"><div class=\"text bold\">" + Markup.escape(title)
            + "</div></div></div>\n<div class=\"page_body\">\n" + body + "\n</div>\n</div>\n</body>\n</html>\n";
    }

    static String messages(String title, List<Item> items, Item previous, int number, boolean hasNext, String root, Format format) {
        final StringBuilder body = new StringBuilder("<div class=\"history\">\n");
        if (number > 1) {
            body.append("<a class=\"pagination block_link\" href=\"").append(page(number - 1)).append("\">").append(Markup.escape(get("chatExport.output.previous"))).append("</a>\n");
        }
        Item last = previous;
        for (Item item : items) {
            final String day = format.day(item.date);
            if (last == null || !day.equals(format.day(last.date))) {
                body.append("<div class=\"message service\"><div class=\"body details\">").append(Markup.escape(day)).append("</div></div>\n");
                last = null;
            }
            message(body, item, last, format);
            last = item;
        }
        if (hasNext) {
            body.append("<a class=\"pagination block_link\" href=\"").append(page(number + 1)).append("\">").append(Markup.escape(get("chatExport.output.next"))).append("</a>\n");
        }
        return document(title, body.append("</div>").toString(), root);
    }

    private static void message(StringBuilder html, Item item, Item previous, Format format) {
        if (item.service) {
            html.append("<div class=\"message service\" id=\"message").append(item.id).append("\"><div class=\"body details\">").append(Markup.lines(item.text)).append("</div></div>\n");
            return;
        }
        final boolean joined = previous != null && !previous.service && previous.author == item.author && item.forwardedFrom == null && item.date - previous.date < 900;
        html.append("<div class=\"message default clearfix").append(joined ? " joined" : "").append("\" id=\"message").append(item.id).append("\">\n");
        if (!joined) {
            html.append("<div class=\"pull_left userpic_wrap\"><div class=\"userpic userpic").append(Math.abs(item.author) % 7 + 1).append("\"><div class=\"initials\">").append(Markup.escape(initials(item.authorName))).append("</div></div></div>\n");
        }
        String date = format.full(item.date);
        if (item.edited != 0) {
            date += "\n" + get("chatExport.output.edited", "date", format.full(item.edited));
        }
        html.append("<div class=\"body\">\n<div class=\"pull_right date details\" title=\"").append(Markup.escape(date)).append("\">").append(format.time(item.date)).append("</div>\n");
        if (!joined) {
            html.append("<div class=\"from_name\">").append(Markup.escape(item.authorName)).append("</div>\n");
        }
        if (item.forwardedFrom != null) {
            html.append("<div class=\"forwarded details\">").append(Markup.escape(get("chatExport.output.forwarded", "name", item.forwardedFrom))).append("</div>\n");
        }
        if (item.replyTo != 0) {
            html.append("<div class=\"reply_to details\">").append(Markup.escape(get("chatExport.output.inReplyTo"))).append(" <a href=\"#message").append(item.replyTo).append("\">").append(Markup.escape(get("chatExport.output.thisMessage"))).append("</a></div>\n");
        }
        if (item.media != null) {
            html.append("<div class=\"media_wrap clearfix\">");
            media(html, item.media);
            html.append("</div>\n");
        }
        if (item.contact != null) {
            final String name = ((item.contact.first_name == null ? "" : item.contact.first_name) + " " + (item.contact.last_name == null ? "" : item.contact.last_name)).trim();
            card(html, "media_contact", name.isEmpty() ? get("chatExport.output.contact") : name, item.contact.phone_number, null, null);
        }
        if (item.location != null) {
            final String point = String.format(Locale.US, "%.6f,%.6f", item.location.geo.lat, item.location.geo._long);
            card(html, "media_location", TextUtils.isEmpty(item.location.title) ? get("chatExport.output.location") : item.location.title, point.replace(",", ", "), null, "https://www.openstreetmap.org/?mlat=" + point.replace(",", "&mlon=") + "#map=16/" + point.replace(',', '/'));
        }
        if (item.poll != null) {
            html.append("<div class=\"media_poll\"><div class=\"question bold\">").append(Markup.escape(item.poll.question == null ? "" : item.poll.question.text)).append("</div>");
            if (item.poll.closed) {
                html.append("<div class=\"details\">").append(Markup.escape(get("chatExport.output.pollClosed"))).append("</div>");
            }
            for (Item.Answer answer : item.answers) {
                html.append("<div class=\"answer\">").append(answer.chosen ? "✓ " : "").append(Markup.escape(answer.text)).append(" <span class=\"details\">").append(Markup.escape(plural("chatExport.output.votes", answer.voters))).append("</span></div>");
            }
            html.append("<div class=\"total details\">").append(Markup.escape(plural("chatExport.output.votes", item.pollVoters))).append("</div></div>\n");
        }
        if (!item.text.isEmpty()) {
            html.append("<div class=\"text\">").append(Markup.html(item.text, item.entities)).append("</div>\n");
        }
        html.append("</div>\n</div>\n");
    }

    private static String initials(String name) {
        final StringBuilder result = new StringBuilder();
        for (String word : name.trim().split("\\s+")) {
            if (!word.isEmpty() && result.codePointCount(0, result.length()) < 2) {
                result.appendCodePoint(word.codePointAt(0));
            }
        }
        return result.toString().toUpperCase();
    }

    private static void card(StringBuilder html, String style, String title, String description, String status, String link) {
        html.append(link == null ? "<div class=\"media clearfix pull_left " + style + "\">" : "<a class=\"media clearfix pull_left block_link " + style + "\" href=\"" + Markup.escape(link) + "\">");
        html.append("<div class=\"fill pull_left\"></div><div class=\"body\"><div class=\"title bold\">").append(Markup.escape(title)).append("</div>");
        if (!TextUtils.isEmpty(description)) {
            html.append("<div class=\"description\">").append(Markup.escape(description)).append("</div>");
        }
        if (!TextUtils.isEmpty(status)) {
            html.append("<div class=\"status details\">").append(Markup.escape(status)).append("</div>");
        }
        html.append("</div>").append(link == null ? "</div>\n" : "</a>\n");
    }

    private static void media(StringBuilder html, Item.Media media) {
        final String path = media.path == null ? null : Markup.escape(url(media.path));
        if (path != null && media.kind == Kind.PHOTO) {
            final double scale = Math.min(1, 260.0 / Math.max(1, Math.max(media.width, media.height)));
            html.append("<a class=\"photo_wrap clearfix pull_left\" href=\"").append(path).append("\"><img class=\"photo\" src=\"").append(path)
                .append("\" style=\"width: ").append((int) (media.width * scale)).append("px; height: ").append((int) (media.height * scale)).append("px\"/></a>\n");
            return;
        }
        if (path != null && media.kind == Kind.STICKER && media.target.endsWith(".webp")) {
            html.append("<a class=\"sticker_wrap clearfix pull_left\" href=\"").append(path).append("\"><img class=\"sticker\" src=\"").append(path).append("\" style=\"width: 128px; height: 128px\"/></a>\n");
            return;
        }
        String status = media.duration > 0 ? Format.duration(media.duration) : "";
        if (media.size > 0) {
            status += (status.isEmpty() ? "" : ", ") + AndroidUtilities.formatFileSize(media.size);
        }
        final String problem;
        switch (media.state) {
            case Item.SAVED:
                problem = null;
                break;
            case Item.NOT_INCLUDED:
                problem = get("chatExport.output.notIncluded");
                break;
            case Item.TOO_LARGE:
                problem = get("chatExport.output.tooLarge");
                break;
            default:
                problem = get("chatExport.output.unavailable");
        }
        card(html, style(media.kind), title(media), problem, status, media.path == null ? null : url(media.path));
    }

    static String url(String path) {
        return android.net.Uri.encode(path, "/@");
    }

    private static String title(Item.Media media) {
        switch (media.kind) {
            case PHOTO:
                return get("chatExport.output.photo");
            case VIDEO:
                return get("chatExport.output.video");
            case GIF:
                return get("chatExport.output.gif");
            case ROUND:
                return get("chatExport.output.videoMessage");
            case VOICE:
                return get("chatExport.output.voiceMessage");
            case STICKER:
                return get("chatExport.output.sticker") + (TextUtils.isEmpty(media.emoji) ? "" : " " + media.emoji);
            default:
                return TextUtils.isEmpty(media.fileName) ? get("chatExport.output.file") : media.fileName;
        }
    }

    private static String style(Kind kind) {
        switch (kind) {
            case PHOTO:
            case STICKER:
                return "media_photo";
            case VIDEO:
            case GIF:
            case ROUND:
                return "media_video";
            case VOICE:
                return "media_voice_message";
            case MUSIC:
                return "media_audio_file";
            default:
                return "media_file";
        }
    }

    static String list(String title, List<String[]> header, List<Entry> entries, String root) {
        final StringBuilder body = new StringBuilder();
        if (header != null) {
            body.append("<div class=\"personal_info\">");
            for (String[] line : header) {
                if (!TextUtils.isEmpty(line[1])) {
                    body.append("<div class=\"details_entry\"><span class=\"details\">").append(Markup.escape(line[0])).append(":</span> ").append(Markup.escape(line[1])).append("</div>");
                }
            }
            body.append("</div>\n");
        }
        body.append("<div class=\"page_list\">\n");
        if (entries.isEmpty()) {
            body.append("<div class=\"entry details\">").append(Markup.escape(get("chatExport.output.empty"))).append("</div>\n");
        }
        for (Entry entry : entries) {
            body.append(entry.href == null ? "<div class=\"entry\">" : "<a class=\"entry block_link\" href=\"" + Markup.escape(url(entry.href)) + "\">");
            body.append("<div class=\"name bold\">").append(Markup.escape(entry.title)).append("</div>");
            if (!TextUtils.isEmpty(entry.subtitle)) {
                body.append("<div class=\"details\">").append(Markup.escape(entry.subtitle)).append("</div>");
            }
            for (String[] line : entry.lines) {
                if (!TextUtils.isEmpty(line[1])) {
                    body.append("<div class=\"details_entry details\">").append(Markup.escape(line[0])).append(": ").append(Markup.escape(line[1])).append("</div>");
                }
            }
            body.append(entry.href == null ? "</div>\n" : "</a>\n");
        }
        return document(title, body.append("</div>").toString(), root);
    }
}
