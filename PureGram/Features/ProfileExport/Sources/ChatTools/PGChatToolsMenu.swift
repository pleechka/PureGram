import Foundation
import UIKit
import Display
import AppBundle
import SwiftSignalKit
import Postbox
import TelegramCore
import AccountContext
import LocalizedPeerData
import ContextUI
import PromptUI
import ItemListUI
import PGCore
import PGHooks
import PGSettingsUI

/// «Инструменты чата»: statistics, a message by its ID, repeated photos and videos.
enum PGChatToolsMenu {
    static func register() {
        PGMenuRegistry.register(PGMenuRow(
            id: "chatTools.open",
            section: .main(of: .messagesExport),
            order: 150,
            title: { PGStrings.ChatTools.Menu.title },
            subtitle: { PGStrings.ChatTools.Menu.info },
            icon: .bundle("Chat/Context Menu/Statistics"),
            kind: .action({ context in
                PGChatToolsMenu.pickChat(context: context.context, push: { controller in
                    context.push(controller)
                })
            }),
            searchKeywords: { [PGStrings.ChatTools.Menu.keywords] }
        ))
        PGPeerInfoHooks.menuItems.register({ peerInfo in
            if peerInfo.isSettings {
                return []
            }
            let context = peerInfo.context
            let peer = peerInfo.chatPeer ?? peerInfo.peer
            weak let controller = peerInfo.controller
            return [.action(ContextMenuActionItem(text: PGStrings.ChatTools.Menu.title, icon: { theme in
                return generateTintedImage(image: UIImage(bundleImageName: "Chat/Context Menu/Statistics"), color: theme.contextMenu.primaryColor)
            }, action: { contextController, _ in
                contextController?.dismiss(completion: nil)
                controller?.push(pgMakeChatToolsScreen(context: context, peer: peer))
            }))]
        }, order: 10)
    }

    private static func pickChat(context: AccountContext, push: @escaping (ViewController) -> Void) {
        let picker = context.sharedContext.makePeerSelectionController(PeerSelectionControllerParams(context: context, filter: [.doNotSearchMessages], hasContactSelector: false, title: PGStrings.ChatTools.Menu.title))
        picker.peerSelected = { [weak picker] peer, _ in
            let screen = pgMakeChatToolsScreen(context: context, peer: peer)
            if let navigationController = picker?.navigationController as? NavigationController {
                navigationController.replaceTopController(screen, animated: true)
            } else {
                push(screen)
            }
        }
        push(picker)
    }
}

func pgMakeChatToolsScreen(context: AccountContext, peer: EnginePeer) -> ViewController {
    weak var controllerRef: ItemListController?
    let isSecret = peer.id.namespace == Namespaces.Peer.SecretChat
    let model = PGLocalization.shared.languageCodeSignal
    |> map { _ -> PGPEScreenModel in
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        var model = PGPEScreenModel(title: PGStrings.ChatTools.Menu.title)
        model.sections.append([
            PGPERow(id: "name", kind: .header(peer.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder))),
            PGPERow(id: "statistics", kind: .action(title: PGStrings.ChatTools.Statistics.title, destructive: false, enabled: true)),
            PGPERow(id: "statisticsFooter", kind: .footer(PGStrings.ChatTools.Statistics.info))
        ])
        model.tap["statistics"] = {
            controllerRef?.push(pgMakeChatStatisticsScreen(context: context, peer: peer))
        }
        if !isSecret {
            model.sections.append([
                PGPERow(id: "message", kind: .action(title: PGStrings.ChatTools.Message.title, destructive: false, enabled: true)),
                PGPERow(id: "messageFooter", kind: .footer(PGStrings.ChatTools.Message.info))
            ])
            model.tap["message"] = {
                PGMessageById.ask(context: context, peer: peer, from: controllerRef)
            }
            model.sections.append([
                PGPERow(id: "duplicates", kind: .action(title: PGStrings.ChatTools.Duplicates.title, destructive: false, enabled: true)),
                PGPERow(id: "duplicatesFooter", kind: .footer(PGStrings.ChatTools.Duplicates.info))
            ])
            model.tap["duplicates"] = {
                controllerRef?.push(pgMakeChatDuplicatesScreen(context: context, peer: peer))
            }
        }
        return model
    }
    let controller = pgPEMakeListController(context: context, model: model)
    controllerRef = controller
    return controller
}

enum PGMessageById {
    static func ask(context: AccountContext, peer: EnginePeer, from controller: ViewController?) {
        weak let presenter = controller
        presenter?.present(promptController(context: context, text: PGStrings.ChatTools.Message.title, subtitle: PGStrings.ChatTools.Message.prompt, value: nil, placeholder: "12345", characterLimit: 12, apply: { value in
            guard let value, !value.isEmpty else {
                return
            }
            guard let id = PGMessageIdInput.parse(value) else {
                pgPEPresentToast(context: context, from: presenter, text: PGStrings.ChatTools.Message.wrong)
                return
            }
            PGMessageById.open(context: context, peer: peer, messageId: EngineMessage.Id(peerId: peer.id, namespace: Namespaces.Message.Cloud, id: id), from: presenter)
        }), in: .window(.root))
    }

    static func open(context: AccountContext, peer: EnginePeer, messageId: EngineMessage.Id, from controller: ViewController?) {
        weak let presenter = controller
        let _ = (context.engine.messages.getMessagesLoadIfNecessary([messageId])
        |> map { result -> [Message]? in
            switch result {
            case .progress:
                return nil
            case let .result(messages):
                return messages
            }
        }
        |> `catch` { _ -> Signal<[Message]?, NoError> in
            return .single([])
        }
        |> filter { $0 != nil }
        |> take(1)
        |> deliverOnMainQueue).start(next: { messages in
            guard let message = messages?.first(where: { $0.id == messageId }) else {
                pgPEPresentToast(context: context, from: presenter, text: PGStrings.ChatTools.Message.notFound)
                return
            }
            guard let navigationController = presenter?.navigationController as? NavigationController else {
                return
            }
            if case let .channel(channel) = peer, channel.isForumOrMonoForum, let threadId = message.threadId {
                let _ = context.sharedContext.navigateToForumThread(context: context, peerId: peer.id, threadId: threadId, messageId: messageId, navigationController: navigationController, activateInput: nil, scrollToEndIfExists: false, keepStack: .always, animated: true).start()
            } else {
                context.sharedContext.navigateToChatController(NavigateToChatControllerParams(navigationController: navigationController, context: context, chatLocation: .peer(peer), subject: .message(id: .id(messageId), highlight: ChatControllerSubject.MessageHighlight(), timecode: nil, setupReply: false), keepStack: .always, useExisting: false))
            }
        })
    }
}
