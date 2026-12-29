package org.puregram.proxy;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.SystemClock;

import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.Components.ForegroundDetector;
import org.telegram.utils.proxy.ProxySettings;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Proxies {

    static final String HOST = "127.0.0.1";

    enum State {
        OFF, NOT_BUNDLED, NO_SERVER, STARTING, RUNNING, UNREACHABLE, LOAD_FAILED, CONFIG_INVALID, START_FAILED
    }

    private static final DispatchQueue queue = new DispatchQueue("pureProxy");
    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private static final HashMap<String, Integer> pings = new HashMap<>();

    static volatile State state = State.OFF;
    static volatile ProxyServer shown;

    private static volatile boolean active;
    private static volatile boolean systemVpn;
    private static boolean started;

    private static ProxyServer running;
    private static boolean loadFailed;
    private static boolean checking;
    private static final ArrayDeque<Long> restarts = new ArrayDeque<>();
    private static final Runnable check = () -> check(true);

    private static boolean connecting;
    private static boolean reapplying;
    private static long lastHealthCheck;
    private static long lastRefresh;

    private Proxies() {
    }

    public static boolean isActive() {
        return active;
    }

    public static boolean connect(int account) {
        start();
        return apply(account) || isBypassed();
    }

    public static boolean apply(int account) {
        if (active) {
            ConnectionsManager.native_setProxySettings(account, HOST, ProxyOptions.port.get(), ProxyOptions.user.get(), ProxyOptions.password.get(), "");
        }
        return active;
    }

    public static boolean onTelegramProxy(boolean enabled, ProxySettings settings) {
        if (!enabled || settings == null || !settings.isValid()) {
            return false;
        }
        if (ProxyOptions.enabled.get() && !reapplying) {
            active = false;
            ProxyOptions.previous.set(false);
            ProxyOptions.enabled.set(false);
        }
        return !isBypassed();
    }

    private static boolean isBypassed() {
        return systemVpn && ProxyOptions.bypassOnVpn.get();
    }

    private static synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        active = ProxyOptions.enabled.get() && XrayCore.isBundled() && ProxyOptions.port.get() > 0 && !ProxyOptions.user.get().isEmpty();
        systemVpn = hasSystemVpn();
        Setting.observe(setting -> {
            if (setting == null || setting == ProxyOptions.enabled || setting == ProxyOptions.selected) {
                queue.postRunnable(Proxies::reconcile);
            }
            if (setting == null || setting == ProxyOptions.bypassOnVpn) {
                AndroidUtilities.runOnUIThread(Proxies::reapply);
            }
        });
        queue.postRunnable(Proxies::reconcile);
        AndroidUtilities.runOnUIThread(Proxies::watch);
    }

    private static void setState(State value, ProxyServer server) {
        state = value;
        shown = server;
        changed();
    }

    private static void changed() {
        AndroidUtilities.runOnUIThread(() -> {
            for (Runnable listener : listeners) {
                listener.run();
            }
        });
    }

    static void listen(Runnable listener) {
        listeners.addIfAbsent(listener);
    }

    static void unlisten(Runnable listener) {
        listeners.remove(listener);
    }

    private static void reconcile() {
        if (!ProxyOptions.enabled.get()) {
            if (running != null) {
                XrayCore.stop();
                running = null;
            }
            setState(!XrayCore.isBundled() ? State.NOT_BUNDLED : loadFailed ? State.LOAD_FAILED : State.OFF, null);
            AndroidUtilities.runOnUIThread(Proxies::release);
            return;
        }
        if (!XrayCore.isBundled()) {
            ProxyOptions.enabled.set(false);
            return;
        }
        final String id = ProxyOptions.selected.get();
        ProxyServer server = ProxyStore.server(id);
        if (server == null && running != null && running.id.equals(id)) {
            server = running;
        }
        if (server == null) {
            setState(State.NO_SERVER, null);
        } else if (!server.sameAs(running) || !XrayCore.isRunning()) {
            launch(server);
            queue.postRunnable(() -> check(false), 1000);
        }
    }

    private static void launch(ProxyServer server) {
        setState(State.STARTING, server);
        if (!XrayCore.load()) {
            loadFailed = true;
            setState(State.LOAD_FAILED, null);
            ProxyOptions.enabled.set(false);
            return;
        }
        if (ProxyOptions.user.get().isEmpty() || ProxyOptions.password.get().isEmpty()) {
            ProxyOptions.user.set(token(12));
            ProxyOptions.password.set(token(24));
        }
        XrayCore.stop();
        running = null;
        int port = ProxyOptions.port.get();
        int result = XrayCore.START_FAILED;
        for (int attempt = 0; attempt < 4 && result == XrayCore.START_FAILED; attempt++) {
            if (attempt > 0 || port < 1024 || port > 65535) {
                port = 20000 + Utilities.random.nextInt(41000);
            }
            result = XrayCore.launch(XrayConfig.make(server, port, ProxyOptions.user.get(), ProxyOptions.password.get()));
        }
        if (result != XrayCore.OK) {
            setState(result == XrayCore.CONFIG_INVALID ? State.CONFIG_INVALID : State.START_FAILED, server);
            return;
        }
        running = server;
        ProxyOptions.port.set(port);
        setState(State.RUNNING, server);
        AndroidUtilities.runOnUIThread(Proxies::take);
    }

    private static String token(int length) {
        final String alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        final StringBuilder result = new StringBuilder();
        while (result.length() < length) {
            result.append(alphabet.charAt(Utilities.random.nextInt(alphabet.length())));
        }
        return result.toString();
    }

    private static void take() {
        if (!ProxyOptions.enabled.get()) {
            return;
        }
        active = true;
        final SharedPreferences preferences = MessagesController.getGlobalMainSettings();
        if (preferences.getBoolean("proxy_enabled", false)) {
            preferences.edit().putBoolean("proxy_enabled", false).apply();
            ProxyOptions.previous.set(true);
        }
        ConnectionsManager.setProxySettings(false, null);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
    }

    private static void release() {
        if (ProxyOptions.enabled.get() || !active && !ProxyOptions.previous.get()) {
            return;
        }
        active = false;
        if (ProxyOptions.previous.get()) {
            ProxyOptions.previous.set(false);
            MessagesController.getGlobalMainSettings().edit().putBoolean("proxy_enabled", true).apply();
        }
        reapply();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
    }

    private static void reapply() {
        final SharedPreferences preferences = MessagesController.getGlobalMainSettings();
        reapplying = true;
        ConnectionsManager.setProxySettings(!active && preferences.getBoolean("proxy_enabled", false), ProxySettings.fromSharedPreferences(preferences));
        reapplying = false;
    }

    private static ProxyNet.Route tunnel() {
        return running == null ? null : new ProxyNet.Route(HOST, ProxyOptions.port.get(), ProxyOptions.user.get(), ProxyOptions.password.get());
    }

    private static void check(boolean restart) {
        final ProxyServer server = running;
        final ProxyNet.Route tunnel = tunnel();
        if (server == null || checking) {
            return;
        }
        checking = true;
        new Thread(() -> {
            final boolean reached = ProxyNet.reachesTelegram(tunnel);
            queue.postRunnable(() -> {
                checking = false;
                if (running != server) {
                    return;
                }
                if (reached) {
                    setState(State.RUNNING, server);
                } else if (restart && mayRestart()) {
                    launch(server);
                    queue.postRunnable(() -> check(false), 1000);
                } else {
                    setState(State.UNREACHABLE, server);
                }
            });
        }, "pureProxyCheck").start();
    }

    private static boolean mayRestart() {
        final long now = SystemClock.elapsedRealtime();
        while (!restarts.isEmpty() && now - restarts.peekFirst() > 10 * 60_000L) {
            restarts.pollFirst();
        }
        if (restarts.size() >= 2) {
            return false;
        }
        restarts.addLast(now);
        return true;
    }

    private static void scheduleCheck(long delay) {
        queue.cancelRunnable(check);
        queue.postRunnable(check, delay);
    }

    private static void watch() {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            NotificationCenter.getInstance(account).addObserver((id, a, args) -> onConnectionState(), NotificationCenter.didUpdateConnectionState);
        }
        if (ForegroundDetector.getInstance() != null) {
            ForegroundDetector.getInstance().addListener(new ForegroundDetector.Listener() {
                @Override
                public void onBecameForeground() {
                    Proxies.onForeground();
                }

                @Override
                public void onBecameBackground() {
                }
            });
        }
        if (Build.VERSION.SDK_INT >= 24) {
            try {
                manager().registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                    private Network last;

                    @Override
                    public void onAvailable(Network network) {
                        onNetwork();
                        if (last != null && !last.equals(network) && active) {
                            scheduleCheck(3000);
                        }
                        last = network;
                    }

                    @Override
                    public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
                        onNetwork();
                    }

                    @Override
                    public void onLost(Network network) {
                        onNetwork();
                    }
                });
            } catch (RuntimeException e) {
                FileLog.e(e);
            }
        }
        onForeground();
    }

    private static ConnectivityManager manager() {
        return (ConnectivityManager) ApplicationLoader.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    private static boolean hasSystemVpn() {
        try {
            final NetworkCapabilities capabilities = manager().getNetworkCapabilities(manager().getActiveNetwork());
            return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void onNetwork() {
        final boolean vpn = hasSystemVpn();
        if (vpn != systemVpn) {
            systemVpn = vpn;
            if (ProxyOptions.bypassOnVpn.get() && !active) {
                AndroidUtilities.runOnUIThread(Proxies::reapply);
            }
        }
    }

    private static void onConnectionState() {
        final int connection = ConnectionsManager.getInstance(UserConfig.selectedAccount).getConnectionState();
        final boolean now = active && (connection == ConnectionsManager.ConnectionStateConnecting || connection == ConnectionsManager.ConnectionStateConnectingToProxy);
        if (now == connecting) {
            return;
        }
        connecting = now;
        if (now) {
            scheduleCheck(15_000);
        } else {
            queue.cancelRunnable(check);
        }
    }

    private static void onForeground() {
        if (!ProxyOptions.enabled.get() || !XrayCore.isBundled()) {
            return;
        }
        final long now = SystemClock.elapsedRealtime();
        if (lastHealthCheck == 0 || now - lastHealthCheck > 5 * 60_000L) {
            lastHealthCheck = now;
            scheduleCheck(4000);
        }
        if (lastRefresh == 0 || now - lastRefresh > 60 * 60_000L) {
            lastRefresh = now;
            AndroidUtilities.runOnUIThread(() -> {
                final long time = System.currentTimeMillis();
                for (Subscription subscription : ProxyStore.all()) {
                    if (!subscription.url.isEmpty() && time - subscription.updatedAt >= subscription.intervalMillis()) {
                        refresh(subscription.id, false);
                    }
                }
            }, 6000);
        }
    }

    private static List<ProxyNet.Route> routes(boolean asked) {
        final ProxyNet.Route tunnel = tunnel();
        if (tunnel != null) {
            return Arrays.asList(tunnel, ProxyNet.DIRECT);
        }
        final SharedPreferences preferences = MessagesController.getGlobalMainSettings();
        final ProxySettings settings = ProxySettings.fromSharedPreferences(preferences);
        if (!isBypassed() && preferences.getBoolean("proxy_enabled", false) && settings.isValid()) {
            if (settings.getType() == ProxySettings.Type.SOCKS5) {
                return Collections.singletonList(new ProxyNet.Route(settings.getAddress(), settings.getPort(), settings.getUser(), settings.getPassword()));
            }
            if (!asked) {
                return Collections.emptyList();
            }
        }
        return Collections.singletonList(ProxyNet.DIRECT);
    }

    static void add(String input, Utilities.Callback2<Subscription, String> done) {
        final String text = input.trim();
        final Subscription subscription = new Subscription();
        if (!ProxyNet.isHttp(text)) {
            final ArrayList<ProxyServer> servers = ProxyParser.parse(text);
            if (servers.isEmpty()) {
                done.run(null, "empty");
                return;
            }
            subscription.servers = servers;
            subscription.interval = "manual";
            subscription.updatedAt = System.currentTimeMillis();
            ProxyStore.add(subscription);
            done.run(subscription, null);
            return;
        }
        subscription.url = text;
        queue.postRunnable(() -> {
            final List<ProxyNet.Route> routes = routes(true);
            new Thread(() -> {
                try {
                    ProxyNet.fetch(subscription, routes);
                    if (subscription.name.isEmpty()) {
                        subscription.name = new java.net.URL(text).getHost();
                    }
                    ProxyStore.add(subscription);
                    AndroidUtilities.runOnUIThread(() -> done.run(subscription, null));
                } catch (ProxyNet.Failure e) {
                    AndroidUtilities.runOnUIThread(() -> done.run(null, e.code));
                } catch (Exception e) {
                    AndroidUtilities.runOnUIThread(() -> done.run(null, "invalidURL"));
                }
            }, "pureProxyFetch").start();
        });
    }

    static void refresh(String id, boolean asked) {
        queue.postRunnable(() -> {
            final Subscription found = ProxyStore.find(id);
            final List<ProxyNet.Route> routes = routes(asked);
            if (found == null || found.url.isEmpty() || routes.isEmpty()) {
                return;
            }
            final Subscription fresh = found.copy();
            new Thread(() -> {
                String error = "";
                try {
                    ProxyNet.fetch(fresh, routes);
                } catch (ProxyNet.Failure e) {
                    error = e.code;
                }
                final String code = error;
                ProxyStore.edit(id, subscription -> {
                    if (!subscription.url.equals(fresh.url)) {
                        return;
                    }
                    subscription.error = code;
                    if (code.isEmpty()) {
                        subscription.servers = fresh.servers;
                        subscription.used = fresh.used;
                        subscription.total = fresh.total;
                        subscription.expire = fresh.expire;
                        subscription.providerHours = fresh.providerHours;
                        subscription.updatedAt = fresh.updatedAt;
                    }
                });
                queue.postRunnable(Proxies::reconcile);
            }, "pureProxyFetch").start();
        });
    }

    static Integer pingOf(String id) {
        return pings.get(id);
    }

    static void pingAll() {
        pings.clear();
        changed();
        final ExecutorService pool = Executors.newFixedThreadPool(12);
        for (Subscription subscription : ProxyStore.all()) {
            for (ProxyServer server : subscription.servers) {
                pool.execute(() -> {
                    final int value = ProxyNet.ping(server);
                    AndroidUtilities.runOnUIThread(() -> {
                        pings.put(server.id, value);
                        changed();
                    });
                });
            }
        }
        pool.shutdown();
    }

    static void traffic(Utilities.Callback2<Long, Long> done) {
        queue.postRunnable(() -> {
            final long up = running == null ? -1 : XrayCore.uplink();
            final long down = running == null ? -1 : XrayCore.downlink();
            AndroidUtilities.runOnUIThread(() -> done.run(up, down));
        });
    }
}
