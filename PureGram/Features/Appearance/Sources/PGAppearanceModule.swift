import Foundation
import PGAppearanceSettings

/// Entry point of the PGAppearance feature module (owner W2-4): appearance of messages, theme and
/// backgrounds, the profile's info rows and header.
///
/// One snapshot (`PGAppearanceSnapshot`) carries everything that changes the theme or the layout of
/// messages; it rebuilds the theme once per change (PGThemeHooks.invalidate). Decorations that need
/// no relayout (animated backgrounds, snowfall, screen-edge bands) follow their own settings' signals.
public enum PGAppearanceModule {
    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        assert(Thread.isMainThread)
        PGAppearanceSettings.declare()

        PGFonts.register()
        PGCustomFonts.registerProvider()
        PGAppearanceTheme.register()
        PGAmoledKeyboard.register()
        PGChatMessages.register()
        PGChatDecor.register()
        PGChatListDecor.register()
        PGProfileDecor.register()
        PGAppearancePendingPoints.register()

        PGAppearanceMenu.register()
    }
}
