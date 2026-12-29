package org.puregram.core;

import android.content.SharedPreferences;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;

public final class Push {

    private static final String OWN = "puregramOwnConnection";

    private Push() {
    }

    public static void prepare(SharedPreferences preferences) {
        if (!preferences.contains("pushService") && !preferences.contains(OWN)) {
            preferences.edit().putBoolean("pushService", true).putBoolean("pushConnection", true).putBoolean(OWN, true).commit();
        }
    }

    public static void onReceived() {
        final SharedPreferences preferences = MessagesController.getGlobalNotificationsSettings();
        if (!preferences.getBoolean(OWN, false)) {
            return;
        }
        preferences.edit().putBoolean("pushService", false).putBoolean("pushConnection", false).putBoolean(OWN, false).commit();
        AndroidUtilities.runOnUIThread(() -> {
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                if (UserConfig.getInstance(account).isClientActivated()) {
                    ConnectionsManager.getInstance(account).setPushConnectionEnabled(false);
                }
            }
            ApplicationLoader.startPushService();
        });
    }
}
