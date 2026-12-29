package org.puregram.shell;

import org.puregram.core.Setting;

public final class Shell {

    private Shell() {
    }

    private static boolean started;

    public static void start() {
        if (started) {
            return;
        }
        started = true;
        Setting.observe(setting -> {
            if (setting != null && !setting.key.startsWith("interface.")) {
                return;
            }
            ChatList.onSetting(setting);
            Avatars.onSetting(setting);
            Folders.onSetting(setting);
            SideButtons.onSetting(setting);
            SettingsItems.onSetting(setting);
        });
    }
}
