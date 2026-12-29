package org.puregram.security;

import org.puregram.core.PureStrings;
import org.telegram.ui.ActionBar.BaseFragment;

public final class SettingsGate {

    private static boolean open;
    private static int screens;

    private SettingsGate() {
    }

    static boolean isOpen() {
        if (!SecuritySettings.isAnythingProtected()) {
            open = screens > 0;
            return true;
        }
        return open;
    }

    static void enter() {
        screens++;
    }

    static void leave() {
        if (--screens <= 0) {
            screens = 0;
            open = false;
        }
    }

    static void close() {
        open = false;
    }

    static void unlock() {
        open = screens > 0;
    }

    public static void run(BaseFragment fragment, Runnable action) {
        run(fragment, PureStrings.get("security.auth.reasonSettings"), action);
    }

    static void run(BaseFragment fragment, String reason, Runnable action) {
        if (isOpen()) {
            action.run();
            return;
        }
        Auth.ask(fragment.getParentActivity(), reason, granted -> {
            if (granted) {
                unlock();
                action.run();
            }
        });
    }
}
