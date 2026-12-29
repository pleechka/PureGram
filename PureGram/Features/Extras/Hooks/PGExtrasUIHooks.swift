// swift_library PGExtrasHooks: UI points of the Swiftgram-parity features (W5-SG) that need
// AccountContext. Below every module that calls them (the chat selection panel, TelegramUI): only
// PGCore, TelegramCore, AccountContext, Display. Handlers are registered by PGExtras. An empty
// point = upstream.

import Foundation
import UIKit
import Display
import TelegramCore
import AccountContext
import PGCore

/// A button PGExtras puts on the chat's selection panel.
public enum PGExtrasSelectionAction {
    /// Forward the selected messages to «Избранное» without opening it.
    case saveToCloud
    /// Pick a chat and forward the selected messages there without the author's name.
    case forwardWithoutAuthor
}

/// A long-pressed link in a chat: what PGExtras may add to its menu.
public struct PGExtrasLinkContext {
    public let context: AccountContext
    public let url: String
    /// Presents a controller over the chat (`in: .window(.root)`).
    public let present: (ViewController) -> Void

    public init(context: AccountContext, url: String, present: @escaping (ViewController) -> Void) {
        self.context = context
        self.url = url
        self.present = present
    }
}

/// One extra action of a link menu, drawn by the call site as a context menu item or an action sheet
/// button (both menus exist upstream).
public struct PGExtrasLinkAction {
    public let title: String
    /// Bundle image name of the context menu icon.
    public let iconName: String
    public let action: () -> Void

    public init(title: String, iconName: String, action: @escaping () -> Void) {
        self.title = title
        self.iconName = iconName
        self.action = action
    }
}

/// «Выделить всё между»: the messages from the first selected one to the last.
public struct PGExtrasSelectionRange {
    public let context: AccountContext
    public let peerId: EnginePeer.Id
    public let threadId: Int64?
    public let messageIds: [EngineMessage.Id]
    public let completion: ([EngineMessage.Id]) -> Void

    public init(context: AccountContext, peerId: EnginePeer.Id, threadId: Int64?, messageIds: [EngineMessage.Id], completion: @escaping ([EngineMessage.Id]) -> Void) {
        self.context = context
        self.peerId = peerId
        self.threadId = threadId
        self.messageIds = messageIds
        self.completion = completion
    }
}

public enum PGExtrasUIHooks {
    public static let selectionRange = PGHookPoint<(PGExtrasSelectionRange) -> Void>("extras.selectionRange")

    public static func selectBetween(_ range: PGExtrasSelectionRange) {
        PGExtrasUIHooks.selectionRange.handlers.first?(range)
    }

    /// Policy: perform a selection-panel action for these messages (main thread). `true` = handled.
    public static let selectionAction = PGHookPoint<(PGExtrasSelectionAction, AccountContext, [EngineMessage.Id]) -> Bool>("extras.selectionAction")

    /// Providers of extra actions for a long-pressed link (main thread).
    public static let linkActions = PGHookPoint<(PGExtrasLinkContext) -> [PGExtrasLinkAction]>("extras.linkActions")

    /// Policy: open an external link inside the app (SFSafariViewController) instead of Safari.
    /// `true` = handled. Main thread.
    public static let openInAppBrowser = PGHookPoint<(URL, AccountContext, NavigationController?) -> Bool>("extras.openInAppBrowser")

    /// PURE hook target: ChatMessageSelectionInputPanelNode.
    public static func performSelectionAction(_ action: PGExtrasSelectionAction, context: AccountContext, messageIds: [EngineMessage.Id]) {
        for handler in PGExtrasUIHooks.selectionAction.handlers {
            if handler(action, context, messageIds) {
                return
            }
        }
    }

    /// PURE hook target: ChatControllerOpenLinkContextMenu. Empty without handlers.
    public static func actions(forLink context: @autoclosure () -> PGExtrasLinkContext) -> [PGExtrasLinkAction] {
        if PGExtrasUIHooks.linkActions.isEmpty {
            return []
        }
        let value = context()
        var result: [PGExtrasLinkAction] = []
        for handler in PGExtrasUIHooks.linkActions.handlers {
            result.append(contentsOf: handler(value))
        }
        return result
    }

    /// PURE hook target: OpenUrl, before the link leaves for an external browser.
    public static func handledInAppBrowser(_ url: URL, context: AccountContext, navigationController: NavigationController?) -> Bool {
        for handler in PGExtrasUIHooks.openInAppBrowser.handlers {
            if handler(url, context, navigationController) {
                return true
            }
        }
        return false
    }
}
