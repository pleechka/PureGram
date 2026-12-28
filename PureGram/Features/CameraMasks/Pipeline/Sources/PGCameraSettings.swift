import Foundation
import PGCore

/// Every setting of the camera zone that the upstream camera modules read (round videos, the
/// gallery camera tile, watermarks). Declared once here, in a module that depends on PGCore only,
/// so `Camera`, `CameraNeo`, `CameraLegacy`, `MediaEditor` and the picker read the same registry the
/// menu writes. Defaults are Telegram's own behaviour: with every value at its default, all upstream
/// call sites take their original path.
///
/// Recording reads a snapshot (`PGRoundVideoConfig.recording()`) once per camera session, never
/// these values per frame.
public enum PGRoundVideoSettings {
    // MARK: Quality — 0 means «as Telegram does it»

    /// Side of the square in pixels: "standard" (Telegram's), "400", "512", "640".
    public static let resolution = PGSetting<String>("cameraMasks.roundVideo.resolution", default: "standard")
    /// Average video bitrate, kbit/s: 0 (Telegram's) or 500…4000 (a slider, step 500).
    public static let bitrate = PGSetting<Double>("cameraMasks.roundVideo.bitrate", default: 0.0)
    /// `PGRoundVideoCodec.rawValue`.
    public static let codec = PGSetting<String>("cameraMasks.roundVideo.codec", default: "h264")
    /// "30" or "60".
    public static let frameRate = PGSetting<String>("cameraMasks.roundVideo.frameRate", default: "30")
    /// `PGRoundVideoStabilization.rawValue`.
    public static let stabilization = PGSetting<String>("cameraMasks.roundVideo.stabilization", default: "standard")

    // MARK: Camera

    /// SG-F4: start round videos with the rear camera.
    public static let startWithRearCamera = PGSetting<Bool>("cameraMasks.roundVideo.rearCamera", default: false)
    /// `PGRoundVideoStartZoom.rawValue`.
    public static let startZoom = PGSetting<String>("cameraMasks.roundVideo.startZoom", default: "one")
    public static let rememberZoom = PGSetting<Bool>("cameraMasks.roundVideo.rememberZoom", default: false)
    public static let zoomSlider = PGSetting<Bool>("cameraMasks.roundVideo.zoomSlider", default: false)
    /// The back camera opens at 0.5× (the ultra-wide lens), at the start and after a flip
    /// (owner, 2026-10-28).
    public static let rearHalfZoom = PGSetting<Bool>("cameraMasks.roundVideo.rearHalfZoom", default: false)
    /// The zoom multiplier the user left the camera at (only kept while `rememberZoom` is on).
    public static let lastZoom = PGSetting<Double>("cameraMasks.roundVideo.lastZoom", default: 1.0, flags: [.noExport])
    public static let flipAnimation = PGSetting<Bool>("cameraMasks.roundVideo.flipAnimation", default: false)

    // MARK: Recording

    public static let countdown = PGSetting<Bool>("cameraMasks.roundVideo.countdown", default: false)
    public static let viewOnceByDefault = PGSetting<Bool>("cameraMasks.roundVideo.viewOnce", default: false)
    public static let sendAsRegularVideo = PGSetting<Bool>("cameraMasks.roundVideo.sendAsVideo", default: false)
    public static let saveCopyToGallery = PGSetting<Bool>("cameraMasks.roundVideo.saveToGallery", default: false)

    // MARK: Sound

    /// `PGRoundVideoMicrophoneMode.rawValue`; "default" leaves the audio session as Telegram sets it.
    public static let microphoneMode = PGSetting<String>("cameraMasks.roundVideo.microphone", default: "default")
    public static let normalizeAudio = PGSetting<Bool>("cameraMasks.roundVideo.normalize", default: false)
    public static let muteAudio = PGSetting<Bool>("cameraMasks.roundVideo.mute", default: false)

    // MARK: Watermark over the circle

    public static let watermark = PGSetting<Bool>("cameraMasks.roundVideo.watermark", default: false)
    public static let watermarkText = PGSetting<String>("cameraMasks.roundVideo.watermarkText", default: "")
    /// `PGRoundWatermarkPosition.rawValue`.
    public static let watermarkPosition = PGSetting<String>("cameraMasks.roundVideo.watermarkPosition", default: "bottom")
    /// `PGWatermarkFont.rawValue`.
    public static let watermarkFont = PGSetting<String>("cameraMasks.roundVideo.watermarkFont", default: "bold")
    /// % of the side, 2…12.
    public static let watermarkSize = PGSetting<Double>("cameraMasks.roundVideo.watermarkSize", default: 6.0)
    /// %, 10…100.
    public static let watermarkOpacity = PGSetting<Double>("cameraMasks.roundVideo.watermarkOpacity", default: 55.0)
    /// `PGWatermarkColor.rawValue`.
    public static let watermarkColor = PGSetting<String>("cameraMasks.roundVideo.watermarkColor", default: "white")

    // MARK: Gallery

    /// Every video picked from the gallery goes out as a round video.
    public static let galleryVideosAsRound = PGSetting<Bool>("cameraMasks.roundVideo.galleryAsRound", default: false)
    /// «Send as a round video» in the attachment picker's «…» menu (for the chosen videos only).
    public static let galleryMenuItem = PGSetting<Bool>("cameraMasks.roundVideo.galleryMenuItem", default: false)

    /// Settings the «reset the round video settings» row resets (the watermark and the gallery keys
    /// have their own rows and are reset with it as well).
    public static var resettableKeys: [PGRoundVideoAnySetting] {
        return [
            PGRoundVideoAnySetting(PGRoundVideoSettings.resolution),
            PGRoundVideoAnySetting(PGRoundVideoSettings.bitrate),
            PGRoundVideoAnySetting(PGRoundVideoSettings.codec),
            PGRoundVideoAnySetting(PGRoundVideoSettings.frameRate),
            PGRoundVideoAnySetting(PGRoundVideoSettings.stabilization),
            PGRoundVideoAnySetting(PGRoundVideoSettings.startWithRearCamera),
            PGRoundVideoAnySetting(PGRoundVideoSettings.startZoom),
            PGRoundVideoAnySetting(PGRoundVideoSettings.rememberZoom),
            PGRoundVideoAnySetting(PGRoundVideoSettings.zoomSlider),
            PGRoundVideoAnySetting(PGRoundVideoSettings.rearHalfZoom),
            PGRoundVideoAnySetting(PGRoundVideoSettings.lastZoom),
            PGRoundVideoAnySetting(PGRoundVideoSettings.flipAnimation),
            PGRoundVideoAnySetting(PGRoundVideoSettings.countdown),
            PGRoundVideoAnySetting(PGRoundVideoSettings.viewOnceByDefault),
            PGRoundVideoAnySetting(PGRoundVideoSettings.sendAsRegularVideo),
            PGRoundVideoAnySetting(PGRoundVideoSettings.saveCopyToGallery),
            PGRoundVideoAnySetting(PGRoundVideoSettings.microphoneMode),
            PGRoundVideoAnySetting(PGRoundVideoSettings.normalizeAudio),
            PGRoundVideoAnySetting(PGRoundVideoSettings.muteAudio),
            PGRoundVideoAnySetting(PGRoundVideoSettings.watermark),
            PGRoundVideoAnySetting(PGRoundVideoSettings.watermarkText),
            PGRoundVideoAnySetting(PGRoundVideoSettings.watermarkPosition),
            PGRoundVideoAnySetting(PGRoundVideoSettings.watermarkFont),
            PGRoundVideoAnySetting(PGRoundVideoSettings.watermarkSize),
            PGRoundVideoAnySetting(PGRoundVideoSettings.watermarkOpacity),
            PGRoundVideoAnySetting(PGRoundVideoSettings.watermarkColor),
            PGRoundVideoAnySetting(PGRoundVideoSettings.galleryVideosAsRound),
            PGRoundVideoAnySetting(PGRoundVideoSettings.galleryMenuItem)
        ]
    }

    static func declare() {
        let _ = PGRoundVideoSettings.resettableKeys
    }
}

/// A type-erased setting for the reset row.
public struct PGRoundVideoAnySetting {
    public let key: String
    public let isDefault: () -> Bool
    public let reset: () -> Void

    init<Value>(_ setting: PGSetting<Value>) {
        self.key = setting.key
        self.isDefault = {
            return setting.isDefault
        }
        self.reset = {
            setting.reset()
        }
    }
}

/// SG-F5: the camera tile in the attachment gallery.
public enum PGGalleryCameraSettings {
    /// No camera tile at all (the picker never starts the camera).
    public static let hideCamera = PGSetting<Bool>("cameraMasks.gallery.hideCamera", default: false)
    /// The tile stays but shows no live feed until it is tapped.
    public static let noLivePreview = PGSetting<Bool>("cameraMasks.gallery.noLivePreview", default: false)

    static func declare() {
        let _ = PGGalleryCameraSettings.hideCamera
        let _ = PGGalleryCameraSettings.noLivePreview
    }
}

/// «Водяной знак на фото». Read once per photo as a snapshot (`PGPhotoWatermarkConfig.current()`).
/// App Group settings: photos sent from other apps through the share extension get the mark too.
/// (Until 13.0 (190) they were global, under `cameraMasks.photoWatermark.*`; moved by the migration
/// `cameraMasks.photoWatermark.appGroup.v1`.)
public enum PGPhotoWatermarkSettings {
    public static let enabled = PGSetting<Bool>("cameraMasks.outgoingWatermark.enabled", default: false, scope: .appGroup, flags: [.extensions])
    public static let text = PGSetting<String>("cameraMasks.outgoingWatermark.text", default: "", scope: .appGroup, flags: [.extensions])
    /// `PGPhotoWatermarkPosition.rawValue`.
    public static let position = PGSetting<String>("cameraMasks.outgoingWatermark.position", default: "bottomRight", scope: .appGroup, flags: [.extensions])
    /// `PGWatermarkFont.rawValue`.
    public static let font = PGSetting<String>("cameraMasks.outgoingWatermark.font", default: "bold", scope: .appGroup, flags: [.extensions])
    /// % of the short side, 2…12.
    public static let size = PGSetting<Double>("cameraMasks.outgoingWatermark.size", default: 4.0, scope: .appGroup, flags: [.extensions])
    /// %, 10…100.
    public static let opacity = PGSetting<Double>("cameraMasks.outgoingWatermark.opacity", default: 55.0, scope: .appGroup, flags: [.extensions])
    /// `PGWatermarkColor.rawValue`.
    public static let color = PGSetting<String>("cameraMasks.outgoingWatermark.color", default: "white", scope: .appGroup, flags: [.extensions])
    public static let tiled = PGSetting<Bool>("cameraMasks.outgoingWatermark.tiled", default: false, scope: .appGroup, flags: [.extensions])

    /// Also from the share extension's launch: the extension reads these.
    public static func declare() {
        let _ = PGPhotoWatermarkSettings.enabled
        let _ = PGPhotoWatermarkSettings.text
        let _ = PGPhotoWatermarkSettings.position
        let _ = PGPhotoWatermarkSettings.font
        let _ = PGPhotoWatermarkSettings.size
        let _ = PGPhotoWatermarkSettings.opacity
        let _ = PGPhotoWatermarkSettings.color
        let _ = PGPhotoWatermarkSettings.tiled
    }
}

public enum PGRoundVideoCodec: String, CaseIterable {
    case h264
    case hevc
}

public enum PGRoundVideoStabilization: String, CaseIterable {
    case standard
    case off
    case cinematic
}

/// 0.5× is not a start zoom: it is «0,5× на задней камере» (`PGRoundVideoSettings.rearHalfZoom`).
public enum PGRoundVideoStartZoom: String, CaseIterable {
    case one
    case two
    case last

    /// Fixed multiplier of the camera's neutral (1×) zoom; `last` is resolved by the config.
    public var multiplier: Double? {
        switch self {
        case .one:
            return 1.0
        case .two:
            return 2.0
        case .last:
            return nil
        }
    }
}

public enum PGRoundVideoMicrophoneMode: String, CaseIterable {
    /// The audio session as Telegram configures it.
    case standard = "default"
    /// `AVAudioSession.Mode.videoRecording`: no voice processing.
    case videoRecording
    /// `AVAudioSession.Mode.voiceChat`: the system's noise and echo cancellation.
    case voiceChat
}

public enum PGWatermarkFont: String, CaseIterable {
    case regular
    case bold
    case mono
    case italic
}

public enum PGWatermarkColor: String, CaseIterable {
    case white
    case black
    case red
    case yellow
}

/// Positions inside the circle: only horizontally centred ones, corners would be cut by the mask.
public enum PGRoundWatermarkPosition: String, CaseIterable {
    case bottom
    case top
    case center
}

public enum PGPhotoWatermarkPosition: String, CaseIterable {
    case bottomRight
    case bottomLeft
    case topRight
    case topLeft
    case center
}

public enum PGCameraPipelineSettings {
    /// Touches every declaration of this module (called from `PGCameraMasksModule.register()`).
    public static func declare() {
        PGRoundVideoSettings.declare()
        PGGalleryCameraSettings.declare()
        PGPhotoWatermarkSettings.declare()
    }
}
