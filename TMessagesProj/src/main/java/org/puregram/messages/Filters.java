package org.puregram.messages;

import org.json.JSONArray;
import org.puregram.ghost.BlockedAuthors;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public final class Filters {

    private static final class Matcher {
        final ArrayList<String> words = new ArrayList<>();
        final ArrayList<Pattern> patterns = new ArrayList<>();
        final android.util.LruCache<String, Boolean> answers = new android.util.LruCache<>(3000);
        final Set<String> albums = Collections.synchronizedSet(new HashSet<>());

        Matcher(List<String> lines) {
            for (String line : lines) {
                final Pattern pattern = pattern(line);
                if (pattern != null) {
                    patterns.add(pattern);
                } else if (!isPattern(line)) {
                    words.add(fold(line.trim()));
                }
            }
        }

        boolean matches(String text) {
            if (text == null || text.isEmpty() || words.isEmpty() && patterns.isEmpty()) {
                return false;
            }
            final Boolean known = answers.get(text);
            if (known != null) {
                return known;
            }
            boolean result = false;
            if (!words.isEmpty()) {
                final String folded = fold(text);
                for (String word : words) {
                    if (folded.contains(word)) {
                        result = true;
                        break;
                    }
                }
            }
            for (int i = 0; i < patterns.size() && !result; i++) {
                result = patterns.get(i).matcher(text).find();
            }
            answers.put(text, result);
            return result;
        }
    }

    private static String source;
    private static Matcher matcher;

    private Filters() {
    }

    static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.getDefault());
    }

    static boolean isPattern(String line) {
        final String value = line.trim();
        return value.length() > 2 && value.startsWith("/") && value.endsWith("/");
    }

    static Pattern pattern(String line) {
        if (!isPattern(line)) {
            return null;
        }
        final String value = line.trim();
        try {
            return Pattern.compile(value.substring(1, value.length() - 1), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.MULTILINE);
        } catch (PatternSyntaxException e) {
            return null;
        }
    }

    static ArrayList<String> lines() {
        final ArrayList<String> result = new ArrayList<>();
        final JSONArray array = MessagesSettings.keywords.array(0);
        for (int i = 0; i < array.length(); i++) {
            final String line = array.optString(i).trim();
            if (!line.isEmpty()) {
                result.add(line);
            }
        }
        return result;
    }

    static void setLines(List<String> lines) {
        MessagesSettings.keywords.put(0, new JSONArray(lines));
    }

    private static synchronized Matcher matcher() {
        final String current = MessagesSettings.keywords.get();
        if (!current.equals(source)) {
            source = current;
            matcher = new Matcher(lines());
        }
        return matcher;
    }

    private static boolean matches(MessageObject message) {
        final Matcher current = matcher();
        final boolean result = current.matches(message.messageOwner.message);
        if (message.messageOwner.grouped_id == 0) {
            return result;
        }
        final String album = message.getDialogId() + "_" + message.messageOwner.grouped_id;
        if (result) {
            current.albums.add(album);
            return true;
        }
        return current.albums.contains(album);
    }

    private static boolean applies(MessageObject message) {
        return MessagesSettings.keywordFilter.get() && message != null && message.messageOwner != null && !message.messageOwner.out && message.messageOwner.action == null && !message.isSponsored();
    }

    public static boolean dims(MessageObject message) {
        return applies(message) && matches(message);
    }

    public static boolean hides(MessageObject message) {
        return BlockedAuthors.hides(message) || hidesByFilter(message);
    }

    private static boolean hidesByFilter(MessageObject message) {
        if (!applies(message) || !DialogObject.isChatDialog(message.getDialogId())) {
            return false;
        }
        final long author = MessageObject.getPeerId(message.messageOwner.from_id);
        if (author != 0 && author != message.getDialogId() && MessagesSettings.hiddenAuthors.contains(message.currentAccount, author)) {
            return true;
        }
        return MessagesSettings.keywordHide.get() && matches(message);
    }
}
