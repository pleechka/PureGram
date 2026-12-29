package org.puregram.voice;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;

public final class Voice {

    private Voice() {
    }

    public static void start() {
        try {
            Equalizer.start();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static boolean stopsAfter(MessageObject message) {
        return VoiceSettings.noAutoplay.get() && message != null && (message.isVoice() || message.isRoundVideo());
    }

    public static int kindOf(MessageObject message) {
        return message == null ? Equalizer.VIDEO : message.isRoundVideo() ? Equalizer.ROUND_VIDEO : message.isVideo() ? Equalizer.VIDEO : Equalizer.AUDIO;
    }
}
