package org.puregram.core;

import android.content.Intent;
import android.net.Uri;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.BaseFragment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public final class Files {

    private Files() {
    }

    public static File directory(String name) {
        final File result = new File(ApplicationLoader.getFilesDirFixed(), "puregram/" + name);
        result.mkdirs();
        return result;
    }

    public static byte[] read(File file) {
        try (InputStream input = new FileInputStream(file)) {
            final ByteArrayOutputStream output = new ByteArrayOutputStream((int) file.length());
            copy(input, output);
            return output.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    public static JSONArray readArray(File file) {
        final byte[] data = read(file);
        try {
            return data == null ? new JSONArray() : new JSONArray(new String(data, StandardCharsets.UTF_8));
        } catch (Exception e) {
            FileLog.e(e);
            return new JSONArray();
        }
    }

    public static boolean write(File file, String text) {
        return write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    public static boolean write(File file, byte[] data) {
        final File temp = new File(file.getPath() + ".tmp");
        try (OutputStream output = new FileOutputStream(temp)) {
            output.write(data);
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
        return temp.renameTo(file);
    }

    public static void copy(InputStream input, OutputStream output) throws java.io.IOException {
        final byte[] buffer = new byte[1 << 16];
        int count;
        while ((count = input.read(buffer)) > 0) {
            output.write(buffer, 0, count);
        }
    }

    public static void share(BaseFragment fragment, File file, String mime) {
        if (fragment.getParentActivity() == null || !file.exists()) {
            return;
        }
        final Uri uri = FileProvider.getUriForFile(ApplicationLoader.applicationContext, ApplicationLoader.getApplicationId() + ".provider", file);
        final Intent intent = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        fragment.getParentActivity().startActivity(Intent.createChooser(intent, null));
    }
}
