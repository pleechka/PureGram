import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import AccountContext
import ChatListUI
import ChatListTitleView
import ChatListFilterTabContainerNode
import TelegramUIPreferences
import PGCore
import PGHooks

/// Folders (folders_tweaks, SG-A5…A9). Nothing here is read on layout or scroll: the strip's
/// look comes from the snapshot, «Все чаты» is filtered once per reload of the folders, and the
/// last folder is saved when the app leaves the foreground (per account).
enum PGFoldersFeature {
    static func register() {
        // SG-A6: hide «Все чаты» from the strip (the list's own filters are untouched; a hidden
        // selected tab falls back to the first shown one — PGChatListHooks.filterTabs).
        PGChatListHooks.filterTabs.register({ entries, _ in
            // The setting itself, not the snapshot: the rebuild below runs on the setting's own
            // signal, which can come before the snapshot is published.
            guard InterfaceSettings.hideAllChats.value else {
                return entries
            }
            let filtered = entries.filter { entry in
                if case .all = entry {
                    return false
                }
                return true
            }
            // Never leave the strip with nothing to show.
            return filtered.isEmpty ? entries : filtered
        })
        // Switching it rebuilds the tabs at once (a hidden selected «Все чаты» moves to the first
        // shown tab), not at the next change of the folders' counters.
        PGChatListHooks.filterTabsChanges.register({ _ in
            return InterfaceSettings.hideAllChats.signal
            |> map { _ -> Void in
                return Void()
            }
        })

        // SG-A5/A7/A8 and the strip height (applied in ChatListControllerNode, see requests R3).
        PGChatListStyleHooks.folderStrip.register({ context in
            let snapshot = InterfaceSnapshots.shared.current
            var title: String?
            switch snapshot.folderAllChatsTitle {
            case "short":
                title = context.sharedContext.currentPresentationData.with { $0 }.strings.ChatList_Tabs_All
            case "long":
                title = context.sharedContext.currentPresentationData.with { $0 }.strings.ChatList_Tabs_AllChats
            default:
                title = nil
            }
            let strip = PGChatListFolderStrip(allChatsTitle: title, compactTabs: snapshot.compactFolderTabs, heightOffset: snapshot.folderBarHeightOffset, atBottom: snapshot.foldersAtBottom, icons: PGFolderIcons.images(snapshot.folderIcons, account: context.account.id), iconsOnly: snapshot.folderIconsOnly)
            return strip == .upstream ? nil : strip
        })

        PGFolderIconScreens.register()

        // SG-A9: remember the folder per account.
        PGLifecycleHooks.applicationWillResignActive.register({
            PGFoldersFeature.saveCurrentFolders()
        })
        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            PGFoldersFeature.restoreFolder(context: context)
        })
    }

    private static func containerNode(of controller: ViewController) -> ChatListContainerNode? {
        guard controller.isNodeLoaded, let subnodes = controller.displayNode.subnodes else {
            return nil
        }
        for subnode in subnodes {
            if let container = subnode as? ChatListContainerNode {
                return container
            }
        }
        return nil
    }

    static func saveCurrentFolders() {
        guard InterfaceSettings.rememberLastFolder.value else {
            return
        }
        for entry in PGRootRegistry.shared.allEntries {
            guard let context = entry.context, let chatList = entry.chatList, let container = PGFoldersFeature.containerNode(of: chatList) else {
                continue
            }
            let value: Int32
            switch container.currentItemFilter {
            case .all:
                value = 0
            case let .filter(id):
                value = id
            }
            if InterfaceSettings.lastFolder.value(for: context.account.id.pg) != value {
                InterfaceSettings.lastFolder.set(value, for: context.account.id.pg)
            }
        }
    }

    static func restoreFolder(context: AccountContext) {
        guard InterfaceSettings.rememberLastFolder.value else {
            return
        }
        let folderId = InterfaceSettings.lastFolder.value(for: context.account.id.pg)
        if folderId == 0 {
            return
        }
        // The root controllers were just built; the chat list resolves its folders right after.
        Queue.mainQueue().after(0.1, {
            PGRootRegistry.shared.rootChatList(context: context)?.navigateToFolder(folderId: folderId, completion: {})
        })
    }
}
