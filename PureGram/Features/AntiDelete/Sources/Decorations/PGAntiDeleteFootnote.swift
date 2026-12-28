import Foundation
import UIKit
import TelegramCore
import AccountContext
import PGHooks
import PGFeaturesShared

/// «Показывать прежние версии под текстом»: the versions go into their own node under the text
/// of the bubble (`PGMessageDecoration.footnote`), so they are neither selected nor copied with
/// the message text and keep their own transparency.
/// Drawn by ChatMessageTextBubbleContentNode (`PGMessageFootnote`, `PGMessageDecoration.footnote`).
func pgApplyEditHistoryFootnote(_ decoration: inout PGMessageDecoration, history: PGEditHistoryMessageAttribute, context: AccountContext) {
    let presentationData = context.sharedContext.currentPresentationData.with { $0 }
    let value = PGAntiDeleteDecorations.versionsText(history, presentationData: presentationData)
    if value.text.isEmpty {
        return
    }
    let alpha = PGAntiDeleteSettings.alpha(forTransparency: PGAntiDeleteSettings.versionsTransparency.value)
    decoration.footnote = PGMessageFootnote(text: value.text, entities: value.entities, alpha: alpha)
}
