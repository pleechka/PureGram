package org.puregram.proxy;

import org.json.JSONArray;
import org.puregram.core.Files;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

final class ProxyStore {

    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private static List<Subscription> list;

    private ProxyStore() {
    }

    private static File file() {
        return new File(Files.directory("proxy"), "subscriptions.json");
    }

    static void listen(Runnable listener) {
        listeners.addIfAbsent(listener);
    }

    static void unlisten(Runnable listener) {
        listeners.remove(listener);
    }

    static synchronized List<Subscription> all() {
        if (list == null) {
            final ArrayList<Subscription> loaded = new ArrayList<>();
            final JSONArray array = Files.readArray(file());
            for (int i = 0; i < array.length(); i++) {
                final Subscription subscription = Subscription.fromJson(array.optJSONObject(i));
                if (subscription != null) {
                    loaded.add(subscription);
                }
            }
            list = Collections.unmodifiableList(loaded);
        }
        return list;
    }

    static Subscription find(String id) {
        for (Subscription subscription : all()) {
            if (subscription.id.equals(id)) {
                return subscription;
            }
        }
        return null;
    }

    static ProxyServer server(String id) {
        if (!id.isEmpty()) {
            for (Subscription subscription : all()) {
                for (ProxyServer server : subscription.servers) {
                    if (server.id.equals(id)) {
                        return server;
                    }
                }
            }
        }
        return null;
    }

    static void add(Subscription subscription) {
        update(copies -> copies.add(subscription));
    }

    static void remove(String id) {
        update(copies -> {
            for (int i = copies.size() - 1; i >= 0; i--) {
                if (copies.get(i).id.equals(id)) {
                    copies.remove(i);
                }
            }
        });
    }

    static void edit(String id, Utilities.Callback<Subscription> change) {
        update(copies -> {
            for (Subscription subscription : copies) {
                if (subscription.id.equals(id)) {
                    change.run(subscription);
                }
            }
        });
    }

    private static synchronized void update(Utilities.Callback<ArrayList<Subscription>> change) {
        final ArrayList<Subscription> copies = new ArrayList<>();
        for (Subscription subscription : all()) {
            copies.add(subscription.copy());
        }
        change.run(copies);
        list = Collections.unmodifiableList(copies);
        final List<Subscription> saved = list;
        Utilities.globalQueue.postRunnable(() -> {
            final JSONArray array = new JSONArray();
            for (Subscription subscription : saved) {
                array.put(subscription.toJson());
            }
            Files.write(file(), array.toString());
        });
        AndroidUtilities.runOnUIThread(() -> {
            for (Runnable listener : listeners) {
                listener.run();
            }
        });
    }
}
