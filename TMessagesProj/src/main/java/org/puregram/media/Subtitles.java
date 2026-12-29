package org.puregram.media;

import org.puregram.messages.Translation;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LanguageDetector;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Stories.recorder.StoryCaptions;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Subtitles {

    private static final int AHEAD = 3;
    private static final int PARALLEL = 4;

    private static final LinkedHashMap<String, String> ready = new LinkedHashMap<String, String>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 600;
        }
    };
    private static final HashSet<String> pending = new HashSet<>();

    private Subtitles() {
    }

    private static String language() {
        final String language = MediaSettings.subtitlesLanguage.get();
        return language.isEmpty() ? LocaleController.getInstance().getCurrentLocale().getLanguage() : language;
    }

    public static CharSequence text(List<StoryCaptions.Segment> segments, StoryCaptions.Segment now) {
        if (now == null || now.text == null || !MediaSettings.translateSubtitles.get()) {
            return now == null ? null : now.text;
        }
        final String language = language();
        final int index = segments == null ? -1 : segments.indexOf(now);
        if (index >= 0) {
            for (int i = index; i < Math.min(segments.size(), index + AHEAD); i++) {
                request(segments.get(i).text, language);
            }
        } else {
            request(now.text, language);
        }
        final String translated = ready.get(language + now.text);
        return translated == null ? now.text : translated;
    }

    private static void request(CharSequence source, String language) {
        if (source == null || source.length() == 0) {
            return;
        }
        final String text = source.toString();
        final String key = language + text;
        if (ready.containsKey(key) || pending.size() >= PARALLEL || !pending.add(key)) {
            return;
        }
        LanguageDetector.detectLanguage(text, detected -> AndroidUtilities.runOnUIThread(() -> {
            if (language.equals(detected)) {
                finish(key, text);
            } else {
                translate(key, text, language);
            }
        }), error -> AndroidUtilities.runOnUIThread(() -> translate(key, text, language)));
    }

    private static void translate(String key, String text, String language) {
        final TLRPC.TL_textWithEntities source = new TLRPC.TL_textWithEntities();
        source.text = text;
        Translation.translate(UserConfig.selectedAccount, source, language, result -> AndroidUtilities.runOnUIThread(() -> finish(key, result == null || result.text == null || result.text.isEmpty() ? text : result.text)));
    }

    private static void finish(String key, String text) {
        pending.remove(key);
        ready.put(key, text);
    }
}
