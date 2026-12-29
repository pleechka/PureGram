package org.puregram.tools;

import org.puregram.history.History;
import org.puregram.history.Kind;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

final class Statistics {

    int total;
    final int[] kinds = new int[Kind.values().length];
    final int[] hours = new int[24];
    final int[] weekdays = new int[7];
    final HashMap<Long, Integer> authors = new HashMap<>();
    final HashMap<Integer, Integer> days = new HashMap<>();
    long characters;
    long voiceSeconds;
    long roundSeconds;
    long bytes;
    long reactions;
    int forwarded;
    int first;

    private Statistics() {
    }

    static Statistics empty() {
        return new Statistics();
    }

    Statistics copy() {
        final Statistics result = new Statistics();
        result.total = total;
        System.arraycopy(kinds, 0, result.kinds, 0, kinds.length);
        System.arraycopy(hours, 0, result.hours, 0, hours.length);
        System.arraycopy(weekdays, 0, result.weekdays, 0, weekdays.length);
        result.authors.putAll(authors);
        result.days.putAll(days);
        result.characters = characters;
        result.voiceSeconds = voiceSeconds;
        result.roundSeconds = roundSeconds;
        result.bytes = bytes;
        result.reactions = reactions;
        result.forwarded = forwarded;
        result.first = first;
        return result;
    }

    void add(History history, TLRPC.Message message, TimeZone zone) {
        if (message instanceof TLRPC.TL_messageService || message.action != null && !(message.action instanceof TLRPC.TL_messageActionEmpty)) {
            return;
        }
        total++;
        final Kind kind = Kind.of(message);
        kinds[kind.ordinal()]++;
        authors.merge(history.sender(message), 1, Integer::sum);
        final long local = message.date + zone.getOffset(message.date * 1000L) / 1000;
        final int day = (int) Math.floor(local / 86400.0);
        days.merge(day, 1, Integer::sum);
        hours[(int) ((local - day * 86400L) / 3600)]++;
        weekdays[((day + 3) % 7 + 7) % 7]++;
        if (message.message != null) {
            characters += message.message.codePointCount(0, message.message.length());
        }
        forwarded += message.fwd_from != null ? 1 : 0;
        first = first == 0 ? message.date : Math.min(first, message.date);
        final TLRPC.MessageMedia media = MessageObject.getMedia(message);
        if (kind == Kind.PHOTO && media.photo != null) {
            final TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(media.photo.sizes, 2560);
            bytes += size == null ? 0 : size.size;
        } else if (media != null && media.document != null && kind != Kind.TEXT) {
            bytes += media.document.size;
            if (kind == Kind.VOICE) {
                voiceSeconds += Math.round(MessageObject.getDocumentDuration(media.document));
            } else if (kind == Kind.ROUND) {
                roundSeconds += Math.round(MessageObject.getDocumentDuration(media.document));
            }
        }
        if (message.reactions != null && !message.reactions.reactions_as_tags) {
            for (TLRPC.ReactionCount count : message.reactions.results) {
                reactions += count.count;
            }
        }
    }

    double average() {
        return days.isEmpty() ? 0 : total / (double) (Collections.max(days.keySet()) - Collections.min(days.keySet()) + 1);
    }

    int busiestDay() {
        int result = 0;
        int best = 0;
        for (Map.Entry<Integer, Integer> entry : days.entrySet()) {
            if (entry.getValue() > best || entry.getValue() == best && entry.getKey() < result) {
                best = entry.getValue();
                result = entry.getKey();
            }
        }
        return result;
    }

    static int top(int[] values) {
        int result = 0;
        for (int i = 1; i < values.length; i++) {
            result = values[i] > values[result] ? i : result;
        }
        return result;
    }

    int between(int from, int to) {
        int result = 0;
        for (int i = from; i < to; i++) {
            result += hours[i];
        }
        return result;
    }

    List<Map.Entry<Long, Integer>> topAuthors(int limit) {
        final ArrayList<Map.Entry<Long, Integer>> result = new ArrayList<>(authors.entrySet());
        Collections.sort(result, (a, b) -> a.getValue().equals(b.getValue()) ? Long.compare(a.getKey(), b.getKey()) : b.getValue() - a.getValue());
        return result.subList(0, Math.min(limit, result.size()));
    }

    ArrayList<Kind> sortedKinds() {
        final ArrayList<Kind> result = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            if (kinds[kind.ordinal()] > 0) {
                result.add(kind);
            }
        }
        Collections.sort(result, (a, b) -> kinds[b.ordinal()] - kinds[a.ordinal()]);
        return result;
    }
}
