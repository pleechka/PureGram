import Foundation
import PGCore
import PGFeaturesShared

/// One sound of the call soundboard. The file lives in the soundboard directory (`PGCallSoundLibrary`);
/// only these metadata are in the settings registry.
struct PGCallSoundItem: Codable, Equatable, PGSettingValue {
    var id: String
    var title: String
    var fileName: String
    var createdAt: Double
}

/// One saved call recording of an account. The file is in that account's recordings directory.
struct PGCallRecordingItem: Codable, Equatable, PGSettingValue {
    enum Kind: String, Codable {
        case audio
        case video
    }

    var id: String
    var fileName: String
    var kind: Kind
    /// Peer of the 1:1 call (canonical key) and its name at the time of the call.
    var peer: PGPeerKey?
    var peerTitle: String
    var startDate: Double
    var duration: Double
    var size: Int64
}

enum PGDownloadBoostMode: String {
    case off
    case medium
    case maximum
}

/// Every setting of the zone. Declared once here; defaults only here.
enum PGCallsMediaSettings {
    // MARK: Calls

    /// `PGCallRecordingMode.rawValue` (one choice since 2026-10-27; replaced «аудиозвонки» / «видеозвонки»).
    static let recordCalls = PGSetting<String>("calls.record", default: PGCallRecordingMode.off.rawValue)
    static let recordOwnVoice = PGSetting<Bool>("calls.recordOwnVoice", default: false)
    static let silentMute = PGSetting<Bool>("calls.silentMute", default: false)
    static let disableRating = PGSetting<Bool>("calls.disableRating", default: false)
    static let statsOverlay = PGSetting<Bool>("calls.statsOverlay", default: false)
    /// Origin of the dragged stats panel, `[x, y]` relative to the screen; empty = default corner.
    static let statsPanelOrigin = PGSetting<[Double]>("calls.statsPanelOrigin", default: [], flags: [.noExport])
    static let soundboard = PGSetting<Bool>("calls.soundboard", default: false)
    /// 0.1…1.0.
    static let soundboardVolume = PGSetting<Double>("calls.soundboardVolume", default: 0.8)
    static let soundboardDuck = PGSetting<Bool>("calls.soundboardDuck", default: false)
    /// Files stay on this device, so the list is not exported.
    static let soundboardItems = PGSetting<[PGCallSoundItem]>("calls.soundboardItems", default: [], flags: [.noExport])
    static let forceTcp = PGSetting<Bool>("calls.forceTcp", default: false)
    /// Recordings of the account (files in the account's directory).
    static let recordings = PGAccountSetting<[PGCallRecordingItem]>("calls.recordings", default: [], flags: [.noExport])

    /// What «Записывать звонки» is set to.
    static var recordingMode: PGCallRecordingMode {
        return PGCallRecordingMode.resolved(PGCallsMediaSettings.recordCalls.value)
    }

    // MARK: Downloads and quality

    static let statusInChatList = PGSetting<Bool>("downloads.statusInChatList", default: false)
    static let statusInChat = PGSetting<Bool>("downloads.statusInChat", default: false)
    static let uploadBoost = PGSetting<Bool>("downloads.uploadBoost", default: false)
    /// `PGDownloadBoostMode` raw value.
    static let downloadBoost = PGSetting<String>("downloads.downloadBoost", default: PGDownloadBoostMode.off.rawValue)
    /// Declared in PGFeaturesShared (App Group): the share extension follows them too.
    static let photoQuality = PGOutgoingPhotoSettings.quality
    static let largePhotos = PGOutgoingPhotoSettings.largePhotos

    // MARK: Gallery

    /// On by default: Swiftgram adds both items always (W6-SGD, owner's decision 2026-10-29).
    static let copyPhotoItem = PGSetting<Bool>("gallery.copyPhoto", default: true)
    static let airPlayItem = PGSetting<Bool>("gallery.airPlay", default: true)

    // MARK: Subtitles

    static let subtitles = PGSetting<Bool>("subtitles.enabled", default: false)
    static let subtitlesTranslate = PGSetting<Bool>("subtitles.translate", default: false)
    /// Target language code; "" = the language of the app.
    static let subtitlesLanguage = PGSetting<String>("subtitles.language", default: "")

    static func declare() {
        let _ = PGCallsMediaSettings.recordCalls
        let _ = PGCallsMediaSettings.recordOwnVoice
        let _ = PGCallsMediaSettings.silentMute
        let _ = PGCallsMediaSettings.disableRating
        let _ = PGCallsMediaSettings.statsOverlay
        let _ = PGCallsMediaSettings.statsPanelOrigin
        let _ = PGCallsMediaSettings.soundboard
        let _ = PGCallsMediaSettings.soundboardVolume
        let _ = PGCallsMediaSettings.soundboardDuck
        let _ = PGCallsMediaSettings.soundboardItems
        let _ = PGCallsMediaSettings.forceTcp
        let _ = PGCallsMediaSettings.recordings

        let _ = PGCallsMediaSettings.statusInChatList
        let _ = PGCallsMediaSettings.statusInChat
        let _ = PGCallsMediaSettings.uploadBoost
        let _ = PGCallsMediaSettings.downloadBoost
        let _ = PGCallsMediaSettings.photoQuality
        let _ = PGCallsMediaSettings.largePhotos

        let _ = PGCallsMediaSettings.copyPhotoItem
        let _ = PGCallsMediaSettings.airPlayItem

        let _ = PGCallsMediaSettings.subtitles
        let _ = PGCallsMediaSettings.subtitlesTranslate
        let _ = PGCallsMediaSettings.subtitlesLanguage
    }
}
