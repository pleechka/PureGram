import Foundation

/// Entry point of the PGCallsMedia feature module. Owner: W3-3.
public enum PGCallsMediaModule {
    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        assert(Thread.isMainThread)
        PGCallsMediaSettings.declare()

        PGTransferTuning.register()
        PGWeakNetworkMonitor.register()
        PGGalleryTweaks.register()
        PGSubtitlesFeature.register()
        PGDownloadStatusViews.register()
        PGCallFeatures.register()
        PGCallsMediaMenu.register()

        // Handlers of the points that requests R1 and R2 add to PGHooks (Sources/Pending).
        PGCallsMediaPending.register()
    }
}
