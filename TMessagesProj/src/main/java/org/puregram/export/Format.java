package org.puregram.export;

import org.telegram.messenger.LocaleController;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class Format {

    private final SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
    private final SimpleDateFormat file = new SimpleDateFormat("dd-MM-yyyy_HH-mm-ss", Locale.US);
    private final SimpleDateFormat full = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.US);
    private final SimpleDateFormat time = new SimpleDateFormat("HH:mm", Locale.US);
    private final SimpleDateFormat day = new SimpleDateFormat("d MMMM yyyy", LocaleController.getInstance().getCurrentLocale());

    private static Date date(int timestamp) {
        return new Date(timestamp * 1000L);
    }

    String iso(int timestamp) {
        return iso.format(date(timestamp));
    }

    String file(int timestamp) {
        return file.format(date(timestamp));
    }

    String full(int timestamp) {
        return full.format(date(timestamp));
    }

    String time(int timestamp) {
        return time.format(date(timestamp));
    }

    String day(int timestamp) {
        return day.format(date(timestamp));
    }

    static String duration(int seconds) {
        return seconds >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60) : String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }

    static String fileName(String name) {
        final StringBuilder result = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            final char symbol = name.charAt(i);
            result.append(symbol < 0x20 || "/\\:*?\"<>|".indexOf(symbol) >= 0 ? '_' : symbol);
        }
        String text = result.toString();
        while (text.startsWith(".") || text.startsWith(" ")) {
            text = text.substring(1);
        }
        while (text.endsWith(".") || text.endsWith(" ")) {
            text = text.substring(0, text.length() - 1);
        }
        return text.isEmpty() ? "file" : text.length() > 100 ? text.substring(text.length() - 100) : text;
    }
}
