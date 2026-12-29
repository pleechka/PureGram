package org.puregram.icons;

import org.json.JSONObject;
import org.puregram.core.Files;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

final class IconPack {

    static final String EXTENSION = ".icons";

    private static final String METADATA = "metadata.json";
    private static final int MAX_ENTRIES = 3000;
    private static final long MAX_TOTAL = 100L << 20;
    private static final long MAX_FILE = 10L << 20;
    private static final long MAX_METADATA = 256 << 10;
    private static final long MAX_RATIO = 250;

    static final class Problem extends Exception {
        final String key;

        Problem(String key) {
            super(key);
            this.key = "interface.iconPacks." + key;
        }
    }

    final String id;
    final File directory;
    String name;
    String author = "";
    String version = "1.0";
    final LinkedHashMap<String, String> icons = new LinkedHashMap<>();

    private File temporary;

    private IconPack(String id, String name, File directory) {
        this.id = id;
        this.name = name;
        this.directory = directory;
    }

    static File root() {
        return Files.directory("iconpacks");
    }

    private static String cut(String text, int length) {
        return text.length() > length ? text.substring(0, length) : text;
    }

    static ArrayList<IconPack> all() {
        final ArrayList<IconPack> result = new ArrayList<>();
        final File[] directories = root().listFiles();
        if (directories != null) {
            for (File directory : directories) {
                final IconPack pack = read(directory);
                if (pack != null && pack.id.equals(directory.getName())) {
                    result.add(pack);
                }
            }
        }
        Collections.sort(result, (a, b) -> a.name.compareToIgnoreCase(b.name));
        return result;
    }

    static IconPack read(File directory) {
        final File metadata = new File(directory, METADATA);
        if (!metadata.isFile() || metadata.length() > MAX_METADATA) {
            return null;
        }
        final byte[] data = Files.read(metadata);
        if (data == null) {
            return null;
        }
        try {
            final JSONObject object = new JSONObject(new String(data, StandardCharsets.UTF_8));
            final String id = object.getString("packId");
            if (!id.matches("custom\\.[\\p{L}\\p{N}._-]{1,73}")) {
                return null;
            }
            final IconPack pack = new IconPack(id, cut(object.getString("packName"), 64), directory);
            pack.author = cut(object.optString("author"), 64);
            pack.version = cut(object.optString("version", "1.0"), 16);
            final JSONObject icons = object.optJSONObject("icons");
            if (icons != null) {
                for (Iterator<String> keys = icons.keys(); keys.hasNext(); ) {
                    final String key = keys.next();
                    final String file = icons.optString(key);
                    if (pack.inside(file)) {
                        pack.icons.put(key, file);
                    }
                }
            }
            return pack;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    private boolean inside(String file) {
        return !file.isEmpty() && !file.startsWith("/") && !file.contains("..") && file.indexOf('\\') < 0;
    }

    File file(String icon) {
        final String name = icons.get(icon);
        final File file = name == null ? null : new File(directory, name);
        return file != null && file.isFile() && file.length() <= MAX_FILE ? file : null;
    }

    boolean save() {
        try {
            final JSONObject object = new JSONObject();
            object.put("schemaVersion", 1);
            object.put("packName", name);
            object.put("packId", id);
            object.put("author", author);
            object.put("version", version);
            object.put("icons", new JSONObject(icons));
            return Files.write(new File(directory, METADATA), object.toString(2));
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    static IconPack create(String name) throws Problem {
        final String id = "custom." + UUID.randomUUID();
        final IconPack pack = new IconPack(id, cut(name, 64), new File(root(), id));
        if (!pack.directory.mkdirs() || !pack.save()) {
            throw new Problem("errorStorage");
        }
        return pack;
    }

    void setIcon(String icon, byte[] png) throws Problem {
        final File previous = file(icon);
        final String name = icon + "_" + System.currentTimeMillis() + ".png";
        if (!Files.write(new File(directory, name), png)) {
            throw new Problem("errorStorage");
        }
        icons.put(icon, name);
        if (!save()) {
            throw new Problem("errorStorage");
        }
        if (previous != null) {
            previous.delete();
        }
    }

    void resetIcon(String icon) {
        final File previous = file(icon);
        icons.remove(icon);
        if (save() && previous != null) {
            previous.delete();
        }
    }

    void delete() {
        delete(directory);
    }

    private static void delete(File file) {
        final File[] files = file.listFiles();
        if (files != null) {
            for (File child : files) {
                delete(child);
            }
        }
        file.delete();
    }

    static IconPack inspect(File archive) throws Problem {
        final File target = new File(ApplicationLoader.applicationContext.getCacheDir(), "icons-" + UUID.randomUUID());
        try {
            unzip(archive, target);
            File root = target;
            final File[] items = target.listFiles();
            if (!new File(root, METADATA).exists() && items != null && items.length == 1) {
                root = items[0];
            }
            final File metadata = new File(root, METADATA);
            if (!metadata.isFile()) {
                throw new Problem("errorMetadata");
            }
            if (metadata.length() > MAX_METADATA) {
                throw new Problem("errorMetadataTooLarge");
            }
            final IconPack pack = read(root);
            if (pack == null) {
                throw new Problem("errorMetadata");
            }
            pack.temporary = target;
            return pack;
        } catch (Problem e) {
            delete(target);
            throw e;
        } catch (Exception e) {
            FileLog.e(e);
            delete(target);
            throw new Problem("errorInvalid");
        }
    }

    private static void unzip(File archive, File target) throws Exception {
        try (ZipFile zip = new ZipFile(archive)) {
            if (zip.size() > MAX_ENTRIES) {
                throw new Problem("errorTooManyFiles");
            }
            final long allowed = Math.max(1 << 20, archive.length() * MAX_RATIO);
            final String base = target.getCanonicalPath() + File.separator;
            final byte[] buffer = new byte[1 << 16];
            long total = 0;
            for (final java.util.Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements(); ) {
                final ZipEntry entry = entries.nextElement();
                final File file = new File(target, entry.getName());
                if (!(file.getCanonicalPath() + File.separator).startsWith(base)) {
                    throw new Problem("errorInvalid");
                }
                if (entry.isDirectory()) {
                    file.mkdirs();
                    continue;
                }
                file.getParentFile().mkdirs();
                long size = 0;
                try (InputStream input = zip.getInputStream(entry); OutputStream output = new FileOutputStream(file)) {
                    int count;
                    while ((count = input.read(buffer)) > 0) {
                        size += count;
                        total += count;
                        if (size > MAX_FILE) {
                            throw new Problem("errorFileTooLarge");
                        }
                        if (total > MAX_TOTAL) {
                            throw new Problem("errorTooLarge");
                        }
                        if (total > allowed) {
                            throw new Problem("errorCompression");
                        }
                        output.write(buffer, 0, count);
                    }
                }
            }
        }
    }

    void discard() {
        if (temporary != null) {
            delete(temporary);
        }
    }

    IconPack install() throws Problem {
        final File destination = new File(root(), id);
        delete(destination);
        final boolean moved = directory.renameTo(destination);
        discard();
        if (!moved) {
            throw new Problem("errorStorage");
        }
        final IconPack pack = read(destination);
        if (pack == null) {
            throw new Problem("errorStorage");
        }
        return pack;
    }

    File export() throws Problem {
        final File directory = AndroidUtilities.getSharingDirectory();
        directory.mkdirs();
        final String name = this.name.replaceAll("[/\\\\:?%*|\"<>]", "_").trim();
        final File file = new File(directory, (name.isEmpty() ? "Icons" : name) + EXTENSION);
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            zip.putNextEntry(new ZipEntry(METADATA));
            zip.write(Files.read(new File(this.directory, METADATA)));
            zip.closeEntry();
            final java.util.HashSet<String> added = new java.util.HashSet<>();
            for (String icon : icons.keySet()) {
                final File source = file(icon);
                if (source == null || !added.add(icons.get(icon))) {
                    continue;
                }
                zip.putNextEntry(new ZipEntry(icons.get(icon)));
                try (InputStream input = new FileInputStream(source)) {
                    Files.copy(input, zip);
                }
                zip.closeEntry();
            }
            return file;
        } catch (Exception e) {
            FileLog.e(e);
            throw new Problem("errorStorage");
        }
    }
}
