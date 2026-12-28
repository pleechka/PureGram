import Foundation
import PGCore
import PGFeaturesShared
import PGVoiceDSP

/// The voice changer's presets. One parameter set drives the same C graph on all three paths
/// (voice messages, round videos, calls), so a preset sounds the same everywhere.
enum PGVoicePresetID: String, CaseIterable {
    case anonymous
    case female
    case male
    case child
    case robot
    case custom

    var title: String {
        switch self {
        case .anonymous:
            return PGStrings.Voice.Preset.anonymous
        case .female:
            return PGStrings.Voice.Preset.female
        case .male:
            return PGStrings.Voice.Preset.male
        case .child:
            return PGStrings.Voice.Preset.child
        case .robot:
            return PGStrings.Voice.Preset.robot
        case .custom:
            let name = PGVoiceSettings.customName.value.trimmingCharacters(in: .whitespacesAndNewlines)
            return name.isEmpty ? PGStrings.Voice.Preset.custom : name
        }
    }

    var subtitle: String {
        switch self {
        case .anonymous:
            return PGStrings.Voice.Preset.anonymousInfo
        case .female:
            return PGStrings.Voice.Preset.femaleInfo
        case .male:
            return PGStrings.Voice.Preset.maleInfo
        case .child:
            return PGStrings.Voice.Preset.childInfo
        case .robot:
            return PGStrings.Voice.Preset.robotInfo
        case .custom:
            return PGStrings.Voice.Preset.customInfo
        }
    }
}

/// Where a voice is changed. The anonymous mode (W3-2) overrides all three for its account.
enum PGVoiceScope {
    case voiceMessages
    case roundVideos
    case calls
}

enum PGVoicePresets {
    static func params(for preset: PGVoicePresetID) -> PGVoiceParams {
        var p = PGVoiceParams()
        PGVoiceParamsSetIdentity(&p)
        switch preset {
        case .anonymous:
            // Lower and darker, compressed, with breath and a slow random drift of the pitch: the drift is
            // the «hardening» against simply shifting the voice back, now in audible units.
            p.pitchSemitones = -3.5
            p.timbre = -0.35
            p.bassDb = 2.0
            p.trebleDb = -2.0
            p.distortion = 0.18
            p.reverbMix = 0.12
            p.reverbSize = 0.35
            p.jitter = 0.6
            p.breathiness = 0.15
            p.compression = 0.45
        case .female:
            p.pitchSemitones = 5.0
            p.timbre = 0.45
            p.trebleDb = 2.0
            p.reverbMix = 0.04
        case .male:
            p.pitchSemitones = -3.5
            p.timbre = -0.45
            p.bassDb = 3.0
            p.reverbMix = 0.03
        case .child:
            p.pitchSemitones = 7.0
            p.timbre = 0.65
            p.trebleDb = 3.0
            p.reverbMix = 0.05
        case .robot:
            p.ringModHz = 55.0
            p.ringModMix = 0.65
            p.distortion = 0.35
            p.bitcrushBits = 10.0
            p.telephone = 0.3
            p.reverbMix = 0.18
            p.reverbSize = 0.3
            p.echoMix = 0.12
            p.echoDelayMs = 70.0
            p.echoFeedback = 0.25
            p.compression = 0.5
        case .custom:
            p = PGVoicePresets.customParams()
        }
        return p
    }

    static func customParams() -> PGVoiceParams {
        var p = PGVoiceParams()
        PGVoiceParamsSetIdentity(&p)
        p.pitchSemitones = Float(PGVoiceSettings.customPitch.value)
        p.timbre = Float(PGVoiceSettings.customTimbre.value / 100.0)
        p.bassDb = Float(PGVoiceSettings.customBass.value)
        p.midDb = Float(PGVoiceSettings.customMid.value)
        p.trebleDb = Float(PGVoiceSettings.customTreble.value)
        p.gainDb = Float(PGVoiceSettings.customGain.value)
        p.distortion = Float(PGVoiceSettings.customDistortion.value / 100.0)
        p.reverbMix = Float(PGVoiceSettings.customReverb.value / 100.0)
        p.reverbSize = 0.5
        p.echoMix = Float(PGVoiceSettings.customEcho.value / 100.0)
        p.echoDelayMs = 180.0
        p.echoFeedback = 0.3
        p.compression = Float(PGVoiceSettings.customCompression.value / 100.0)
        p.breathiness = Float(PGVoiceSettings.customBreathiness.value / 100.0)
        p.chorus = Float(PGVoiceSettings.customChorus.value / 100.0)
        p.flanger = Float(PGVoiceSettings.customFlanger.value / 100.0)
        p.vibratoRateHz = Float(PGVoiceSettings.customVibratoRate.value)
        p.vibratoDepth = Float(PGVoiceSettings.customVibratoDepth.value / 100.0)
        p.ringModHz = Float(PGVoiceSettings.customRingMod.value)
        p.ringModMix = p.ringModHz > 0.0 ? 0.7 : 0.0
        p.bitcrushBits = Float(PGVoiceSettings.customBitcrush.value)
        p.telephone = PGVoiceSettings.customTelephone.value ? 1.0 : 0.0
        p.wet = Float(PGVoiceSettings.customWet.value / 100.0)
        return p
    }

    /// The selected preset (an unknown stored value falls back to the default, so the master switch
    /// always has something to apply — the old «on, but nothing chosen» state cannot happen).
    static var selectedPreset: PGVoicePresetID {
        return PGVoicePresetID(rawValue: PGVoiceSettings.morphPreset.value) ?? .anonymous
    }

    /// What to apply now on this path for this account, or nil (the sound stays untouched). Reads
    /// snapshots only. The anonymous mode wins over the user's own choice and needs no master switch.
    static func effectiveParams(scope: PGVoiceScope, account: PGAccountID?) -> PGVoiceParams? {
        if let account, let anonymous = PGAnonymousMode.voicePreset(for: account), let preset = PGVoicePresetID(rawValue: anonymous) {
            return PGVoicePresets.nonIdentity(PGVoicePresets.params(for: preset))
        }
        guard PGVoiceSettings.morphEnabled.value else {
            return nil
        }
        switch scope {
        case .voiceMessages:
            guard PGVoiceSettings.morphVoiceMessages.value else {
                return nil
            }
        case .roundVideos:
            guard PGVoiceSettings.morphRoundVideos.value else {
                return nil
            }
        case .calls:
            guard PGVoiceSettings.morphCalls.value else {
                return nil
            }
        }
        return PGVoicePresets.nonIdentity(PGVoicePresets.params(for: PGVoicePresets.selectedPreset))
    }

    static func nonIdentity(_ params: PGVoiceParams) -> PGVoiceParams? {
        var params = params
        return PGVoiceParamsIsIdentity(&params) ? nil : params
    }

    /// Byte image of a parameter set: equal sets need no new chain.
    static func fingerprint(_ params: PGVoiceParams?) -> Data? {
        guard var params else {
            return nil
        }
        return withUnsafeBytes(of: &params) { Data($0) }
    }
}
