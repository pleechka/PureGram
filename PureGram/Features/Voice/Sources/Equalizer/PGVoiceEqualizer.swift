import Foundation
import SwiftSignalKit
import PGCore
import PGFeaturesShared
import PGVoiceDSP

/// The playback equalizer's control side: publishes the gains to the C core (`PGAudioEqualizerSetParameters`)
/// when they change and keeps the preset and the bands consistent. The renderers (MediaPlayer, the video
/// player ChunkMediaPlayerV2 — videos and round videos stay on their upstream player) pick changes up on
/// their next block without resetting their filters, so a change does not click.
enum PGVoiceEqualizer {
    enum Preset: String, CaseIterable {
        case flat
        case bass
        case vocal
        case treble
        case custom

        var gains: [Double]? {
            switch self {
            case .flat:
                return [0.0, 0.0, 0.0, 0.0, 0.0]
            case .bass:
                return [8.0, 5.0, 0.0, -1.0, -2.0]
            case .vocal:
                return [-2.0, 0.0, 6.0, 4.0, -1.0]
            case .treble:
                return [-3.0, -1.0, 0.0, 5.0, 8.0]
            case .custom:
                return nil
            }
        }

        var title: String {
            switch self {
            case .flat:
                return PGStrings.Voice.Eq.presetFlat
            case .bass:
                return PGStrings.Voice.Eq.presetBass
            case .vocal:
                return PGStrings.Voice.Eq.presetVocal
            case .treble:
                return PGStrings.Voice.Eq.presetTreble
            case .custom:
                return PGStrings.Voice.Eq.presetCustom
            }
        }
    }

    private static var disposable: Disposable?
    private static var lastPublished: [Float]?
    private static var lastPreset: String?
    /// The bands of a newly chosen preset are being written. The revision is delivered synchronously
    /// on the main thread, so every band written re-enters `syncPresetAndBands` while the others
    /// still hold the old values: without this the first band «moved by hand» turned the preset
    /// into «Свой» at once.
    private static var isApplyingPreset = false

    static var currentGains: [Double] {
        return PGVoiceSettings.eqBands.map { $0.value }
    }

    /// Main thread, from `register()`: one subscription for the lifetime of the process.
    static func start() {
        if PGVoiceEqualizer.disposable != nil {
            return
        }
        PGVoiceEqualizer.lastPreset = PGVoiceSettings.eqPreset.value
        PGVoiceEqualizer.publish()
        PGVoiceEqualizer.disposable = (PGSettingsStore.shared.revision
        |> deliverOnMainQueue).start(next: { _ in
            if PGVoiceEqualizer.isApplyingPreset {
                // The outer pass publishes once every band is written.
                return
            }
            PGVoiceEqualizer.syncPresetAndBands()
            PGVoiceEqualizer.publish()
        })
    }

    /// A newly chosen preset sets the bands; a band moved by hand turns the preset into «Свой».
    private static func syncPresetAndBands() {
        let preset = PGVoiceSettings.eqPreset.value
        let bands = PGVoiceEqualizer.currentGains
        if preset != PGVoiceEqualizer.lastPreset {
            PGVoiceEqualizer.lastPreset = preset
            if let gains = Preset(rawValue: preset)?.gains, gains != bands {
                PGVoiceEqualizer.isApplyingPreset = true
                for (index, setting) in PGVoiceSettings.eqBands.enumerated() {
                    setting.set(gains[index])
                }
                PGVoiceEqualizer.isApplyingPreset = false
            }
        } else if let gains = Preset(rawValue: preset)?.gains, gains != bands {
            PGVoiceEqualizer.lastPreset = Preset.custom.rawValue
            PGVoiceSettings.eqPreset.set(Preset.custom.rawValue)
        }
    }

    private static func publish() {
        let enabled = PGVoiceSettings.eqEnabled.value
        let gains = PGVoiceEqualizer.currentGains.map { Float($0) }
        let audio = enabled && PGVoiceSettings.eqAudio.value
        let roundVideo = enabled && PGVoiceSettings.eqRoundVideos.value
        let video = enabled && PGVoiceSettings.eqVideos.value
        let snapshot = gains + [audio ? 1.0 : 0.0, roundVideo ? 1.0 : 0.0, video ? 1.0 : 0.0]
        if snapshot == PGVoiceEqualizer.lastPublished {
            return
        }
        PGVoiceEqualizer.lastPublished = snapshot
        gains.withUnsafeBufferPointer { buffer in
            if let base = buffer.baseAddress {
                PGAudioEqualizerSetParameters(base, audio, roundVideo, video)
            }
        }
    }

    /// For the menu preview: the gains that are in effect for a preview (nil = off).
    static func previewGains() -> [Float]? {
        guard PGVoiceSettings.eqEnabled.value else {
            return nil
        }
        let gains = PGVoiceEqualizer.currentGains.map { Float($0) }
        return gains.contains(where: { abs($0) > 0.05 }) ? gains : nil
    }

    static func bandTitle(_ index: Int) -> String {
        let frequency = PGAudioEqualizerBandFrequency(Int32(index))
        if frequency >= 1000.0 {
            let kilohertz = Double(frequency) / 1000.0
            let formatted = kilohertz.truncatingRemainder(dividingBy: 1.0) == 0.0 ? String(Int(kilohertz)) : String(format: "%.1f", kilohertz)
            return PGStrings.Voice.Eq.kilohertz(value: formatted)
        }
        return PGStrings.Voice.Eq.hertz(value: String(Int(frequency)))
    }
}
