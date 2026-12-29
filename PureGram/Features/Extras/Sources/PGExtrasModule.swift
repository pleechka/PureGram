import Foundation
import PGCore
import PGFeaturesShared

/// Entry point of PGExtras: user features known from Swiftgram (W5-SG), written as features of this
/// client. Settings and the TelegramCore points are in PGFeaturesShared
/// (`Sources/Extras/`, registered before this module); here — the menu and the app's handlers.
public enum PGExtrasModule {
    /// Declares menu rows and hook handlers. Called once on the main thread from
    /// `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        PGExtrasMenu.register()
        PGExtrasProfileMenu.register()
        PGExtrasSelection.register()
        PGExtrasSelectionRanges.register()
        PGExtrasLinks.register()
        PGExtrasAutolock.register()
        PGExtrasRoutes.register()
    }
}
