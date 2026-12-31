import Foundation
import PGSettingsUI
import PGFeaturesShared
import PGGhostMode
import PGAntiDelete
import PGMessages
import PGAppearance
import PGInterface
import PGVoice
import PGCameraMasks
import PGCallsMedia
import PGSecurity
import PGNetworkSpoof
import PGVless
import PGProfileExport
import PGExtras
import PGRegDate
import PGTikTok
import PGSmoothness
import PGUsage
import PGUpdates

/// Aggregator of the feature modules, called from `AppDelegate` (see FOUNDATION_SPEC §2):
/// `PGCore.bootstrap` → `PGFeatures.registerAll()` → `PGCore.runGlobalMigrations()` →
/// `PGHookRegistry.freeze()`. Only `register()` calls live here; nobody edits it after wave 1.
public enum PGFeatures {
    public static func registerAll() {
        assert(Thread.isMainThread)
        // The menu skeleton first: features add rows to its sections.
        PGSettingsUI.register()
        // Before the other features: a measurement that is on covers their start too.
        PGSmoothnessModule.register()
        PGFeaturesShared.registerForApp()
        PGGhostModeModule.register()
        PGAntiDeleteModule.register()
        PGMessagesModule.register()
        PGAppearanceModule.register()
        PGInterfaceModule.register()
        PGVoiceModule.register()
        PGCameraMasksModule.register()
        PGCallsMediaModule.register()
        PGSecurityModule.register()
        PGNetworkSpoofModule.register()
        PGVlessModule.register()
        PGProfileExportModule.register()
        // W5-SG: Swiftgram-parity features.
        PGExtrasModule.register()
        // W7-RD2: «Дата регистрации».
        PGRegDateModule.register()
        // OWN1108-C: «Скачивание из TikTok».
        PGTikTokModule.register()
        PGUsageModule.register()
        PGUpdatesModule.register()
    }
}
