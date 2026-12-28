import Foundation
import PGCore

/// Settings of the masks themselves (round videos, calls, the catalog, the virtual camera). The
/// camera-pipeline settings (round video quality, watermarks, gallery camera) live in
/// PGCameraPipeline, the anonymous mode in PGFeaturesShared.
enum PGMaskSettings {
    /// Masks in round videos: the button and panel on the camera screen, and processing.
    static let enabled = PGSetting<Bool>("cameraMasks.masks.enabled", default: false)
    /// `PGMaskSelection.storage`.
    static let selection = PGSetting<String>("cameraMasks.masks.selection", default: "")
    /// The same mask in calls (front camera).
    static let inCalls = PGSetting<Bool>("cameraMasks.masks.calls", default: false)
    /// Disk limit of downloaded catalog masks, MB: "50", "100", "200", "400", "800", "1024".
    static let cacheLimit = PGSetting<String>("cameraMasks.masks.cacheLimit", default: "200")
    /// Service state of the catalog: never exported.
    static let catalogETag = PGSetting<String>("cameraMasks.masks.catalogETag", default: "", flags: [.noExport])
    static let catalogFetchedAt = PGSetting<Double>("cameraMasks.masks.catalogFetchedAt", default: 0.0, flags: [.noExport])

    static func declare() {
        let _ = PGMaskSettings.enabled
        let _ = PGMaskSettings.selection
        let _ = PGMaskSettings.inCalls
        let _ = PGMaskSettings.cacheLimit
        let _ = PGMaskSettings.catalogETag
        let _ = PGMaskSettings.catalogFetchedAt
    }
}

/// One item of the virtual camera library: metadata here, the file in the app container.
struct PGVirtualCameraItem: Codable, Equatable, PGSettingValue {
    enum Kind: String, Codable {
        case image
        case gif
        case video
    }

    var id: String
    var title: String
    /// File name only (the container path changes between installs).
    var fileName: String
    var kind: Kind
    var createdAt: Double
}

enum PGVirtualCameraSettings {
    /// Calls send a picture, GIF or video instead of the camera.
    static let enabled = PGSetting<Bool>("cameraMasks.virtualCamera.enabled", default: false)
    /// Id of the chosen item; "" = none (the real camera).
    static let selected = PGSetting<String>("cameraMasks.virtualCamera.selected", default: "")
    /// A video starts over at the end (otherwise its last frame stays).
    static let loop = PGSetting<Bool>("cameraMasks.virtualCamera.loop", default: false)
    /// The library (files stay on this device: not exported).
    static let items = PGSetting<[PGVirtualCameraItem]>("cameraMasks.virtualCamera.items", default: [], flags: [.noExport])

    static func declare() {
        let _ = PGVirtualCameraSettings.enabled
        let _ = PGVirtualCameraSettings.selected
        let _ = PGVirtualCameraSettings.loop
        let _ = PGVirtualCameraSettings.items
    }

    static var selectedItem: PGVirtualCameraItem? {
        guard PGVirtualCameraSettings.enabled.value else {
            return nil
        }
        let id = PGVirtualCameraSettings.selected.value
        if id.isEmpty {
            return nil
        }
        return PGVirtualCameraSettings.items.value.first(where: { $0.id == id })
    }
}
