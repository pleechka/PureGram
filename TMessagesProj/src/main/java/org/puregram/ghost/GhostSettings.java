package org.puregram.ghost;

import org.puregram.core.Setting;

public final class GhostSettings {

    public static final Setting.Bool enabled = own("ghostMode.isEnabled");
    public static final Setting.Bool hideReads = own("ghostMode.hideReadReceipts");
    public static final Setting.Bool hideStories = own("ghostMode.hideStoryViews");
    public static final Setting.Bool hideOnline = own("ghostMode.hideOnline");
    public static final Setting.Bool hideTyping = own("ghostMode.hideTyping");
    public static final Setting.Bool readOnAction = own("ghostMode.readOnAction");
    public static final Setting.Bool wasConfigured = own("ghostMode.wasConfigured");

    public static final String[] ACTIVITIES = {
        "typingText", "recordingVoice", "recordingInstantVideo", "uploadingInstantVideo", "uploadingVideo", "uploadingPhoto",
        "uploadingFile", "choosingSticker", "playingGame", "speakingInGroupCall", "interactingWithEmoji", "seeingEmojiInteraction"
    };
    public static final Setting.Bool[] activityShown = new Setting.Bool[ACTIVITIES.length];

    public static final Setting.Str exceptions = new Setting.Str("ghostMode.exceptions", "", true);
    public static final Setting.Bool exceptChannels = own("ghostMode.exceptAllChannels");
    public static final Setting.Bool exceptGroups = own("ghostMode.exceptAllGroups");
    public static final Setting.LongSet exceptFolders = new Setting.LongSet("ghostMode.exceptFolders", true);
    public static final Setting.LongSet alwaysChats = new Setting.LongSet("ghostMode.alwaysChats", true);

    public static final Setting.Bool scheduleByTime = own("ghostMode.scheduleByTime");
    public static final Setting.Int scheduleFrom = new Setting.Int("ghostMode.scheduleFrom", 23 * 60, true);
    public static final Setting.Int scheduleTo = new Setting.Int("ghostMode.scheduleTo", 8 * 60, true);
    public static final Setting.Int scheduleDays = new Setting.Int("ghostMode.scheduleDays", 0x7f, true);

    static final Setting.Bool scheduleRunning = own("ghostMode.scheduleRunning");
    static final Setting.Bool scheduleTurnedOn = own("ghostMode.scheduleTurnedOn");

    public static final Setting.Bool alwaysOnline = own("alwaysOnline.isEnabled");
    public static final Setting.Bool hideBlocked = own("ghostMode.hideBlockedMessages");

    public static final Setting.Bool sendDelay = own("sendDelay.isEnabled");
    public static final Setting.Int sendDelaySeconds = new Setting.Int("sendDelay.seconds", 20, true);

    public static final Setting.Bool confirmCalls = new Setting.Bool("ghostMode.confirmCalls", true);
    public static final Setting.Bool warnBeforeStories = new Setting.Bool("ghostMode.warnBeforeStories", false);
    public static final Setting.Bool hidePhone = new Setting.Bool("ghostMode.hidePhoneInSettings", true);
    public static final Setting.Bool showInSettings = new Setting.Bool("ghostMode.showsInSettings", true);

    static final Setting.Int reactionsFrom = new Setting.Int("ghostMode.reactionsFrom", 0, true);

    static {
        reactionsFrom.exported = false;
        scheduleRunning.exported = false;
        scheduleTurnedOn.exported = false;
        for (int i = 0; i < ACTIVITIES.length; i++) {
            activityShown[i] = own("ghostMode.activityShown." + ACTIVITIES[i]);
        }
    }

    private GhostSettings() {
    }

    private static Setting.Bool own(String key) {
        return new Setting.Bool(key, false, true);
    }

    public static void setEnabled(int account, boolean value) {
        if (value && !wasConfigured.get(account)) {
            wasConfigured.set(account, true);
            if (!hideReads.get(account) && !hideStories.get(account) && !hideOnline.get(account) && !hideTyping.get(account)) {
                hideReads.set(account, true);
                hideStories.set(account, true);
                hideOnline.set(account, true);
                hideTyping.set(account, true);
            }
        }
        scheduleTurnedOn.set(account, false);
        enabled.set(account, value);
    }
}
