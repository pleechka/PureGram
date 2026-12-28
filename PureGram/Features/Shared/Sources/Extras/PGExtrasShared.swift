import Foundation
import TelegramCore
import PGCore

/// The part of PGExtras (Swiftgram-parity features, W5-SG) that the extensions also link: the
/// settings (the notification service reads `hideAccountInNotifications`) and the handlers of the
/// points compiled into TelegramCore.
public enum PGExtrasShared {
    /// Called from `PGFeaturesShared.registerForApp()` and `.registerForExtension()`.
    public static func register() {
        PGExtrasSettings.declare()

        PGExtrasCoreHooks.restrictionText.register({ text, reason, platform in
            if !PGExtrasSettings.restrictionReasonCode.value || reason.isEmpty {
                return text
            }
            return text + "\n" + reason + "-" + platform
        })

        if PGCore.environment?.process.isApp ?? false {
            PGExtrasCoreHooks.searchesPartialWords.register({
                return PGExtrasSettings.searchPartialWords.value
            })
        }
    }
}
