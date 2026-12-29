package org.puregram.ghost;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.FileLog;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class GhostExceptions {

    public static final class Item {
        public boolean forced;
        public boolean reads = true;
        public boolean stories = true;
        public boolean online = true;
        public boolean typing = true;
        public Set<String> activities;
        public Boolean readOnAction;

        Item copy() {
            final Item item = new Item();
            item.forced = forced;
            item.reads = reads;
            item.stories = stories;
            item.online = online;
            item.typing = typing;
            item.activities = activities == null ? null : new HashSet<>(activities);
            item.readOnAction = readOnAction;
            return item;
        }
    }

    private static final class Parsed {
        String source;
        Map<Long, Item> items = Collections.emptyMap();
    }

    private static final HashMap<Integer, Parsed> cache = new HashMap<>();

    private GhostExceptions() {
    }

    public static synchronized Map<Long, Item> all(int account) {
        final String source = GhostSettings.exceptions.get(account);
        Parsed parsed = cache.get(account);
        if (parsed == null || !source.equals(parsed.source)) {
            parsed = new Parsed();
            parsed.source = source;
            parsed.items = parse(source);
            cache.put(account, parsed);
        }
        return parsed.items;
    }

    public static Item find(int account, long peer) {
        return all(account).get(peer);
    }

    public static synchronized void put(int account, long peer, Item item) {
        final Map<Long, Item> items = new LinkedHashMap<>(all(account));
        if (item == null) {
            items.remove(peer);
        } else {
            items.put(peer, item);
        }
        GhostSettings.exceptions.set(account, write(items));
    }

    public static Item edit(int account, long peer) {
        final Item item = find(account, peer);
        return item == null ? new Item() : item.copy();
    }

    private static Map<Long, Item> parse(String source) {
        if (source.isEmpty()) {
            return Collections.emptyMap();
        }
        final Map<Long, Item> items = new LinkedHashMap<>();
        try {
            final JSONObject root = new JSONObject(source);
            final Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                final String key = keys.next();
                final JSONObject json = root.getJSONObject(key);
                final Item item = new Item();
                item.forced = json.optBoolean("forced");
                item.reads = json.optBoolean("reads", true);
                item.stories = json.optBoolean("stories", true);
                item.online = json.optBoolean("online", true);
                item.typing = json.optBoolean("typing", true);
                if (json.has("activities")) {
                    final JSONArray array = json.getJSONArray("activities");
                    item.activities = new HashSet<>();
                    for (int i = 0; i < array.length(); i++) {
                        item.activities.add(array.getString(i));
                    }
                }
                if (json.has("readOnAction")) {
                    item.readOnAction = json.getBoolean("readOnAction");
                }
                items.put(Long.parseLong(key), item);
            }
        } catch (JSONException | NumberFormatException e) {
            FileLog.e(e);
        }
        return items;
    }

    private static String write(Map<Long, Item> items) {
        if (items.isEmpty()) {
            return "";
        }
        final JSONObject root = new JSONObject();
        try {
            for (Map.Entry<Long, Item> entry : items.entrySet()) {
                final Item item = entry.getValue();
                final JSONObject json = new JSONObject();
                json.put("forced", item.forced);
                json.put("reads", item.reads);
                json.put("stories", item.stories);
                json.put("online", item.online);
                json.put("typing", item.typing);
                if (item.activities != null) {
                    json.put("activities", new JSONArray(item.activities));
                }
                if (item.readOnAction != null) {
                    json.put("readOnAction", item.readOnAction.booleanValue());
                }
                root.put(String.valueOf(entry.getKey()), json);
            }
        } catch (JSONException e) {
            FileLog.e(e);
        }
        return root.toString();
    }
}
