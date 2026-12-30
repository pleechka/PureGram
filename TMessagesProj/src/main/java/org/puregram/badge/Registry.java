package org.puregram.badge;

import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.Files;
import org.puregram.core.Setting;
import org.puregram.net.Http;
import org.puregram.usage.Usage;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.Components.ForegroundDetector;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

public final class Registry {

    public static final Setting.Bool shared = new Setting.Bool("nickBadge.shared", true);

    static {
        shared.exported = false;
    }

    private static final long TICK = 60_000;
    private static final long LIST_INTERVAL = 15 * 60_000L;
    private static final long RENEWAL = 24 * 60 * 60_000L;
    private static final long PAUSE = 10 * 60_000L;
    private static final long SHORT_PAUSE = 60_000;
    private static final int LIMIT = 4 << 20;
    private static final int MOST_SEEN = 4096;

    private static final class Known {
        final HashSet<Long> users = new HashSet<>();
        final ConcurrentHashMap<Long, Boolean> seen = new ConcurrentHashMap<>();
    }

    private static volatile Known known = new Known();
    private static boolean started;
    private static boolean active;
    private static JSONObject sessions;
    private static String etag;
    private static long checked;
    private static long pausedUntil;
    private static final Runnable tick = Registry::tick;

    private Registry() {
    }

    public static boolean contains(long userId) {
        final Known current = known;
        if (current.users.isEmpty()) {
            return false;
        }
        Boolean result = current.seen.get(userId);
        if (result == null) {
            if (current.seen.size() >= MOST_SEEN) {
                current.seen.clear();
            }
            result = current.users.contains(code(userId));
            current.seen.put(userId, result);
        }
        return result;
    }

    public static void assume(long userId) {
        final Known value = new Known();
        value.users.add(code(userId));
        known = value;
    }

    private static long code(long userId) {
        try {
            return ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(("puregram-user:" + userId).getBytes(StandardCharsets.UTF_8))).getLong();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static void start() {
        if (!Usage.isAvailable()) {
            return;
        }
        Utilities.externalNetworkQueue.postRunnable(() -> {
            readCache();
            AndroidUtilities.runOnUIThread(() -> {
                started = true;
                final ForegroundDetector detector = ForegroundDetector.getInstance();
                if (detector != null) {
                    active = detector.isForeground();
                    detector.addListener(new ForegroundDetector.Listener() {
                        @Override
                        public void onBecameForeground() {
                            active = true;
                            soon();
                        }

                        @Override
                        public void onBecameBackground() {
                            active = false;
                        }
                    });
                }
                soon();
            });
        });
        Setting.observe(setting -> {
            if (setting == null || setting == shared || setting == Badges.enabled) {
                soon();
            }
        });
    }

    public static void again() {
        Utilities.externalNetworkQueue.postRunnable(() -> {
            pausedUntil = checked = 0;
            soon();
        });
    }

    public static void soon() {
        AndroidUtilities.runOnUIThread(() -> {
            if (started) {
                AndroidUtilities.cancelRunOnUIThread(tick);
                AndroidUtilities.runOnUIThread(tick, 3000);
            }
        });
    }

    private static void tick() {
        Utilities.externalNetworkQueue.postRunnable(Registry::sync);
        if (active) {
            AndroidUtilities.runOnUIThread(tick, TICK);
        }
    }

    private static void sync() {
        final long now = System.currentTimeMillis();
        if (now < pausedUntil && pausedUntil - now <= PAUSE) {
            return;
        }
        long pause = PAUSE;
        try {
            if (report(now) && (!Badges.enabled.get() || load(now))) {
                return;
            }
        } catch (IOException e) {
            pause = SHORT_PAUSE;
        } catch (Exception e) {
            FileLog.e(e);
        }
        pausedUntil = now + pause;
    }

    private static boolean report(long now) throws IOException, JSONException {
        final HashSet<String> mine = new HashSet<>();
        if (shared.get()) {
            for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                if (UserConfig.getInstance(a).isClientActivated() && !ConnectionsManager.getInstance(a).isTestBackend()) {
                    mine.add(String.valueOf(UserConfig.getInstance(a).getClientUserId()));
                }
            }
        }
        for (String user : mine) {
            JSONObject session = sessions.optJSONObject(user);
            final long age = session == null ? RENEWAL : now - session.optLong("sent");
            if (age >= 0 && age < RENEWAL) {
                continue;
            }
            if (session == null) {
                final byte[] id = new byte[16];
                new SecureRandom().nextBytes(id);
                session = new JSONObject().put("id", Utilities.bytesToHex(id).toLowerCase(Locale.ROOT));
                sessions.put(user, session);
                if (!save()) {
                    return false;
                }
            }
            final int code = send(user, session, "here");
            if (code == 409) {
                sessions.remove(user);
            } else if (code == 200) {
                session.put("sent", now);
            }
            save();
            if (code != 200) {
                return false;
            }
        }
        final ArrayList<String> ended = new ArrayList<>();
        for (Iterator<String> users = sessions.keys(); users.hasNext(); ) {
            final String user = users.next();
            if (!mine.contains(user)) {
                ended.add(user);
            }
        }
        for (String user : ended) {
            final int code = send(user, sessions.getJSONObject(user), "left");
            if (code != 200 && code != 409) {
                return false;
            }
            sessions.remove(user);
            save();
        }
        return true;
    }

    private static int send(String user, JSONObject session, String state) throws IOException, JSONException {
        final JSONObject body = new JSONObject();
        body.put("user", String.format(Locale.ROOT, "%016x", code(Long.parseLong(user))));
        body.put("session", session.getString("id")).put("state", state);
        return Usage.request("/v1/badge").limit(1024).post(body.toString().getBytes(StandardCharsets.UTF_8)).code;
    }

    private static boolean load(long now) throws IOException, JSONException {
        if (checked <= now && now - checked < LIST_INTERVAL) {
            return true;
        }
        final Http.Response response = Usage.request("/v1/badges").etag(etag).limit(LIMIT).get();
        if (response.code == 200) {
            final String body = new String(response.body, StandardCharsets.UTF_8);
            install(body);
            etag = response.etag;
            Files.write(listFile(), etag + "\n" + body);
        } else if (response.code != 304) {
            return false;
        }
        checked = now;
        return true;
    }

    private static void install(String body) throws JSONException {
        final JSONObject list = new JSONObject(body);
        if (list.optInt("version") != 1) {
            throw new JSONException("version");
        }
        final ByteBuffer codes = ByteBuffer.wrap(Base64.decode(list.getString("users"), Base64.DEFAULT));
        final Known value = new Known();
        while (codes.remaining() >= 8) {
            value.users.add(codes.getLong());
        }
        if (!value.users.equals(known.users)) {
            known = value;
            AndroidUtilities.runOnUIThread(Badges::changed);
        }
    }

    private static File listFile() {
        return new File(Files.directory("badge"), "users.txt");
    }

    private static File sessionsFile() {
        return new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(), "puregram-badge");
    }

    private static boolean save() {
        return Files.write(sessionsFile(), sessions.toString());
    }

    private static void readCache() {
        sessions = new JSONObject();
        try {
            final byte[] data = Files.read(sessionsFile());
            if (data != null) {
                sessions = new JSONObject(new String(data, StandardCharsets.UTF_8));
            }
            final byte[] list = Files.read(listFile());
            if (list != null) {
                final String text = new String(list, StandardCharsets.UTF_8);
                final int line = text.indexOf('\n');
                install(text.substring(line + 1));
                etag = text.substring(0, line);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }
}
