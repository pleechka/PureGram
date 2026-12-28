import Foundation
import Display
import AccountContext
import PGCore
import PGHooks

/// Shortcut links (Swiftgram's `tg://sg/…` routes, the ones a user has a use for):
/// `puregram://contacts` (also `pg://contacts`) opens the contacts, `puregram://ios_settings` the
/// app's page in the iOS Settings. Handy for Shortcuts and widgets. `puregram://settings` (the menu)
/// is PGSettingsUI's own.
enum PGExtrasRoutes {
    static func register() {
        PGLifecycleHooks.openURL.register({ url, context, _ in
            guard let scheme = url.scheme?.lowercased(), scheme == "puregram" || scheme == "pg" else {
                return false
            }
            switch url.host?.lowercased() ?? "" {
            case "contacts":
                guard let rootController = context.sharedContext.mainWindow?.viewController as? TelegramRootControllerInterface else {
                    return false
                }
                rootController.openContacts()
                return true
            case "ios_settings", "iossettings":
                context.sharedContext.applicationBindings.openSettings()
                return true
            default:
                return false
            }
        }, order: 900)
    }
}
