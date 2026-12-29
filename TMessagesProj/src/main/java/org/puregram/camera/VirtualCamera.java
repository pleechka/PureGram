package org.puregram.camera;

import static org.puregram.core.PureStrings.get;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.webkit.MimeTypeMap;

import org.json.JSONArray;
import org.json.JSONObject;
import org.puregram.core.Files;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class VirtualCamera {

    public static final class Item {
        public final String id;
        public final String title;
        public final String kind;
        public final File file;

        Item(JSONObject json) {
            id = json.optString("id");
            title = json.optString("title");
            kind = json.optString("kind", "image");
            file = new File(directory(), MaskStore.safeName(json.optString("fileName")));
        }

        public String kindTitle() {
            return get("cameraMasks.virtualCamera." + (kind.equals("gif") ? "kindGif" : kind.equals("video") ? "kindVideo" : "kindImage"));
        }
    }

    private VirtualCamera() {
    }

    private static File directory() {
        return Files.directory("virtual-camera");
    }

    public static List<Item> items() {
        final List<Item> result = new ArrayList<>();
        final JSONArray array = CameraSettings.virtualItems.array(0);
        for (int i = 0; i < array.length(); i++) {
            final JSONObject json = array.optJSONObject(i);
            if (json != null) {
                result.add(new Item(json));
            }
        }
        return result;
    }

    public static Item selected() {
        if (!CameraSettings.virtualCamera.get()) {
            return null;
        }
        final String id = CameraSettings.virtualItem.get();
        for (Item item : items()) {
            if (item.id.equals(id) && item.file.exists()) {
                return item;
            }
        }
        return null;
    }

    public static void add(Uri uri, Utilities.Callback<Boolean> done) {
        Utilities.globalQueue.postRunnable(() -> {
            JSONObject json = null;
            final ContentResolver resolver = ApplicationLoader.applicationContext.getContentResolver();
            final String id = UUID.randomUUID().toString();
            final String mime = resolver.getType(uri);
            String extension = mime == null ? MimeTypeMap.getFileExtensionFromUrl(uri.toString()) : MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
            extension = extension == null || extension.isEmpty() ? "dat" : MaskStore.safeName(extension);
            final String kind = "gif".equals(extension) ? "gif" : mime != null && mime.startsWith("video/") || extension.equals("mp4") || extension.equals("mov") ? "video" : "image";
            final File file = new File(directory(), id + "." + extension);
            try (InputStream input = resolver.openInputStream(uri); FileOutputStream output = new FileOutputStream(file)) {
                Files.copy(input, output);
                json = new JSONObject().put("id", id).put("fileName", file.getName()).put("kind", kind).put("createdAt", System.currentTimeMillis() / 1000.0);
            } catch (Exception e) {
                FileLog.e(e);
            }
            final Bitmap preview = json == null ? null : thumbnail(file, kind);
            final JSONObject result = preview == null ? null : json;
            if (preview != null) {
                preview.recycle();
            } else {
                file.delete();
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (result != null) {
                    final JSONArray array = CameraSettings.virtualItems.array(0);
                    try {
                        result.put("title", get("cameraMasks.virtualCamera.defaultTitle", "index", array.length() + 1));
                    } catch (Exception e) {
                        FileLog.e(e);
                    }
                    array.put(result);
                    CameraSettings.virtualItems.put(0, array);
                    if (CameraSettings.virtualItem.get().isEmpty()) {
                        CameraSettings.virtualItem.set(id);
                    }
                }
                done.run(result != null);
            });
        });
    }

    public static void rename(String id, String title) {
        final JSONArray array = CameraSettings.virtualItems.array(0);
        for (int i = 0; i < array.length(); i++) {
            final JSONObject json = array.optJSONObject(i);
            if (json != null && json.optString("id").equals(id)) {
                try {
                    json.put("title", title);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
        }
        CameraSettings.virtualItems.put(0, array);
    }

    public static void remove(Item item) {
        item.file.delete();
        final JSONArray array = CameraSettings.virtualItems.array(0);
        final JSONArray result = new JSONArray();
        for (int i = 0; i < array.length(); i++) {
            final JSONObject json = array.optJSONObject(i);
            if (json != null && !json.optString("id").equals(item.id)) {
                result.put(json);
            }
        }
        CameraSettings.virtualItems.put(0, result);
        if (CameraSettings.virtualItem.get().equals(item.id)) {
            CameraSettings.virtualItem.set("");
        }
    }

    static Bitmap thumbnail(File file, String kind) {
        if (!kind.equals("video")) {
            return MaskStore.decode(file, 240);
        }
        final MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getPath());
            return MaskStore.scaled(retriever.getFrameAtTime(0), 240);
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        } finally {
            try {
                retriever.release();
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
    }
}
