import Foundation
import UIKit
import Display
import AppBundle
import TelegramCore
import TelegramPresentationData
import AccountContext
import ContextUI
import PGCore
import PGHooks
import PGFeaturesShared

/// The contact card in a person's profile: «Карточка контакта» in the «…» menu, and the note as a row.
enum PGPeopleProfile {
    static func register() {
        PGPeerInfoHooks.menuItems.register({ info in
            return PGPeopleProfile.menuItems(info)
        }, order: -10)
        // The note comes before the ID and the dates.
        PGPeerInfoHooks.infoRows.register({ info in
            return PGPeopleProfile.rows(info)
        }, order: 90)
    }

    private static func user(_ info: PGPeerInfoContext) -> TelegramUser? {
        guard !info.isSettings, case let .user(user) = info.peer, user.botInfo == nil, user.id != info.context.account.peerId else {
            return nil
        }
        return user
    }

    private static func menuItems(_ info: PGPeerInfoContext) -> [ContextMenuItem] {
        guard let user = PGPeopleProfile.user(info) else {
            return []
        }
        let context = info.context
        let chatPeerId = info.chatPeer?.id
        return [.action(ContextMenuActionItem(text: PGStrings.People.Card.title, icon: { theme in
            return generateTintedImage(image: UIImage(bundleImageName: "Chat/Context Menu/User"), color: theme.contextMenu.primaryColor)
        }, action: { [weak controller = info.controller] _, f in
            f(.dismissWithoutContent)
            let navigationController = (controller?.navigationController as? NavigationController) ?? PGAntiDeleteMessageMenu.rootNavigationController(context)
            navigationController?.pushViewController(pgMakeContactCardController(context: context, peerId: user.id, chatPeerId: chatPeerId, showsPerson: false))
        }))]
    }

    /// Asked on every layout of the profile: memory only.
    private static func rows(_ info: PGPeerInfoContext) -> [PGPeerInfoRow] {
        if !PGPeopleSettings.showsNote.value {
            return []
        }
        guard let user = PGPeopleProfile.user(info), let note = PGPeopleNotes.shared.note(account: info.context.account.id, peerId: user.id) else {
            return []
        }
        let context = info.context
        return [PGPeerInfoRow(id: "people.note", label: PGStrings.People.Card.note, text: note, action: { [weak controller = info.controller] in
            controller?.present(pgMakePersonNoteController(context: context, peerId: user.id, note: note, saved: {
                controller?.requestLayout(transition: .immediate)
            }), in: .window(.root))
        })]
    }
}
