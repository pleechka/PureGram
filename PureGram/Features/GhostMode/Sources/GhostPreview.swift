import Foundation
import UIKit
import PGCore
import PGSettingsUI
import PGFeaturesShared

/// The «Приватность» preview: a mini chat as the other person sees you. The header is your own
/// avatar with «в сети» / «был(а) недавно»; while ghost mode keeps your read receipt their message
/// stays at one check (no mark by the time — the owner had it removed). It follows the switches of
/// the account the menu is open for.
enum PGGhostPreview {
    static func register() {
        PGMenuRegistry.register(PGMenuRow(
            id: "ghostMode.preview",
            section: .privacyPreview,
            order: 100,
            title: { "" },
            kind: .preview(.miniChat(PGMiniChatConfiguration(scope: "ghostMode", height: 196.0, content: { context in
                let account = context.accountID
                let hidesOnline = PGGhostPolicy.isFunctionOn(.online, account: account)
                let hidesReads = PGGhostPolicy.isFunctionOn(.readReceipts, account: account)
                let status: String
                let statusIsAccent: Bool
                if hidesOnline {
                    status = PGStrings.GhostMode.Preview.recently
                    statusIsAccent = false
                } else {
                    status = PGStrings.GhostMode.Preview.online
                    statusIsAccent = true
                }
                var question = PGPreviewMessage(id: 1, isOutgoing: true, text: PGStrings.GhostMode.Preview.question, ageSeconds: 240)
                if hidesReads {
                    question.isUnread = true
                }
                var messages = [question]
                if !hidesReads {
                    messages.append(PGPreviewMessage(id: 2, isOutgoing: false, text: PGStrings.GhostMode.Preview.answer, ageSeconds: 120))
                }
                return PGMiniChatContent(header: PGMiniChatHeader(peer: .account, status: status, statusIsAccent: statusIsAccent), messages: messages)
            })))
        ))
    }
}
