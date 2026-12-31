package org.puregram.ghost;

import android.os.SystemClock;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;
import org.telegram.tgnet.tl.TL_account;

import java.util.Arrays;
import java.util.HashSet;
import java.util.concurrent.ConcurrentHashMap;

/** Takes off an "online" that the server shows by itself while ghost mode hides it. Lives on the stage queue. */
public final class GhostOnline {

    interface Server {
        boolean connected();

        boolean inFront();

        boolean hides();

        void ask(Utilities.Callback<Boolean> answer);

        void offline(Runnable done);
    }

    private static final long[] STEPS = {300, 2000, 4000, 8000, 15000};
    private static final long INTERVAL = 30000;
    private static final int PATIENT_AFTER = 10;
    private static final long PATIENT_INTERVAL = 120000;
    private static final long AFTER_ACTIVITY = 1000;

    private static final HashSet<String> SCOPES = new HashSet<>(Arrays.asList("account", "bots", "channels", "chatlists", "communities", "contacts", "ephemeral", "feed", "folders", "messages", "payments", "phone", "photos", "stars", "stickers", "stories"));
    private static final String[] ASKING = {"get", "check", "search", "resolve", "export", "received"};
    private static final ConcurrentHashMap<Class<?>, Boolean> activities = new ConcurrentHashMap<>();
    private static final GhostOnline[] guards = new GhostOnline[UserConfig.MAX_ACCOUNT_COUNT];

    private final Server server;
    private final Runnable timer = this::check;
    private boolean watching;
    private boolean checking;
    private boolean again;
    private long nextAt;
    private int round;
    private int step;
    private int failures;

    GhostOnline(Server server) {
        this.server = server;
    }

    private static GhostOnline guard(int account) {
        if (guards[account] == null) {
            guards[account] = new GhostOnline(new Telegram(account));
        }
        return guards[account];
    }

    public static void refresh(int account) {
        guard(account).update();
    }

    public static void onConnection(int account) {
        Utilities.stageQueue.postRunnable(() -> refresh(account));
    }

    public static void onStatus(int account, long userId, TLRPC.UserStatus status) {
        if (status instanceof TLRPC.TL_userStatusOnline && userId == UserConfig.getInstance(account).getClientUserId()) {
            Utilities.stageQueue.postRunnable(() -> guard(account).soon());
        }
    }

    static void onAnswered(int account, TLObject request) {
        if (isActivity(request)) {
            guard(account).soon();
        }
    }

    static boolean isActivity(TLObject request) {
        if (request instanceof TL_account.updateStatus) {
            return false;
        }
        Boolean result = activities.get(request.getClass());
        if (result == null) {
            activities.put(request.getClass(), result = isActivity(request.getClass().getName()));
        }
        return result;
    }

    private static boolean isActivity(String type) {
        final int inner = type.lastIndexOf('$');
        final String outer = type.substring(type.lastIndexOf('.') + 1, Math.max(inner, type.lastIndexOf('.') + 1));
        String name = type.substring(inner + 1);
        name = name.startsWith("TL_") ? name.substring(3) : name;
        final int dash = name.indexOf('_');
        String scope = dash < 0 ? "" : name.substring(0, dash);
        if (SCOPES.contains(scope)) {
            name = name.substring(dash + 1);
        } else {
            scope = outer.startsWith("TL_") ? outer.substring(3) : "";
        }
        if (!SCOPES.contains(scope)) {
            return false;
        }
        for (String asking : ASKING) {
            if (name.startsWith(asking)) {
                return false;
            }
        }
        return true;
    }

    void update() {
        final boolean hides = server.hides();
        final boolean inFront = server.inFront();
        final boolean watch = hides && inFront && server.connected();
        if (watch == watching) {
            return;
        }
        watching = watch;
        if (watch) {
            step = failures = 0;
            schedule(STEPS[0]);
            return;
        }
        cancel();
        if (hides && !inFront) {
            check();
        }
    }

    void soon() {
        if (!server.connected() || !server.hides()) {
            return;
        }
        if (checking) {
            again = true;
        } else if (nextAt == 0 || nextAt > SystemClock.elapsedRealtime() + AFTER_ACTIVITY) {
            schedule(AFTER_ACTIVITY);
        }
    }

    private void cancel() {
        Utilities.stageQueue.cancelRunnable(timer);
        nextAt = 0;
    }

    private void schedule(long delay) {
        cancel();
        nextAt = SystemClock.elapsedRealtime() + delay;
        Utilities.stageQueue.postRunnable(timer, delay);
    }

    private void check() {
        cancel();
        checking = true;
        again = false;
        final int mine = ++round;
        server.ask(online -> {
            if (mine != round) {
                return;
            }
            if (online == null || !online || !server.hides()) {
                checked(false, false);
                return;
            }
            server.offline(() -> {
                if (mine == round) {
                    server.ask(still -> {
                        if (mine == round) {
                            checked(true, still == null || still);
                        }
                    });
                }
            });
        });
    }

    private void checked(boolean wasOnline, boolean isOnline) {
        checking = false;
        final long delay = next(wasOnline, isOnline);
        if (watching) {
            schedule(delay);
        }
        if (again) {
            again = false;
            soon();
        }
    }

    long next(boolean wasOnline, boolean isOnline) {
        failures = isOnline ? failures + 1 : 0;
        if (failures >= PATIENT_AFTER) {
            return PATIENT_INTERVAL;
        }
        step = wasOnline && !isOnline ? 1 : step + 1;
        return step < STEPS.length ? STEPS[step] : INTERVAL;
    }

    private static final class Telegram implements Server {

        private final int account;

        Telegram(int account) {
            this.account = account;
        }

        @Override
        public boolean connected() {
            final int state = ConnectionsManager.getInstance(account).getConnectionState();
            return state == ConnectionsManager.ConnectionStateConnected || state == ConnectionsManager.ConnectionStateUpdating;
        }

        @Override
        public boolean inFront() {
            return ApplicationLoader.isScreenOn && !ApplicationLoader.mainInterfacePausedStageQueue;
        }

        @Override
        public boolean hides() {
            return UserConfig.getInstance(account).isClientActivated() && !Ghost.resolveOnline(account, true);
        }

        @Override
        public void ask(Utilities.Callback<Boolean> answer) {
            final TLRPC.TL_users_getUsers request = new TLRPC.TL_users_getUsers();
            request.id.add(new TLRPC.TL_inputUserSelf());
            ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> {
                Boolean online = null;
                if (response instanceof Vector) {
                    for (Object object : ((Vector<?>) response).objects) {
                        if (object instanceof TLRPC.User) {
                            online = ((TLRPC.User) object).status instanceof TLRPC.TL_userStatusOnline;
                        }
                    }
                }
                answer.run(online);
            });
        }

        @Override
        public void offline(Runnable done) {
            final TL_account.updateStatus request = new TL_account.updateStatus();
            request.offline = true;
            ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> done.run());
        }
    }
}
