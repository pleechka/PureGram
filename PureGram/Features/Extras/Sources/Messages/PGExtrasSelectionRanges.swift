import Foundation
import Display
import Postbox
import SwiftSignalKit
import TelegramCore
import AccountContext
import UndoUI
import PGCore
import PGFeaturesShared
import PGExtrasHooks

enum PGExtrasSelectionRanges {
    static let limit = 1000

    private static var current: PGHistoryWalk?

    static func register() {
        PGExtrasUIHooks.selectionRange.register({ range in
            PGExtrasSelectionRanges.select(range)
        })
    }

    private static func select(_ range: PGExtrasSelectionRange) {
        let _ = (range.context.engine.data.get(TelegramEngine.EngineData.Item.Messages.Messages(ids: Set(range.messageIds)))
        |> deliverOnMainQueue).start(next: { messagesById in
            let indices = messagesById.values.map { $0._asMessage().index }.sorted()
            guard let first = indices.first, let last = indices.last, first != last else {
                return
            }
            var result: [MessageId] = []
            let walk = PGHistoryWalk(postbox: range.context.account.postbox, peerId: range.peerId, threadId: range.threadId, from: last, received: { messages in
                for message in messages {
                    if message.index <= first || result.count >= PGExtrasSelectionRanges.limit {
                        return false
                    }
                    if message.id.namespace == Namespaces.Message.Local || message.media.contains(where: { $0 is TelegramMediaAction }) {
                        continue
                    }
                    result.append(message.id)
                }
                return true
            }, stateUpdated: { state in
                if state == .running || state == .paused {
                    return
                }
                Queue.mainQueue().async {
                    PGExtrasSelectionRanges.current = nil
                    range.completion(result)
                    if state == .failed || result.count >= PGExtrasSelectionRanges.limit {
                        PGExtrasSelectionRanges.showToast(state == .failed ? PGStrings.Extras.Selection.betweenFailed : PGStrings.Extras.Selection.betweenLimit(count: PGExtrasSelectionRanges.limit), context: range.context)
                    }
                }
            })
            PGExtrasSelectionRanges.current = walk
            walk.start()
        })
    }

    private static func showToast(_ text: String, context: AccountContext) {
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        context.sharedContext.mainWindow?.present(UndoOverlayController(presentationData: presentationData, content: .info(title: nil, text: text, timeout: nil, customUndoText: nil), elevatedLayout: false, action: { _ in
            return false
        }), on: .root)
    }
}
