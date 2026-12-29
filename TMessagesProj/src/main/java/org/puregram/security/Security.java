package org.puregram.security;

import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.Components.ForegroundDetector;

public final class Security {

    private Security() {
    }

    public static void start() {
        Setting.observe(Security::onChanged);
        AndroidUtilities.runOnUIThread(() -> {
            if (ForegroundDetector.getInstance() == null) {
                return;
            }
            ForegroundDetector.getInstance().addListener(new ForegroundDetector.Listener() {
                @Override
                public void onBecameForeground() {
                    ChatLock.onForeground();
                }

                @Override
                public void onBecameBackground() {
                    ChatLock.onBackground();
                }
            });
        });
    }

    public static void onAccountStarted(int account) {
        final NotificationCenter.NotificationCenterDelegate observer = (id, a, args) -> SecretFolder.scheduleRefresh(account);
        AndroidUtilities.runOnUIThread(() -> {
            NotificationCenter.getInstance(account).addObserver(observer, NotificationCenter.dialogsNeedReload);
            NotificationCenter.getInstance(account).addObserver(observer, NotificationCenter.dialogFiltersUpdated);
        });
    }

    private static void onChanged(Setting<?> setting) {
        final boolean folder = setting == null || setting == SecuritySettings.folder || setting == SecuritySettings.protectFolderChats;
        if (setting == null || setting == SecuritySettings.streamer) {
            AndroidUtilities.runOnUIThread(Secure::update);
        }
        if (folder || setting == SecuritySettings.chatLock || setting == SecuritySettings.allChats || setting == SecuritySettings.lockedChats) {
            AndroidUtilities.runOnUIThread(() -> {
                for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                    if (UserConfig.getInstance(a).isClientActivated()) {
                        if (folder) {
                            SecretFolder.refresh(a);
                        }
                        SecretFolder.reload(a);
                    }
                }
            });
        }
    }
}
