import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import PromptUI
import PGCore
import PGSettingsUI
import PGFeaturesShared

/// «Медиа и звонки › Голос». Section orders on the skeleton tab start at 300 (100 = preview, 200 = main).
enum PGVoiceMenu {
    static let customTab = PGMenuTabID("voice.custom")
    static let bandsTab = PGMenuTabID("voice.eqBands")

    static let morphSection = PGMenuSectionID("voice.morph")
    static let eqSection = PGMenuSectionID("voice.eq")
    static let transcriptionSection = PGMenuSectionID("voice.transcription")
    static let playbackSection = PGMenuSectionID("voice.playback")

    static func register() {
        PGVoiceMenu.registerPreview()
        PGVoiceMenu.registerMorph()
        PGVoiceMenu.registerCustomVoice()
        PGVoiceMenu.registerEqualizer()
        PGVoiceMenu.registerTranscription()
        PGVoiceMenu.registerPlayback()
    }

    private static func toggle(_ id: String, section: PGMenuSectionID, order: Int, setting: PGSetting<Bool>, title: @escaping () -> String, subtitle: (() -> String)? = nil, isVisible: ((PGMenuContext) -> Bool)? = nil, keywords: @escaping () -> [String] = { [] }) -> PGMenuRow {
        return PGMenuRow(id: id, section: section, order: order, title: title, subtitle: subtitle, kind: .toggle(.global(setting)), isVisible: isVisible, searchKeywords: keywords)
    }

    private static func slider(_ id: String, section: PGMenuSectionID, order: Int, setting: PGSetting<Double>, range: ClosedRange<Double>, step: Double, title: @escaping () -> String, format: @escaping (Double) -> String) -> PGMenuRow {
        return PGMenuRow(id: id, section: section, order: order, title: title, kind: .slider(.global(setting), range: range, step: step, format: format))
    }

    static func signed(_ value: Double, decimals: Bool = false) -> String {
        let rounded = decimals ? (value * 10.0).rounded() / 10.0 : value.rounded()
        let text: String
        if decimals && rounded.truncatingRemainder(dividingBy: 1.0) != 0.0 {
            text = String(format: "%.1f", abs(rounded))
        } else {
            text = String(Int(abs(rounded)))
        }
        if rounded > 0.0 {
            return "+" + text
        } else if rounded < 0.0 {
            return "−" + text
        }
        return text
    }

    static func percent(_ value: Double) -> String {
        return PGStrings.Voice.Unit.percent(value: String(Int(value.rounded())))
    }

    // MARK: Preview

    private static func registerPreview() {
        PGMenuRegistry.register(PGMenuRow(id: "voice.preview", section: .preview(of: .mediaVoice), order: 100, title: { "" }, kind: .preview(.custom(height: 138.0, make: { _ in
            return PGVoicePreviewView(frame: .zero)
        }))))
    }

    // MARK: Voice changer

    private static func registerMorph() {
        let screen = PGMenuScreenID.tab(.mediaVoice)
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGVoiceMenu.morphSection, screen: screen, order: 300, header: { PGStrings.Voice.Menu.morphHeader }, footer: { _ in
            return PGStrings.Voice.Menu.morphFooter
        }))
        let morphOn: (PGMenuContext) -> Bool = { _ in
            return PGVoiceSettings.morphEnabled.value
        }
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.morph.enabled", section: PGVoiceMenu.morphSection, order: 100, setting: PGVoiceSettings.morphEnabled, title: { PGStrings.Voice.Menu.morph }, subtitle: { PGStrings.Voice.Menu.morphInfo }, keywords: { [PGStrings.Voice.Menu.keywordMorph, PGStrings.Voice.Menu.keywordAnonymous] }))
        let presetOptions = PGVoicePresetID.allCases.map { preset in
            return PGMenuChoiceOption(value: preset.rawValue, title: { preset.title })
        }
        PGMenuRegistry.register(PGMenuRow(id: "voice.morph.preset", section: PGVoiceMenu.morphSection, order: 200, title: { PGStrings.Voice.Menu.preset }, subtitle: { PGVoicePresets.selectedPreset.subtitle }, kind: .choice(.global(PGVoiceSettings.morphPreset), options: presetOptions), searchKeywords: { [PGStrings.Voice.Menu.keywordMorph] }))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.morph.voiceMessages", section: PGVoiceMenu.morphSection, order: 300, setting: PGVoiceSettings.morphVoiceMessages, title: { PGStrings.Voice.Menu.morphVoiceMessages }, subtitle: { PGStrings.Voice.Menu.morphVoiceMessagesInfo }, isVisible: morphOn))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.morph.roundVideos", section: PGVoiceMenu.morphSection, order: 400, setting: PGVoiceSettings.morphRoundVideos, title: { PGStrings.Voice.Menu.morphRoundVideos }, isVisible: morphOn))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.morph.calls", section: PGVoiceMenu.morphSection, order: 500, setting: PGVoiceSettings.morphCalls, title: { PGStrings.Voice.Menu.morphCalls }, subtitle: { PGStrings.Voice.Menu.morphCallsInfo }, isVisible: morphOn))
        PGMenuRegistry.register(tab: PGMenuTabDescriptor(id: PGVoiceMenu.customTab, parent: screen, title: { PGStrings.Voice.Custom.title }, topView: PGMenuTopView(content: .emoji("🎛"), text: { PGStrings.Voice.Custom.info }), searchKeywords: { [PGStrings.Voice.Menu.keywordMorph] }), linkIn: PGVoiceMenu.morphSection, order: 600, subtitle: { PGStrings.Voice.Menu.customInfo }, icon: .system("slider.horizontal.3"), label: { _ in
            return PGVoicePresets.selectedPreset == .custom ? PGStrings.Voice.Menu.selected : nil
        })

        // The anonymous mode (W3-2) offers the same presets; its choice overrides, nothing is rewritten.
        PGAnonymousMode.voicePresets.register({
            return PGVoicePresetID.allCases.map { preset in
                return PGAnonymousVoicePreset(id: preset.rawValue, title: { preset.title })
            }
        }, order: 100)
    }

    private static func registerCustomVoice() {
        let screen = PGMenuScreenID.tab(PGVoiceMenu.customTab)
        let pitch = PGMenuSectionID("voice.custom.pitch")
        let tone = PGMenuSectionID("voice.custom.tone")
        let effects = PGMenuSectionID("voice.custom.effects")
        let modulation = PGMenuSectionID("voice.custom.modulation")
        let mix = PGMenuSectionID("voice.custom.mix")
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .main(of: PGVoiceMenu.customTab), screen: screen, order: 200))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: pitch, screen: screen, order: 300, header: { PGStrings.Voice.Custom.pitchHeader }, footer: { _ in PGStrings.Voice.Custom.pitchFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: tone, screen: screen, order: 400, header: { PGStrings.Voice.Custom.toneHeader }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: effects, screen: screen, order: 500, header: { PGStrings.Voice.Custom.effectsHeader }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: modulation, screen: screen, order: 600, header: { PGStrings.Voice.Custom.modulationHeader }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: mix, screen: screen, order: 700, header: { PGStrings.Voice.Custom.mixHeader }, footer: { _ in PGStrings.Voice.Custom.mixFooter }))

        PGMenuRegistry.register(PGMenuRow(id: "voice.custom.name", section: .main(of: PGVoiceMenu.customTab), order: 100, title: { PGStrings.Voice.Custom.name }, kind: .action({ context in
            context.present(promptController(context: context.context, text: PGStrings.Voice.Custom.namePrompt, value: PGVoiceSettings.customName.value, characterLimit: 32, apply: { value in
                if let value {
                    PGVoiceSettings.customName.set(value.trimmingCharacters(in: .whitespacesAndNewlines))
                }
            }))
        }), label: { _ in
            let name = PGVoiceSettings.customName.value
            return name.isEmpty ? nil : name
        }))
        PGMenuRegistry.register(PGMenuRow(id: "voice.custom.use", section: .main(of: PGVoiceMenu.customTab), order: 200, title: { PGStrings.Voice.Custom.use }, kind: .action({ _ in
            PGVoiceSettings.morphPreset.set(PGVoicePresetID.custom.rawValue)
        }), isVisible: { _ in
            return PGVoicePresets.selectedPreset != .custom
        }))

        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.pitch", section: pitch, order: 100, setting: PGVoiceSettings.customPitch, range: -12.0 ... 12.0, step: 0.5, title: { PGStrings.Voice.Custom.pitch }, format: { value in
            return PGStrings.Voice.Unit.semitones(value: PGVoiceMenu.signed(value, decimals: true))
        }))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.timbre", section: pitch, order: 200, setting: PGVoiceSettings.customTimbre, range: -100.0 ... 100.0, step: 5.0, title: { PGStrings.Voice.Custom.timbre }, format: { value in
            return PGStrings.Voice.Unit.percent(value: PGVoiceMenu.signed(value))
        }))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.vibratoDepth", section: pitch, order: 300, setting: PGVoiceSettings.customVibratoDepth, range: 0.0 ... 100.0, step: 5.0, title: { PGStrings.Voice.Custom.vibratoDepth }, format: PGVoiceMenu.percent))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.vibratoRate", section: pitch, order: 400, setting: PGVoiceSettings.customVibratoRate, range: 0.0 ... 12.0, step: 0.5, title: { PGStrings.Voice.Custom.vibratoRate }, format: { value in
            return PGStrings.Voice.Eq.hertz(value: PGVoiceMenu.signed(value, decimals: true))
        }))

        let decibels: (Double) -> String = { value in
            return PGStrings.Voice.Unit.decibels(value: PGVoiceMenu.signed(value))
        }
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.bass", section: tone, order: 100, setting: PGVoiceSettings.customBass, range: -12.0 ... 12.0, step: 1.0, title: { PGStrings.Voice.Custom.bass }, format: decibels))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.mid", section: tone, order: 200, setting: PGVoiceSettings.customMid, range: -12.0 ... 12.0, step: 1.0, title: { PGStrings.Voice.Custom.mid }, format: decibels))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.treble", section: tone, order: 300, setting: PGVoiceSettings.customTreble, range: -12.0 ... 12.0, step: 1.0, title: { PGStrings.Voice.Custom.treble }, format: decibels))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.custom.telephone", section: tone, order: 400, setting: PGVoiceSettings.customTelephone, title: { PGStrings.Voice.Custom.telephone }))

        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.distortion", section: effects, order: 100, setting: PGVoiceSettings.customDistortion, range: 0.0 ... 100.0, step: 5.0, title: { PGStrings.Voice.Custom.distortion }, format: PGVoiceMenu.percent))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.reverb", section: effects, order: 200, setting: PGVoiceSettings.customReverb, range: 0.0 ... 100.0, step: 5.0, title: { PGStrings.Voice.Custom.reverb }, format: PGVoiceMenu.percent))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.echo", section: effects, order: 300, setting: PGVoiceSettings.customEcho, range: 0.0 ... 100.0, step: 5.0, title: { PGStrings.Voice.Custom.echo }, format: PGVoiceMenu.percent))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.breathiness", section: effects, order: 400, setting: PGVoiceSettings.customBreathiness, range: 0.0 ... 100.0, step: 5.0, title: { PGStrings.Voice.Custom.breathiness }, format: PGVoiceMenu.percent))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.compression", section: effects, order: 500, setting: PGVoiceSettings.customCompression, range: 0.0 ... 100.0, step: 5.0, title: { PGStrings.Voice.Custom.compression }, format: PGVoiceMenu.percent))

        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.chorus", section: modulation, order: 100, setting: PGVoiceSettings.customChorus, range: 0.0 ... 100.0, step: 5.0, title: { PGStrings.Voice.Custom.chorus }, format: PGVoiceMenu.percent))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.flanger", section: modulation, order: 200, setting: PGVoiceSettings.customFlanger, range: 0.0 ... 100.0, step: 5.0, title: { PGStrings.Voice.Custom.flanger }, format: PGVoiceMenu.percent))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.ringMod", section: modulation, order: 300, setting: PGVoiceSettings.customRingMod, range: 0.0 ... 1000.0, step: 10.0, title: { PGStrings.Voice.Custom.ringMod }, format: { value in
            return value < 1.0 ? PGStrings.Voice.Unit.off : PGStrings.Voice.Eq.hertz(value: String(Int(value.rounded())))
        }))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.bitcrush", section: modulation, order: 400, setting: PGVoiceSettings.customBitcrush, range: 2.0 ... 16.0, step: 1.0, title: { PGStrings.Voice.Custom.bitcrush }, format: { value in
            return value >= 15.5 ? PGStrings.Voice.Unit.off : PGStrings.Voice.Unit.bits(value: String(Int(value.rounded())))
        }))

        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.gain", section: mix, order: 100, setting: PGVoiceSettings.customGain, range: -12.0 ... 12.0, step: 1.0, title: { PGStrings.Voice.Custom.gain }, format: decibels))
        PGMenuRegistry.register(PGVoiceMenu.slider("voice.custom.wet", section: mix, order: 200, setting: PGVoiceSettings.customWet, range: 0.0 ... 100.0, step: 5.0, title: { PGStrings.Voice.Custom.wet }, format: PGVoiceMenu.percent))
        PGMenuRegistry.register(PGMenuRow(id: "voice.custom.reset", section: mix, order: 300, title: { PGStrings.Voice.Custom.reset }, kind: .action({ _ in
            PGVoiceMenu.resetCustomVoice()
        }), isDestructive: true))
    }

    private static func resetCustomVoice() {
        PGVoiceSettings.customPitch.reset()
        PGVoiceSettings.customTimbre.reset()
        PGVoiceSettings.customBass.reset()
        PGVoiceSettings.customMid.reset()
        PGVoiceSettings.customTreble.reset()
        PGVoiceSettings.customGain.reset()
        PGVoiceSettings.customDistortion.reset()
        PGVoiceSettings.customReverb.reset()
        PGVoiceSettings.customEcho.reset()
        PGVoiceSettings.customCompression.reset()
        PGVoiceSettings.customBreathiness.reset()
        PGVoiceSettings.customChorus.reset()
        PGVoiceSettings.customFlanger.reset()
        PGVoiceSettings.customVibratoDepth.reset()
        PGVoiceSettings.customVibratoRate.reset()
        PGVoiceSettings.customRingMod.reset()
        PGVoiceSettings.customBitcrush.reset()
        PGVoiceSettings.customTelephone.reset()
        PGVoiceSettings.customWet.reset()
    }

    // MARK: Equalizer

    private static func registerEqualizer() {
        let screen = PGMenuScreenID.tab(.mediaVoice)
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGVoiceMenu.eqSection, screen: screen, order: 400, header: { PGStrings.Voice.Eq.header }, footer: { _ in PGStrings.Voice.Eq.footer }))
        let eqOn: (PGMenuContext) -> Bool = { _ in
            return PGVoiceSettings.eqEnabled.value
        }
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.eq.enabled", section: PGVoiceMenu.eqSection, order: 100, setting: PGVoiceSettings.eqEnabled, title: { PGStrings.Voice.Eq.enabled }, keywords: { [PGStrings.Voice.Eq.keyword] }))
        let presetOptions = PGVoiceEqualizer.Preset.allCases.map { preset in
            return PGMenuChoiceOption(value: preset.rawValue, title: { preset.title })
        }
        PGMenuRegistry.register(PGMenuRow(id: "voice.eq.preset", section: PGVoiceMenu.eqSection, order: 200, title: { PGStrings.Voice.Eq.preset }, kind: .choice(.global(PGVoiceSettings.eqPreset), options: presetOptions), isVisible: eqOn, searchKeywords: { [PGStrings.Voice.Eq.keyword] }))
        PGMenuRegistry.register(tab: PGMenuTabDescriptor(id: PGVoiceMenu.bandsTab, parent: screen, title: { PGStrings.Voice.Eq.bandsTitle }, topView: PGMenuTopView(content: .emoji("🎚"), text: { PGStrings.Voice.Eq.bandsInfo }), searchKeywords: { [PGStrings.Voice.Eq.keyword] }), linkIn: PGVoiceMenu.eqSection, order: 300, subtitle: { PGStrings.Voice.Eq.bandsSubtitle }, icon: .system("slider.vertical.3"), label: { _ in
            return PGVoiceSettings.eqEnabled.value ? PGVoiceEqualizer.Preset(rawValue: PGVoiceSettings.eqPreset.value)?.title : nil
        })
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.eq.audio", section: PGVoiceMenu.eqSection, order: 400, setting: PGVoiceSettings.eqAudio, title: { PGStrings.Voice.Eq.audio }, isVisible: eqOn))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.eq.roundVideos", section: PGVoiceMenu.eqSection, order: 500, setting: PGVoiceSettings.eqRoundVideos, title: { PGStrings.Voice.Eq.roundVideos }, isVisible: eqOn))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.eq.videos", section: PGVoiceMenu.eqSection, order: 600, setting: PGVoiceSettings.eqVideos, title: { PGStrings.Voice.Eq.videos }, isVisible: eqOn))

        let decibels: (Double) -> String = { value in
            return PGStrings.Voice.Unit.decibels(value: PGVoiceMenu.signed(value))
        }
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .main(of: PGVoiceMenu.bandsTab), screen: .tab(PGVoiceMenu.bandsTab), order: 200, footer: { _ in PGStrings.Voice.Eq.bandsFooter }))
        for (index, setting) in PGVoiceSettings.eqBands.enumerated() {
            PGMenuRegistry.register(PGVoiceMenu.slider("voice.eq.band\(index)", section: .main(of: PGVoiceMenu.bandsTab), order: 100 + index * 100, setting: setting, range: -12.0 ... 12.0, step: 1.0, title: { PGVoiceEqualizer.bandTitle(index) }, format: decibels))
        }
    }

    // MARK: Transcription

    private static func registerTranscription() {
        let screen = PGMenuScreenID.tab(.mediaVoice)
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGVoiceMenu.transcriptionSection, screen: screen, order: 500, header: { PGStrings.Voice.Transcription.header }, footer: { context in
            return context.context.isPremium ? PGStrings.Voice.Transcription.footerPremium : PGStrings.Voice.Transcription.footerApple
        }))
        let autoOn: (PGMenuContext) -> Bool = { _ in
            return PGVoiceSettings.autoTranscribe.value
        }
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.wordBubbles", section: PGVoiceMenu.transcriptionSection, order: 100, setting: PGVoiceSettings.wordBubbles, title: { PGStrings.Voice.Transcription.wordBubbles }, subtitle: { PGStrings.Voice.Transcription.wordBubblesInfo }, keywords: { [PGStrings.Voice.Transcription.keyword] }))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.autoTranscribe.enabled", section: PGVoiceMenu.transcriptionSection, order: 200, setting: PGVoiceSettings.autoTranscribe, title: { PGStrings.Voice.AutoTranscribe.enabled }, subtitle: { PGStrings.Voice.AutoTranscribe.enabledInfo }, keywords: { [PGStrings.Voice.Transcription.keyword] }))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.autoTranscribe.roundVideos", section: PGVoiceMenu.transcriptionSection, order: 300, setting: PGVoiceSettings.autoTranscribeRoundVideos, title: { PGStrings.Voice.AutoTranscribe.roundVideos }, isVisible: autoOn))
        let formatOptions = PGTranscriptionFormat.allCases.map { format in
            return PGMenuChoiceOption(value: format.rawValue, title: { format.title })
        }
        PGMenuRegistry.register(PGMenuRow(id: "voice.autoTranscribe.format", section: PGVoiceMenu.transcriptionSection, order: 400, title: { PGStrings.Voice.AutoTranscribe.format }, subtitle: { PGStrings.Voice.AutoTranscribe.formatExample(format: (PGTranscriptionFormat(rawValue: PGVoiceSettings.autoTranscribeFormat.value) ?? .quote).title) }, kind: .choice(.global(PGVoiceSettings.autoTranscribeFormat), options: formatOptions), isVisible: autoOn))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.autoTranscribe.translate", section: PGVoiceMenu.transcriptionSection, order: 500, setting: PGVoiceSettings.autoTranscribeTranslate, title: { PGStrings.Voice.AutoTranscribe.translate }, isVisible: autoOn))
        var languageOptions = [PGMenuChoiceOption(value: "", title: { PGStrings.Voice.AutoTranscribe.languageTelegram })]
        for code in PGVoiceMenu.translationLanguages {
            languageOptions.append(PGMenuChoiceOption(value: code, title: { PGVoiceMenu.languageName(code) }))
        }
        PGMenuRegistry.register(PGMenuRow(id: "voice.autoTranscribe.language", section: PGVoiceMenu.transcriptionSection, order: 600, title: { PGStrings.Voice.AutoTranscribe.language }, kind: .choice(.global(PGVoiceSettings.autoTranscribeLanguage), options: languageOptions), isVisible: { _ in
            return PGVoiceSettings.autoTranscribe.value && PGVoiceSettings.autoTranscribeTranslate.value
        }))
    }

    /// Language codes of the translation target (names come from the system, in PureGram's language).
    static let translationLanguages = ["en", "ru", "uk", "be", "kk", "uz", "de", "fr", "es", "it", "pt", "pl", "tr", "ar", "fa", "he", "hi", "id", "ja", "ko", "zh"]

    static func languageName(_ code: String) -> String {
        let locale = Locale(identifier: PGLocalization.shared.languageCode)
        guard let name = locale.localizedString(forLanguageCode: code) else {
            return code
        }
        return name.prefix(1).uppercased() + name.dropFirst()
    }

    // MARK: Playback and recording

    private static func registerPlayback() {
        let screen = PGMenuScreenID.tab(.mediaVoice)
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGVoiceMenu.playbackSection, screen: screen, order: 600, header: { PGStrings.Voice.Playback.header }, footer: { _ in PGStrings.Voice.Playback.footer }))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.disableAutoplay", section: PGVoiceMenu.playbackSection, order: 100, setting: PGVoiceSettings.disableAutoplay, title: { PGStrings.Voice.Playback.disableAutoplay }, subtitle: { PGStrings.Voice.Playback.disableAutoplayInfo }))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.builtInMicrophone", section: PGVoiceMenu.playbackSection, order: 200, setting: PGVoiceSettings.builtInMicrophone, title: { PGStrings.Voice.Playback.builtInMicrophone }, subtitle: { PGStrings.Voice.Playback.builtInMicrophoneInfo }, keywords: { [PGStrings.Voice.Playback.keywordMicrophone] }))
        PGMenuRegistry.register(PGVoiceMenu.toggle("voice.keepMusic", section: PGVoiceMenu.playbackSection, order: 300, setting: PGVoiceSettings.keepMusicMirror, title: { PGStrings.Voice.Playback.keepMusic }, subtitle: { PGStrings.Voice.Playback.keepMusicInfo }))
    }
}
