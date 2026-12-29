package org.puregram.voice;

import org.puregram.core.Setting;

public final class VoiceSettings {

    public static final Setting.Bool morph = new Setting.Bool("voice.morph.enabled", false);
    public static final Setting.Str preset = new Setting.Str("voice.morph.preset", VoicePresets.ANONYMOUS);
    public static final Setting.Bool inVoiceMessages = new Setting.Bool("voice.morph.voiceMessages", true);
    public static final Setting.Bool inRoundVideos = new Setting.Bool("voice.morph.roundVideos", true);
    public static final Setting.Bool inCalls = new Setting.Bool("voice.morph.calls", false);

    public static final Setting.Str customName = new Setting.Str("voice.custom.name", "");
    public static final Setting.Num pitch = new Setting.Num("voice.custom.pitch", 0);
    public static final Setting.Num timbre = new Setting.Num("voice.custom.timbre", 0);
    public static final Setting.Num bass = new Setting.Num("voice.custom.bass", 0);
    public static final Setting.Num mid = new Setting.Num("voice.custom.mid", 0);
    public static final Setting.Num treble = new Setting.Num("voice.custom.treble", 0);
    public static final Setting.Num gain = new Setting.Num("voice.custom.gain", 0);
    public static final Setting.Num distortion = new Setting.Num("voice.custom.distortion", 0);
    public static final Setting.Num reverb = new Setting.Num("voice.custom.reverb", 0);
    public static final Setting.Num echo = new Setting.Num("voice.custom.echo", 0);
    public static final Setting.Num compression = new Setting.Num("voice.custom.compression", 0);
    public static final Setting.Num breathiness = new Setting.Num("voice.custom.breathiness", 0);
    public static final Setting.Num chorus = new Setting.Num("voice.custom.chorus", 0);
    public static final Setting.Num flanger = new Setting.Num("voice.custom.flanger", 0);
    public static final Setting.Num vibratoDepth = new Setting.Num("voice.custom.vibratoDepth", 0);
    public static final Setting.Num vibratoRate = new Setting.Num("voice.custom.vibratoRate", 5);
    public static final Setting.Num ringMod = new Setting.Num("voice.custom.ringMod", 0);
    public static final Setting.Num bitcrush = new Setting.Num("voice.custom.bitcrush", 16);
    public static final Setting.Bool telephone = new Setting.Bool("voice.custom.telephone", false);
    public static final Setting.Num wet = new Setting.Num("voice.custom.wet", 100);

    static final Setting<?>[] CUSTOM = {pitch, timbre, bass, mid, treble, gain, distortion, reverb, echo, compression, breathiness, chorus, flanger, vibratoDepth, vibratoRate, ringMod, bitcrush, telephone, wet};

    public static final Setting.Bool equalizer = new Setting.Bool("voice.eq.enabled", false);
    public static final Setting.Str equalizerPreset = new Setting.Str("voice.eq.preset", "flat");
    public static final Setting.Num[] bands = {
        new Setting.Num("voice.eq.band0", 0),
        new Setting.Num("voice.eq.band1", 0),
        new Setting.Num("voice.eq.band2", 0),
        new Setting.Num("voice.eq.band3", 0),
        new Setting.Num("voice.eq.band4", 0)
    };
    public static final Setting.Bool equalizeAudio = new Setting.Bool("voice.eq.audio", true);
    public static final Setting.Bool equalizeRoundVideos = new Setting.Bool("voice.eq.roundVideos", true);
    public static final Setting.Bool equalizeVideos = new Setting.Bool("voice.eq.videos", true);

    public static final Setting.Bool wordBubbles = new Setting.Bool("voice.wordBubbles", false);
    public static final Setting.Bool autoTranscribe = new Setting.Bool("voice.autoTranscribe.enabled", false);
    public static final Setting.Bool autoTranscribeRound = new Setting.Bool("voice.autoTranscribe.roundVideos", false);
    public static final Setting.Str autoTranscribeFormat = new Setting.Str("voice.autoTranscribe.format", "quote");
    public static final Setting.Bool autoTranscribeTranslate = new Setting.Bool("voice.autoTranscribe.translate", false);
    public static final Setting.Str autoTranscribeLanguage = new Setting.Str("voice.autoTranscribe.language", "");

    public static final Setting.Bool noAutoplay = new Setting.Bool("voice.disableAutoplay", false);
    public static final Setting.Bool builtInMicrophone = new Setting.Bool("voice.builtInMicrophone", false);

    private VoiceSettings() {
    }
}
