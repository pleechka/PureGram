import Foundation
import Postbox
import TelegramCore

/// The place of a message in a merged feed («Удалённые сообщения», «Пока вас не было»): only on the copies
/// that a feed hands to its chat screen, never stored. Lets the feed keep an order of its own without
/// touching the message's time, which the rest of the app relies on.
public final class PGFeedMessageAttribute: MessageAttribute, Equatable {
    /// Greater is lower on the screen; equal ones go by the message index.
    public let order: Int64
    /// The day the message stands under in the list.
    public let sectionTime: Int32
    /// Shown before the message's own time in the status line: when it was deleted.
    public let statusTime: Int32?

    public init(order: Int64, sectionTime: Int32, statusTime: Int32?) {
        self.order = order
        self.sectionTime = sectionTime
        self.statusTime = statusTime
    }

    public required init(decoder: PostboxDecoder) {
        self.order = decoder.decodeInt64ForKey("o", orElse: 0)
        self.sectionTime = decoder.decodeInt32ForKey("s", orElse: 0)
        self.statusTime = decoder.decodeOptionalInt32ForKey("t")
    }

    public func encode(_ encoder: PostboxEncoder) {
        encoder.encodeInt64(self.order, forKey: "o")
        encoder.encodeInt32(self.sectionTime, forKey: "s")
        if let statusTime = self.statusTime {
            encoder.encodeInt32(statusTime, forKey: "t")
        } else {
            encoder.encodeNil(forKey: "t")
        }
    }

    public static func ==(lhs: PGFeedMessageAttribute, rhs: PGFeedMessageAttribute) -> Bool {
        return lhs.order == rhs.order && lhs.sectionTime == rhs.sectionTime && lhs.statusTime == rhs.statusTime
    }
}

public extension Message {
    /// Set on the messages of a merged feed; nil in every other chat.
    var pgFeed: PGFeedMessageAttribute? {
        for attribute in self.attributes {
            if let attribute = attribute as? PGFeedMessageAttribute {
                return attribute
            }
        }
        return nil
    }
}

public func pgFeedMessageIsOrderedBefore(_ lhs: Message, _ rhs: Message) -> Bool {
    if let lhsFeed = lhs.pgFeed, let rhsFeed = rhs.pgFeed, lhsFeed.order != rhsFeed.order {
        return lhsFeed.order < rhsFeed.order
    }
    return lhs.index < rhs.index
}
