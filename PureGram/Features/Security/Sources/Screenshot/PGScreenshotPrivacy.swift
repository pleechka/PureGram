import Foundation
import UIKit
import AsyncDisplayKit
import Display
import TelegramCore
import AccountContext
import UIKitRuntimeUtils
import PGCore
import PGHooks
import PGFeaturesShared

/// «Скрывать чат на скриншотах»: one setting (`security.screenshotPrivacy`), one point that applies
/// it (`PGChatScreenHooks.hidesChromeFromCapture` → header, input panel, the panels over it,
/// navigation buttons, quick buttons come out empty on screenshots and screen recordings; the
/// messages stay; no send animation). The menu row and the chat's quick button write the same
/// setting — the button no longer flips any master switch. «И список чатов» does the same for the
/// whole chat list screen (rows, header, folder tabs).
enum PGScreenshotPrivacy {
    private static var chatListKey: UInt8 = 0

    static func register() {
        PGChatScreenHooks.hidesChromeFromCapture.register({ _, _ in
            return PGSecuritySettings.screenshotPrivacy.value
        })
        PGQuickActions.actions.register(PGQuickAction(
            id: PGQuickActionIds.screenshotPrivacy,
            order: 700,
            title: { PGStrings.Security.Screenshot.quickAction },
            iconName: "Chat/Context Menu/Lock",
            isOn: { _ in
                return PGSecuritySettings.screenshotPrivacy.value
            },
            perform: { context in
                PGSecuritySettings.screenshotPrivacy.set(!PGSecuritySettings.screenshotPrivacy.value)
                // The chat applies it on its next layout: ask for one now.
                (context.chatController as? ViewController)?.requestLayout(transition: .immediate)
            }
        ))
        PGChatListChromeHooks.containerDidLayout.register({ layout in
            let hides = PGSecuritySettings.screenshotPrivacy.value && PGSecuritySettings.screenshotPrivacyChatList.value
            let node = layout.node
            let applied = (objc_getAssociatedObject(node, &PGScreenshotPrivacy.chatListKey) as? NSNumber)?.boolValue ?? false
            if hides == applied {
                return
            }
            objc_setAssociatedObject(node, &PGScreenshotPrivacy.chatListKey, NSNumber(value: hides), .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
            setLayerDisableScreenshots(node.layer, hides)
        })
    }
}
