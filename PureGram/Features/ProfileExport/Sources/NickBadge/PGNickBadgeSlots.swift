import Foundation
import UIKit
import ObjectiveC
import AsyncDisplayKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import AccountContext
import ComponentFlow
import ChatListUI
import UndoUI
import LocalizedPeerData
import PGCore
import PGHooks
import PGNickBadgeSlot

// Where the badge is drawn. Every place reads the same in-memory table through one provider:
//   - chat header, contacts, peer lists — `PGNickBadgeSlot` lines in those files;
//   - chat list rows — `PGChatListHooks.rowDidLayout`;
//   - profile header — `PGPeerInfoHooks.headerDidLayout`;
//   - the author line of a bubble — `PGMessageDecorationHooks.authorBadge`.
// The colour is the theme's own for the marks beside a name (as AyuGram does), or the header's on a
// coloured profile. A tap says in a bulletin whose badge it is.

enum PGNickBadgeSlots {
    /// Line heights of the places (points): a badge is a little smaller than the name's capitals.
    static let chatListHeight: CGFloat = 16.0
    static let bubbleHeight: CGFloat = 15.0
    static let bulletinHeight: CGFloat = 32.0

    static func register() {
        PGNickBadgeSlot.provider.register({ request in
            let context = request.context
            let peerId = request.peerId
            guard PGNickBadgeSettings.isEnabled.value, let badge = PGNickBadgeService.shared.badge(for: peerId, accountPeerId: context.account.peerId) else {
                return nil
            }
            return PGNickBadgeContent(image: PGNickBadgeArt.template(for: badge, height: request.height), color: request.color ?? PGNickBadgeSlots.color(context: context), tap: { _ in
                pgPresentNickBadgeBulletin(context: context, peerId: peerId)
            })
        })

        PGChatListHooks.rowDidLayout.register({ layout in
            PGNickBadgeSlots.layoutChatListRow(layout)
        })
        // The row's title leaves room for the badge, so a long name is cut before it.
        PGChatListHooks.titleAccessoryWidth.register({ row in
            guard let peerId = PGNickBadgeSlots.chatListBadgePeerId(row.peer, context: row.context) else {
                return 0.0
            }
            return PGNickBadgeSlot.reservedWidth(peerId: peerId, context: row.context, height: PGNickBadgeSlots.chatListHeight)
        })

        PGPeerInfoHooks.headerDidLayout.register({ header in
            PGNickBadgeSlots.layoutProfileHeader(header)
        })
        // The centered name leaves room for the badge, so the name with the badge stays centered.
        PGPeerInfoHooks.titleTrailingInset.register({ request in
            return PGNickBadgeSlot.reservedWidth(peerId: request.peer.id, context: request.context, height: PGNickBadgeSlots.profileHeight(titleHeight: request.titleHeight))
        })

        PGMessageDecorationHooks.authorBadge.register({ message, context in
            guard PGNickBadgeSettings.isEnabled.value, let author = message.author else {
                return nil
            }
            guard let badge = PGNickBadgeService.shared.badge(for: author.id, accountPeerId: context.account.peerId) else {
                return nil
            }
            let image = PGNickBadgeArt.image(for: badge, height: PGNickBadgeSlots.bubbleHeight, color: PGNickBadgeSlots.color(context: context))
            let peerId = author.id
            return PGMessageAuthorBadge(image: image, size: image.size, tap: {
                pgPresentNickBadgeBulletin(context: context, peerId: peerId)
            })
        })
    }

    /// The theme's colour of the marks beside a name (Telegram's own check of a verified channel). Any thread.
    static func color(context: AccountContext) -> UIColor {
        return context.sharedContext.currentPresentationData.with { $0 }.theme.list.itemCheckColors.fillColor
    }

    // MARK: - Chat list

    private static var chatListBadgeKey: UInt8 = 0

    /// Whose badge a chat list row shows: the user of a private or secret chat, or the channel. Not on
    /// Saved Messages: that row is titled after the chat, not after a person.
    static func chatListBadgePeerId(_ peer: EnginePeer?, context: AccountContext) -> EnginePeer.Id? {
        switch peer {
        case let .user(user)?:
            return user.id == context.account.peerId ? nil : user.id
        case let .secretChat(secretChat)?:
            return secretChat.regularPeerId
        case let .channel(channel)?:
            return channel.id
        default:
            return nil
        }
    }

    /// After the title and the icons that follow it (emoji status, verification, muted, hidden), in
    /// the title's own container. The row reserves room for it (`titleAccessoryWidth`); a badge that
    /// arrives after the row was laid out and does not fit before the date hides instead of
    /// covering it, until the row is laid out again.
    private static func layoutChatListRow(_ layout: PGChatListRowLayout) {
        guard let node = layout.node as? ChatListItemNode else {
            return
        }
        var badgeView = objc_getAssociatedObject(node, &PGNickBadgeSlots.chatListBadgeKey) as? PGNickBadgeView
        let titleNode = node.titleNode
        let peerId = PGNickBadgeSlots.chatListBadgePeerId(layout.peer, context: layout.context)
        // Nearly every row has none: nothing is measured or added for it.
        guard let container = titleNode.supernode?.view, badgeView != nil || PGNickBadgeSlot.content(peerId: peerId, context: layout.context, height: PGNickBadgeSlots.chatListHeight) != nil else {
            return
        }
        let titleFrame = titleNode.frame
        var originX = titleFrame.maxX
        var limitX = container.bounds.width
        for sublayer in container.layer.sublayers ?? [] {
            if sublayer === titleNode.layer || sublayer === badgeView?.layer || sublayer.isHidden || sublayer.opacity <= 0.0 {
                continue
            }
            let frame = sublayer.frame
            if frame.minX < titleFrame.maxX - 1.0 || frame.midY < titleFrame.minY || frame.midY > titleFrame.maxY {
                continue
            }
            if sublayer.asyncdisplaykit_node is TextNode {
                // The date (or a label) on the same line: the badge must end before it.
                limitX = min(limitX, frame.minX)
                continue
            }
            let isTitleIcon = sublayer.delegate is ComponentHostView<Empty> || sublayer.asyncdisplaykit_node is ASImageNode || sublayer.delegate is UIImageView
            if isTitleIcon && frame.minX <= titleFrame.maxX + 96.0 && frame.height <= titleFrame.height + 12.0 {
                originX = max(originX, frame.maxX)
            }
        }
        // The limit stays with the view: a badge drawn later (the table read after this layout,
        // `refreshVisibleSlots`) hides instead of covering the date too.
        PGNickBadgeSlot.update(&badgeView, peerId: peerId, context: layout.context, container: container, originX: originX, centerY: titleFrame.midY, height: PGNickBadgeSlots.chatListHeight, maxX: limitX - 4.0)
        objc_setAssociatedObject(node, &PGNickBadgeSlots.chatListBadgeKey, badgeView, .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
    }

    // MARK: - Profile header

    private static var headerBadgeKey: UInt8 = 0

    /// Badge height in the profile header for a name line of `titleHeight`.
    static func profileHeight(titleHeight: CGFloat) -> CGFloat {
        return max(14.0, floor(titleHeight * 0.72))
    }

    /// The header draws the name twice (the regular and the expanded state, `titleStateViews`); each
    /// state's view carries the name's icons (emoji status, premium / verification). The badge goes
    /// after them in both, so it scales and fades with the name; the header keeps the regular name
    /// centered with the badge (`titleTrailingInset`).
    private static func layoutProfileHeader(_ header: PGPeerInfoHeader) {
        let peerId = header.peer?.id
        for titleView in header.titleStateViews {
            var badgeView = objc_getAssociatedObject(titleView, &PGNickBadgeSlots.headerBadgeKey) as? PGNickBadgeView
            var originX = titleView.bounds.width
            for subview in titleView.subviews where subview is ComponentHostView<Empty> {
                if subview.isHidden || subview.alpha <= 0.0 || subview.frame.width <= 0.0 || subview.frame.maxX <= 0.0 {
                    continue
                }
                originX = max(originX, subview.frame.maxX)
            }
            let height = PGNickBadgeSlots.profileHeight(titleHeight: titleView.bounds.height)
            PGNickBadgeSlot.update(&badgeView, peerId: peerId, context: header.context, container: titleView, originX: originX, centerY: titleView.bounds.midY, height: height, color: header.accentColor)
            objc_setAssociatedObject(titleView, &PGNickBadgeSlots.headerBadgeKey, badgeView, .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
        }
    }
}

// MARK: - Bulletin

/// What a tap on a badge says.
func pgNickBadgeCaption(badge: PGNickBadge, name: String, isChannel: Bool) -> String {
    let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
    let resolvedName = trimmed.isEmpty ? PGStrings.NickBadge.Bulletin.someone : trimmed
    switch badge {
    case .team:
        return isChannel ? PGStrings.NickBadge.Bulletin.channel(name: resolvedName) : PGStrings.NickBadge.Bulletin.team(name: resolvedName)
    case .user:
        return isChannel ? PGStrings.NickBadge.Bulletin.friendChannel(name: resolvedName) : PGStrings.NickBadge.Bulletin.user(name: resolvedName)
    }
}

/// The bulletin parses markdown; names are user text and must stay plain. A
/// word joiner between markup characters keeps them from forming `**`, `__` or `](`.
func pgNickBadgePlainMarkdown(_ text: String) -> String {
    let markup: Set<Character> = ["*", "_", "[", "]", "(", ")", "`", "~", "|"]
    var result = ""
    result.reserveCapacity(text.count)
    var previousWasMarkup = false
    for character in text {
        let isMarkup = markup.contains(character)
        if isMarkup && previousWasMarkup {
            result.append("\u{2060}")
        }
        result.append(character)
        previousWasMarkup = isMarkup
    }
    return result
}

func pgPresentNickBadgeBulletin(context: AccountContext, peerId: EnginePeer.Id) {
    guard let badge = PGNickBadgeService.shared.badge(for: peerId, accountPeerId: context.account.peerId) else {
        return
    }
    let _ = (context.engine.data.get(TelegramEngine.EngineData.Item.Peer.Peer(id: peerId))
    |> deliverOnMainQueue).start(next: { peer in
        guard let (_, topController) = pgProfileExportTopController(context: context) else {
            return
        }
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        let name = peer?.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder) ?? ""
        let text = pgNickBadgePlainMarkdown(pgNickBadgeCaption(badge: badge, name: name, isChannel: peerId.namespace == Namespaces.Peer.CloudChannel))
        let image = PGNickBadgeArt.image(for: badge, height: PGNickBadgeSlots.bulletinHeight, color: presentationData.theme.list.itemCheckColors.fillColor)
        topController.present(UndoOverlayController(
            presentationData: presentationData,
            content: .image(image: image, title: nil, text: text, round: false, undoText: nil),
            elevatedLayout: false,
            action: { _ in
                return true
            }
        ), in: .current)
    })
}
