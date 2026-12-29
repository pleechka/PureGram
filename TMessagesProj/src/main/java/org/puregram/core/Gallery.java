package org.puregram.core;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public final class Gallery {

    private Gallery() {
    }

    public static boolean save(File file, String name, String mime) {
        final boolean video = mime.startsWith("video/");
        final String folder = video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES;
        return save(file, name, mime, folder, video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
    }

    public static boolean saveToDownloads(File file, String name, String mime) {
        return save(file, name, mime, Environment.DIRECTORY_DOWNLOADS, Build.VERSION.SDK_INT >= 29 ? MediaStore.Downloads.EXTERNAL_CONTENT_URI : null);
    }

    private static boolean save(File file, String name, String mime, String folder, Uri collection) {
        final ContentResolver resolver = ApplicationLoader.applicationContext.getContentResolver();
        Uri uri = null;
        try (InputStream input = new FileInputStream(file)) {
            if (Build.VERSION.SDK_INT >= 29) {
                final ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, folder + "/PureGram");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                uri = resolver.insert(collection, values);
                if (uri == null) {
                    return false;
                }
                try (OutputStream output = resolver.openOutputStream(uri)) {
                    Files.copy(input, output);
                }
                values.clear();
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(uri, values, null, null);
                return true;
            }
            if (ContextCompat.checkSelfPermission(ApplicationLoader.applicationContext, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
            final File directory = new File(Environment.getExternalStoragePublicDirectory(folder), "PureGram");
            directory.mkdirs();
            final int dot = name.lastIndexOf('.');
            File target = new File(directory, name);
            for (int i = 1; target.exists(); i++) {
                target = new File(directory, dot < 0 ? name + " (" + i + ")" : name.substring(0, dot) + " (" + i + ")" + name.substring(dot));
            }
            try (OutputStream output = new FileOutputStream(target)) {
                Files.copy(input, output);
            }
            AndroidUtilities.addMediaToGallery(target);
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            if (uri != null) {
                try {
                    resolver.delete(uri, null, null);
                } catch (Exception ignored) {
                }
            }
            return false;
        }
    }
}
