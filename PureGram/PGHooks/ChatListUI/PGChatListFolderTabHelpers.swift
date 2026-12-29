// Compiled into ChatListUI (filegroup //PureGram/PGHooks:ChatListUIHookSources). Helpers of the PURE
// lines in `ChatListController.reloadFilters` that keep the folder pages in step with the tabs a
// `PGChatListHooks.filterTabs` handler left (OWN1108-B, item 7).

import Foundation
import ChatListFilterTabContainerNode
import ChatListTitleView
import HorizontalTabsComponent

/// PURE hook target: the folder pages without «All chats» when a `filterTabs` handler hid its tab, nil
/// when it is shown (or no handler hid anything). The caller applies it only once the list no longer
/// stands on «All chats»: `ChatListContainerNode.updateAvailableFilters` falls back to «All chats» for a
/// selected page its new list lacks, and `switchToFilter` ignores a page outside the current list — on a
/// cold start the list then never left «All chats» and the chat list never became ready (black screen).
func pgChatListFiltersWithoutHiddenAll(_ filters: [ChatListContainerNodeFilter], tabs: [ChatListFilterTabEntry]) -> [ChatListContainerNodeFilter]? {
    if PGChatListHooks.filterTabs.isEmpty {
        return nil
    }
    if tabs.isEmpty || tabs.contains(where: { $0.id == .all }) {
        return nil
    }
    let result = filters.filter { filter in
        if case .all = filter {
            return false
        }
        return true
    }
    // Never leave the container without a page.
    return result.isEmpty ? nil : result
}

func pgFolderTabTitle(_ title: HorizontalTabsComponent.Tab.Title, id: Int32, strip: PGChatListFolderStrip) -> HorizontalTabsComponent.Tab.Title {
    guard let icon = strip.icons[id] else {
        return title
    }
    var title = title
    title.pgIcon = icon
    title.pgHidesText = strip.iconsOnly
    return title
}
