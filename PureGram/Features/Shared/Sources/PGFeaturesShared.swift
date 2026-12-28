import Foundation

/// Light aggregator linked into the app and into the extensions (notification service, share).
/// Each zone owns its `Sources/<Zone>/<Zone>Shared.swift`; nobody edits this file after wave 1.
public enum PGFeaturesShared {
    /// App process: called by `PGFeatures.registerAll()` before the feature modules register.
    public static func registerForApp() {
        PGFeaturesShared.registerZones()
    }

    /// Extension processes: called instead of `PGFeatures.registerAll()`, after `PGCore.bootstrap`
    /// and before `PGHookRegistry.freeze()`.
    public static func registerForExtension() {
        PGFeaturesShared.registerZones()
    }

    private static func registerZones() {
        PGGhostModeShared.register()
        PGAntiDeleteShared.register()
        PGMessagesShared.register()
        PGAppearanceShared.register()
        PGInterfaceShared.register()
        PGVoiceShared.register()
        PGCameraMasksShared.register()
        PGCallsMediaShared.register()
        PGSecurityShared.register()
        PGNetworkSpoofShared.register()
        PGProfileExportShared.register()
        // W5-SG: Swiftgram-parity features (settings, NSE flag, TelegramCore points).
        PGExtrasShared.register()
    }
}
