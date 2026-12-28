import Foundation
import UIKit
import Display
import Postbox
import SwiftSignalKit
import TelegramCore
import AccountContext
import PromptUI
import PGCore
import PGSettingsUI
import PGFeaturesShared

/// The profile the hyperlink stage links to. It is resolved when it is set: only a user this
/// account can see is accepted (a mention of an unknown user is dropped by Telegram silently when
/// the message is serialized), so a link never disappears without the user knowing.
enum PGHyperlinkTarget {
    private static var titles: [PGPeerKey: String] = [:]

    static func label(menuContext: PGMenuContext) -> String {
        guard let key = PGMessagesSettings.hyperlinkTarget.value(for: menuContext.accountID) else {
            return PGStrings.Sending.Menu.hyperlinkTargetNone
        }
        if let title = PGHyperlinkTarget.titles[key] {
            return title
        }
        let context = menuContext.context
        let _ = (context.engine.data.get(TelegramEngine.EngineData.Item.Peer.Peer(id: PeerId(pgKey: key)))
        |> deliverOnMainQueue).start(next: { peer in
            if let peer {
                PGHyperlinkTarget.titles[key] = peer.debugDisplayTitle
            }
        })
        return "\(key.id)"
    }

    static func edit(menuContext: PGMenuContext) {
        let context = menuContext.context
        let accountId = menuContext.accountID
        let current = PGMessagesSettings.hyperlinkTarget.value(for: accountId).map { "\($0.id)" }
        let controller = promptController(context: context, text: PGStrings.Sending.Hyperlink.promptTitle, subtitle: PGStrings.Sending.Hyperlink.promptText, value: current, characterLimit: 64, apply: { value in
            guard let value else {
                return
            }
            let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty {
                PGMessagesSettings.hyperlinkTarget.set(nil, for: accountId)
                return
            }
            PGHyperlinkTarget.resolve(trimmed, context: context, completion: { peer in
                guard let peer else {
                    menuContext.presentToast(PGStrings.Sending.Hyperlink.notFound)
                    return
                }
                guard case .user = peer else {
                    menuContext.presentToast(PGStrings.Sending.Hyperlink.notUser)
                    return
                }
                PGHyperlinkTarget.titles[peer.id.pgKey] = peer.debugDisplayTitle
                PGMessagesSettings.hyperlinkTarget.set(peer.id.pgKey, for: accountId)
            })
        })
        menuContext.present(controller)
    }

    private static func resolve(_ text: String, context: AccountContext, completion: @escaping (EnginePeer?) -> Void) {
        var value = text
        if value.hasPrefix("@") {
            value.removeFirst()
        }
        if let id = Int64(value), id > 0 {
            let peerId = PeerId(namespace: Namespaces.Peer.CloudUser, id: PeerId.Id._internalFromInt64Value(id))
            let _ = (context.engine.data.get(TelegramEngine.EngineData.Item.Peer.Peer(id: peerId))
            |> deliverOnMainQueue).start(next: { peer in
                completion(peer)
            })
            return
        }
        let _ = (context.engine.peers.resolvePeerByName(name: value, referrer: nil)
        |> mapToSignal { result -> Signal<EnginePeer?, NoError> in
            guard case let .result(peer) = result else {
                return .complete()
            }
            return .single(peer)
        }
        |> take(1)
        |> deliverOnMainQueue).start(next: { peer in
            completion(peer)
        })
    }
}
