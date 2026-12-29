package org.puregram.messages;

import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TextStages {

    static final class Rule {
        final String source;
        final String replacement;
        final boolean wholeWord;
        final boolean caseSensitive;

        Rule(String source, String replacement, boolean wholeWord, boolean caseSensitive) {
            this.source = source;
            this.replacement = replacement;
            this.wholeWord = wholeWord;
            this.caseSensitive = caseSensitive;
        }
    }

    private static final class Edit {
        final int start;
        final int end;
        final String text;
        int newStart;

        Edit(int start, int end, String text) {
            this.start = start;
            this.end = end;
            this.text = text;
        }
    }

    private static final Pattern[] PROTECTED = {
        Pattern.compile("(?iu)\\b(?:https?://|tg://|www\\.)[^\\s]+"),
        Pattern.compile("(?iu)(?<![\\p{L}\\p{N}_@])(?:[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]{0,61}[\\p{L}\\p{N}])?\\.)+(?:[a-z]{2,24}|рф|бел|укр|срб|мкд|қаз)\\b(?:[/?#][^\\s]*)?"),
        Pattern.compile("[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}-]+(?:\\.[\\p{L}\\p{N}-]+)+"),
        Pattern.compile("(?<![\\p{L}\\p{N}_@])@[A-Za-z0-9_]{3,32}"),
        Pattern.compile("(?<![\\p{L}\\p{N}_/])/[A-Za-z0-9_]{1,64}(?:@[A-Za-z0-9_]{3,32})?"),
        Pattern.compile("(?<![\\p{L}\\p{N}_#])#[\\p{L}\\p{N}_]+"),
        Pattern.compile("(?<![\\p{L}\\p{N}_$])\\$[A-Z]{1,8}\\b")
    };

    String text;
    final ArrayList<TLRPC.MessageEntity> entities;

    TextStages(String text, List<TLRPC.MessageEntity> entities) {
        this.text = text;
        this.entities = entities == null ? new ArrayList<>() : new ArrayList<>(entities);
    }

    private static boolean excludesOverlay(TLRPC.MessageEntity entity) {
        return entity instanceof TLRPC.TL_messageEntityUrl || entity instanceof TLRPC.TL_messageEntityTextUrl || entity instanceof TLRPC.TL_messageEntityMention
            || entity instanceof TLRPC.TL_messageEntityMentionName || entity instanceof TLRPC.TL_inputMessageEntityMentionName || entity instanceof TLRPC.TL_messageEntityBotCommand
            || entity instanceof TLRPC.TL_messageEntityHashtag || entity instanceof TLRPC.TL_messageEntityCashtag || entity instanceof TLRPC.TL_messageEntityCode
            || entity instanceof TLRPC.TL_messageEntityPre || entity instanceof TLRPC.TL_messageEntityEmail || entity instanceof TLRPC.TL_messageEntityPhone
            || entity instanceof TLRPC.TL_messageEntityBankCard;
    }

    private static void mark(boolean[] map, int start, int end) {
        for (int i = Math.max(0, start); i < Math.min(map.length, end); i++) {
            map[i] = true;
        }
    }

    private boolean[] protectedMap() {
        final boolean[] map = new boolean[text.length()];
        for (TLRPC.MessageEntity entity : entities) {
            if (excludesOverlay(entity) || entity instanceof TLRPC.TL_messageEntityCustomEmoji) {
                mark(map, entity.offset, entity.offset + entity.length);
            }
        }
        for (Pattern pattern : PROTECTED) {
            final Matcher matcher = pattern.matcher(text);
            while (matcher.find()) {
                mark(map, matcher.start(), matcher.end());
            }
        }
        return map;
    }

    private static boolean isWord(char value) {
        return Character.isLetterOrDigit(value) || value == '_';
    }

    void replaceWords(List<Rule> rules) {
        final boolean[] map = protectedMap();
        final ArrayList<Edit> found = new ArrayList<>();
        for (Rule rule : rules) {
            final String source = rule.source.trim();
            if (source.isEmpty()) {
                continue;
            }
            int from = 0;
            while (from + source.length() <= text.length()) {
                if (!text.regionMatches(!rule.caseSensitive, from, source, 0, source.length())) {
                    from++;
                    continue;
                }
                final int start = from;
                final int end = from + source.length();
                from = end;
                if (rule.wholeWord && (start > 0 && isWord(text.charAt(start - 1)) || end < text.length() && isWord(text.charAt(end)))) {
                    continue;
                }
                boolean covered = false;
                for (int i = start; i < end; i++) {
                    covered |= map[i];
                }
                if (!covered) {
                    found.add(new Edit(start, end, rule.caseSensitive ? rule.replacement : adaptCase(text.substring(start, end), rule.replacement)));
                }
            }
        }
        Collections.sort(found, (a, b) -> a.start != b.start ? Integer.compare(a.start, b.start) : Integer.compare(b.end, a.end));
        apply(found);
    }

    private static String adaptCase(String matched, String replacement) {
        int letters = 0;
        int upper = 0;
        boolean firstUpper = false;
        for (int i = 0; i < matched.length(); i++) {
            final char value = matched.charAt(i);
            if (Character.isLetter(value)) {
                if (letters++ == 0) {
                    firstUpper = Character.isUpperCase(value);
                }
                if (Character.isUpperCase(value)) {
                    upper++;
                }
            }
        }
        if (letters > 1 && letters == upper) {
            return replacement.toUpperCase(Locale.getDefault());
        }
        if (firstUpper && !replacement.isEmpty()) {
            return replacement.substring(0, 1).toUpperCase(Locale.getDefault()) + replacement.substring(1);
        }
        return replacement;
    }

    void lowerCaps() {
        final boolean[] map = protectedMap();
        int letters = 0;
        int upper = 0;
        int lower = 0;
        for (int i = 0; i < text.length(); i++) {
            final char value = text.charAt(i);
            if (!map[i] && Character.isLetter(value)) {
                letters++;
                if (Character.isUpperCase(value)) {
                    upper++;
                } else if (Character.isLowerCase(value)) {
                    lower++;
                }
            }
        }
        if (letters < 4 || lower != 0 && (double) upper / letters < 0.8) {
            return;
        }
        final StringBuilder result = new StringBuilder(text);
        boolean sentenceStart = true;
        for (int i = 0; i < text.length(); i++) {
            final char value = text.charAt(i);
            if (Character.isLetter(value)) {
                if (!map[i]) {
                    result.setCharAt(i, sentenceStart ? Character.toUpperCase(value) : Character.toLowerCase(value));
                }
                sentenceStart = false;
            } else if (value == '.' || value == '!' || value == '?' || value == '…' || value == '\n') {
                sentenceStart = true;
            } else if (Character.isDigit(value) || map[i]) {
                sentenceStart = false;
            }
        }
        text = result.toString();
    }

    void linkTo(TLRPC.InputUser user) {
        final boolean[] map = new boolean[text.length()];
        for (TLRPC.MessageEntity entity : entities) {
            if (excludesOverlay(entity)) {
                mark(map, entity.offset, entity.offset + entity.length);
            }
        }
        int i = 0;
        while (i < map.length) {
            if (map[i]) {
                i++;
                continue;
            }
            int start = i;
            while (i < map.length && !map[i]) {
                i++;
            }
            int end = i;
            while (start < end && Character.isWhitespace(text.charAt(start))) {
                start++;
            }
            while (end > start && Character.isWhitespace(text.charAt(end - 1))) {
                end--;
            }
            if (end > start) {
                final TLRPC.TL_inputMessageEntityMentionName entity = new TLRPC.TL_inputMessageEntityMentionName();
                entity.offset = start;
                entity.length = end - start;
                entity.user_id = user;
                entities.add(entity);
            }
        }
    }

    private void apply(List<Edit> edits) {
        final ArrayList<Edit> accepted = new ArrayList<>();
        final StringBuilder result = new StringBuilder();
        int cursor = 0;
        for (Edit edit : edits) {
            if (edit.start < cursor) {
                continue;
            }
            result.append(text, cursor, edit.start);
            edit.newStart = result.length();
            result.append(edit.text);
            accepted.add(edit);
            cursor = edit.end;
        }
        if (accepted.isEmpty()) {
            return;
        }
        result.append(text, cursor, text.length());
        for (int i = entities.size() - 1; i >= 0; i--) {
            final TLRPC.MessageEntity entity = entities.get(i);
            final int start = map(accepted, entity.offset, true);
            final int end = map(accepted, entity.offset + entity.length, false);
            if (end > start) {
                if (start != entity.offset || end - start != entity.length) {
                    entities.set(i, moved(entity, start, end - start));
                }
            } else {
                entities.remove(i);
            }
        }
        text = result.toString();
    }

    private static TLRPC.MessageEntity moved(TLRPC.MessageEntity entity, int offset, int length) {
        entity.offset = offset;
        entity.length = length;
        return entity;
    }

    private static int map(List<Edit> edits, int position, boolean isStart) {
        int delta = 0;
        for (Edit edit : edits) {
            if (edit.end <= position) {
                delta += edit.text.length() - (edit.end - edit.start);
            } else if (edit.start < position) {
                return isStart ? edit.newStart : edit.newStart + edit.text.length();
            } else {
                break;
            }
        }
        return position + delta;
    }
}
