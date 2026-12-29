package org.puregram.voice;

import static org.puregram.core.PureStrings.get;

import android.content.Context;

import org.puregram.core.Setting;
import org.puregram.messages.Translation;
import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.Dictation.SpeechSettingsActivity;

import java.util.Locale;

public final class VoiceScreens {

    public static final String[] LANGUAGES = {"en", "ru", "uk", "be", "kk", "uz", "de", "fr", "es", "it", "pt", "pl", "tr", "ar", "fa", "he", "hi", "id", "ja", "ko", "zh"};

    private VoiceScreens() {
    }

    private static String number(double value) {
        final double rounded = Math.round(value * 10) / 10d;
        return rounded == Math.rint(rounded) ? String.valueOf((long) rounded) : String.format(Locale.US, "%.1f", rounded);
    }

    private static String signed(double value) {
        final String text = number(Math.abs(value));
        return "0".equals(text) ? text : (value > 0 ? "+" : "\u2212") + text;
    }

    private static CharSequence percent(double value) {
        return get("voice.unit.percent", "value", Math.round(value));
    }

    private static CharSequence signedPercent(double value) {
        return get("voice.unit.percent", "value", signed(value));
    }

    private static CharSequence decibels(double value) {
        return get("voice.unit.decibels", "value", signed(value));
    }

    private static void percents(Rows rows, Setting.Num setting, String key) {
        rows.slider(setting, get(key), 0, 100, 5, VoiceScreens::percent);
    }

    private static void decibelRow(Rows rows, Setting.Num setting, String key) {
        rows.slider(setting, get(key), -12, 12, 1, VoiceScreens::decibels);
    }

    static String[] titles(String[] values, String prefix) {
        final String[] result = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = get(prefix + values[i]);
        }
        return result;
    }

    public static void languages(Rows rows, Setting.Str setting, CharSequence title, String same, String[] codes) {
        final String[] values = new String[codes.length + 1];
        final String[] names = new String[codes.length + 1];
        values[0] = "";
        names[0] = same;
        for (int i = 0; i < codes.length; i++) {
            values[i + 1] = codes[i];
            names[i + 1] = Translation.name(codes[i]);
        }
        rows.choice(setting, title, null, values, names);
    }

    public static class Main extends PureScreen {

        private VoicePreview preview;

        @Override
        public CharSequence getTitle() {
            return get("menu.tab.media.voice");
        }

        @Override
        public void build(Rows rows) {
            final Context context = getParentActivity();
            if (context != null) {
                if (preview == null) {
                    preview = new VoicePreview(context, getResourceProvider());
                }
                preview.update();
                rows.view(preview);
                rows.gap();
            }

            rows.header(get("voice.menu.morphHeader"));
            rows.toggle(VoiceSettings.morph, get("voice.menu.morph"), get("voice.menu.morphInfo")).keywords(get("voice.menu.keywordMorph") + " " + get("voice.menu.keywordAnonymous"));
            if (VoiceSettings.morph.get()) {
                final String[] presets = new String[VoicePresets.ALL.length];
                for (int i = 0; i < presets.length; i++) {
                    presets[i] = VoicePresets.title(VoicePresets.ALL[i]);
                }
                rows.choice(VoiceSettings.preset, get("voice.menu.preset"), VoicePresets.info(VoicePresets.selected()), VoicePresets.ALL, presets);
                rows.toggle(VoiceSettings.inVoiceMessages, get("voice.menu.morphVoiceMessages"), get("voice.menu.morphVoiceMessagesInfo"));
                rows.toggle(VoiceSettings.inRoundVideos, get("voice.menu.morphRoundVideos"), null);
                rows.toggle(VoiceSettings.inCalls, get("voice.menu.morphCalls"), get("voice.menu.morphCallsInfo"));
            }
            rows.link(get("voice.custom.title"), get("voice.menu.customInfo"), Custom::new).value(VoicePresets.CUSTOM.equals(VoicePresets.selected()) ? get("voice.menu.selected") : null);
            rows.footer(get("voice.menu.morphFooter"));

            rows.header(get("voice.eq.header"));
            rows.toggle(VoiceSettings.equalizer, get("voice.eq.enabled"), null).keywords(get("voice.eq.keyword"));
            if (VoiceSettings.equalizer.get()) {
                final String[] presets = new String[Equalizer.PRESETS.length];
                for (int i = 0; i < presets.length; i++) {
                    presets[i] = Equalizer.presetTitle(Equalizer.PRESETS[i]);
                }
                rows.choice(VoiceSettings.equalizerPreset, get("voice.eq.preset"), null, Equalizer.PRESETS, presets);
                rows.toggle(VoiceSettings.equalizeAudio, get("voice.eq.audio"), null);
                rows.toggle(VoiceSettings.equalizeRoundVideos, get("voice.eq.roundVideos"), null);
                rows.toggle(VoiceSettings.equalizeVideos, get("voice.eq.videos"), null);
            }
            rows.link(get("voice.eq.bandsTitle"), get("voice.eq.bandsSubtitle"), Bands::new);
            rows.footer(get("voice.eq.footer"));

            rows.header(get("voice.transcription.header"));
            rows.toggle(VoiceSettings.wordBubbles, get("voice.transcription.wordBubbles"), get("voice.transcription.wordBubblesInfo")).keywords(get("voice.transcription.keyword"));
            rows.toggle(VoiceSettings.autoTranscribe, get("voice.autoTranscribe.enabled"), get("voice.autoTranscribe.enabledInfo"));
            if (VoiceSettings.autoTranscribe.get()) {
                rows.toggle(VoiceSettings.autoTranscribeRound, get("voice.autoTranscribe.roundVideos"), null);
                rows.choice(VoiceSettings.autoTranscribeFormat, get("voice.autoTranscribe.format"), null, AutoTranscription.FORMATS, titles(AutoTranscription.FORMATS, "voice.format."));
                rows.toggle(VoiceSettings.autoTranscribeTranslate, get("voice.autoTranscribe.translate"), null);
                if (VoiceSettings.autoTranscribeTranslate.get()) {
                    languages(rows, VoiceSettings.autoTranscribeLanguage, get("voice.autoTranscribe.language"), get("voice.autoTranscribe.languageTelegram"), LANGUAGES);
                }
            }
            rows.link(get("android.voice.models"), get("android.voice.modelsInfo"), SpeechSettingsActivity::new);
            rows.footer(get(UserConfig.getInstance(rows.account).isPremium() ? "voice.transcription.footerPremium" : "voice.transcription.footerApple"));

            rows.header(get("voice.playback.header"));
            rows.toggle(VoiceSettings.noAutoplay, get("voice.playback.disableAutoplay"), get("voice.playback.disableAutoplayInfo"));
            rows.toggle(VoiceSettings.builtInMicrophone, get("voice.playback.builtInMicrophone"), get("voice.playback.builtInMicrophoneInfo")).keywords(get("voice.playback.keywordMicrophone"));
            rows.toggle(!SharedConfig.pauseMusicOnRecord, get("voice.playback.keepMusic"), get("voice.playback.keepMusicInfo"), value -> {
                if (SharedConfig.pauseMusicOnRecord == value) {
                    SharedConfig.togglePauseMusicOnRecord();
                }
                update();
            });
            rows.footer(get("voice.playback.footer"));
        }
    }

    public static class Bands extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("voice.eq.bandsTitle");
        }

        @Override
        public void build(Rows rows) {
            rows.footer(get("voice.eq.bandsInfo"));
            for (int i = 0; i < VoiceSettings.bands.length; i++) {
                rows.slider(VoiceSettings.bands[i], Equalizer.bandTitle(i), -12, 12, 1, VoiceScreens::decibels);
            }
            rows.footer(get("voice.eq.bandsFooter"));
        }
    }

    public static class Custom extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("voice.custom.title");
        }

        @Override
        public void build(Rows rows) {
            rows.footer(get("voice.custom.info"));
            final String name = VoiceSettings.customName.get();
            rows.action(get("voice.custom.name"), null, () -> Prompt.show(this, get("voice.custom.name"), null, get("voice.custom.namePrompt"), name, 32, false, value -> VoiceSettings.customName.set(value.trim()))).value(name.isEmpty() ? null : name);
            if (!VoicePresets.CUSTOM.equals(VoicePresets.selected())) {
                rows.action(get("voice.custom.use"), null, () -> VoiceSettings.preset.set(VoicePresets.CUSTOM));
            }
            rows.gap();

            rows.header(get("voice.custom.pitchHeader"));
            rows.slider(VoiceSettings.pitch, get("voice.custom.pitch"), -12, 12, 0.5, value -> get("voice.unit.semitones", "value", signed(value)));
            rows.slider(VoiceSettings.timbre, get("voice.custom.timbre"), -100, 100, 5, VoiceScreens::signedPercent);
            percents(rows, VoiceSettings.vibratoDepth, "voice.custom.vibratoDepth");
            rows.slider(VoiceSettings.vibratoRate, get("voice.custom.vibratoRate"), 0, 12, 0.5, value -> get("voice.eq.hertz", "value", number(value)));
            rows.footer(get("voice.custom.pitchFooter"));

            rows.header(get("voice.custom.toneHeader"));
            decibelRow(rows, VoiceSettings.bass, "voice.custom.bass");
            decibelRow(rows, VoiceSettings.mid, "voice.custom.mid");
            decibelRow(rows, VoiceSettings.treble, "voice.custom.treble");
            rows.toggle(VoiceSettings.telephone, get("voice.custom.telephone"), null);
            rows.gap();

            rows.header(get("voice.custom.effectsHeader"));
            percents(rows, VoiceSettings.distortion, "voice.custom.distortion");
            percents(rows, VoiceSettings.reverb, "voice.custom.reverb");
            percents(rows, VoiceSettings.echo, "voice.custom.echo");
            percents(rows, VoiceSettings.breathiness, "voice.custom.breathiness");
            percents(rows, VoiceSettings.compression, "voice.custom.compression");
            rows.gap();

            rows.header(get("voice.custom.modulationHeader"));
            percents(rows, VoiceSettings.chorus, "voice.custom.chorus");
            percents(rows, VoiceSettings.flanger, "voice.custom.flanger");
            rows.slider(VoiceSettings.ringMod, get("voice.custom.ringMod"), 0, 1000, 10, value -> value < 1 ? get("voice.unit.off") : get("voice.eq.hertz", "value", Math.round(value)));
            rows.slider(VoiceSettings.bitcrush, get("voice.custom.bitcrush"), 2, 16, 1, value -> value >= 15.5 ? get("voice.unit.off") : get("voice.unit.bits", "value", Math.round(value)));
            rows.gap();

            rows.header(get("voice.custom.mixHeader"));
            decibelRow(rows, VoiceSettings.gain, "voice.custom.gain");
            percents(rows, VoiceSettings.wet, "voice.custom.wet");
            rows.action(get("voice.custom.reset"), null, () -> {
                for (Setting<?> setting : VoiceSettings.CUSTOM) {
                    setting.reset(currentAccount);
                }
            }).red();
            rows.footer(get("voice.custom.mixFooter"));
        }
    }
}
