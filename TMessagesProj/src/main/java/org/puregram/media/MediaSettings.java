package org.puregram.media;

import org.puregram.core.Setting;

public final class MediaSettings {

    static final String[] BOOST = {"off", "medium", "maximum"};
    static final String[] WEAK = {"off", "auto", "always"};
    static final String[] QUALITY = {"", "60", "70", "80", "90", "100"};

    public static final Setting.Bool statusInChatList = new Setting.Bool("downloads.statusInChatList", false);
    public static final Setting.Bool statusInChat = new Setting.Bool("downloads.statusInChat", false);
    public static final Setting.Str weakNetwork = new Setting.Str("network.weakMode", "auto");
    public static final Setting.Bool uploadBoost = new Setting.Bool("downloads.uploadBoost", false);
    public static final Setting.Str downloadBoost = new Setting.Str("downloads.downloadBoost", "off");
    public static final Setting.Str photoQuality = new Setting.Str("downloads.outgoingPhotoQuality", "");
    public static final Setting.Bool largePhotos = new Setting.Bool("downloads.outgoingLargePhotos", false);
    public static final Setting.Bool copyPhoto = new Setting.Bool("gallery.copyPhoto", true);
    public static final Setting.Bool translateSubtitles = new Setting.Bool("subtitles.translate", false);
    public static final Setting.Str subtitlesLanguage = new Setting.Str("subtitles.language", "");

    private MediaSettings() {
    }
}
