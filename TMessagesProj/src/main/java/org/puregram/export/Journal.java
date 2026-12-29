package org.puregram.export;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.Files;
import org.puregram.history.Kind;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;

final class Journal {

    static final int PLANNING = 0;
    static final int SECTIONS = 1;
    static final int CHATS = 2;
    static final int FINISHED = 3;

    static final class Chat {
        long id;
        String name;
        String type;
        String directory;
        int messages;
        boolean incomplete;
    }

    String id;
    long user;
    long dialogId;
    String title;
    String output;
    long created;
    int stage;
    String error;
    final HashSet<String> kinds = new HashSet<>();
    int limit;
    boolean html;
    boolean json;

    final ArrayList<Chat> chats = new ArrayList<>();
    final ArrayList<String[]> personal = new ArrayList<>();
    int chat;
    boolean started;
    int source;
    int cursor;
    int page = 1;
    int written;
    long jsonLength;
    int messages;
    int files;
    long bytes;

    boolean isAccount() {
        return dialogId == 0;
    }

    void mark(Item.Media media) {
        final Kind kind = media.kind == Kind.MUSIC ? Kind.FILE : media.kind;
        media.state = !kinds.contains(kind.name()) ? Item.NOT_INCLUDED : limit > 0 && media.size > limit * 1024L * 1024 ? Item.TOO_LARGE : Item.WAITING;
    }

    boolean save(File directory) {
        try {
            final JSONObject object = new JSONObject();
            object.put("id", id).put("user", user).put("dialog", dialogId).put("title", title).put("output", output).put("created", created).put("stage", stage).putOpt("error", error);
            object.put("kinds", new JSONArray(kinds)).put("limit", limit).put("html", html).put("json", json);
            object.put("chat", chat).put("started", started).put("source", source).put("cursor", cursor).put("page", page).put("written", written).put("jsonLength", jsonLength);
            object.put("messages", messages).put("files", files).put("bytes", bytes);
            final JSONArray list = new JSONArray();
            for (Chat chat : chats) {
                list.put(new JSONObject().put("id", chat.id).put("name", chat.name).put("type", chat.type).put("directory", chat.directory).put("messages", chat.messages).put("incomplete", chat.incomplete));
            }
            object.put("chats", list);
            final JSONArray lines = new JSONArray();
            for (String[] line : personal) {
                lines.put(new JSONArray().put(line[0]).put(line[1]));
            }
            object.put("personal", lines);
            return Files.write(new File(directory, "job.json"), object.toString());
        } catch (JSONException e) {
            FileLog.e(e);
            return false;
        }
    }

    static Journal load(File directory) {
        final byte[] data = Files.read(new File(directory, "job.json"));
        if (data == null) {
            return null;
        }
        try {
            final JSONObject object = new JSONObject(new String(data, StandardCharsets.UTF_8));
            final Journal journal = new Journal();
            journal.id = object.getString("id");
            journal.user = object.getLong("user");
            journal.dialogId = object.getLong("dialog");
            journal.title = object.getString("title");
            journal.output = object.getString("output");
            journal.created = object.getLong("created");
            journal.stage = object.getInt("stage");
            journal.error = object.has("error") ? object.getString("error") : null;
            final JSONArray kinds = object.getJSONArray("kinds");
            for (int i = 0; i < kinds.length(); i++) {
                journal.kinds.add(kinds.getString(i));
            }
            journal.limit = object.getInt("limit");
            journal.html = object.getBoolean("html");
            journal.json = object.getBoolean("json");
            journal.chat = object.getInt("chat");
            journal.started = object.getBoolean("started");
            journal.source = object.getInt("source");
            journal.cursor = object.getInt("cursor");
            journal.page = object.getInt("page");
            journal.written = object.getInt("written");
            journal.jsonLength = object.getLong("jsonLength");
            journal.messages = object.getInt("messages");
            journal.files = object.getInt("files");
            journal.bytes = object.getLong("bytes");
            final JSONArray list = object.getJSONArray("chats");
            for (int i = 0; i < list.length(); i++) {
                final JSONObject item = list.getJSONObject(i);
                final Chat chat = new Chat();
                chat.id = item.getLong("id");
                chat.name = item.getString("name");
                chat.type = item.getString("type");
                chat.directory = item.getString("directory");
                chat.messages = item.getInt("messages");
                chat.incomplete = item.getBoolean("incomplete");
                journal.chats.add(chat);
            }
            final JSONArray lines = object.getJSONArray("personal");
            for (int i = 0; i < lines.length(); i++) {
                journal.personal.add(new String[]{lines.getJSONArray(i).getString(0), lines.getJSONArray(i).getString(1)});
            }
            return journal;
        } catch (JSONException e) {
            FileLog.e(e);
            return null;
        }
    }
}
