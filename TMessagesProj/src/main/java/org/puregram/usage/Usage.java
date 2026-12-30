package org.puregram.usage;

import android.os.Build;

import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.Files;
import org.puregram.core.PureStrings;
import org.puregram.core.Setting;
import org.puregram.net.Http;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.ForegroundDetector;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Locale;

public final class Usage {

    public static final Setting.Bool enabled = new Setting.Bool("usage.isEnabled", true);
    private static final Setting.Str installId = new Setting.Str("usage.installId", "");

    static {
        enabled.exported = false;
        installId.exported = false;
    }

    static final int OFFLINE = 1;
    static final int WRONG_CODE = 2;
    static final int TOO_OFTEN = 3;
    static final int NOT_PAIRED = 4;

    private static final long FIRST = 5_000;
    private static final long INTERVAL = 120_000;

    private static Server server = Server.read(BuildConfig.PUREGRAM_USAGE_SERVER);
    private static final Runnable tick = Usage::tick;
    private static boolean active;
    private static boolean scheduled;
    private static boolean counted;

    private Usage() {
    }

    private static final class Server {
        String url;
        String certificate;
        final HashSet<Long> creators = new HashSet<>();

        static Server read(String hex) {
            if (hex == null || hex.isEmpty()) {
                return null;
            }
            final String[] parts = new String(Utilities.hexToBytes(hex), StandardCharsets.UTF_8).split("\\|", -1);
            if (parts.length != 3 || !parts[0].startsWith("https://") || parts[1].length() != 64) {
                return null;
            }
            final Server result = new Server();
            result.url = parts[0].endsWith("/") ? parts[0].substring(0, parts[0].length() - 1) : parts[0];
            result.certificate = parts[1];
            for (String id : parts[2].split(",")) {
                try {
                    result.creators.add(Long.parseLong(id.trim()));
                } catch (NumberFormatException ignore) {
                }
            }
            return result;
        }
    }

    public static void use(String address) {
        server = Server.read(address);
    }

    public static boolean isAvailable() {
        return server != null;
    }

    public static boolean isCreator(int account) {
        return server != null && server.creators.contains(UserConfig.getInstance(account).getClientUserId());
    }

    public static void start() {
        if (server == null || ForegroundDetector.getInstance() == null) {
            return;
        }
        ForegroundDetector.getInstance().addListener(new ForegroundDetector.Listener() {
            @Override
            public void onBecameForeground() {
                active = true;
                update();
            }

            @Override
            public void onBecameBackground() {
                active = false;
                update();
            }
        });
        Setting.observe(observer);
        active = ForegroundDetector.getInstance().isForeground();
        update();
    }

    private static final Setting.Observer observer = setting -> {
        if (setting == null || setting == enabled) {
            AndroidUtilities.runOnUIThread(Usage::update);
        }
    };

    private static void update() {
        if (active && enabled.get()) {
            if (!scheduled) {
                scheduled = true;
                AndroidUtilities.runOnUIThread(tick, FIRST);
            }
            return;
        }
        scheduled = false;
        AndroidUtilities.cancelRunOnUIThread(tick);
        if (counted) {
            counted = false;
            send(true);
        }
        if (!enabled.get() && !installId.get().isEmpty()) {
            installId.set("");
        }
    }

    private static void tick() {
        counted = true;
        send(false);
        AndroidUtilities.runOnUIThread(tick, INTERVAL);
    }

    private static void send(boolean leaving) {
        if (installId.get().isEmpty()) {
            final byte[] id = new byte[16];
            new SecureRandom().nextBytes(id);
            installId.set(Utilities.bytesToHex(id).toLowerCase(Locale.ROOT));
        }
        final JSONObject ping = new JSONObject();
        try {
            final String language = PureStrings.currentLanguage();
            ping.put("id", installId.get()).put("platform", "android");
            ping.put("build", filter(String.valueOf(org.telegram.messenger.SharedConfig.buildVersion() / 10), "[^0-9]", 8, "0"));
            ping.put("os", filter(Build.VERSION.RELEASE, "[^0-9.]", 12, "0"));
            ping.put("device", filter(Build.MODEL, "[^A-Za-z0-9,]", 40, "Android"));
            ping.put("lang", language.matches("[a-z]{2,3}") ? language : "en");
            if (leaving) {
                ping.put("state", "left");
            }
        } catch (JSONException e) {
            FileLog.e(e);
            return;
        }
        Utilities.externalNetworkQueue.postRunnable(() -> {
            try {
                request("/v1/ping").limit(1024).post(bytes(ping));
            } catch (Exception ignore) {
            }
        });
    }

    private static String filter(String text, String extra, int length, String fallback) {
        final String result = text == null ? "" : text.replaceAll(extra, "");
        return result.isEmpty() ? fallback : result.substring(0, Math.min(length, result.length()));
    }

    private static byte[] bytes(JSONObject object) {
        return object.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static Http request(String path) {
        return new Http(server.url + path).certificate(server.certificate);
    }

    private static File tokenFile() {
        return new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(), "puregram-usage");
    }

    static boolean isPaired() {
        return tokenFile().exists();
    }

    static void unpair() {
        tokenFile().delete();
    }

    static void pair(String code, Utilities.Callback<Integer> done) {
        Utilities.externalNetworkQueue.postRunnable(() -> {
            int error = OFFLINE;
            try {
                final Http.Response response = request("/v1/admin/pair").limit(1024).post(bytes(new JSONObject().put("code", code)));
                if (response.code == 200) {
                    final String token = new JSONObject(new String(response.body, StandardCharsets.UTF_8)).getString("token");
                    error = Files.write(tokenFile(), token) ? 0 : OFFLINE;
                } else {
                    error = response.code == 403 ? WRONG_CODE : error(response.code);
                }
            } catch (IOException | JSONException e) {
                FileLog.e(e);
            }
            final int result = error;
            AndroidUtilities.runOnUIThread(() -> done.run(result));
        });
    }

    static void report(Utilities.Callback2<JSONObject, Integer> done) {
        Utilities.externalNetworkQueue.postRunnable(() -> {
            JSONObject report = null;
            int error = OFFLINE;
            try {
                final byte[] token = Files.read(tokenFile());
                if (token == null) {
                    error = NOT_PAIRED;
                } else {
                    final Http.Response response = request("/v1/admin/stats").limit(256 * 1024).authorization("Bearer " + new String(token, StandardCharsets.UTF_8)).get();
                    if (response.code == 200) {
                        report = new JSONObject(new String(response.body, StandardCharsets.UTF_8));
                        error = 0;
                    } else {
                        error = error(response.code);
                    }
                }
            } catch (IOException | JSONException e) {
                FileLog.e(e);
            }
            final JSONObject result = report;
            final int problem = error;
            AndroidUtilities.runOnUIThread(() -> done.run(result, problem));
        });
    }

    private static int error(int code) {
        return code == 429 ? TOO_OFTEN : code == 401 ? NOT_PAIRED : OFFLINE;
    }
}
