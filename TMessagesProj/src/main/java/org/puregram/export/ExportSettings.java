package org.puregram.export;

import org.puregram.core.Setting;
import org.puregram.history.Kind;

public final class ExportSettings {

    public static final Setting.Bool photos = new Setting.Bool("chatExport.photos", false);
    public static final Setting.Bool videos = new Setting.Bool("chatExport.videos", false);
    public static final Setting.Bool voiceMessages = new Setting.Bool("chatExport.voiceMessages", false);
    public static final Setting.Bool videoMessages = new Setting.Bool("chatExport.videoMessages", false);
    public static final Setting.Bool stickers = new Setting.Bool("chatExport.stickers", false);
    public static final Setting.Bool gifs = new Setting.Bool("chatExport.gifs", false);
    public static final Setting.Bool files = new Setting.Bool("chatExport.files", false);
    public static final Setting.Str sizeLimit = new Setting.Str("chatExport.sizeLimit", "8");
    public static final Setting.Str format = new Setting.Str("chatExport.format", "both");

    static final String[] LIMITS = {"8", "64", "512", "0"};
    static final String[] FORMATS = {"html", "json", "both"};
    static final Kind[] KINDS = {Kind.PHOTO, Kind.VIDEO, Kind.VOICE, Kind.ROUND, Kind.STICKER, Kind.GIF, Kind.FILE};

    private ExportSettings() {
    }

    static Setting.Bool of(Kind kind) {
        switch (kind) {
            case PHOTO:
                return photos;
            case VIDEO:
                return videos;
            case VOICE:
                return voiceMessages;
            case ROUND:
                return videoMessages;
            case STICKER:
                return stickers;
            case GIF:
                return gifs;
            default:
                return files;
        }
    }

    static boolean anyMedia() {
        for (Kind kind : KINDS) {
            if (of(kind).get()) {
                return true;
            }
        }
        return false;
    }
}
