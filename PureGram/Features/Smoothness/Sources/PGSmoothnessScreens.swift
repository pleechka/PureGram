import Foundation
import UIKit
import Display
import PGCore

/// Names of screens for the recording: the controller's class and nothing from its contents.
enum PGSmoothnessScreens {
    /// Before the first screen.
    static let start = "Launch"
    /// Settings are drawn by the profile's class.
    private static let settings = "Settings"

    private static var names: [ObjectIdentifier: String] = [:]

    static func name(_ controller: UIViewController, isTab: Bool) -> String {
        let kind = type(of: controller)
        let name: String
        if let known = PGSmoothnessScreens.names[ObjectIdentifier(kind)] {
            name = known
        } else {
            name = String(describing: kind)
            PGSmoothnessScreens.names[ObjectIdentifier(kind)] = name
        }
        return isTab && name == "PeerInfoScreenImpl" ? PGSmoothnessScreens.settings : name
    }

    /// The topmost of what lies above the screens. Notes and hints do not hide the screen under them.
    static func overlay(_ controllers: [ViewController]) -> String? {
        for controller in controllers.reversed() {
            let name = PGSmoothnessScreens.name(controller, isTab: false)
            if !["Undo", "Tooltip", "OverlayStatus", "Toast"].contains(where: { name.contains($0) }) {
                return name
            }
        }
        return nil
    }

    /// For the screen with the results.
    static func title(_ screen: String) -> String {
        switch screen {
        case PGSmoothnessScreens.start:
            return PGStrings.Smoothness.Screen.launch
        case PGSmoothnessScreens.settings:
            return PGStrings.Smoothness.Screen.settings
        case "ChatListControllerImpl", "ChatListV2Screen":
            return PGStrings.Smoothness.Screen.chatList
        case "ChatControllerImpl":
            return PGStrings.Smoothness.Screen.chat
        case "PeerInfoScreenImpl", "ProfileScreen":
            return PGStrings.Smoothness.Screen.profile
        case "ContactsController":
            return PGStrings.Smoothness.Screen.contacts
        case "CallListController":
            return PGStrings.Smoothness.Screen.calls
        case "GalleryController":
            return PGStrings.Smoothness.Screen.media
        case "StoryContainerScreen":
            return PGStrings.Smoothness.Screen.stories
        case "ContextControllerImpl":
            return PGStrings.Smoothness.Screen.menu
        case "AttachmentController", "MediaPickerScreenImpl":
            return PGStrings.Smoothness.Screen.attachments
        case "WebAppController":
            return PGStrings.Smoothness.Screen.miniApp
        case "BrowserScreen":
            return PGStrings.Smoothness.Screen.browser
        case "NewsScreen":
            return PGStrings.Smoothness.Screen.news
        case "ItemListController":
            return PGStrings.Smoothness.Screen.list
        default:
            return screen
        }
    }

    static func title(_ motion: PGSmoothnessMotion) -> String {
        switch motion {
        case .launch:
            return PGStrings.Smoothness.Motion.launch
        case .opening:
            return PGStrings.Smoothness.Motion.opening
        case .scroll:
            return PGStrings.Smoothness.Motion.scroll
        case .finger:
            return PGStrings.Smoothness.Motion.finger
        case .settling:
            return PGStrings.Smoothness.Motion.settling
        case .idle:
            return PGStrings.Smoothness.Motion.idle
        }
    }
}
