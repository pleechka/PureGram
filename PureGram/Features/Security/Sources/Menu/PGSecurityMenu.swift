import Foundation
import UIKit
import SwiftSignalKit
import Postbox
import Display
import TelegramCore
import TelegramPresentationData
import AccountContext
import ItemListUI
import ItemListPeerItem
import LocalizedPeerData
import PGCore
import PGSettingsUI
import PGFeaturesShared

/// «Безопасность»: «Защита чатов», «Код-пароль», «Аккаунты». «Двойное дно» registers nothing (not
/// ported, owner 2026-10-22), so that tab is not shown. The category, and the export / import / reset
/// of the settings, ask the common check while any protection is on — switching a protection off is
/// what an intruder with an unlocked phone would do.
enum PGSecurityMenu {
    static let chatsSection = PGMenuSectionID("security.chatProtection.chats")
    static let folderSection = PGMenuSectionID("security.chatProtection.folder")
    static let folderListSection = PGMenuSectionID("security.chatProtection.folderList")
    static let moreSection = PGMenuSectionID("security.chatProtection.more")
    static let passcodeOptionsSection = PGMenuSectionID("security.passcode.options")
    static let accountSettingsSection = PGMenuSectionID("security.accounts.settings")

    static func register() {
        PGSecurityMenu.registerAccessGate()
        PGSecurityMenu.registerChatProtection()
        PGSecurityMenu.registerPasscode()
        PGSecurityMenu.registerAccounts()
    }

    // MARK: Access

    /// A protection is on: entering «Безопасность» or exporting / importing / resetting needs the check.
    static func isAnyProtectionOn(account: PGAccountID) -> Bool {
        if PGSecuritySharedSettings.chatLockEnabled.value || PGSecuritySettings.accountSwitchAuth.value || PGSecuritySettings.passcodeLockOnLaunch.value {
            return true
        }
        return PGSecuritySettings.secretFolderId.value(for: account) != 0
    }

    private static let guardedActions: Set<String> = ["menu.export", "menu.import", "menu.reset"]

    private static func registerAccessGate() {
        PGMenuAccessGates.gate.register({ request, proceed in
            let isSecurity = request.path.contains(.category(.security)) && !request.unlocked.contains(.category(.security))
            var isGuardedAction = false
            if case let .action(rowId) = request.target {
                isGuardedAction = PGSecurityMenu.guardedActions.contains(rowId)
            }
            guard isSecurity || isGuardedAction else {
                return false
            }
            if !PGSecurityMenu.isAnyProtectionOn(account: request.context.account.id.pg) {
                return false
            }
            PGLocalAuthGate.shared.authenticate(context: request.context, reason: PGStrings.Security.Auth.reasonSettings, completion: { granted in
                if granted {
                    proceed()
                }
            })
            return true
        }, order: 100)
    }

    // MARK: Защита чатов

    private static func registerChatProtection() {
        let tab = PGMenuTabID.securityChatProtection
        let main = PGMenuSectionID.main(of: tab)
        let enabled: (PGMenuContext) -> Bool = { _ in PGSecuritySharedSettings.chatLockEnabled.value }

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: PGSecurityMenu.chatsSection,
            screen: .tab(tab),
            order: 250,
            footer: { _ in PGStrings.Security.ChatLock.footer },
            isVisible: enabled
        ))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGSecurityMenu.folderSection, screen: .tab(tab), order: 300, header: { PGStrings.Security.Folder.header }, footer: { _ in PGStrings.Security.Folder.footer }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGSecurityMenu.folderListSection, screen: .tab(tab), order: 350, header: { PGStrings.Security.Folder.chooseHeader }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGSecurityMenu.moreSection, screen: .tab(tab), order: 400, footer: { _ in PGStrings.Security.Screenshot.footer }))

        PGMenuRegistry.register(PGMenuRow(
            id: "security.chatLock.enabled",
            section: main,
            order: 100,
            title: { PGStrings.Security.ChatLock.toggle },
            subtitle: { PGStrings.Security.ChatLock.toggleInfo },
            kind: .toggle(.global(PGSecuritySharedSettings.chatLockEnabled)),
            searchKeywords: { [PGStrings.Security.ChatLock.keywords] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "security.chatLock.allChats",
            section: main,
            order: 200,
            title: { PGStrings.Security.ChatLock.allChats },
            subtitle: { PGStrings.Security.ChatLock.allChatsInfo },
            kind: .toggle(.global(PGSecuritySharedSettings.chatLockAllChats)),
            isVisible: enabled
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "security.chatLock.autolock",
            section: main,
            order: 300,
            title: { PGStrings.Security.ChatLock.autolock },
            subtitle: { PGStrings.Security.ChatLock.autolockInfo },
            kind: .toggle(.global(PGSecuritySettings.chatLockAutolock)),
            isVisible: enabled
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "security.chatLock.autolockTimeout",
            section: main,
            order: 400,
            title: { PGStrings.Security.ChatLock.timeout },
            kind: .choice(.global(PGSecuritySettings.chatLockAutolockTimeout), options: [
                PGMenuChoiceOption(value: "0", title: { PGStrings.Security.ChatLock.timeoutImmediately }),
                PGMenuChoiceOption(value: "15", title: { PGStrings.Security.ChatLock.timeoutSeconds(count: 15) }),
                PGMenuChoiceOption(value: "30", title: { PGStrings.Security.ChatLock.timeoutSeconds(count: 30) }),
                PGMenuChoiceOption(value: "60", title: { PGStrings.Security.ChatLock.timeoutMinutes(count: 1) }),
                PGMenuChoiceOption(value: "300", title: { PGStrings.Security.ChatLock.timeoutMinutes(count: 5) })
            ]),
            isVisible: { _ in PGSecuritySharedSettings.chatLockEnabled.value && PGSecuritySettings.chatLockAutolock.value }
        ))

        // The chosen chats of the account.
        PGMenuRegistry.register(PGMenuRow(
            id: "security.chatLock.choose",
            section: PGSecurityMenu.chatsSection,
            order: 100,
            title: { PGStrings.Security.ChatLock.choose },
            icon: .bundle("Chat/Context Menu/AddUser"),
            kind: .action({ context in
                PGSecurityMenu.presentChatPicker(context)
            }),
            isVisible: { _ in !PGSecuritySharedSettings.chatLockAllChats.value },
            label: { context in
                let count = PGSecuritySharedSettings.chatLockPeers.value(for: context.accountID).count
                return count > 0 ? "\(count)" : nil
            }
        ))
        PGMenuRegistry.register(dynamicRowsIn: PGSecurityMenu.chatsSection, { context in
            return PGSecurityMenu.chatRows(context)
        })

        // Secret folder.
        PGMenuRegistry.register(PGMenuRow(
            id: "security.secretFolder.open",
            section: PGSecurityMenu.folderSection,
            order: 100,
            title: { PGStrings.Security.Folder.open },
            icon: .bundle("Chat/Context Menu/Lock"),
            kind: .action({ context in
                PGSecretFolder.shared.open(context)
            }),
            isVisible: { context in PGSecuritySettings.secretFolderId.value(for: context.accountID) != 0 },
            searchKeywords: { [PGStrings.Security.Folder.keywords] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "security.secretFolder.protectChats",
            section: PGSecurityMenu.folderSection,
            order: 200,
            title: { PGStrings.Security.Folder.protectChats },
            subtitle: { PGStrings.Security.Folder.protectChatsInfo },
            kind: .toggle(.account(PGSecuritySettings.secretFolderProtectChats)),
            isVisible: { context in PGSecuritySettings.secretFolderId.value(for: context.accountID) != 0 }
        ))
        PGMenuRegistry.register(dynamicRowsIn: PGSecurityMenu.folderListSection, { context in
            return PGSecurityMenu.folderRows(context)
        })

        // Accounts and screenshots.
        PGMenuRegistry.register(PGMenuRow(
            id: "security.accountSwitchAuth",
            section: PGSecurityMenu.moreSection,
            order: 100,
            title: { PGStrings.Security.Accounts.switchAuth },
            subtitle: { PGStrings.Security.Accounts.switchAuthInfo },
            kind: .toggle(.global(PGSecuritySettings.accountSwitchAuth))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "security.screenshotPrivacy",
            section: PGSecurityMenu.moreSection,
            order: 200,
            title: { PGStrings.Security.Screenshot.toggle },
            subtitle: { PGStrings.Security.Screenshot.toggleInfo },
            kind: .toggle(.global(PGSecuritySettings.screenshotPrivacy)),
            searchKeywords: { [PGStrings.Security.Screenshot.keywords] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "security.screenshotPrivacyChatList",
            section: PGSecurityMenu.moreSection,
            order: 300,
            title: { PGStrings.Security.Screenshot.chatList },
            kind: .toggle(.global(PGSecuritySettings.screenshotPrivacyChatList)),
            isVisible: { _ in PGSecuritySettings.screenshotPrivacy.value }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "security.streamerMode",
            section: PGSecurityMenu.moreSection,
            order: 400,
            title: { PGStrings.Security.Streamer.toggle },
            subtitle: { PGStrings.Security.Streamer.toggleInfo },
            kind: .toggle(.global(PGSecuritySettings.streamerMode)),
            searchKeywords: { [PGStrings.Security.Streamer.keywords] }
        ))
    }

    /// «Выбрать чаты»: Telegram's chat picker over the chats protected so far.
    private static func presentChatPicker(_ menuContext: PGMenuContext) {
        let context = menuContext.context
        let account = context.account.id.pg
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        var selected = Set<EnginePeer.Id>()
        for key in PGSecuritySharedSettings.chatLockPeers.value(for: account) {
            selected.insert(PeerId(pgKey: key))
        }
        let controller = context.sharedContext.makeContactMultiselectionController(ContactMultiselectionControllerParams(context: context, mode: .chatSelection(ContactMultiselectionControllerMode.ChatSelection(
            title: PGStrings.Security.ChatLock.choose,
            searchPlaceholder: presentationData.strings.Common_Search,
            selectedChats: selected,
            additionalCategories: nil,
            chatListFilters: nil
        )), alwaysEnabled: true))
        let _ = (controller.result
        |> take(1)
        |> deliverOnMainQueue).start(next: { [weak controller] result in
            guard case let .result(peerIds, _) = result else {
                controller?.dismiss()
                return
            }
            var keys = Set<PGPeerKey>()
            for peerId in peerIds {
                if case let .peer(value) = peerId {
                    keys.insert(value.pgKey)
                }
            }
            PGSecuritySharedSettings.chatLockPeers.set(keys, for: account)
            controller?.dismiss()
        })
        menuContext.present(controller, arguments: ViewControllerPresentationArguments(presentationAnimation: .modalSheet))
    }

    /// The protected chats of the account, sorted by name; swipe to remove.
    private static func chatRows(_ providerContext: PGMenuContext) -> Signal<[PGMenuRow], NoError> {
        let context = providerContext.context
        let account = context.account.id.pg
        let revealed = ValuePromise<EnginePeer.Id?>(nil, ignoreRepeated: true)
        let peers: Signal<[EnginePeer], NoError> = PGSecuritySharedSettings.chatLockPeers.signal(for: account)
        |> map { keys -> [EnginePeer.Id] in
            return keys.map { PeerId(pgKey: $0) }
        }
        |> mapToSignal { peerIds -> Signal<[EnginePeer], NoError> in
            return context.engine.data.subscribe(EngineDataMap(peerIds.map(TelegramEngine.EngineData.Item.Peer.Peer.init)))
            |> map { map -> [EnginePeer] in
                return map.values.compactMap { $0 }
            }
        }
        return combineLatest(peers, revealed.get(), context.sharedContext.presentationData, PGSecuritySharedSettings.chatLockAllChats.signal)
        |> map { peers, revealedPeerId, presentationData, allChats -> [PGMenuRow] in
            if allChats {
                return []
            }
            let sorted = peers.sorted(by: { lhs, rhs in
                let lhsTitle = lhs.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder)
                let rhsTitle = rhs.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder)
                return lhsTitle.localizedCaseInsensitiveCompare(rhsTitle) == .orderedAscending
            })
            var rows: [PGMenuRow] = []
            for (index, peer) in sorted.enumerated() {
                let peerId = peer.id
                let isRevealed = revealedPeerId == peerId
                rows.append(PGMenuRow(id: "security.chatLock.peer.\(peerId.pgKey.stringValue)", section: PGSecurityMenu.chatsSection, order: 1000 + index, title: { "" }, kind: .custom({ rowContext in
                    let presentationData = rowContext.presentationData
                    let remove: (EnginePeer.Id) -> Void = { peerId in
                        var keys = PGSecuritySharedSettings.chatLockPeers.value(for: account)
                        keys.remove(peerId.pgKey)
                        PGSecuritySharedSettings.chatLockPeers.set(keys, for: account)
                    }
                    return ItemListPeerItem(presentationData: rowContext.itemListPresentationData, systemStyle: .glass, dateTimeFormat: presentationData.dateTimeFormat, nameDisplayOrder: presentationData.nameDisplayOrder, context: rowContext.context, peer: peer, presence: nil, text: .none, label: .none, editing: ItemListPeerItemEditing(editable: true, editing: false, revealed: isRevealed), revealOptions: ItemListPeerItemRevealOptions(options: [ItemListPeerItemRevealOption(type: .destructive, title: PGStrings.Security.ChatLock.remove, action: {
                        remove(peerId)
                    })]), switchValue: nil, enabled: true, selectable: false, sectionId: rowContext.sectionId, action: nil, setPeerIdWithRevealedOptions: { peerId, fromPeerId in
                        if peerId != nil || fromPeerId != nil {
                            revealed.set(peerId)
                        }
                    }, removePeer: { peerId in
                        remove(peerId)
                    })
                })))
            }
            return rows
        }
    }

    /// The account's folders as a single choice («Нет» first).
    private static func folderRows(_ providerContext: PGMenuContext) -> Signal<[PGMenuRow], NoError> {
        let context = providerContext.context
        let account = context.account.id.pg
        return combineLatest(PGSecretFolder.folderChoices(context: context), PGSecuritySettings.secretFolderId.signal(for: account))
        |> map { folders, selectedId -> [PGMenuRow] in
            var choices: [(Int32, String?)] = [(0, nil)]
            for (id, title) in folders {
                choices.append((id, title))
            }
            var rows: [PGMenuRow] = []
            for (index, choice) in choices.enumerated() {
                let id = choice.0
                let title = choice.1
                let checked = id == selectedId
                rows.append(PGMenuRow(id: "security.secretFolder.choice.\(id)", section: PGSecurityMenu.folderListSection, order: 1000 + index, title: { title ?? PGStrings.Security.Folder.none }, kind: .custom({ rowContext in
                    return ItemListCheckboxItem(presentationData: rowContext.itemListPresentationData, systemStyle: .glass, title: title ?? PGStrings.Security.Folder.none, style: .left, checked: checked, zeroSeparatorInsets: false, sectionId: rowContext.sectionId, action: {
                        if PGSecuritySettings.secretFolderId.value(for: account) != id {
                            PGSecuritySettings.secretFolderId.set(id, for: account)
                            // A newly chosen folder starts locked.
                            PGSecretFolder.shared.lockAll()
                        }
                    })
                })))
            }
            if folders.isEmpty {
                rows.append(PGMenuRow(id: "security.secretFolder.empty", section: PGSecurityMenu.folderListSection, order: 5000, title: { "" }, kind: .custom({ rowContext in
                    return ItemListTextItem(presentationData: rowContext.itemListPresentationData, text: .plain(PGStrings.Security.Folder.noFolders), sectionId: rowContext.sectionId)
                })))
            }
            return rows
        }
    }

    // MARK: Код-пароль

    private static func registerPasscode() {
        let tab = PGMenuTabID.securityPasscode
        let main = PGMenuSectionID.main(of: tab)
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGSecurityMenu.passcodeOptionsSection, screen: .tab(tab), order: 300, footer: { _ in PGStrings.Security.Passcode.footer }))

        PGMenuRegistry.register(PGMenuRow(
            id: "security.passcode.open",
            section: main,
            order: 100,
            title: { PGStrings.Security.Passcode.open },
            icon: .bundle("Chat/Context Menu/Lock"),
            kind: .action({ context in
                PGPasscodeExtras.openTelegramPasscode(context)
            }),
            searchKeywords: { [PGStrings.Security.Passcode.keywords] }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "security.passcode.lockNow",
            section: main,
            order: 200,
            title: { PGStrings.Security.Passcode.lockNow },
            subtitle: { PGStrings.Security.Passcode.lockNowInfo },
            kind: .action({ context in
                PGPasscodeExtras.lockNow(context)
            })
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "security.passcode.lockOnLaunch",
            section: PGSecurityMenu.passcodeOptionsSection,
            order: 100,
            title: { PGStrings.Security.Passcode.lockOnLaunch },
            subtitle: { PGStrings.Security.Passcode.lockOnLaunchInfo },
            kind: .toggle(.global(PGSecuritySettings.passcodeLockOnLaunch))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "security.passcode.moreAutolockOptions",
            section: PGSecurityMenu.passcodeOptionsSection,
            order: 200,
            title: { PGStrings.Security.Passcode.moreAutolock },
            subtitle: { PGStrings.Security.Passcode.moreAutolockInfo },
            kind: .toggle(.global(PGSecuritySettings.passcodeMoreAutolockOptions))
        ))
    }

    // MARK: Аккаунты

    private static func registerAccounts() {
        let tab = PGMenuTabID.securityAccounts
        let main = PGMenuSectionID.main(of: tab)
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGSecurityMenu.accountSettingsSection, screen: .tab(tab), order: 300, header: { PGStrings.Security.AccountSettings.header }, footer: { _ in PGStrings.Security.AccountSettings.footer }))

        PGMenuRegistry.register(PGMenuRow(
            id: "security.accounts.headerButton",
            section: main,
            order: 100,
            title: { PGStrings.Security.Accounts.headerButton },
            subtitle: { PGStrings.Security.Accounts.headerButtonInfo },
            kind: .toggle(.global(PGSecuritySettings.accountsHeaderButton))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "security.accounts.copySettings",
            section: PGSecurityMenu.accountSettingsSection,
            order: 100,
            title: { PGStrings.Security.AccountSettings.copy },
            icon: .bundle("Chat/Context Menu/Copy"),
            kind: .action({ context in
                PGAccountSettingsCopy.present(context)
            }),
            searchKeywords: { [PGStrings.Security.AccountSettings.keywords] }
        ))
    }
}
