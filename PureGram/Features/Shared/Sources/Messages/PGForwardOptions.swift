import Foundation
import Postbox
import TelegramCore
import PGCore

/// «Запоминать настройки пересылки»: hidden names and captions stay as they were chosen last time.
public enum PGForwardOptions {
    public static func remember(hideNames: Bool, hideCaptions: Bool) {
        if PGMessagesSettings.rememberForwardOptions.value {
            PGMessagesSettings.forwardHideNames.set(hideNames)
            PGMessagesSettings.forwardHideCaptions.set(hideCaptions)
        }
    }

    public static var remembered: (hideNames: Bool, hideCaptions: Bool)? {
        if !PGMessagesSettings.rememberForwardOptions.value {
            return nil
        }
        let options = (hideNames: PGMessagesSettings.forwardHideNames.value, hideCaptions: PGMessagesSettings.forwardHideCaptions.value)
        return options.hideNames || options.hideCaptions ? options : nil
    }

    /// Paid posts are only forwarded with their author.
    public static func canHide(_ messages: [Message]) -> Bool {
        return !messages.contains(where: { $0.media.contains(where: { $0 is TelegramMediaPaidContent }) })
    }

    public static func initial(for messages: [Message], hideNames: Bool) -> (hideNames: Bool, hideCaptions: Bool) {
        guard let remembered = PGForwardOptions.remembered, PGForwardOptions.canHide(messages) else {
            return (hideNames, false)
        }
        return (hideNames || remembered.hideNames, remembered.hideCaptions)
    }
}
