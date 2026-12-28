import Foundation
import Postbox
import TelegramCore
import PGCore

/// Marks an outgoing message whose text must be sent exactly as built: the copy that replaces a
/// forward from a protected chat, service sends. The text stages of the outgoing pipeline skip such
/// messages, and PGMessages removes the marker in `PGOutgoingHooks.messages` before the message is
/// stored. It is still declared encodable (app and extensions) in case a path stores it first.
public final class PGOutgoingVerbatimAttribute: MessageAttribute {
    public init() {
    }

    public required init(decoder: PostboxDecoder) {
    }

    public func encode(_ encoder: PostboxEncoder) {
    }

    public static func isPresent(in attributes: [MessageAttribute]) -> Bool {
        for attribute in attributes {
            if attribute is PGOutgoingVerbatimAttribute {
                return true
            }
        }
        return false
    }
}

/// Marks an outgoing sound (voice, music, round video) that came from an inline bot and is sent
/// without «via»: the upload sends the file as a new document instead of by the bot's reference
/// (`PGOutgoingHooks.reuploadsCloudFile`): sent by reference, such a
/// message never went out. Stored with the message, so a retry uploads it the same way.
public final class PGInlineReuploadAttribute: MessageAttribute {
    public init() {
    }

    public required init(decoder: PostboxDecoder) {
    }

    public func encode(_ encoder: PostboxEncoder) {
    }

    public static func isPresent(in attributes: [MessageAttribute]) -> Bool {
        for attribute in attributes {
            if attribute is PGInlineReuploadAttribute {
                return true
            }
        }
        return false
    }
}

func pgDeclareMessagesEncodables() {
    declareEncodable(PGOutgoingVerbatimAttribute.self, f: { PGOutgoingVerbatimAttribute(decoder: $0) })
    declareEncodable(PGInlineReuploadAttribute.self, f: { PGInlineReuploadAttribute(decoder: $0) })
    // The same two as builds up to 3740 stored them (messages still waiting to be sent).
    let earlier = PGEarlierData.classPrefix
    declareEncodable(typeHash: persistentHash32(earlier + "OutgoingVerbatimAttribute"), { PGOutgoingVerbatimAttribute(decoder: $0) })
    declareEncodable(typeHash: persistentHash32(earlier + "InlineReuploadAttribute"), { PGInlineReuploadAttribute(decoder: $0) })
}
