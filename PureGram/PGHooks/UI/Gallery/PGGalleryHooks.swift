// The media gallery: extra items in the «…» menu of photos and videos (copy photo, «read»
// for view-once, AirPlay, subtitles…), the footer after layout (buttons: photo translation) and
// the video items themselves (overlays over the playing video: subtitles). Call sites:
// ChatImageGalleryItem, UniversalVideoGalleryItem, ChatItemGalleryFooterContentNode (GalleryUI).

import Foundation
import UIKit
import AsyncDisplayKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import AccountContext
import ContextUI
import UniversalMediaPlayer
import PGCore

public enum PGGalleryItemKind {
    case image
    case video
}

public struct PGGalleryMenuContext {
    public let context: AccountContext
    public let message: Message?
    public let kind: PGGalleryItemKind
    /// The viewer keeps the media from being saved or copied (the message's or the chat's copy
    /// protection, paid media) — Telegram's own menu hides «Save» then.
    public let isCopyProtected: Bool
}

public struct PGGalleryFooterLayout {
    public let context: AccountContext
    public let message: Message?
    /// The footer's content node: add feature buttons here; they are laid out on every call.
    public let contentNode: ASDisplayNode
    public let width: CGFloat
    public let panelHeight: CGFloat
    public let transition: ContainedViewLayoutTransition
}

/// A gallery video item that got its player.
public struct PGGalleryVideoItem {
    public let context: AccountContext
    /// nil when the item is not a message (an avatar video, a web video).
    public let message: Message?
    /// The played video of the message (paid media, web page videos included), nil for other items.
    public let file: TelegramMediaFile?
    /// The item node: features add overlays above the video as its subnodes.
    public let itemNode: ASDisplayNode
    /// The player's status (position, rate, playing / paused).
    public let status: Signal<MediaPlayerStatus?, NoError>

    public init(context: AccountContext, message: Message?, file: TelegramMediaFile?, itemNode: ASDisplayNode, status: Signal<MediaPlayerStatus?, NoError>) {
        self.context = context
        self.message = message
        self.file = file
        self.itemNode = itemNode
        self.status = status
    }
}

/// Layout of a gallery video item.
public struct PGGalleryVideoItemLayout {
    public let itemNode: ASDisplayNode
    public let size: CGSize
    /// Bottom space taken by the gallery's own controls (footer, scrubber) plus the safe area;
    /// only the safe area while the controls are hidden.
    public let bottomInset: CGFloat
    public let transition: ContainedViewLayoutTransition

    public init(itemNode: ASDisplayNode, size: CGSize, bottomInset: CGFloat, transition: ContainedViewLayoutTransition) {
        self.itemNode = itemNode
        self.size = size
        self.bottomInset = bottomInset
        self.transition = transition
    }
}

public enum PGGalleryHooks {
    /// Providers of items appended to a gallery item's «…» menu.
    public static let menuItems = PGHookPoint<(PGGalleryMenuContext) -> [ContextMenuItem]>("gallery.menuItems")

    /// Observer after the footer's layout (main thread).
    public static let footerDidLayout = PGHookPoint<(PGGalleryFooterLayout) -> Void>("gallery.footerDidLayout")

    /// Policy (first non-nil wins): `false` = a vertical swipe on a gallery video dismisses it
    /// instead of starting picture-in-picture. nil = upstream.
    public static let swipeToPictureInPicture = PGHookPoint<(AccountContext) -> Bool?>("gallery.swipeToPictureInPicture")

    /// Observer: a video item got its player or was set up again with a new item (`setupItem`).
    /// Main thread. The same node is reused for the same video, so handlers keep their state on it.
    public static let videoItemDidLoad = PGHookPoint<(PGGalleryVideoItem) -> Void>("gallery.videoItemDidLoad")

    /// Observer: the video item was laid out, or its controls were shown / hidden. Main thread.
    public static let videoItemDidLayout = PGHookPoint<(PGGalleryVideoItemLayout) -> Void>("gallery.videoItemDidLayout")

    public static func notifyVideoItemDidLoad(context: AccountContext, message: Message?, file: TelegramMediaFile?, itemNode: ASDisplayNode, status: Signal<MediaPlayerStatus?, NoError>) {
        if PGGalleryHooks.videoItemDidLoad.isEmpty {
            return
        }
        let item = PGGalleryVideoItem(context: context, message: message, file: file, itemNode: itemNode, status: status)
        for handler in PGGalleryHooks.videoItemDidLoad.handlers {
            handler(item)
        }
    }

    public static func notifyVideoItemDidLayout(itemNode: ASDisplayNode, size: CGSize, bottomInset: CGFloat, transition: ContainedViewLayoutTransition) {
        if PGGalleryHooks.videoItemDidLayout.isEmpty {
            return
        }
        let layout = PGGalleryVideoItemLayout(itemNode: itemNode, size: size, bottomInset: bottomInset, transition: transition)
        for handler in PGGalleryHooks.videoItemDidLayout.handlers {
            handler(layout)
        }
    }

    public static func allowsSwipeToPictureInPicture(context: AccountContext) -> Bool {
        for handler in PGGalleryHooks.swipeToPictureInPicture.handlers {
            if let value = handler(context) {
                return value
            }
        }
        return true
    }

    public static func appendMenuItems(_ items: [ContextMenuItem], context: AccountContext, message: Message?, kind: PGGalleryItemKind, isCopyProtected: Bool) -> [ContextMenuItem] {
        if PGGalleryHooks.menuItems.isEmpty {
            return items
        }
        let menuContext = PGGalleryMenuContext(context: context, message: message, kind: kind, isCopyProtected: isCopyProtected)
        var extra: [ContextMenuItem] = []
        for handler in PGGalleryHooks.menuItems.handlers {
            extra.append(contentsOf: handler(menuContext))
        }
        if extra.isEmpty {
            return items
        }
        if items.isEmpty {
            return extra
        }
        return items + [.separator] + extra
    }

    public static func notifyFooterDidLayout(context: AccountContext, message: Message?, contentNode: ASDisplayNode, width: CGFloat, panelHeight: CGFloat, transition: ContainedViewLayoutTransition) {
        if PGGalleryHooks.footerDidLayout.isEmpty {
            return
        }
        let layout = PGGalleryFooterLayout(context: context, message: message, contentNode: contentNode, width: width, panelHeight: panelHeight, transition: transition)
        for handler in PGGalleryHooks.footerDidLayout.handlers {
            handler(layout)
        }
    }
}
