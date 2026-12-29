package org.puregram.voice;

import static org.puregram.core.PureStrings.get;

import org.puregram.core.Setting;

public final class VoicePresets {

    public static final String ANONYMOUS = "anonymous";
    public static final String CUSTOM = "custom";
    public static final String[] ALL = {ANONYMOUS, "female", "male", "child", "robot", CUSTOM};

    public static final int VOICE_MESSAGES = 0;
    public static final int ROUND_VIDEOS = 1;
    public static final int CALLS = 2;

    private static final int PITCH = 0;
    private static final int TIMBRE = 1;
    private static final int BASS = 2;
    private static final int MID = 3;
    private static final int TREBLE = 4;
    private static final int TELEPHONE = 5;
    private static final int DISTORTION = 6;
    private static final int BITCRUSH = 7;
    private static final int RING_HZ = 8;
    private static final int RING_MIX = 9;
    private static final int CHORUS = 10;
    private static final int FLANGER = 11;
    private static final int ECHO_MIX = 12;
    private static final int ECHO_DELAY = 13;
    private static final int ECHO_FEEDBACK = 14;
    private static final int REVERB_MIX = 15;
    private static final int REVERB_SIZE = 16;
    private static final int BREATHINESS = 17;
    private static final int COMPRESSION = 18;
    private static final int GAIN = 19;
    private static final int VIBRATO_RATE = 20;
    private static final int VIBRATO_DEPTH = 21;
    private static final int JITTER = 22;
    private static final int WET = 23;
    private static final int COUNT = 24;

    private VoicePresets() {
    }

    public static String selected() {
        final String current = VoiceSettings.preset.get();
        for (String preset : ALL) {
            if (preset.equals(current)) {
                return preset;
            }
        }
        return ANONYMOUS;
    }

    public static String title(String preset) {
        if (CUSTOM.equals(preset) && !VoiceSettings.customName.get().isEmpty()) {
            return VoiceSettings.customName.get();
        }
        return get("voice.preset." + preset);
    }

    public static String info(String preset) {
        return get("voice.preset." + preset + "Info");
    }

    private static float[] identity() {
        final float[] p = new float[COUNT];
        p[BITCRUSH] = 16;
        p[ECHO_DELAY] = 250;
        p[REVERB_SIZE] = 0.5f;
        p[WET] = 1;
        return p;
    }

    private static float share(Setting.Num setting) {
        return setting.value() / 100f;
    }

    public static float[] params(String preset) {
        final float[] p = identity();
        switch (preset) {
            case "female":
                p[PITCH] = 5;
                p[TIMBRE] = 0.45f;
                p[TREBLE] = 2;
                p[REVERB_MIX] = 0.04f;
                break;
            case "male":
                p[PITCH] = -3.5f;
                p[TIMBRE] = -0.45f;
                p[BASS] = 3;
                p[REVERB_MIX] = 0.03f;
                break;
            case "child":
                p[PITCH] = 7;
                p[TIMBRE] = 0.65f;
                p[TREBLE] = 3;
                p[REVERB_MIX] = 0.05f;
                break;
            case "robot":
                p[RING_HZ] = 55;
                p[RING_MIX] = 0.65f;
                p[DISTORTION] = 0.35f;
                p[BITCRUSH] = 10;
                p[TELEPHONE] = 0.3f;
                p[REVERB_MIX] = 0.18f;
                p[REVERB_SIZE] = 0.3f;
                p[ECHO_MIX] = 0.12f;
                p[ECHO_DELAY] = 70;
                p[ECHO_FEEDBACK] = 0.25f;
                p[COMPRESSION] = 0.5f;
                break;
            case CUSTOM:
                p[PITCH] = VoiceSettings.pitch.value();
                p[TIMBRE] = share(VoiceSettings.timbre);
                p[BASS] = VoiceSettings.bass.value();
                p[MID] = VoiceSettings.mid.value();
                p[TREBLE] = VoiceSettings.treble.value();
                p[GAIN] = VoiceSettings.gain.value();
                p[DISTORTION] = share(VoiceSettings.distortion);
                p[REVERB_MIX] = share(VoiceSettings.reverb);
                p[ECHO_MIX] = share(VoiceSettings.echo);
                p[ECHO_DELAY] = 180;
                p[ECHO_FEEDBACK] = 0.3f;
                p[COMPRESSION] = share(VoiceSettings.compression);
                p[BREATHINESS] = share(VoiceSettings.breathiness);
                p[CHORUS] = share(VoiceSettings.chorus);
                p[FLANGER] = share(VoiceSettings.flanger);
                p[VIBRATO_DEPTH] = share(VoiceSettings.vibratoDepth);
                p[VIBRATO_RATE] = VoiceSettings.vibratoRate.value();
                p[RING_HZ] = VoiceSettings.ringMod.value();
                p[RING_MIX] = p[RING_HZ] >= 1 ? 0.7f : 0;
                p[BITCRUSH] = VoiceSettings.bitcrush.value();
                p[TELEPHONE] = VoiceSettings.telephone.get() ? 1 : 0;
                p[WET] = share(VoiceSettings.wet);
                break;
            default:
                p[PITCH] = -3.5f;
                p[TIMBRE] = -0.35f;
                p[BASS] = 2;
                p[TREBLE] = -2;
                p[DISTORTION] = 0.18f;
                p[REVERB_MIX] = 0.12f;
                p[REVERB_SIZE] = 0.35f;
                p[JITTER] = 0.6f;
                p[BREATHINESS] = 0.15f;
                p[COMPRESSION] = 0.45f;
                break;
        }
        return p;
    }

    public static float[] effective(int scope, int account) {
        if (org.puregram.camera.Masks.isAnonymous(account)) {
            final String voice = org.puregram.camera.CameraSettings.anonymousVoice.get();
            if (voice.isEmpty()) {
                return null;
            }
            final float[] params = params(voice);
            return java.util.Arrays.equals(params, identity()) ? params(ANONYMOUS) : params;
        }
        if (!VoiceSettings.morph.get()) {
            return null;
        }
        final boolean on;
        switch (scope) {
            case VOICE_MESSAGES:
                on = VoiceSettings.inVoiceMessages.get();
                break;
            case ROUND_VIDEOS:
                on = VoiceSettings.inRoundVideos.get();
                break;
            default:
                on = VoiceSettings.inCalls.get();
                break;
        }
        if (!on) {
            return null;
        }
        final float[] params = params(selected());
        return java.util.Arrays.equals(params, identity()) ? null : params;
    }
}
