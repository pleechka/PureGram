package org.puregram.voice;

import static org.puregram.core.PureStrings.get;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.puregram.core.PureStrings;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Locale;

public final class VoicePreview extends LinearLayout {

    private static final class Sample {
        final float[] values;
        final int rate;
        final String language;

        Sample(float[] values, int rate, String language) {
            this.values = values;
            this.rate = rate;
            this.language = language;
        }
    }

    private static Sample spoken;
    private static int files;
    private static int played;

    private final TextView title;
    private final TextView info;
    private final ButtonWithCounterView playButton;
    private AudioTrack track;
    private TextToSpeech speech;
    private int request;
    private boolean loading;
    private boolean effects;
    private final Runnable ended = this::stop;

    public VoicePreview(Context context, Theme.ResourcesProvider resources) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(14), AndroidUtilities.dp(16), AndroidUtilities.dp(14));
        title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources));
        addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));
        info = new TextView(context);
        info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        info.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resources));
        addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));
        final LinearLayout buttons = new LinearLayout(context);
        playButton = new ButtonWithCounterView(context, true, resources);
        playButton.setOnClickListener(v -> {
            if (track != null) {
                stop();
            } else {
                play(true);
            }
        });
        buttons.addView(playButton, LayoutHelper.createLinear(0, 44, 3f, 0, 0, 4, 0));
        final ButtonWithCounterView original = new ButtonWithCounterView(context, false, resources);
        original.setText(get("voice.preview.original"), false);
        original.setOnClickListener(v -> play(false));
        buttons.addView(original, LayoutHelper.createLinear(0, 44, 2f, 4, 0, 0, 0));
        addView(buttons, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44));
        setGravity(Gravity.TOP);
        update();
    }

    void update() {
        title.setText(VoicePresets.title(VoicePresets.selected()));
        String text = get(VoiceSettings.morph.get() ? "voice.preview.morphOn" : "voice.preview.morphOff");
        if (Equalizer.previewGains() != null) {
            text += " · " + get("voice.preview.eqOn");
        }
        info.setText(text);
        playButton.setText(get(track != null ? "voice.preview.stop" : "voice.preview.play"), false);
        playButton.setLoading(loading);
    }

    public void press(boolean processed) {
        if (processed) {
            playButton.performClick();
        } else {
            play(false);
        }
    }

    public static int played() {
        return played;
    }

    public static boolean isSpoken() {
        return spoken != null;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stop();
    }

    private void stop() {
        request++;
        loading = false;
        AndroidUtilities.cancelRunOnUIThread(ended);
        if (speech != null) {
            speech.shutdown();
            speech = null;
        }
        if (track != null) {
            try {
                track.stop();
            } catch (Exception ignore) {
            }
            track.release();
            track = null;
        }
        update();
    }

    private void play(boolean processed) {
        effects = processed;
        if (loading) {
            return;
        }
        stop();
        final MediaController controller = MediaController.getInstance();
        if (controller.getPlayingMessageObject() != null && !controller.isMessagePaused()) {
            controller.pauseMessage(controller.getPlayingMessageObject());
        }
        final int current = request;
        load(sample -> {
            final boolean changed = effects;
            Utilities.globalQueue.postRunnable(() -> {
                final short[] pcm = render(sample.values, sample.rate, changed);
                AndroidUtilities.runOnUIThread(() -> {
                    if (current == request) {
                        start(pcm, sample.rate);
                    }
                });
            });
        });
        update();
    }

    private void start(short[] pcm, int rate) {
        try {
            track = new AudioTrack(
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
                new AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                pcm.length * 2, AudioTrack.MODE_STATIC, 0);
            track.write(pcm, 0, pcm.length);
            track.play();
            played++;
            AndroidUtilities.runOnUIThread(ended, pcm.length * 1000L / rate + 150);
        } catch (Exception e) {
            FileLog.e(e);
            track = null;
        }
        update();
    }

    private void load(Utilities.Callback<Sample> done) {
        final String language = PureStrings.currentLanguage();
        if (spoken != null && language.equals(spoken.language)) {
            done.run(spoken);
            return;
        }
        final int current = request;
        final File file = new File(ApplicationLoader.applicationContext.getCacheDir(), "puregram_voice_" + ++files + ".wav");
        loading = true;
        final Runnable parse = () -> {
            if (current != request || !loading) {
                file.delete();
                return;
            }
            loading = false;
            Sample result = read(file, language);
            file.delete();
            if (result != null) {
                spoken = result;
            } else {
                result = synthesize();
            }
            update();
            done.run(result);
        };
        try {
            speech = new TextToSpeech(ApplicationLoader.applicationContext, status -> AndroidUtilities.runOnUIThread(() -> {
                if (current != request || speech == null) {
                    return;
                }
                if (status != TextToSpeech.SUCCESS || speech.setLanguage(new Locale(language)) < TextToSpeech.LANG_AVAILABLE) {
                    parse.run();
                    return;
                }
                speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String id) {
                    }

                    @Override
                    public void onDone(String id) {
                        AndroidUtilities.runOnUIThread(parse);
                    }

                    @Override
                    public void onError(String id) {
                        AndroidUtilities.runOnUIThread(parse);
                    }
                });
                if (speech.synthesizeToFile(get("voice.preview.phrase"), new Bundle(), file, "puregram") != TextToSpeech.SUCCESS) {
                    parse.run();
                }
            }));
            AndroidUtilities.runOnUIThread(parse, 15000);
        } catch (Exception e) {
            FileLog.e(e);
            parse.run();
        }
    }

    private static Sample read(File file, String language) {
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            if (input.length() < 1000) {
                return null;
            }
            final byte[] bytes = new byte[(int) Math.min(input.length(), 8 << 20)];
            input.readFully(bytes);
            final ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            int position = 12;
            int channels = 0;
            int rate = 0;
            while (position + 8 <= bytes.length) {
                final int chunk = buffer.getInt(position);
                final int size = buffer.getInt(position + 4);
                position += 8;
                if (chunk == 0x20746d66) {
                    if (buffer.getShort(position) != 1 || buffer.getShort(position + 14) != 16) {
                        return null;
                    }
                    channels = buffer.getShort(position + 2);
                    rate = buffer.getInt(position + 4);
                } else if (chunk == 0x61746164) {
                    if (channels <= 0 || rate < 8000) {
                        return null;
                    }
                    final int end = size <= 0 ? bytes.length : Math.min(bytes.length, position + size);
                    final int frames = (end - position) / 2 / channels;
                    if (frames < rate / 5) {
                        return null;
                    }
                    final float[] result = new float[frames];
                    for (int i = 0; i < frames; i++) {
                        result[i] = buffer.getShort(position + i * 2 * channels) / 32768f;
                    }
                    return new Sample(result, rate, language);
                }
                if (size < 0) {
                    return null;
                }
                position += size + (size & 1);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return null;
    }

    private static Sample synthesize() {
        final int rate = 24000;
        final float[] result = new float[(int) (rate * 2.4)];
        double phase = 0;
        for (int i = 0; i < result.length; i++) {
            final double t = (double) i / rate;
            final double syllable = Math.sin(Math.PI * (t % 0.4) / 0.4);
            final double pitch = 140 + 30 * Math.sin(2 * Math.PI * 0.8 * t);
            phase += 2 * Math.PI * pitch / rate;
            double value = 0;
            for (int h = 1; h <= 12; h++) {
                final double formant = Math.exp(-Math.pow((h * pitch - 700) / 400, 2)) + 0.6 * Math.exp(-Math.pow((h * pitch - 1200) / 500, 2)) + 0.15;
                value += Math.sin(phase * h) * formant / h;
            }
            result[i] = (float) (value * 0.25 * syllable);
        }
        return new Sample(result, rate, null);
    }

    private static float[] music(float[] voice, int rate) {
        final int start = voice.length + (int) (rate * 0.3);
        final float[] result = Arrays.copyOf(voice, start + rate * 2);
        int noise = 0x12345678;
        for (int i = 0; i < rate * 2; i++) {
            final double t = (double) i / rate;
            final double bass = Math.sin(2 * Math.PI * 55 * t) * Math.exp(-(t % 0.5) * 6) * 0.5;
            final double chord = (Math.sin(2 * Math.PI * 220 * t) + Math.sin(2 * Math.PI * 277.18 * t) + Math.sin(2 * Math.PI * 329.63 * t)) * 0.08;
            noise ^= noise << 13;
            noise ^= noise >>> 17;
            noise ^= noise << 5;
            final double hat = noise / (double) Integer.MAX_VALUE * Math.exp(-(t % 0.25) * 60) * 0.12;
            result[start + i] = (float) (bass + chord + hat);
        }
        return result;
    }

    private static short[] render(float[] source, int rate, boolean processed) {
        float[] samples = source.clone();
        final float[] gains = Equalizer.previewGains();
        if (processed) {
            VoiceChain.apply(VoicePresets.params(VoicePresets.selected()), samples, rate);
        }
        if (gains != null) {
            samples = music(samples, rate);
            if (processed) {
                Equalizer.applyOffline(gains, samples, rate);
            }
        }
        float peak = 0;
        for (float value : samples) {
            peak = Math.max(peak, Math.abs(value));
        }
        final float scale = peak > 0 ? Math.min(4, 0.9f / peak) : 1;
        final short[] result = new short[samples.length];
        for (int i = 0; i < result.length; i++) {
            result[i] = (short) (Math.max(-1, Math.min(1, samples[i] * scale)) * 32767);
        }
        return result;
    }
}
