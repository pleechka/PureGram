import Foundation
import Postbox
import SwiftSignalKit

/// Writes a stored message back unchanged: every open history view that shows it is built again, so a
/// policy that hides messages takes effect without reopening the chat.
public enum PGStoredMessageRefresh {
    public static func refresh(postbox: Postbox, messageId: MessageId) -> Signal<Never, NoError> {
        return postbox.transaction { transaction -> Void in
            transaction.updateMessage(messageId, update: { current in
                return .update(pgStoreMessage(current, attributes: current.attributes))
            })
        }
        |> ignoreValues
    }
}
