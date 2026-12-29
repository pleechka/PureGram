import Foundation
import SwiftSignalKit
import PGCore

/// Entry point of the PGProfileExport feature module (W4-1): the PureGram nick badge, fake gifts,
/// local stars and local premium, chat export.
public enum PGProfileExportModule {
    private static var fakeGiftsDisposable: Disposable?

    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        assert(Thread.isMainThread)
        PGNickBadgeSettings.declare()
        PGFakeGiftsSettings.declare()
        PGLocalStars.declare()
        PGChatExportSettings.declare()

        // PureGram's badge beside names: slots, the list, menu.
        PGNickBadgeSlots.register()
        PGNickBadgeMenu.register()
        PGNickBadgeService.shared.start()

        // Fake gifts: the profile's list, the gift screen's menu, the store per account.
        PGFakeGiftsHooks.register()
        PGFakeGiftsMenu.register()
        PGProfileExportModule.fakeGiftsDisposable = (PGFakeGiftsSettings.isEnabled.signal
        |> distinctUntilChanged).start(next: { enabled in
            PGFakeGiftsStore.shared.setEnabled(enabled)
        })
        // Local stars: the Stars balance shown on this device (same tab, own section).
        PGLocalStars.register()

        // Chat export: entry points; temporary trees of old jobs are removed off the main thread.
        PGChatExportMenu.register()
        PGChatToolsMenu.register()
        PGChatExportManager.shared.removeStaleJobs()
    }
}
