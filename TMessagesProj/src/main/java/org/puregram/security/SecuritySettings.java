package org.puregram.security;

import org.puregram.core.Setting;
import org.telegram.messenger.UserConfig;

public final class SecuritySettings {

    public static final Setting.Bool chatLock = new Setting.Bool("security.chatLock.enabled", false);
    public static final Setting.Bool allChats = new Setting.Bool("security.chatLock.allChats", false);
    public static final Setting.LongSet lockedChats = new Setting.LongSet("security.chatLock.peers", true);
    public static final Setting.Bool autolock = new Setting.Bool("security.chatLock.autolock", false);
    public static final Setting.Str autolockTimeout = new Setting.Str("security.chatLock.autolockTimeout", "0");

    public static final Setting.Int folder = new Setting.Int("security.secretFolder.id", 0, true);
    public static final Setting.Bool protectFolderChats = new Setting.Bool("security.secretFolder.protectChats", false, true);

    public static final Setting.Bool accountSwitch = new Setting.Bool("security.accountSwitchAuth", false);
    public static final Setting.Bool headerButton = new Setting.Bool("security.accounts.headerButton", false);

    public static final Setting.Bool hideChat = new Setting.Bool("security.screenshotPrivacy", false);
    public static final Setting.Bool hideChatList = new Setting.Bool("security.screenshotPrivacyChatList", false);
    public static final Setting.Bool streamer = new Setting.Bool("security.streamerMode", false);

    public static final Setting.Bool lockOnLaunch = new Setting.Bool("security.passcode.lockOnLaunch", false);
    public static final Setting.Bool moreAutolock = new Setting.Bool("security.passcode.moreAutolockOptions", false);

    static final Setting.Int guardedFrom = new Setting.Int("android.security.guardedFrom", -1);

    static {
        guardedFrom.exported = false;
    }

    private SecuritySettings() {
    }

    static int timeout() {
        try {
            return Integer.parseInt(autolockTimeout.get());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static boolean isAnythingProtected() {
        if (chatLock.get() || accountSwitch.get() || lockOnLaunch.get()) {
            return true;
        }
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated() && folder.get(a) != 0) {
                return true;
            }
        }
        return false;
    }
}
