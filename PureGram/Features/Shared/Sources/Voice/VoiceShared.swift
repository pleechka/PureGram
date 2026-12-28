import Foundation
import PGCore

/// The part of PGVoice that the extensions (notification service, share) also link: settings with
/// `.extensions`, NSE handlers, attribute declarations. Owner: W3-1.
///
/// The voice settings are declared here rather than in PGVoice because upstream modules below the
/// feature layer read them on their hot paths (TelegramUI: the recorder and the playlist; the bubble
/// nodes: word bubbles). Reading is a snapshot load (PGCore), nothing else.
public enum PGVoiceShared {
    /// Called from `PGFeaturesShared.registerForApp()` and `.registerForExtension()`; check
    /// `PGCore.environment?.process` for what only one of them needs.
    public static func register() {
        PGVoiceSettings.declare()
        PGVoiceMessageAttributes.register()
    }
}

/// Every setting of the «Голос» zone, declared once. User switches are off by default; the «where to
/// apply» switches only act under their master switch, so the master alone gives a working default.
public enum PGVoiceSettings {
    // MARK: Voice changer

    public static let morphEnabled = PGSetting<Bool>("voice.morph.enabled", default: false)
    /// Preset id: anonymous, female, male, child, robot, custom (`PGVoicePresetID`).
    public static let morphPreset = PGSetting<String>("voice.morph.preset", default: "anonymous")
    public static let morphVoiceMessages = PGSetting<Bool>("voice.morph.voiceMessages", default: true)
    public static let morphRoundVideos = PGSetting<Bool>("voice.morph.roundVideos", default: true)
    public static let morphCalls = PGSetting<Bool>("voice.morph.calls", default: false)

    // MARK: «Свой голос» (user units, see PGVoiceParams)

    public static let customName = PGSetting<String>("voice.custom.name", default: "")
    /// Semitones −12…12.
    public static let customPitch = PGSetting<Double>("voice.custom.pitch", default: 0.0)
    /// −100…100 %.
    public static let customTimbre = PGSetting<Double>("voice.custom.timbre", default: 0.0)
    /// dB −12…12.
    public static let customBass = PGSetting<Double>("voice.custom.bass", default: 0.0)
    public static let customMid = PGSetting<Double>("voice.custom.mid", default: 0.0)
    public static let customTreble = PGSetting<Double>("voice.custom.treble", default: 0.0)
    public static let customGain = PGSetting<Double>("voice.custom.gain", default: 0.0)
    /// 0…100 %.
    public static let customDistortion = PGSetting<Double>("voice.custom.distortion", default: 0.0)
    public static let customReverb = PGSetting<Double>("voice.custom.reverb", default: 0.0)
    public static let customEcho = PGSetting<Double>("voice.custom.echo", default: 0.0)
    public static let customCompression = PGSetting<Double>("voice.custom.compression", default: 0.0)
    public static let customBreathiness = PGSetting<Double>("voice.custom.breathiness", default: 0.0)
    public static let customChorus = PGSetting<Double>("voice.custom.chorus", default: 0.0)
    public static let customFlanger = PGSetting<Double>("voice.custom.flanger", default: 0.0)
    public static let customVibratoDepth = PGSetting<Double>("voice.custom.vibratoDepth", default: 0.0)
    public static let customWet = PGSetting<Double>("voice.custom.wet", default: 100.0)
    /// Hz 0…12.
    public static let customVibratoRate = PGSetting<Double>("voice.custom.vibratoRate", default: 5.0)
    /// Hz 0…1000, 0 = off.
    public static let customRingMod = PGSetting<Double>("voice.custom.ringMod", default: 0.0)
    /// Bits 2…16, 16 = off.
    public static let customBitcrush = PGSetting<Double>("voice.custom.bitcrush", default: 16.0)
    public static let customTelephone = PGSetting<Bool>("voice.custom.telephone", default: false)

    // MARK: Playback equalizer

    public static let eqEnabled = PGSetting<Bool>("voice.eq.enabled", default: false)
    /// flat, bass, vocal, treble, custom.
    public static let eqPreset = PGSetting<String>("voice.eq.preset", default: "flat")
    /// dB −12…12; 60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz.
    public static let eqBand0 = PGSetting<Double>("voice.eq.band0", default: 0.0)
    public static let eqBand1 = PGSetting<Double>("voice.eq.band1", default: 0.0)
    public static let eqBand2 = PGSetting<Double>("voice.eq.band2", default: 0.0)
    public static let eqBand3 = PGSetting<Double>("voice.eq.band3", default: 0.0)
    public static let eqBand4 = PGSetting<Double>("voice.eq.band4", default: 0.0)
    public static let eqAudio = PGSetting<Bool>("voice.eq.audio", default: true)
    public static let eqRoundVideos = PGSetting<Bool>("voice.eq.roundVideos", default: true)
    public static let eqVideos = PGSetting<Bool>("voice.eq.videos", default: true)

    public static var eqBands: [PGSetting<Double>] {
        return [PGVoiceSettings.eqBand0, PGVoiceSettings.eqBand1, PGVoiceSettings.eqBand2, PGVoiceSettings.eqBand3, PGVoiceSettings.eqBand4]
    }

    // MARK: Transcription (the engine has no setting: owner's decision 2026-10-21)

    public static let wordBubbles = PGSetting<Bool>("voice.wordBubbles", default: false)
    public static let autoTranscribe = PGSetting<Bool>("voice.autoTranscribe.enabled", default: false)
    public static let autoTranscribeRoundVideos = PGSetting<Bool>("voice.autoTranscribe.roundVideos", default: false)
    /// plain, quote, bold, italic, underline, strikethrough, monospace, spoiler.
    public static let autoTranscribeFormat = PGSetting<String>("voice.autoTranscribe.format", default: "quote")
    public static let autoTranscribeTranslate = PGSetting<Bool>("voice.autoTranscribe.translate", default: false)
    /// Language code of the translation; "" = the language of Telegram's interface.
    public static let autoTranscribeLanguage = PGSetting<String>("voice.autoTranscribe.language", default: "")

    // MARK: Playback and recording

    /// Do not play the next unheard voice message / round video after the current one ends.
    public static let disableAutoplay = PGSetting<Bool>("voice.disableAutoplay", default: false)
    /// Record voice messages and round videos with the built-in microphone even with a headset (SG-F3).
    public static let builtInMicrophone = PGSetting<Bool>("voice.builtInMicrophone", default: false)
    /// Mirror of the upstream `MediaInputSettings.pauseMusicOnRecording` (inverted) so the menu row
    /// redraws when Data & Storage changes it. Upstream stays the only source of truth.
    public static let keepMusicMirror = PGSetting<Bool>("voice.keepMusicMirror", default: false, flags: [.noExport])

    static func declare() {
        let _ = PGVoiceSettings.morphEnabled
        let _ = PGVoiceSettings.morphPreset
        let _ = PGVoiceSettings.morphVoiceMessages
        let _ = PGVoiceSettings.morphRoundVideos
        let _ = PGVoiceSettings.morphCalls
        let _ = PGVoiceSettings.customName
        let _ = PGVoiceSettings.customPitch
        let _ = PGVoiceSettings.customTimbre
        let _ = PGVoiceSettings.customBass
        let _ = PGVoiceSettings.customMid
        let _ = PGVoiceSettings.customTreble
        let _ = PGVoiceSettings.customGain
        let _ = PGVoiceSettings.customDistortion
        let _ = PGVoiceSettings.customReverb
        let _ = PGVoiceSettings.customEcho
        let _ = PGVoiceSettings.customCompression
        let _ = PGVoiceSettings.customBreathiness
        let _ = PGVoiceSettings.customChorus
        let _ = PGVoiceSettings.customFlanger
        let _ = PGVoiceSettings.customVibratoDepth
        let _ = PGVoiceSettings.customWet
        let _ = PGVoiceSettings.customVibratoRate
        let _ = PGVoiceSettings.customRingMod
        let _ = PGVoiceSettings.customBitcrush
        let _ = PGVoiceSettings.customTelephone
        let _ = PGVoiceSettings.eqEnabled
        let _ = PGVoiceSettings.eqPreset
        let _ = PGVoiceSettings.eqBand0
        let _ = PGVoiceSettings.eqBand1
        let _ = PGVoiceSettings.eqBand2
        let _ = PGVoiceSettings.eqBand3
        let _ = PGVoiceSettings.eqBand4
        let _ = PGVoiceSettings.eqAudio
        let _ = PGVoiceSettings.eqRoundVideos
        let _ = PGVoiceSettings.eqVideos
        let _ = PGVoiceSettings.wordBubbles
        let _ = PGVoiceSettings.autoTranscribe
        let _ = PGVoiceSettings.autoTranscribeRoundVideos
        let _ = PGVoiceSettings.autoTranscribeFormat
        let _ = PGVoiceSettings.autoTranscribeTranslate
        let _ = PGVoiceSettings.autoTranscribeLanguage
        let _ = PGVoiceSettings.disableAutoplay
        let _ = PGVoiceSettings.builtInMicrophone
        let _ = PGVoiceSettings.keepMusicMirror
    }
}

/// An effect the voice recorder runs over every captured block before the waveform and the encoder
/// see it, so the real voice is never written anywhere. Created once per recording (recorder queue).
public protocol PGVoiceRecordingEffect: AnyObject {
    /// Mono Int16 samples, processed in place; the length never changes. Recorder queue.
    func process(_ samples: UnsafeMutablePointer<Int16>, count: Int, sampleRate: Int)
}

public enum PGVoiceRecordingHooks {
    /// Provider (first non-nil wins), asked when a voice message recording starts. PGVoice.
    public static let effect = PGHookPoint<() -> PGVoiceRecordingEffect?>("voice.recordingEffect")

    /// `ManagedAudioRecorderContext.init`. Without handlers: nil, upstream behaviour.
    public static func makeEffect() -> PGVoiceRecordingEffect? {
        if PGVoiceRecordingHooks.effect.isEmpty {
            return nil
        }
        for handler in PGVoiceRecordingHooks.effect.handlers {
            if let effect = handler() {
                return effect
            }
        }
        return nil
    }

    /// `SharedMediaPlayer.setActionAtEnd`: stop after a voice message / round video instead of
    /// playing the next unheard one.
    public static var disablesNextVoiceAutoplay: Bool {
        return PGVoiceSettings.disableAutoplay.value
    }
}
