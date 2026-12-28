import Foundation
import UIKit
import Display
import Postbox
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import ChatListUI
import ContextUI
import AppBundle
import UndoUI
import PGCore
import PGHooks
import PGFeaturesShared

// PureGram: message filters as in AyuGram. A filter line is a word, a phrase or a regular expression
// written as `/pattern/`; what it matches is dimmed (PGMessageDecorations) or, with «Скрывать совсем»,
// left out of groups and channels. «Скрытые авторы» leaves out everything of chosen authors there.
// Private chats are never emptied by a filter: a message missed there would go unnoticed.

/// One line of the filter list.
enum PGFilterPattern {
    case text(String)
    case expression(NSRegularExpression)

    /// Nil for an empty line and for an expression that does not compile.
    init?(_ source: String) {
        let value = source.trimmingCharacters(in: .whitespacesAndNewlines)
        if value.isEmpty {
            return nil
        }
        if value.count > 2 && value.hasPrefix("/") && value.hasSuffix("/") {
            let pattern = String(value.dropFirst().dropLast())
            guard let expression = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive, .anchorsMatchLines]) else {
                return nil
            }
            self = .expression(expression)
        } else {
            self = .text(value)
        }
    }

    func matches(_ text: String) -> Bool {
        switch self {
        case let .text(value):
            return text.range(of: value, options: [.caseInsensitive, .diacriticInsensitive]) != nil
        case let .expression(expression):
            return expression.firstMatch(in: text, options: [], range: NSRange(location: 0, length: (text as NSString).length)) != nil
        }
    }
}

/// Matching against the filter list. The patterns are prepared again only when the list changes; the
/// answer for a text is remembered, because the history builder asks for every message on every update.
final class PGKeywordMatcher {
    static let shared = PGKeywordMatcher()

    private struct Album: Hashable {
        let peerId: PeerId
        let groupingKey: Int64
    }

    private let lock = NSLock()
    private var source: [String] = []
    private var patterns: [PGFilterPattern] = []
    private var answers = NSCache<NSString, NSNumber>()
    /// Albums with a matching caption: their other photos carry no text and go with it.
    private var albums = Set<Album>()

    private func prepare() -> (patterns: [PGFilterPattern], answers: NSCache<NSString, NSNumber>) {
        let keywords = PGMessagesSettings.keywords.value
        self.lock.lock()
        defer {
            self.lock.unlock()
        }
        if self.source != keywords {
            self.source = keywords
            self.patterns = keywords.compactMap { PGFilterPattern($0) }
            // A new cache, not a cleared one: a check still running with the old patterns keeps the old.
            self.answers = NSCache<NSString, NSNumber>()
            self.answers.countLimit = 4000
            self.albums.removeAll()
        }
        return (self.patterns, self.answers)
    }

    func matches(_ text: String) -> Bool {
        if text.isEmpty {
            return false
        }
        let (patterns, answers) = self.prepare()
        if patterns.isEmpty {
            return false
        }
        let key = text as NSString
        if let answer = answers.object(forKey: key) {
            return answer.boolValue
        }
        let result = patterns.contains(where: { $0.matches(text) })
        answers.setObject(NSNumber(value: result), forKey: key)
        return result
    }

    /// `matches` for a message, with the album it belongs to.
    func matches(_ message: Message) -> Bool {
        let result = self.matches(message.text)
        guard let groupingKey = message.groupingKey else {
            return result
        }
        let album = Album(peerId: message.id.peerId, groupingKey: groupingKey)
        self.lock.lock()
        defer {
            self.lock.unlock()
        }
        if result {
            self.albums.insert(album)
            return true
        }
        return self.albums.contains(album)
    }
}

enum PGMessageFilters {
    static func register() {
        PGChatScreenHooks.hidesMessage.register({ message, context, _ in
            return PGMessageFilters.hides(message, account: context.account.id.pg, accountPeerId: context.account.peerId)
        })
        PGChatListHooks.previewText.register({ rowContext in
            let context = rowContext.context
            guard let message = rowContext.messages.last?._asMessage() else {
                return nil
            }
            if !PGMessageFilters.hides(message, account: context.account.id.pg, accountPeerId: context.account.peerId) {
                return nil
            }
            let fontSize = context.sharedContext.currentPresentationData.with { $0 }.listsFontSize.itemListBaseFontSize
            return NSAttributedString(string: PGStrings.Chats.Keywords.hiddenPreview, font: Font.regular(floor(fontSize * 15.0 / 17.0)), textColor: rowContext.theme.chatList.messageTextColor)
        }, order: 210)
        PGChatListHooks.hidesLastMessageAuthor.register({ rowContext in
            let context = rowContext.context
            guard let message = rowContext.messages.last?._asMessage() else {
                return false
            }
            return PGMessageFilters.hides(message, account: context.account.id.pg, accountPeerId: context.account.peerId)
        })
    }

    /// Snapshot reads only: asked for every message of a chat, in layout and inside Postbox transactions.
    static func hides(_ message: Message, account: PGAccountID, accountPeerId: PeerId) -> Bool {
        guard PGMessagesPolicy.filtersHideMessages(account: account) else {
            return false
        }
        let namespace = message.id.peerId.namespace
        guard namespace == Namespaces.Peer.CloudGroup || namespace == Namespaces.Peer.CloudChannel else {
            return false
        }
        guard message.effectivelyIncoming(accountPeerId) else {
            return false
        }
        if let author = message.author, author.id != message.id.peerId {
            let hiddenAuthors = PGMessagesSettings.hiddenAuthors.value(for: account)
            if !hiddenAuthors.isEmpty && hiddenAuthors.contains(author.id.pgKey) {
                return true
            }
        }
        return PGMessagesSettings.keywordHide.value && PGKeywordMatcher.shared.matches(message)
    }

    static func setAuthorHidden(_ isHidden: Bool, author: PGPeerKey, account: PGAccountID) {
        var authors = PGMessagesSettings.hiddenAuthors.value(for: account)
        if isHidden {
            authors.insert(author)
        } else {
            authors.remove(author)
        }
        PGMessagesSettings.hiddenAuthors.set(authors, for: account)
    }

    /// «Скрывать автора» in the menu of a message, while the filter is on.
    static func hideAuthorItem(messages: [Message], context: AccountContext) -> ContextMenuItem? {
        guard PGMessagesSettings.keywordFilter.value, messages.count == 1, let message = messages.first, let author = message.author else {
            return nil
        }
        let namespace = message.id.peerId.namespace
        guard namespace == Namespaces.Peer.CloudGroup || namespace == Namespaces.Peer.CloudChannel else {
            return nil
        }
        guard author.id != context.account.peerId, author.id != message.id.peerId else {
            return nil
        }
        let authorKey = author.id.pgKey
        let messageId = message.id
        return .action(ContextMenuActionItem(id: AnyHashable("pg.hideAuthor"), text: PGStrings.Chats.HiddenAuthors.hide, icon: { theme in
            return generateTintedImage(image: UIImage(bundleImageName: "Chat/Context Menu/Restrict"), color: theme.contextMenu.primaryColor)
        }, action: { _, f in
            f(.default)
            PGMessageFilters.setAuthorHidden(true, author: authorKey, account: context.account.id.pg)
            // The open chat is built again on a message update: the author's messages leave it at once.
            let _ = PGStoredMessageRefresh.refresh(postbox: context.account.postbox, messageId: messageId).start()
            let presentationData = context.sharedContext.currentPresentationData.with { $0 }
            context.sharedContext.mainWindow?.present(UndoOverlayController(presentationData: presentationData, content: .info(title: nil, text: PGStrings.Chats.HiddenAuthors.hidden, timeout: nil, customUndoText: nil), elevatedLayout: false, action: { _ in
                return false
            }), on: .root)
        }))
    }
}
