package org.puregram.camera;

import static org.puregram.core.PureStrings.get;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.util.Base64;

import org.json.JSONObject;
import org.puregram.core.Files;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class MaskStore {

    public static final int NAME_LENGTH = 48;
    static final int PACKAGE_LIMIT = 64 << 20;

    private static Map<String, Mask> masks;

    private MaskStore() {
    }

    static final class Failure extends Exception {
        Failure(String text) {
            super(text);
        }
    }

    private static File root() {
        return Files.directory("masks");
    }

    static File directory(String id) {
        return new File(root(), safeName(id));
    }

    static File asset(String id, String name) {
        return new File(directory(id), "assets/" + safeName(name));
    }

    static String safeName(String name) {
        final String result = name.replace('/', '_').replace('\\', '_').replace("..", "_");
        return result.isEmpty() || result.equals(".") ? "_" : result;
    }

    private static Map<String, Mask> all() {
        if (masks == null) {
            masks = new LinkedHashMap<>();
            final File[] directories = root().listFiles();
            for (int i = 0; directories != null && i < directories.length; i++) {
                final byte[] data = Files.read(new File(directories[i], "manifest.json"));
                try {
                    final Mask mask = data == null ? null : Mask.parse(new JSONObject(new String(data, StandardCharsets.UTF_8)));
                    if (mask != null) {
                        mask.directory = directories[i];
                        masks.put(mask.id, mask);
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
        }
        return masks;
    }

    public static synchronized List<Mask> list() {
        final List<Mask> result = new ArrayList<>(all().values());
        result.sort((a, b) -> Long.compare(new File(b.directory, "manifest.json").lastModified(), new File(a.directory, "manifest.json").lastModified()));
        return result;
    }

    public static synchronized Mask find(String id) {
        return all().get(id);
    }

    private static String newId() {
        return "user." + UUID.randomUUID().toString();
    }

    public static synchronized Mask create(String name) {
        final Mask mask = new Mask(newId());
        mask.rename(name);
        return save(mask) ? mask : null;
    }

    public static synchronized boolean save(Mask mask) {
        final File directory = directory(mask.id);
        new File(directory, "assets").mkdirs();
        try {
            if (!Files.write(new File(directory, "manifest.json"), mask.toJson().toString())) {
                return false;
            }
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
        final Mask saved = mask.copy();
        saved.directory = directory;
        mask.directory = directory;
        all().put(mask.id, saved);
        return true;
    }

    public static synchronized void cleanAssets(Mask mask) {
        final Set<String> used = mask.assets();
        final File[] files = new File(directory(mask.id), "assets").listFiles();
        for (int i = 0; files != null && i < files.length; i++) {
            boolean keep = false;
            for (String name : used) {
                keep |= safeName(name).equals(files[i].getName());
            }
            if (!keep) {
                files[i].delete();
            }
        }
    }

    public static synchronized Mask duplicate(String id) {
        final Mask source = find(id);
        if (source == null) {
            return null;
        }
        final Mask mask = source.copy();
        mask.id = newId();
        for (Map.Entry<String, String> entry : mask.name.entrySet()) {
            entry.setValue(entry.getValue() + " 2");
        }
        copy(source.directory, directory(mask.id));
        return save(mask) ? mask : null;
    }

    private static void copy(File from, File to) {
        final File[] files = from.listFiles();
        if (files != null) {
            to.mkdirs();
            for (File file : files) {
                copy(file, new File(to, file.getName()));
            }
            return;
        }
        try (FileInputStream input = new FileInputStream(from); FileOutputStream output = new FileOutputStream(to)) {
            Files.copy(input, output);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public static synchronized void delete(String id) {
        final Mask mask = all().remove(id);
        if (mask != null) {
            remove(mask.directory);
        }
        final String selection = "user:" + id;
        if (selection.equals(CameraSettings.selection.get())) {
            CameraSettings.selection.set("");
        }
        if (selection.equals(CameraSettings.anonymousMask.get())) {
            CameraSettings.anonymousMask.reset(0);
        }
    }

    private static void remove(File file) {
        final File[] files = file.listFiles();
        for (int i = 0; files != null && i < files.length; i++) {
            remove(files[i]);
        }
        file.delete();
    }

    public static long size() {
        return Utilities.getDirSize(root().getPath(), 0, false);
    }

    static Bitmap decode(File file, int side) {
        final BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        if (options.outWidth <= 0) {
            return null;
        }
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= side) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;
        try {
            return scaled(BitmapFactory.decodeFile(file.getPath(), options), side);
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    static Bitmap scaled(Bitmap source, int side) {
        if (source == null) {
            return null;
        }
        final float factor = Math.min(1, side / (float) Math.max(source.getWidth(), source.getHeight()));
        if (factor == 1 && source.getConfig() == Bitmap.Config.ARGB_8888) {
            return source;
        }
        final Bitmap result = Bitmap.createBitmap(Math.max(1, Math.round(source.getWidth() * factor)), Math.max(1, Math.round(source.getHeight() * factor)), Bitmap.Config.ARGB_8888);
        final Matrix matrix = new Matrix();
        matrix.setScale(result.getWidth() / (float) source.getWidth(), result.getHeight() / (float) source.getHeight());
        new Canvas(result).drawBitmap(source, matrix, new Paint(Paint.FILTER_BITMAP_FLAG));
        source.recycle();
        return result;
    }

    static String importImage(String id, Bitmap image) {
        final Bitmap bitmap = scaled(image, 1024);
        final String name = "img_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12) + ".png";
        final File file = asset(id, name);
        file.getParentFile().mkdirs();
        try (FileOutputStream output = new FileOutputStream(file)) {
            return bitmap.compress(Bitmap.CompressFormat.PNG, 100, output) ? name : null;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    static File preview(String id) {
        return new File(directory(id), "preview.jpg");
    }

    static void setPreview(String id, Bitmap image) {
        final Bitmap square = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888);
        final float factor = 200f / Math.min(image.getWidth(), image.getHeight());
        final Matrix matrix = new Matrix();
        matrix.setScale(factor, factor);
        matrix.postTranslate((200 - image.getWidth() * factor) / 2, (200 - image.getHeight() * factor) / 2);
        new Canvas(square).drawBitmap(image, matrix, new Paint(Paint.FILTER_BITMAP_FLAG));
        try (FileOutputStream output = new FileOutputStream(preview(id))) {
            square.compress(Bitmap.CompressFormat.JPEG, 80, output);
        } catch (Exception e) {
            FileLog.e(e);
        }
        square.recycle();
    }

    public static File export(String id) {
        final Mask mask = find(id);
        if (mask == null) {
            return null;
        }
        try {
            final JSONObject assets = new JSONObject();
            for (String name : mask.assets()) {
                final byte[] data = Files.read(asset(id, name));
                if (data != null) {
                    assets.put(name, Base64.encodeToString(data, Base64.NO_WRAP));
                }
            }
            final JSONObject json = new JSONObject().put("format", "pgmask").put("version", 1).put("manifest", mask.toJson()).put("assets", assets);
            String name = mask.title().replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "_").trim();
            name = name.isEmpty() ? "mask" : name.substring(0, Math.min(60, name.length()));
            AndroidUtilities.getSharingDirectory().mkdirs();
            final File file = new File(AndroidUtilities.getSharingDirectory(), name + ".pgmask");
            return Files.write(file, json.toString()) ? file : null;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    public static synchronized Mask importPackage(byte[] data) throws Failure {
        if (data == null || data.length > PACKAGE_LIMIT) {
            throw new Failure(get("cameraMasks.studio.error.read"));
        }
        final JSONObject json;
        final Mask mask;
        try {
            json = new JSONObject(new String(data, StandardCharsets.UTF_8));
            final JSONObject manifest = json.optJSONObject("manifest");
            mask = json.optString("format").endsWith("mask") && manifest != null ? Mask.parse(manifest) : null;
        } catch (Exception e) {
            throw new Failure(get("cameraMasks.studio.error.package"));
        }
        if (mask == null) {
            throw new Failure(get("cameraMasks.studio.error.package"));
        }
        final int version = json.optInt("version");
        if (version != 1) {
            throw new Failure(get("cameraMasks.studio.error.version", "version", version));
        }
        mask.id = newId();
        while (mask.effects.size() > Budget.LAYERS) {
            mask.effects.remove(mask.effects.size() - 1);
        }
        if (mask.name.isEmpty()) {
            mask.rename(get("cameraMasks.studio.defaultName"));
        }
        final Set<String> used = mask.assets();
        final JSONObject assets = json.optJSONObject("assets");
        if (assets != null) {
            for (Iterator<String> names = assets.keys(); names.hasNext(); ) {
                final String name = names.next();
                if (!used.contains(name)) {
                    continue;
                }
                final File file = asset(mask.id, name);
                file.getParentFile().mkdirs();
                final BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                try {
                    Files.write(file, Base64.decode(assets.optString(name), Base64.DEFAULT));
                    BitmapFactory.decodeFile(file.getPath(), options);
                } catch (Exception e) {
                    FileLog.e(e);
                }
                if (options.outWidth <= 0 || (long) options.outWidth * options.outHeight > 64_000_000L) {
                    remove(directory(mask.id));
                    throw new Failure(get("cameraMasks.studio.error.asset"));
                }
            }
        }
        if (!save(mask)) {
            throw new Failure(get("cameraMasks.studio.error.write"));
        }
        return mask;
    }

}
