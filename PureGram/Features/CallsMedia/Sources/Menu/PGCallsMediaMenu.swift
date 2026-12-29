import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import ItemListUI
import PresentationDataUtils
import PGCore
import PGSettingsUI

/// The zone's menu: «Медиа и звонки › Звонки / Загрузки и качество» and the «Субтитры к видео»
/// section of «Сообщения › Перевод». Section orders on the skeleton tabs start at 300 (100 and 200
/// are the skeleton's preview and main sections); masks in calls (W3-2) use 800+. «Лента» and the
/// music status were removed by the owner on 2026-10-27 (with their tab «Лента и музыка»).
enum PGCallsMediaMenu {
    static let recordingsTab = PGMenuTabID("calls.recordings")
    static let soundsTab = PGMenuTabID("calls.sounds")

    static func register() {
        PGCallsMediaMenu.registerCalls()
        PGCallsMediaMenu.registerDownloads()
        PGCallsMediaMenu.registerSubtitles()
    }

    private static func toggle(_ id: String, section: PGMenuSectionID, order: Int, setting: PGSetting<Bool>, title: @escaping () -> String, subtitle: (() -> String)? = nil, isVisible: ((PGMenuContext) -> Bool)? = nil, keywords: @escaping () -> [String] = { [] }) -> PGMenuRow {
        return PGMenuRow(id: id, section: section, order: order, title: title, subtitle: subtitle, kind: .toggle(.global(setting)), isVisible: isVisible, searchKeywords: keywords)
    }

    // MARK: Calls

    private static func registerCalls() {
        let screen = PGMenuScreenID.tab(.mediaCalls)
        let recording = PGMenuSectionID("calls.recording")
        let microphone = PGMenuSectionID("calls.microphone")
        let callScreen = PGMenuSectionID("calls.screen")
        let sounds = PGMenuSectionID("calls.soundboard")
        let network = PGMenuSectionID("calls.network")

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: recording, screen: screen, order: 300, header: { PGStrings.Calls.Menu.recordingHeader }, footer: { _ in PGStrings.Calls.Menu.recordingFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: microphone, screen: screen, order: 400, header: { PGStrings.Calls.Menu.microphoneHeader }, footer: { _ in PGStrings.Calls.Menu.silentMuteFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: callScreen, screen: screen, order: 500, header: { PGStrings.Calls.Menu.screenHeader }, footer: { _ in PGStrings.Calls.Menu.screenFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: sounds, screen: screen, order: 600, header: { PGStrings.Calls.Menu.soundboardHeader }, footer: { _ in PGStrings.Calls.Menu.soundboardFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: network, screen: screen, order: 700, header: { PGStrings.Calls.Menu.networkHeader }, footer: { _ in PGStrings.Calls.Menu.forceTcpFooter }))

        let isRecording: (PGMenuContext) -> Bool = { _ in
            return PGCallsMediaSettings.recordingMode.isOn
        }
        // One choice instead of «аудиозвонки» + «видеозвонки» (2026-10-27).
        PGMenuRegistry.register(PGMenuRow(id: "calls.record", section: recording, order: 100, title: { PGStrings.Calls.Menu.record }, subtitle: { PGStrings.Calls.Menu.recordInfo }, kind: .choice(.global(PGCallsMediaSettings.recordCalls), options: [
            PGMenuChoiceOption(value: PGCallRecordingMode.off.rawValue, title: { PGStrings.Calls.Menu.recordOff }),
            PGMenuChoiceOption(value: PGCallRecordingMode.audio.rawValue, title: { PGStrings.Calls.Menu.recordAudioOnly }),
            PGMenuChoiceOption(value: PGCallRecordingMode.audioAndVideo.rawValue, title: { PGStrings.Calls.Menu.recordAudioAndVideo })
        ]), searchKeywords: { [PGStrings.Calls.Menu.keywordRecording] }))
        PGMenuRegistry.register(toggle("calls.recordOwnVoice", section: recording, order: 200, setting: PGCallsMediaSettings.recordOwnVoice, title: { PGStrings.Calls.Menu.recordOwnVoice }, isVisible: isRecording))
        PGMenuRegistry.register(tab: PGMenuTabDescriptor(id: PGCallsMediaMenu.recordingsTab, parent: screen, title: { PGStrings.Calls.Recordings.title }, makeScreen: { context in
            return pgMakeCallRecordingsScreen(menuContext: context)
        }), linkIn: recording, order: 400, subtitle: { PGStrings.Calls.Menu.recordingsInfo }, icon: .bundle("Chat/Context Menu/VoiceChat"), label: { context in
            return PGStrings.Calls.Menu.recordingsCount(count: PGCallsMediaSettings.recordings.value(for: context.accountID).count)
        })

        PGMenuRegistry.register(toggle("calls.silentMute", section: microphone, order: 100, setting: PGCallsMediaSettings.silentMute, title: { PGStrings.Calls.Menu.silentMute }, subtitle: { PGStrings.Calls.Menu.silentMuteInfo }))

        PGMenuRegistry.register(toggle("calls.disableRating", section: callScreen, order: 100, setting: PGCallsMediaSettings.disableRating, title: { PGStrings.Calls.Menu.disableRating }))
        PGMenuRegistry.register(toggle("calls.statsOverlay", section: callScreen, order: 200, setting: PGCallsMediaSettings.statsOverlay, title: { PGStrings.Calls.Menu.statsOverlay }, subtitle: { PGStrings.Calls.Menu.statsOverlayInfo }))

        let soundboardOn: (PGMenuContext) -> Bool = { _ in
            return PGCallsMediaSettings.soundboard.value
        }
        PGMenuRegistry.register(toggle("calls.soundboard", section: sounds, order: 100, setting: PGCallsMediaSettings.soundboard, title: { PGStrings.Calls.Menu.soundboard }, keywords: { [PGStrings.Calls.Menu.keywordSounds] }))
        PGMenuRegistry.register(PGMenuRow(id: "calls.soundboardVolume", section: sounds, order: 200, title: { PGStrings.Calls.Menu.soundboardVolume }, kind: .slider(.global(PGCallsMediaSettings.soundboardVolume), range: 0.1 ... 1.0, step: 0.05, format: { value in
            return "\(Int((value * 100.0).rounded())) %"
        }), isVisible: soundboardOn))
        PGMenuRegistry.register(toggle("calls.soundboardDuck", section: sounds, order: 300, setting: PGCallsMediaSettings.soundboardDuck, title: { PGStrings.Calls.Menu.soundboardDuck }, subtitle: { PGStrings.Calls.Menu.soundboardDuckInfo }, isVisible: soundboardOn))
        PGMenuRegistry.register(tab: PGMenuTabDescriptor(id: PGCallsMediaMenu.soundsTab, parent: screen, title: { PGStrings.Calls.Sounds.title }, makeScreen: { context in
            return pgMakeSoundLibraryScreen(menuContext: context)
        }), linkIn: sounds, order: 400, subtitle: { PGStrings.Calls.Menu.soundsInfo }, icon: .bundle("Chat/Context Menu/AddMusic"), label: { _ in
            return PGStrings.Calls.Menu.soundsCount(count: PGCallsMediaSettings.soundboardItems.value.count)
        })

        PGMenuRegistry.register(toggle("calls.forceTcp", section: network, order: 100, setting: PGCallsMediaSettings.forceTcp, title: { PGStrings.Calls.Menu.forceTcp }))
    }

    // MARK: Downloads and quality

    private static func registerDownloads() {
        let screen = PGMenuScreenID.tab(.mediaDownloads)
        let status = PGMenuSectionID("downloads.status")
        let boost = PGMenuSectionID("downloads.boost")
        let photos = PGMenuSectionID("downloads.photos")
        let gallery = PGMenuSectionID("downloads.gallery")

        PGMenuRegistry.register(PGMenuRow(id: "downloads.preview", section: .preview(of: .mediaDownloads), order: 100, title: { "" }, kind: .preview(.miniChatList(PGMiniChatListConfiguration(scope: "downloads", height: 152.0, rows: { _ in
            var rows = Array(PGPreviewChatListRow.samples().prefix(2))
            if PGCallsMediaSettings.statusInChatList.value, !rows.isEmpty {
                rows[0].text = "⬇︎ " + PGStrings.Downloads.Preview.fileName + " · 42 %"
                rows[0].isTyping = false
            }
            return rows
        })))))

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: status, screen: screen, order: 300, header: { PGStrings.Downloads.Menu.statusHeader }, footer: { _ in PGStrings.Downloads.Menu.statusFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: boost, screen: screen, order: 400, header: { PGStrings.Downloads.Menu.boostHeader }, footer: { _ in PGStrings.Downloads.Menu.boostFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: photos, screen: screen, order: 500, header: { PGStrings.Downloads.Menu.photosHeader }, footer: { _ in PGStrings.Downloads.Menu.photosFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: gallery, screen: screen, order: 600, header: { PGStrings.Downloads.Menu.galleryHeader }, footer: { _ in PGStrings.Downloads.Menu.galleryFooter }))

        PGMenuRegistry.register(toggle("downloads.statusInChatList", section: status, order: 100, setting: PGCallsMediaSettings.statusInChatList, title: { PGStrings.Downloads.Menu.statusInChatList }))
        PGMenuRegistry.register(toggle("downloads.statusInChat", section: status, order: 200, setting: PGCallsMediaSettings.statusInChat, title: { PGStrings.Downloads.Menu.statusInChat }))

        PGMenuRegistry.register(PGMenuRow(id: "downloads.weakNetwork", section: boost, order: 50, title: { PGStrings.Downloads.Menu.weakNetwork }, subtitle: { PGStrings.Downloads.Menu.weakNetworkInfo }, kind: .choice(.global(PGWeakNetwork.mode), options: [
            PGMenuChoiceOption(value: PGWeakNetworkMode.off.rawValue, title: { PGStrings.Downloads.Menu.weakNetworkOff }),
            PGMenuChoiceOption(value: PGWeakNetworkMode.auto.rawValue, title: { PGStrings.Downloads.Menu.weakNetworkAuto }),
            PGMenuChoiceOption(value: PGWeakNetworkMode.always.rawValue, title: { PGStrings.Downloads.Menu.weakNetworkAlways })
        ]), searchKeywords: { [PGStrings.Downloads.Menu.weakNetworkKeywords] }))

        // Both boosts ask once before they switch on: the server may answer with flood waits.
        PGMenuRegistry.register(PGMenuRow(id: "downloads.uploadBoost", section: boost, order: 100, title: { PGStrings.Downloads.Menu.uploadBoost }, kind: .custom({ context in
            return ItemListSwitchItem(presentationData: context.itemListPresentationData, systemStyle: .glass, title: PGStrings.Downloads.Menu.uploadBoost, value: PGCallsMediaSettings.uploadBoost.value, enableInteractiveChanges: false, maximumNumberOfLines: 2, sectionId: context.sectionId, style: .blocks, updated: { value in
                if value {
                    PGCallsMediaMenu.confirmBoost(context: context, apply: {
                        PGCallsMediaSettings.uploadBoost.set(true)
                    })
                } else {
                    PGCallsMediaSettings.uploadBoost.set(false)
                }
            })
        }), searchKeywords: { [PGStrings.Downloads.Menu.keywordSpeed] }))
        PGMenuRegistry.register(PGMenuRow(id: "downloads.downloadBoost", section: boost, order: 200, title: { PGStrings.Downloads.Menu.downloadBoost }, kind: .action({ context in
            PGCallsMediaMenu.chooseDownloadBoost(context: context)
        }), searchKeywords: { [PGStrings.Downloads.Menu.keywordSpeed] }, label: { _ in
            return PGCallsMediaMenu.downloadBoostTitle(PGDownloadBoostMode(rawValue: PGCallsMediaSettings.downloadBoost.value) ?? .off)
        }))

        var qualityOptions = [PGMenuChoiceOption(value: "", title: { PGStrings.Downloads.Menu.photoQualityDefault })]
        for value in ["60", "70", "80", "90", "100"] {
            qualityOptions.append(PGMenuChoiceOption(value: value, title: { value + " %" }))
        }
        PGMenuRegistry.register(PGMenuRow(id: "downloads.photoQuality", section: photos, order: 100, title: { PGStrings.Downloads.Menu.photoQuality }, kind: .choice(.global(PGCallsMediaSettings.photoQuality), options: qualityOptions)))
        PGMenuRegistry.register(toggle("downloads.largePhotos", section: photos, order: 200, setting: PGCallsMediaSettings.largePhotos, title: { PGStrings.Downloads.Menu.largePhotos }, subtitle: { PGStrings.Downloads.Menu.largePhotosInfo }))

        PGMenuRegistry.register(toggle("gallery.copyPhoto", section: gallery, order: 100, setting: PGCallsMediaSettings.copyPhotoItem, title: { PGStrings.Gallery.Menu.copyPhoto }))
        PGMenuRegistry.register(toggle("gallery.airPlay", section: gallery, order: 200, setting: PGCallsMediaSettings.airPlayItem, title: { PGStrings.Gallery.Menu.airPlay }, subtitle: { PGStrings.Gallery.Menu.airPlayInfo }))
    }

    private static func confirmBoost(context: PGMenuContext, apply: @escaping () -> Void) {
        let presentationData = context.presentationData
        context.present(textAlertController(context: context.context, title: PGStrings.Downloads.Boost.warningTitle, text: PGStrings.Downloads.Boost.warningText, actions: [
            TextAlertAction(type: .genericAction, title: presentationData.strings.Common_Cancel, action: {}),
            TextAlertAction(type: .defaultAction, title: PGStrings.Downloads.Boost.warningConfirm, action: {
                apply()
            })
        ]))
    }

    private static func downloadBoostTitle(_ mode: PGDownloadBoostMode) -> String {
        switch mode {
        case .off:
            return PGStrings.Downloads.Boost.off
        case .medium:
            return PGStrings.Downloads.Boost.medium
        case .maximum:
            return PGStrings.Downloads.Boost.maximum
        }
    }

    private static func chooseDownloadBoost(context: PGMenuContext) {
        let current = PGDownloadBoostMode(rawValue: PGCallsMediaSettings.downloadBoost.value) ?? .off
        var actions: [(title: String, isDestructive: Bool, action: () -> Void)] = []
        for mode in [PGDownloadBoostMode.off, .medium, .maximum] {
            let title = (mode == current ? "✓ " : "") + PGCallsMediaMenu.downloadBoostTitle(mode)
            actions.append((title, false, {
                if mode == .off || current != .off {
                    PGCallsMediaSettings.downloadBoost.set(mode.rawValue)
                } else {
                    PGCallsMediaMenu.confirmBoost(context: context, apply: {
                        PGCallsMediaSettings.downloadBoost.set(mode.rawValue)
                    })
                }
            }))
        }
        pgPresentMediaActionSheet(context: context.context, title: PGStrings.Downloads.Menu.downloadBoost, actions: actions, present: { context.present($0) })
    }

    // MARK: Subtitles

    private static func registerSubtitles() {
        let section = PGMenuSectionID("subtitles.main")
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: section, screen: .tab(.messagesTranslation), order: 400, header: { PGStrings.Subtitles.Menu.header }, footer: { _ in PGStrings.Subtitles.Menu.footer }))
        PGMenuRegistry.register(toggle("subtitles.enabled", section: section, order: 100, setting: PGCallsMediaSettings.subtitles, title: { PGStrings.Subtitles.Menu.enabled }, subtitle: { PGStrings.Subtitles.Menu.enabledInfo }, keywords: { [PGStrings.Subtitles.Menu.keyword] }))
        PGMenuRegistry.register(toggle("subtitles.translate", section: section, order: 200, setting: PGCallsMediaSettings.subtitlesTranslate, title: { PGStrings.Subtitles.Menu.translate }, isVisible: { _ in PGCallsMediaSettings.subtitles.value }))
        var options = [PGMenuChoiceOption(value: "", title: { PGStrings.Subtitles.Menu.languageAuto })]
        for code in ["en", "ru", "uk", "be", "kk", "de", "fr", "es", "it", "pt", "pl", "tr", "ar", "fa", "he", "hi", "zh", "ja", "ko"] {
            options.append(PGMenuChoiceOption(value: code, title: {
                // Language names come from the system in the language of the interface.
                let interface = Locale(identifier: PGLocalization.shared.languageCode)
                return interface.localizedString(forLanguageCode: code) ?? code
            }))
        }
        PGMenuRegistry.register(PGMenuRow(id: "subtitles.language", section: section, order: 300, title: { PGStrings.Subtitles.Menu.language }, kind: .choice(.global(PGCallsMediaSettings.subtitlesLanguage), options: options), isVisible: { _ in PGCallsMediaSettings.subtitles.value && PGCallsMediaSettings.subtitlesTranslate.value }))
    }
}
