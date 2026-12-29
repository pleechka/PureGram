package org.puregram.voice;

import static org.puregram.core.PureStrings.get;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;

import org.puregram.core.Setting;

import java.nio.ByteBuffer;
import java.util.Arrays;

public final class Equalizer {

    public static final int NONE = -1;
    public static final int AUDIO = 0;
    public static final int ROUND_VIDEO = 1;
    public static final int VIDEO = 2;

    static final String[] PRESETS = {"flat", "bass", "vocal", "treble", "custom"};
    private static final double[][] GAINS = {
        {0, 0, 0, 0, 0},
        {8, 5, 0, -1, -2},
        {-2, 0, 6, 4, -1},
        {-3, -1, 0, 5, 8}
    };

    private static String lastPreset;
    private static boolean applying;

    private Equalizer() {
    }

    static void start() {
        lastPreset = VoiceSettings.equalizerPreset.get();
        publish();
        Setting.observe(setting -> {
            if (applying || setting != null && !setting.key.startsWith("voice.eq.")) {
                return;
            }
            sync();
            publish();
        });
    }

    private static double[] presetGains(String preset) {
        for (int i = 0; i < GAINS.length; i++) {
            if (PRESETS[i].equals(preset)) {
                return GAINS[i];
            }
        }
        return null;
    }

    private static double[] current() {
        final double[] result = new double[VoiceSettings.bands.length];
        for (int i = 0; i < result.length; i++) {
            result[i] = VoiceSettings.bands[i].get();
        }
        return result;
    }

    private static synchronized void sync() {
        final String preset = VoiceSettings.equalizerPreset.get();
        final double[] gains = presetGains(preset);
        final boolean chosen = !preset.equals(lastPreset);
        lastPreset = preset;
        if (gains == null || Arrays.equals(gains, current())) {
            return;
        }
        applying = true;
        if (chosen) {
            for (int i = 0; i < gains.length; i++) {
                VoiceSettings.bands[i].set(gains[i]);
            }
        } else {
            lastPreset = "custom";
            VoiceSettings.equalizerPreset.set("custom");
        }
        applying = false;
    }

    private static float[] floats() {
        final double[] gains = current();
        final float[] result = new float[gains.length];
        for (int i = 0; i < result.length; i++) {
            result[i] = (float) gains[i];
        }
        return result;
    }

    private static void publish() {
        final boolean on = VoiceSettings.equalizer.get();
        nativeSet(floats(), on && VoiceSettings.equalizeAudio.get(), on && VoiceSettings.equalizeRoundVideos.get(), on && VoiceSettings.equalizeVideos.get());
    }

    static float[] previewGains() {
        if (!VoiceSettings.equalizer.get()) {
            return null;
        }
        final float[] gains = floats();
        for (float gain : gains) {
            if (Math.abs(gain) > 0.05f) {
                return gains;
            }
        }
        return null;
    }

    static String presetTitle(String preset) {
        return get("voice.eq.preset" + preset.substring(0, 1).toUpperCase() + preset.substring(1));
    }

    static String bandTitle(int band) {
        switch (band) {
            case 0:
                return get("voice.eq.hertz", "value", 60);
            case 1:
                return get("voice.eq.hertz", "value", 230);
            case 2:
                return get("voice.eq.hertz", "value", 910);
            case 3:
                return get("voice.eq.kilohertz", "value", "3.6");
            default:
                return get("voice.eq.kilohertz", "value", 14);
        }
    }

    public static DefaultRenderersFactory renderers(Context context, int kind) {
        if (kind == NONE) {
            return new DefaultRenderersFactory(context);
        }
        return new DefaultRenderersFactory(context) {
            @Override
            protected AudioSink buildAudioSink(@NonNull Context context, boolean enableFloatOutput, boolean enableAudioTrackPlaybackParams) {
                return new DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(new AudioProcessor[]{processor(kind)})
                    .build();
            }
        };
    }

    public static AudioProcessor processor(int kind) {
        return new Processor(kind);
    }

    private static final class Processor extends BaseAudioProcessor {

        private final int kind;
        private long pointer;

        Processor(int kind) {
            this.kind = kind;
        }

        @Override
        protected AudioFormat onConfigure(AudioFormat format) {
            return kind != NONE && (format.encoding == C.ENCODING_PCM_16BIT || format.encoding == C.ENCODING_PCM_FLOAT) ? format : AudioFormat.NOT_SET;
        }

        @Override
        public void queueInput(ByteBuffer input) {
            final int size = input.remaining();
            if (size == 0) {
                return;
            }
            final ByteBuffer output = replaceOutputBuffer(size);
            output.put(input);
            output.flip();
            if (pointer == 0) {
                pointer = nativeCreate(kind);
            }
            nativeProcess(pointer, output, 0, size / inputAudioFormat.bytesPerFrame, inputAudioFormat.channelCount, inputAudioFormat.sampleRate, inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT);
        }

        @Override
        protected void onReset() {
            final long old = pointer;
            pointer = 0;
            if (old != 0) {
                nativeDestroy(old);
            }
        }
    }

    static void applyOffline(float[] gains, float[] samples, int rate) {
        nativeOffline(gains, samples, rate);
    }

    private static native void nativeSet(float[] gains, boolean audio, boolean round, boolean video);

    private static native long nativeCreate(int kind);

    private static native void nativeDestroy(long pointer);

    private static native void nativeProcess(long pointer, ByteBuffer buffer, int offset, int frames, int channels, int rate, boolean floats);

    private static native void nativeOffline(float[] gains, float[] samples, int rate);
}
