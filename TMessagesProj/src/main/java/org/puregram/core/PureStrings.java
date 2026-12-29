package org.puregram.core;

import android.util.JsonReader;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class PureStrings {

    public static final Setting.Str language = new Setting.Str("core.language", "");

    private static String loadedLanguage;
    private static Map<String, String> strings = new HashMap<>();
    private static Map<String, String> fallback;

    private PureStrings() {
    }

    public static String currentLanguage() {
        String code = language.get();
        if (code.isEmpty()) {
            final Locale locale = LocaleController.getInstance().getCurrentLocale();
            code = locale == null ? "en" : locale.getLanguage();
        }
        switch (code) {
            case "ru":
            case "uk":
            case "ar":
                return code;
            case "be":
            case "kk":
            case "ky":
                return "ru";
            default:
                return "en";
        }
    }

    private static Map<String, String> load(String code) {
        final Map<String, String> result = new HashMap<>(4096);
        try (JsonReader reader = new JsonReader(new InputStreamReader(ApplicationLoader.applicationContext.getAssets().open("puregram/strings_" + code + ".json"), StandardCharsets.UTF_8))) {
            reader.beginObject();
            while (reader.hasNext()) {
                result.put(reader.nextName(), reader.nextString());
            }
            reader.endObject();
        } catch (Exception e) {
            FileLog.e(e);
        }
        return result;
    }

    private static synchronized String find(String key) {
        final String code = currentLanguage();
        if (!code.equals(loadedLanguage)) {
            strings = load(code);
            loadedLanguage = code;
        }
        String value = strings.get(key);
        if (value == null && !"en".equals(code)) {
            if (fallback == null) {
                fallback = load("en");
            }
            value = fallback.get(key);
        }
        return value;
    }

    public static String get(String key) {
        final String value = find(key);
        return value == null ? key : value;
    }

    public static String get(String key, Object... namesAndValues) {
        return fill(get(key), namesAndValues);
    }

    private static String fill(String text, Object... namesAndValues) {
        for (int i = 0; i + 1 < namesAndValues.length; i += 2) {
            text = text.replace("{" + namesAndValues[i] + "}", String.valueOf(namesAndValues[i + 1]));
        }
        return text;
    }

    public static String plural(String key, int count, Object... namesAndValues) {
        String value = find(key + "#" + form(currentLanguage(), Math.abs(count)));
        if (value == null) {
            value = find(key + "#other");
        }
        if (value == null) {
            value = get(key);
        }
        return fill(value.replace("{count}", String.valueOf(count)), namesAndValues);
    }

    private static String form(String code, int n) {
        final int mod10 = n % 10;
        final int mod100 = n % 100;
        switch (code) {
            case "ru":
            case "uk":
                if (mod10 == 1 && mod100 != 11) {
                    return "one";
                }
                if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) {
                    return "few";
                }
                return "many";
            case "ar":
                if (n == 0) {
                    return "zero";
                }
                if (n == 1) {
                    return "one";
                }
                if (n == 2) {
                    return "two";
                }
                if (mod100 >= 3 && mod100 <= 10) {
                    return "few";
                }
                return mod100 >= 11 ? "many" : "other";
            default:
                return n == 1 ? "one" : "other";
        }
    }
}
