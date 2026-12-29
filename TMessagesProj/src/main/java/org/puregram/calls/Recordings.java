package org.puregram.calls;

import org.json.JSONArray;
import org.json.JSONObject;
import org.puregram.core.Files;
import org.telegram.messenger.UserConfig;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

final class Recordings {

    static final class Item {
        String name;
        long date;
        long peerId;
        String title;
        boolean video;
        long duration;
        File file;
    }

    private Recordings() {
    }

    private static File directory(int account) {
        return Files.directory("calls/" + UserConfig.getInstance(account).getClientUserId());
    }

    static File newFile(int account, long date, boolean video) {
        final String name = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date(date));
        File file = new File(directory(account), name + (video ? ".mp4" : ".m4a"));
        for (int i = 2; file.exists(); i++) {
            file = new File(directory(account), name + "_" + i + (video ? ".mp4" : ".m4a"));
        }
        return file;
    }

    static synchronized ArrayList<Item> all(int account) {
        final ArrayList<Item> result = new ArrayList<>();
        final File directory = directory(account);
        final JSONArray array = Files.readArray(new File(directory, "index.json"));
        for (int i = array.length() - 1; i >= 0; i--) {
            final JSONObject object = array.optJSONObject(i);
            if (object == null) {
                continue;
            }
            final Item item = new Item();
            item.name = object.optString("name");
            item.date = object.optLong("date");
            item.peerId = object.optLong("peer");
            item.title = object.optString("title");
            item.video = object.optBoolean("video");
            item.duration = object.optLong("duration");
            item.file = new File(directory, new File(item.name).getName());
            result.add(item);
        }
        return result;
    }

    static synchronized void add(int account, File file, long date, long peerId, String title, boolean video, long duration) {
        final File index = new File(directory(account), "index.json");
        final JSONArray array = Files.readArray(index);
        try {
            array.put(new JSONObject().put("name", file.getName()).put("date", date).put("peer", peerId).put("title", title).put("video", video).put("duration", duration));
        } catch (Exception e) {
            return;
        }
        Files.write(index, array.toString());
    }

    static synchronized void delete(int account, Item item) {
        item.file.delete();
        final File index = new File(directory(account), "index.json");
        final JSONArray array = Files.readArray(index);
        final JSONArray left = new JSONArray();
        for (int i = 0; i < array.length(); i++) {
            final JSONObject object = array.optJSONObject(i);
            if (object != null && !item.name.equals(object.optString("name"))) {
                left.put(object);
            }
        }
        Files.write(index, left.toString());
    }
}
