import Foundation
import Display

// PURE: chat screens that show messages of several chats as one feed («Удалённые сообщения»).

/// A button under the search field of a feed: narrows the search to one kind of messages.
public struct PGFeedSearchScope: Equatable {
    public let id: String
    public let title: String

    public init(id: String, title: String) {
        self.id = id
        self.title = title
    }
}

/// Contents of a chat screen that merges messages of many chats. Built on `.hashTagSearch`
/// (Telegram's own merged list, which knows how to show foreign messages), with what a screen of its
/// own needs on top: a title, an empty state, authors in private chats too, the time and marks on
/// media, which every other custom chat hides, a search of its own and a button for its settings.
/// Its messages carry `PGFeedMessageAttribute`: the chat's name stands over them, and the feed
/// decides their order. Everything here is called on the main thread.
public protocol PGFeedChatContents: ChatCustomContentsProtocol {
    var feedTitle: String { get }
    var feedEmptyTitle: String { get }
    var feedEmptyText: String { get }

    /// The buttons under the search field; empty = none.
    var feedSearchScopes: [PGFeedSearchScope] { get }
    /// The chosen button; nil = everything.
    var feedSearchScope: String? { get set }
    /// The text in the search field, nil while the search is closed. The feed then shows only what was
    /// found and reports it through `hashtagSearchResultsUpdate`.
    func feedSearch(query: String?)

    /// The button in the navigation bar: the feed's filters, order and auto-clear. `push` may be called
    /// later (the settings may be behind a code) or never.
    func openFeedSettings(push: @escaping (ViewController) -> Void)
}

public extension ChatControllerSubject {
    /// The feed this screen shows; nil in every other chat.
    var pgFeed: PGFeedChatContents? {
        if case let .customChatContents(contents) = self {
            return contents as? PGFeedChatContents
        }
        return nil
    }
}

public extension ChatMessageItemAssociatedData {
    /// The row belongs to a merged feed.
    var pgIsFeed: Bool {
        return self.subject?.pgFeed != nil
    }

    /// Custom chats (quick replies, hashtag search) show no time or status on media, files and
    /// stickers. A feed does: the mark of a deleted message is part of the status.
    var pgHidesMessageStatus: Bool {
        if case .customChatContents = self.subject {
            return !self.pgIsFeed
        }
        return false
    }
}
