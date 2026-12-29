package org.puregram.look;

import android.annotation.SuppressLint;
import android.graphics.Typeface;
import android.os.Build;

import org.json.JSONArray;
import org.puregram.core.Setting;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Map;

public final class Fonts {

    static final String[] FAMILIES = {"serif", "monospaced", "condensed", "casual", "cursive"};
    static final int LIMIT = 10;

    private static volatile Typeface regular;

    private Fonts() {
    }

    static File folder() {
        return new File(ApplicationLoader.applicationContext.getFilesDir(), "puregram_fonts");
    }

    static ArrayList<String> custom() {
        final ArrayList<String> result = new ArrayList<>();
        final JSONArray list = LookSettings.customFonts.array(0);
        for (int i = 0; i < list.length(); i++) {
            result.add(list.optString(i));
        }
        return result;
    }

    static Typeface load(String family) {
        if (family.isEmpty() || "system".equals(family)) {
            return Typeface.DEFAULT;
        }
        if (family.startsWith("file:")) {
            final File file = new File(folder(), family.substring(5));
            try {
                return file.exists() ? Typeface.createFromFile(file) : null;
            } catch (Exception e) {
                return null;
            }
        }
        for (String known : FAMILIES) {
            if (known.equals(family)) {
                return Typeface.create("monospaced".equals(family) ? "monospace" : "condensed".equals(family) ? "sans-serif-condensed" : family, Typeface.NORMAL);
            }
        }
        return null;
    }

    static String add(InputStream stream, String name) throws Exception {
        final String safe = name.replaceAll("[^\\p{L}\\p{N} ._-]", "_");
        folder().mkdirs();
        final File file = new File(folder(), safe);
        try (OutputStream out = new FileOutputStream(file)) {
            final byte[] buffer = new byte[65536];
            int count;
            long total = 0;
            while ((count = stream.read(buffer)) > 0) {
                total += count;
                if (total > 40 * 1024 * 1024) {
                    break;
                }
                out.write(buffer, 0, count);
            }
        }
        final Typeface typeface = isFont(file) ? load("file:" + safe) : null;
        if (typeface == null || typeface == Typeface.DEFAULT) {
            file.delete();
            return null;
        }
        final ArrayList<String> list = custom();
        if (!list.contains(safe)) {
            list.add(safe);
            LookSettings.customFonts.put(0, new JSONArray(list));
        }
        return safe;
    }

    private static boolean isFont(File file) {
        try (InputStream stream = new java.io.FileInputStream(file)) {
            final byte[] head = new byte[4];
            if (stream.read(head) != 4) {
                return false;
            }
            final String tag = new String(head, "ISO-8859-1");
            return "OTTO".equals(tag) || "true".equals(tag) || "ttcf".equals(tag) || head[0] == 0 && head[1] == 1 && head[2] == 0 && head[3] == 0;
        } catch (Exception e) {
            return false;
        }
    }

    static void remove(String name) {
        final ArrayList<String> list = custom();
        list.remove(name);
        LookSettings.customFonts.put(0, new JSONArray(list));
        new File(folder(), name).delete();
        if (LookSettings.font.get().equals("file:" + name)) {
            LookSettings.font.reset(0);
        }
    }

    public static void install() {
        final String family = LookSettings.font.get();
        if (family.isEmpty() || "system".equals(family)) {
            return;
        }
        final Typeface typeface = load(family);
        if (typeface == null) {
            return;
        }
        regular = typeface;
        replaceDefault(typeface);
    }

    @SuppressLint({"SoonBlockedPrivateApi", "DiscouragedPrivateApi", "PrivateApi", "BlockedPrivateApi"})
    @SuppressWarnings("unchecked")
    private static void replaceDefault(Typeface typeface) {
        final Typeface bold = Typeface.create(typeface, Typeface.BOLD);
        try {
            final Field field = Typeface.class.getDeclaredField("sSystemFontMap");
            field.setAccessible(true);
            final Map<String, Typeface> map = (Map<String, Typeface>) field.get(null);
            if (map != null) {
                for (String name : new ArrayList<>(map.keySet())) {
                    if (name != null && (name.startsWith("sans-serif") || name.startsWith("roboto") || name.startsWith("google-sans"))) {
                        map.put(name, name.contains("medium") || name.contains("black") || name.contains("bold") ? bold : typeface);
                    }
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        try {
            final Method method = Typeface.class.getDeclaredMethod("setDefault", Typeface.class);
            method.setAccessible(true);
            method.invoke(null, typeface);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static Typeface replace(String asset) {
        final Typeface base = regular;
        if (base == null || asset.contains("mono") || asset.contains("num")) {
            return null;
        }
        final boolean italic = asset.contains("italic");
        final boolean bold = asset.contains("medium") || asset.contains("bold");
        if (Build.VERSION.SDK_INT >= 28 && bold && !LookSettings.font.get().startsWith("file:")) {
            return Typeface.create(base, 600, italic);
        }
        return Typeface.create(base, bold ? italic ? Typeface.BOLD_ITALIC : Typeface.BOLD : italic ? Typeface.ITALIC : Typeface.NORMAL);
    }
}
