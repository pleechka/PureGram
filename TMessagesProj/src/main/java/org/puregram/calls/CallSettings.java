package org.puregram.calls;

import org.puregram.core.Setting;

public final class CallSettings {

    static final String[] RECORD = {"off", "audio", "audioAndVideo"};

    public static final Setting.Str record = new Setting.Str("calls.record", "off");
    public static final Setting.Bool recordOwnVoice = new Setting.Bool("calls.recordOwnVoice", false);
    public static final Setting.Bool silentMute = new Setting.Bool("calls.silentMute", false);
    public static final Setting.Bool disableRating = new Setting.Bool("calls.disableRating", false);
    public static final Setting.Bool statsOverlay = new Setting.Bool("calls.statsOverlay", false);
    public static final Setting.Str statsPlace = new Setting.Str("calls.statsPanelPlace", "");
    public static final Setting.Bool soundboard = new Setting.Bool("calls.soundboard", false);
    public static final Setting.Num soundboardVolume = new Setting.Num("calls.soundboardVolume", 0.8);
    public static final Setting.Bool soundboardDuck = new Setting.Bool("calls.soundboardDuck", false);
    public static final Setting.Bool forceTcp = new Setting.Bool("calls.forceTcp", false);

    private CallSettings() {
    }

    static boolean records() {
        return "audio".equals(record.get()) || recordsVideo();
    }

    static boolean recordsVideo() {
        return "audioAndVideo".equals(record.get());
    }
}
